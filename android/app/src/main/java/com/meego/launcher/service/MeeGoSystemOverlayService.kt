package com.meego.launcher.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Build
import android.os.PowerManager
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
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
import com.meego.launcher.MeeGoApplication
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Module D: Global #000000 Status Bar Strip & Pull-Down Status Menu over third-party apps,
 * invisible N9 side-edge swipe-to-Home strips, zero-flash Lock Screen pre-staging on SCREEN_OFF,
 * and throttled off-main-thread AccessibilityService.takeScreenshot() capture pipeline.
 */
@SuppressLint("AccessibilityPolicy")
class MeeGoSystemOverlayService : AccessibilityService() {

    companion object {
        private const val SNAPSHOT_TARGET_WIDTH = 360
        private const val INITIAL_CAPTURE_DELAY_MS = 850L
        private const val REFRESH_CAPTURE_INTERVAL_MS = 15_000L
        private const val FRESH_SNAPSHOT_WINDOW_MS = 6_000L
        private const val MIN_RATE_LIMIT_MS = 1500L

        private val _overlayHeightPx = MutableStateFlow(0)
        val overlayHeightPx: StateFlow<Int> = _overlayHeightPx.asStateFlow()

        private val _isScreenInteractive = MutableStateFlow(true)
        val isScreenInteractive: StateFlow<Boolean> = _isScreenInteractive.asStateFlow()

        @Volatile
        private var instance: MeeGoSystemOverlayService? = null

        fun captureAndGoHome() {
            instance?.captureForegroundAndGoHome()
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var keyguardManager: KeyguardManager
    private lateinit var systemController: SystemController
    private var overlayView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var leftEdgeStrip: View? = null
    private var rightEdgeStrip: View? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var statusBarHeightPx: Int = 64

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val screenshotExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var captureLoopJob: Job? = null
    @Volatile
    private var currentForegroundPackage: String? = null
    @Volatile
    private var lastCaptureAtMs: Long = 0L
    @Volatile
    private var thirdPartyMenuOpen: Boolean = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    _isScreenInteractive.value = false
                    captureLoopJob?.cancel()
                    captureLoopJob = null
                    thirdPartyMenuOpen = false
                    syncEdgeStripsVisibility()
                    // Pre-stage MeeGoLockActivity silently WHILE screen is off (turnScreenOn=false)
                    // so Frame 0 on display wake is already MeeGo — eliminating One UI lock flash!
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
                    syncEdgeStripsVisibility()
                }

                Intent.ACTION_USER_PRESENT -> {
                    _isScreenInteractive.value = true
                    syncEdgeStripsVisibility()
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
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        keyguardManager = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        systemController = MeeGoApplication.instance.systemController

        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        _isScreenInteractive.value = pm?.isInteractive ?: true

        val fallbackBarPx = (28f * resources.displayMetrics.density).roundToInt()
        val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
        val sysBarPx = if (resId > 0) resources.getDimensionPixelSize(resId) else fallbackBarPx
        val cutoutPx = runCatching {
            windowManager.currentWindowMetrics.windowInsets
                .displayCutout?.safeInsetTop ?: 0
        }.getOrDefault(0)
        statusBarHeightPx = maxOf(sysBarPx, cutoutPx, fallbackBarPx)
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
                        onWindowModeChange = { suppressOverlay, expanded ->
                            thirdPartyMenuOpen = expanded
                            updateOverlayBounds(suppressOverlay, expanded)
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

    private fun shouldShowThirdPartyEdgeStrips(): Boolean {
        return !MainActivity.isForeground.value &&
            !MeeGoLockActivity.isForeground.value &&
            _isScreenInteractive.value &&
            !keyguardManager.isKeyguardLocked &&
            MeeGoPreferences.edgeSwipeEnabled.value &&
            !thirdPartyMenuOpen
    }

    private fun syncEdgeStripsVisibility() {
        val vis = if (shouldShowThirdPartyEdgeStrips()) View.VISIBLE else View.GONE
        leftEdgeStrip?.visibility = vis
        rightEdgeStrip?.visibility = vis
    }

    private fun observeEdgeStripVisibility() {
        serviceScope.launch {
            combine(
                MainActivity.isForeground,
                MeeGoLockActivity.isForeground,
                _isScreenInteractive,
                MeeGoPreferences.edgeSwipeEnabled,
            ) { launcherFg, lockFg, interactive, edgeEnabled ->
                !launcherFg && !lockFg && interactive && !keyguardManager.isKeyguardLocked && edgeEnabled && !thirdPartyMenuOpen
            }.collect { visible ->
                val vis = if (visible) View.VISIBLE else View.GONE
                leftEdgeStrip?.visibility = vis
                rightEdgeStrip?.visibility = vis
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!_isScreenInteractive.value || keyguardManager.isKeyguardLocked) return
        val pkg = event.packageName?.toString() ?: return
        if (isIgnoredPackage(pkg)) return

        val isNewForeground = currentForegroundPackage != pkg
        currentForegroundPackage = pkg
        if (isNewForeground) {
            if (thirdPartyMenuOpen) {
                thirdPartyMenuOpen = false
                updateOverlayBounds(suppressOverlay = false, expanded = false)
            }
            MeeGoApplication.instance.appRepository.notifyPackageForegrounded(pkg)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && (isNewForeground || captureLoopJob?.isActive != true)) {
            captureLoopJob?.cancel()
            captureLoopJob = serviceScope.launch {
                delay(INITIAL_CAPTURE_DELAY_MS)
                while (isActive &&
                    currentForegroundPackage == pkg &&
                    _isScreenInteractive.value &&
                    !keyguardManager.isKeyguardLocked &&
                    !MainActivity.isForeground.value &&
                    !MeeGoLockActivity.isForeground.value
                ) {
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
            lower.startsWith("com.samsung.knox") ||
            lower.startsWith("com.samsung.android.biometrics") ||
            lower.startsWith("com.samsung.android.authfw") ||
            lower == "com.samsung.android.app.smartcapture"
    }

    fun captureForegroundAndGoHome() {
        val pkg = currentForegroundPackage
        val hasFreshSnapshot = pkg != null &&
            TaskSnapshotCache[pkg] != null &&
            (System.currentTimeMillis() - TaskSnapshotCache.lastCapturedAt(pkg)) < FRESH_SNAPSHOT_WINDOW_MS

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            pkg != null &&
            !hasFreshSnapshot &&
            pkg != packageName &&
            pkg != "com.android.systemui" &&
            _isScreenInteractive.value &&
            !MainActivity.isForeground.value &&
            !MeeGoLockActivity.isForeground.value
        ) {
            captureSnapshotForPackage(pkg) {
                serviceScope.launch { performGlobalAction(GLOBAL_ACTION_HOME) }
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
                screenshotExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        // Signal Home navigation immediately once the hardware frame is captured,
                        // then copy & scale the bitmap asynchronously without delaying UI transition.
                        onComplete?.invoke()
                        val hwBuffer = screenshot.hardwareBuffer
                        var hwBitmap: Bitmap? = null
                        var swBitmap: Bitmap? = null
                        var scaled: Bitmap? = null
                        try {
                            hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                            if (hwBitmap != null) {
                                swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                if (swBitmap != null) {
                                    val targetH = ((SNAPSHOT_TARGET_WIDTH.toFloat() * swBitmap.height.toFloat()) /
                                        swBitmap.width.toFloat()).roundToInt().coerceAtLeast(SNAPSHOT_TARGET_WIDTH)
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

                    override fun onFailure(errorCode: Int) {
                        onComplete?.invoke()
                    }
                },
            )
        }.onFailure {
            onComplete?.invoke()
        }
    }

    private fun updateOverlayBounds(suppressOverlay: Boolean, expanded: Boolean) {
        val params = layoutParams ?: return
        val view = overlayView ?: return
        syncEdgeStripsVisibility()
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

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        super.onDestroy()
        captureLoopJob?.cancel()
        serviceScope.cancel()
        screenshotExecutor.shutdownNow()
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
    onWindowModeChange: (suppressOverlay: Boolean, expanded: Boolean) -> Unit,
) {
    val launcherForeground by MainActivity.isForeground.collectAsState()
    val lockForeground by MeeGoLockActivity.isForeground.collectAsState()
    val screenInteractive by MeeGoSystemOverlayService.isScreenInteractive.collectAsState()
    val suppressOverlay = launcherForeground || lockForeground || !screenInteractive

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

    LaunchedEffect(suppressOverlay) {
        if (suppressOverlay) menuOpen = false
    }

    LaunchedEffect(suppressOverlay, menuOpen) {
        onWindowModeChange(suppressOverlay, menuOpen)
        if (!suppressOverlay && menuOpen) {
            val (qs, vol) = withContext(Dispatchers.IO) {
                systemController.readCurrentState() to systemController.readMediaVolumePercent()
            }
            quickState = qs
            volumePercent = vol
        }
    }

    LaunchedEffect(suppressOverlay) {
        if (suppressOverlay) return@LaunchedEffect
        while (true) {
            clockText = clockFormatter.format(Date())
            val snap = withContext(Dispatchers.IO) {
                val (pct, charging) = systemController.readBatteryStatus()
                val qs = systemController.readCurrentState()
                val vol = systemController.readMediaVolumePercent()
                Triple(pct to charging, qs, vol)
            }
            batteryPct = snap.first.first
            isCharging = snap.first.second
            quickState = snap.second
            volumePercent = snap.third
            delay(20_000L)
        }
    }

    if (suppressOverlay) return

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
                        quickState = withContext(Dispatchers.IO) { systemController.readCurrentState() }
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
                        quickState = withContext(Dispatchers.IO) { systemController.readCurrentState() }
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
                        quickState = withContext(Dispatchers.IO) { systemController.readCurrentState() }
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
