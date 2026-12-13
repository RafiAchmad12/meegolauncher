package com.meego.launcher.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.PowerManager
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.meego.launcher.MeeGoApplication
import com.meego.launcher.data.SystemController
import com.meego.launcher.ui.components.HarmattanStatusBar
import com.meego.launcher.ui.components.HarmattanStatusMenuOverlay
import com.meego.launcher.ui.home.MainActivity
import com.meego.launcher.ui.lock.MeeGoLockActivity
import com.meego.launcher.ui.settings.MeeGoPreferences
import com.meego.launcher.ui.theme.MeeGoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Optional Global Status Bar overlay (disabled by default for Banking-Safe Zero-Accessibility Mode).
 * - Zero accessibility event sniffing (eventTypes = 0), zero window content retrieval, zero screenshots.
 * - Auto-hides (View.GONE + FLAG_NOT_TOUCHABLE) whenever the launcher/lock screen is active,
 *   the screen is off, Keyguard is locked, or UsageStatsManager detects a foreground third-party app.
 * - Supports instant one-tap Banking Safe Mode via disableSelf().
 */
@SuppressLint("AccessibilityPolicy")
class MeeGoSystemOverlayService : AccessibilityService() {

    companion object {
        private val _overlayHeightPx = MutableStateFlow(0)
        val overlayHeightPx: StateFlow<Int> = _overlayHeightPx.asStateFlow()

        private val _isServiceActive = MutableStateFlow(false)
        val isServiceActive: StateFlow<Boolean> = _isServiceActive.asStateFlow()

        private val _isScreenInteractive = MutableStateFlow(true)
        val isScreenInteractive: StateFlow<Boolean> = _isScreenInteractive.asStateFlow()

        @Volatile
        private var instance: MeeGoSystemOverlayService? = null

        /**
         * Immediately revokes the AccessibilityService binding via disableSelf() and destroys any
         * overlay window so banking & payment apps pass RASP checks instantaneously.
         */
        fun enterBankingSafeMode(context: Context? = null): Boolean {
            val svc = instance
            if (svc != null) {
                svc.teardownAndDisableSelf()
                context?.let { BankingSafeTileService.requestTileSync(it) }
                return true
            }
            _isServiceActive.value = false
            _overlayHeightPx.value = 0
            context?.let { BankingSafeTileService.requestTileSync(it) }
            return false
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var keyguardManager: KeyguardManager
    private lateinit var systemController: SystemController
    private var overlayView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var statusBarHeightPx: Int = 64

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    _isScreenInteractive.value = false
                    updateOverlayBounds(suppressOverlay = true, expanded = false)
                    if (MeeGoPreferences.isLockOnWakeEnabled(this@MeeGoSystemOverlayService)) {
                        launchLockScreenSilently()
                    }
                }

                Intent.ACTION_SCREEN_ON -> {
                    _isScreenInteractive.value = true
                    if (MeeGoPreferences.isLockOnWakeEnabled(this@MeeGoSystemOverlayService) &&
                        !MeeGoLockActivity.isForeground.value
                    ) {
                        launchLockScreenSilently()
                    }
                }

                Intent.ACTION_USER_PRESENT -> {
                    _isScreenInteractive.value = true
                }
            }
        }
    }

    private fun launchLockScreenSilently() {
        runCatching {
            startActivity(
                Intent(this, MeeGoLockActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION,
                    )
                    putExtra(MeeGoLockActivity.EXTRA_IS_PREVIEW, false)
                },
            )
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isServiceActive.value = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        keyguardManager = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        systemController = MeeGoApplication.instance.systemController

        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        _isScreenInteractive.value = pm?.isInteractive ?: true

        val fallbackBarPx = (32f * resources.displayMetrics.density).roundToInt()
        val insetTopPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val insets = windowManager.currentWindowMetrics.windowInsets
                val sysTop = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
                val cutoutTop = insets.displayCutout?.safeInsetTop ?: 0
                maxOf(sysTop, cutoutTop)
            }.getOrDefault(0)
        } else {
            0
        }
        statusBarHeightPx = maxOf(insetTopPx, fallbackBarPx)
        _overlayHeightPx.value = statusBarHeightPx

        val owner = OverlayLifecycleOwner().also {
            it.performRestore()
            it.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            it.handleLifecycleEvent(Lifecycle.Event.ON_START)
            it.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        lifecycleOwner = owner

        val params = WindowManager.LayoutParams(
            0,
            0,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        layoutParams = params

        val composeView = ComposeView(this).apply {
            visibility = View.GONE
            filterTouchesWhenObscured = true
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                MeeGoTheme {
                    OptionalStatusOverlayHost(
                        statusBarHeightPx = statusBarHeightPx,
                        systemController = systemController,
                        onWindowModeChange = { suppressOverlay, expanded ->
                            val fgThirdParty = MeeGoApplication.instance.appRepository
                                .detectRecentForegroundPackage() != null
                            val hideForSafety = suppressOverlay ||
                                keyguardManager.isKeyguardLocked ||
                                fgThirdParty
                            updateOverlayBounds(hideForSafety, expanded && !hideForSafety)
                        },
                        onEnterBankingSafeMode = { teardownAndDisableSelf() },
                    )
                }
            }
        }
        overlayView = composeView
        runCatching { windowManager.addView(composeView, params) }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        BankingSafeTileService.requestTileSync(this)
    }

    private fun teardownAndDisableSelf() {
        removeOverlayWindow()
        _isServiceActive.value = false
        _overlayHeightPx.value = 0
        runCatching { disableSelf() }
        BankingSafeTileService.requestTileSync(this)
    }

    private fun removeOverlayWindow() {
        overlayView?.let { v ->
            v.visibility = View.GONE
            runCatching { windowManager.removeView(v) }
        }
        overlayView = null
        lifecycleOwner?.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        lifecycleOwner = null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    private fun updateOverlayBounds(suppressOverlay: Boolean, expanded: Boolean) {
        val params = layoutParams ?: return
        val view = overlayView ?: return
        if (suppressOverlay) {
            view.visibility = View.GONE
            params.width = 0
            params.height = 0
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            view.visibility = View.VISIBLE
            params.width = WindowManager.LayoutParams.MATCH_PARENT
            params.height = if (expanded) {
                WindowManager.LayoutParams.MATCH_PARENT
            } else {
                statusBarHeightPx
            }
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) instance = null
        _isServiceActive.value = false
        _overlayHeightPx.value = 0
        runCatching { unregisterReceiver(screenReceiver) }
        removeOverlayWindow()
        BankingSafeTileService.requestTileSync(this)
    }
}

private class OverlayLifecycleOwner :
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun performRestore() = savedStateController.performRestore(null)
    fun handleLifecycleEvent(event: Lifecycle.Event) = lifecycleRegistry.handleLifecycleEvent(event)
}

@Composable
private fun OptionalStatusOverlayHost(
    statusBarHeightPx: Int,
    systemController: SystemController,
    onWindowModeChange: (suppressOverlay: Boolean, expanded: Boolean) -> Unit,
    onEnterBankingSafeMode: () -> Unit,
) {
    val launcherForeground by MainActivity.isForeground.collectAsStateWithLifecycle()
    val lockForeground by MeeGoLockActivity.isForeground.collectAsStateWithLifecycle()
    val screenInteractive by MeeGoSystemOverlayService.isScreenInteractive.collectAsStateWithLifecycle()
    val suppressOverlay = launcherForeground || lockForeground || !screenInteractive

    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    val statusState by systemController.statusState.collectAsStateWithLifecycle()
    val notifications by MeeGoNotificationListener.notifications.collectAsStateWithLifecycle()

    val density = LocalDensity.current
    val exactBarHeightDp = remember(statusBarHeightPx, density) {
        with(density) { statusBarHeightPx.toDp() }
    }

    LaunchedEffect(suppressOverlay) {
        if (suppressOverlay) menuOpen = false
    }

    LaunchedEffect(suppressOverlay, menuOpen) {
        onWindowModeChange(suppressOverlay, menuOpen)
        if (!suppressOverlay && menuOpen) {
            systemController.refreshSnapshotAsync()
        }
    }

    if (suppressOverlay) return

    val hasUnread = remember(notifications) { notifications.any { it.isUnread } }

    Box(modifier = Modifier.fillMaxSize()) {
        HarmattanStatusBar(
            barHeight = exactBarHeightDp,
            clockText = statusState.clockText,
            batteryPct = statusState.batteryPct,
            isCharging = statusState.isCharging,
            hasUnread = hasUnread,
            quickState = statusState.quickState,
            onToggleMenu = { menuOpen = !menuOpen },
            onPullDownMenu = { menuOpen = true },
        )

        HarmattanStatusMenuOverlay(
            visible = menuOpen,
            topOffset = exactBarHeightDp,
            quickState = statusState.quickState,
            volumePercent = statusState.volumePercent,
            accessibilityActive = true,
            onDismiss = { menuOpen = false },
            onSelectProfile = { target -> systemController.setRingerMode(target) },
            onWifiClick = {
                scope.launch {
                    val toggledSilently = withContext(Dispatchers.IO) {
                        systemController.toggleWifiOrOpenPanel(statusState.quickState.wifiEnabled)
                    }
                    if (toggledSilently) {
                        delay(350L)
                        systemController.refreshSnapshotAsync()
                    } else {
                        menuOpen = false
                    }
                }
            },
            onMobileDataClick = {
                scope.launch {
                    val toggledSilently = withContext(Dispatchers.IO) {
                        systemController.toggleMobileDataOrOpenSettings(statusState.quickState.mobileDataActive)
                    }
                    if (toggledSilently) {
                        delay(350L)
                        systemController.refreshSnapshotAsync()
                    } else {
                        menuOpen = false
                    }
                }
            },
            onBluetoothClick = {
                scope.launch {
                    val toggledSilently = withContext(Dispatchers.IO) {
                        systemController.toggleBluetoothOrOpenSettings(statusState.quickState.bluetoothEnabled)
                    }
                    if (toggledSilently) {
                        delay(350L)
                        systemController.refreshSnapshotAsync()
                    } else {
                        menuOpen = false
                    }
                }
            },
            onBrightnessChange = { pct -> systemController.setBrightnessPercent(pct) },
            onVolumeChange = { pct -> systemController.setMediaVolumePercent(pct) },
            onBankingSafeClick = {
                menuOpen = false
                onEnterBankingSafeMode()
            },
        )
    }
}
