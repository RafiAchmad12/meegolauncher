package com.meego.launcher.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Build
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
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
import com.meego.launcher.engine.TaskSnapshotCache
import com.meego.launcher.ui.components.HarmattanStatusBar
import com.meego.launcher.ui.components.HarmattanStatusMenuOverlay
import com.meego.launcher.ui.home.MainActivity
import com.meego.launcher.ui.lock.MeeGoLockActivity
import com.meego.launcher.ui.settings.MeeGoPreferences
import com.meego.launcher.ui.theme.MeeGoTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Module D: Global #000000 Status Bar Strip & Pull-Down Status Menu over third-party apps,
 * plus Android 11+ AccessibilityService.takeScreenshot() capture pipeline for Open Applications.
 */
@SuppressLint("AccessibilityPolicy")
class MeeGoSystemOverlayService : AccessibilityService() {

    companion object {
        private const val SNAPSHOT_TARGET_WIDTH = 360
        private const val INITIAL_CAPTURE_DELAY_MS = 650L
        private const val REFRESH_CAPTURE_INTERVAL_MS = 3200L
        private const val MIN_RATE_LIMIT_MS = 1100L

        private val _overlayHeightPx = MutableStateFlow(0)
        val overlayHeightPx: StateFlow<Int> = _overlayHeightPx.asStateFlow()

        @Volatile
        private var instance: MeeGoSystemOverlayService? = null

        fun captureAndGoHome() {
            instance?.captureForegroundAndGoHome()
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var systemController: SystemController
    private var overlayView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var leftEdgeStrip: View? = null
    private var rightEdgeStrip: View? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var statusBarHeightPx: Int = 64

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var captureLoopJob: Job? = null
    @Volatile
    private var currentForegroundPackage: String? = null
    @Volatile
    private var lastCaptureAtMs: Long = 0L
    @Volatile
    private var thirdPartyMenuOpen: Boolean = false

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
        instance = this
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
                            thirdPartyMenuOpen = expanded
                            updateOverlayBounds(launcherForeground, expanded)
                        },
                    )
                }
            }
        }
        overlayView = composeView
        runCatching { windowManager.addView(composeView, params) }
        MeeGoPreferences.isEdgeSwipeHomeEnabled(this)
        attachEdgeSwipeStrips()
        observeEdgeStripVisibility()
        runCatching { registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_ON)) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachEdgeSwipeStrips() {
        val dm = resources.displayMetrics
        val density = dm.density
        val stripWidthPx = (16f * density).roundToInt()
        val stripHeightPx = (dm.heightPixels * 0.48f).roundToInt()
        val triggerDragPx = 72f * density
        val quickFlickDragPx = 34f * density
        val hapticDragPx = 24f * density

        fun createStrip(isLeftEdge: Boolean): View {
            var startX = 0f
            var startY = 0f
            var startMs = 0L
            var hapticFired = false

            return View(this).apply {
                setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            startX = event.rawX
                            startY = event.rawY
                            startMs = event.eventTime
                            hapticFired = false
                            true
                        }

                        MotionEvent.ACTION_MOVE -> {
                            val rawDx = event.rawX - startX
                            val inwardDx = if (isLeftEdge) rawDx else -rawDx
                            val absDy = kotlin.math.abs(event.rawY - startY)
                            if (!hapticFired && inwardDx > hapticDragPx && inwardDx > absDy * 1.4f) {
                                hapticFired = true
                                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            true
                        }

                        MotionEvent.ACTION_UP -> {
                            val rawDx = event.rawX - startX
                            val inwardDx = if (isLeftEdge) rawDx else -rawDx
                            val absDy = kotlin.math.abs(event.rawY - startY)
                            val dtSec = ((event.eventTime - startMs).coerceAtLeast(16L)) / 1000f
                            val velocityPxSec = inwardDx / dtSec

                            if (inwardDx > absDy * 1.3f &&
                                (inwardDx >= triggerDragPx || (inwardDx >= quickFlickDragPx && velocityPxSec > 450f * density))
                            ) {
                                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                captureForegroundAndGoHome()
                            }
                            true
                        }

                        else -> false
                    }
                }
            }
        }

        fun buildStripParams(gravity: Int) = WindowManager.LayoutParams(
            stripWidthPx,
            stripHeightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            this.gravity = gravity or Gravity.CENTER_VERTICAL
        }

        leftEdgeStrip = createStrip(isLeftEdge = true).also { v ->
            runCatching { windowManager.addView(v, buildStripParams(Gravity.START)) }
        }
        rightEdgeStrip = createStrip(isLeftEdge = false).also { v ->
            runCatching { windowManager.addView(v, buildStripParams(Gravity.END)) }
        }
    }

    private fun observeEdgeStripVisibility() {
        serviceScope.launch {
            kotlinx.coroutines.flow.combine(
                MainActivity.isForeground,
                MeeGoPreferences.edgeSwipeEnabled,
            ) { launcherFg, edgeEnabled ->
                !launcherFg && edgeEnabled && !thirdPartyMenuOpen
            }.collect { visible ->
                val vis = if (visible) View.VISIBLE else View.GONE
                leftEdgeStrip?.visibility = vis
                rightEdgeStrip?.visibility = vis
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (isIgnoredPackage(pkg)) return

        val isNewForeground = currentForegroundPackage != pkg
        currentForegroundPackage = pkg

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && (isNewForeground || captureLoopJob?.isActive != true)) {
            captureLoopJob?.cancel()
            captureLoopJob = serviceScope.launch {
                delay(INITIAL_CAPTURE_DELAY_MS)
                while (isActive && currentForegroundPackage == pkg && !MainActivity.isForeground.value) {
                    if (!thirdPartyMenuOpen) {
                        captureSnapshotForPackage(pkg)
                    }
                    delay(REFRESH_CAPTURE_INTERVAL_MS)
                }
            }
        }
    }

    private fun isIgnoredPackage(pkg: String): Boolean {
        if (pkg.isBlank() || pkg == packageName || pkg == "com.android.systemui") return true
        val lower = pkg.lowercase()
        return lower.contains("inputmethod") ||
            lower.contains("honeyboard") ||
            lower.contains("gboard") ||
            lower.contains("swiftkey") ||
            lower == "com.samsung.android.app.smartcapture"
    }

    fun captureForegroundAndGoHome() {
        val pkg = currentForegroundPackage
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            pkg != null &&
            pkg != packageName &&
            pkg != "com.android.systemui" &&
            !MainActivity.isForeground.value
        ) {
            captureSnapshotForPackage(pkg) {
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
        } else {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun captureSnapshotForPackage(
        targetPkg: String,
        onComplete: (() -> Unit)? = null,
    ) {
        val now = System.currentTimeMillis()
        if (now - lastCaptureAtMs < MIN_RATE_LIMIT_MS) {
            onComplete?.invoke()
            return
        }
        lastCaptureAtMs = now

        runCatching {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        serviceScope.launch(Dispatchers.Default) {
                            val hwBuffer = screenshot.hardwareBuffer
                            var hwBitmap: Bitmap? = null
                            var swBitmap: Bitmap? = null
                            var scaled: Bitmap? = null
                            try {
                                hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                                if (hwBitmap != null) {
                                    swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                    if (swBitmap != null) {
                                        // Preserve true device resolution aspect ratio (e.g. 720x1600 -> 360x800)
                                        val targetH = ((SNAPSHOT_TARGET_WIDTH.toFloat() * swBitmap.height.toFloat()) /
                                            swBitmap.width.toFloat()).roundToInt().coerceAtLeast(360)
                                        scaled = Bitmap.createScaledBitmap(
                                            swBitmap,
                                            SNAPSHOT_TARGET_WIDTH,
                                            targetH,
                                            true,
                                        )
                                        TaskSnapshotCache.put(targetPkg, scaled.asImageBitmap())
                                    }
                                }
                            } finally {
                                if (swBitmap != null && swBitmap !== scaled) swBitmap.recycle()
                                hwBitmap?.recycle()
                                hwBuffer.close()
                            }
                        }
                        onComplete?.invoke()
                    }

                    override fun onFailure(errorCode: Int) {
                        // Ignore rate limits or ERROR_TAKE_SCREENSHOT_SECURE_WINDOW so card retains fallback state.
                        onComplete?.invoke()
                    }
                },
            )
        }.onFailure {
            onComplete?.invoke()
        }
    }

    private fun updateOverlayBounds(launcherForeground: Boolean, expanded: Boolean) {
        val params = layoutParams ?: return
        val view = overlayView ?: return
        val edgeVisible = !launcherForeground && MeeGoPreferences.edgeSwipeEnabled.value && !expanded
        val vis = if (edgeVisible) View.VISIBLE else View.GONE
        leftEdgeStrip?.visibility = vis
        rightEdgeStrip?.visibility = vis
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
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        super.onDestroy()
        captureLoopJob?.cancel()
        serviceScope.cancel()
        if (instance === this) instance = null
        runCatching { unregisterReceiver(screenReceiver) }
        overlayView?.let { runCatching { windowManager.removeView(it) } }
        leftEdgeStrip?.let { runCatching { windowManager.removeView(it) } }
        rightEdgeStrip?.let { runCatching { windowManager.removeView(it) } }
        lifecycleOwner?.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        _overlayHeightPx.value = 0
        overlayView = null
        leftEdgeStrip = null
        rightEdgeStrip = null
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
    val scope = rememberCoroutineScope()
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
                scope.launch {
                    val toggledSilently = withContext(Dispatchers.IO) {
                        systemController.toggleWifiOrOpenPanel(quickState.wifiEnabled)
                    }
                    if (toggledSilently) {
                        delay(350L)
                        quickState = systemController.readCurrentState()
                    } else {
                        menuOpen = false
                    }
                }
            },
            onMobileDataClick = {
                scope.launch {
                    val toggledSilently = withContext(Dispatchers.IO) {
                        systemController.toggleMobileDataOrOpenSettings(quickState.mobileDataActive)
                    }
                    if (toggledSilently) {
                        delay(350L)
                        quickState = systemController.readCurrentState()
                    } else {
                        menuOpen = false
                    }
                }
            },
            onBluetoothClick = {
                scope.launch {
                    val toggledSilently = withContext(Dispatchers.IO) {
                        systemController.toggleBluetoothOrOpenSettings(quickState.bluetoothEnabled)
                    }
                    if (toggledSilently) {
                        delay(350L)
                        quickState = systemController.readCurrentState()
                    } else {
                        menuOpen = false
                    }
                }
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
