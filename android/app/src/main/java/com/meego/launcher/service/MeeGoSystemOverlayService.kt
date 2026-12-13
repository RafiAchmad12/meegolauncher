package com.meego.launcher.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.meego.launcher.data.SystemController
import com.meego.launcher.domain.model.QuickSettingsState
import com.meego.launcher.ui.components.HarmattanStatusBar
import com.meego.launcher.ui.components.HarmattanStatusMenuOverlay
import com.meego.launcher.ui.home.MainActivity
import com.meego.launcher.ui.lock.MeeGoLockActivity
import com.meego.launcher.ui.settings.MeeGoPreferences
import com.meego.launcher.ui.theme.MeeGoTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Module D: Global #000000 Status Bar Strip & Pull-Down Status Menu over third-party apps.
 * Yields automatically when MainActivity is in foreground (MainActivity renders its own in-tree
 * single-Window status bar & status menu with zero One UI bleed-through).
 */
@SuppressLint("AccessibilityPolicy")
class MeeGoSystemOverlayService : AccessibilityService() {

    companion object {
        private val _overlayHeightPx = MutableStateFlow(0)
        val overlayHeightPx: StateFlow<Int> = _overlayHeightPx.asStateFlow()
    }

    private lateinit var windowManager: WindowManager
    private lateinit var systemController: SystemController
    private var overlayView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var statusBarHeightPx: Int = 64

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_ON &&
                MeeGoPreferences.isLockOnWakeEnabled(this@MeeGoSystemOverlayService)
            ) {
                startActivity(
                    Intent(this@MeeGoSystemOverlayService, MeeGoLockActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    },
                )
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo?.apply { eventTypes = 0 }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        systemController = SystemController(this)

        val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
        val sysBarPx = if (resId > 0) resources.getDimensionPixelSize(resId) else 64
        val cutoutPx = runCatching {
            windowManager.currentWindowMetrics.windowInsets
                .displayCutout?.safeInsetTop ?: 0
        }.getOrDefault(0)
        statusBarHeightPx = maxOf(sysBarPx, cutoutPx, 56)
        _overlayHeightPx.value = statusBarHeightPx

        val owner = OverlayLifecycleOwner().also {
            it.performRestore()
            it.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            it.handleLifecycleEvent(Lifecycle.Event.ON_START)
            it.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        lifecycleOwner = owner

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            statusBarHeightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        layoutParams = params

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                MeeGoTheme {
                    ThirdPartyOverlayHost(
                        statusBarHeightPx = statusBarHeightPx,
                        systemController = systemController,
                        onWindowModeChange = { launcherForeground, expanded ->
                            updateOverlayBounds(launcherForeground, expanded)
                        },
                    )
                }
            }
        }
        overlayView = composeView
        runCatching { windowManager.addView(composeView, params) }
        runCatching { registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_ON)) }
    }

    private fun updateOverlayBounds(launcherForeground: Boolean, expanded: Boolean) {
        val params = layoutParams ?: return
        val view = overlayView ?: return
        if (launcherForeground) {
            params.width = 0
            params.height = 0
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            params.width = WindowManager.LayoutParams.MATCH_PARENT
            params.height = if (expanded) {
                WindowManager.LayoutParams.MATCH_PARENT
            } else {
                statusBarHeightPx
            }
            // Keep FLAG_NOT_FOCUSABLE even when expanded so One UI status bar does not bleed through!
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(screenReceiver) }
        overlayView?.let { runCatching { windowManager.removeView(it) } }
        lifecycleOwner?.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        _overlayHeightPx.value = 0
        overlayView = null
        lifecycleOwner = null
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
private fun ThirdPartyOverlayHost(
    statusBarHeightPx: Int,
    systemController: SystemController,
    onWindowModeChange: (launcherForeground: Boolean, expanded: Boolean) -> Unit,
) {
    val launcherForeground by MainActivity.isForeground.collectAsState()
    var menuOpen by remember { mutableStateOf(false) }
    var quickState by remember { mutableStateOf(QuickSettingsState()) }
    var volumePercent by remember { mutableIntStateOf(60) }
    var batteryPct by remember { mutableIntStateOf(100) }
    var isCharging by remember { mutableStateOf(false) }
    var clockText by remember { mutableStateOf("") }
    val notifications by MeeGoNotificationListener.notifications.collectAsState()

    val clockFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val density = LocalDensity.current
    val exactBarHeightDp = remember(statusBarHeightPx, density) {
        with(density) { statusBarHeightPx.toDp() }
    }

    LaunchedEffect(launcherForeground) {
        if (launcherForeground) menuOpen = false
    }

    LaunchedEffect(launcherForeground, menuOpen) {
        onWindowModeChange(launcherForeground, menuOpen)
        if (!launcherForeground && menuOpen) {
            quickState = systemController.readCurrentState()
            volumePercent = systemController.readMediaVolumePercent()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            clockText = clockFormatter.format(Date())
            val (pct, charging) = systemController.readBatteryStatus()
            batteryPct = pct
            isCharging = charging
            quickState = systemController.readCurrentState()
            volumePercent = systemController.readMediaVolumePercent()
            delay(15_000L)
        }
    }

    if (launcherForeground) return

    val hasUnread = remember(notifications) { notifications.any { it.isUnread } }

    Box(modifier = Modifier.fillMaxSize()) {
        // Pinned Status Bar (always visible even while curtain is open!)
        HarmattanStatusBar(
            barHeight = exactBarHeightDp,
            clockText = clockText,
            batteryPct = batteryPct,
            isCharging = isCharging,
            hasUnread = hasUnread,
            quickState = quickState,
            onToggleMenu = { menuOpen = !menuOpen },
            onPullDownMenu = { menuOpen = true },
        )

        HarmattanStatusMenuOverlay(
            visible = menuOpen,
            topOffset = exactBarHeightDp,
            quickState = quickState,
            volumePercent = volumePercent,
            onDismiss = { menuOpen = false },
            onSelectProfile = { target ->
                val actual = systemController.setRingerMode(target)
                quickState = quickState.copy(ringer = actual)
            },
            onWifiClick = {
                menuOpen = false
                systemController.openWifiPanel()
            },
            onMobileDataClick = {
                menuOpen = false
                systemController.openMobileDataSettings()
            },
            onBluetoothClick = {
                menuOpen = false
                systemController.openBluetoothSettings()
            },
            onBrightnessChange = { pct ->
                quickState = quickState.copy(brightnessPercent = pct)
                systemController.setBrightnessPercent(pct)
            },
            onVolumeChange = { pct ->
                volumePercent = pct
                systemController.setMediaVolumePercent(pct)
            },
        )
    }
}
