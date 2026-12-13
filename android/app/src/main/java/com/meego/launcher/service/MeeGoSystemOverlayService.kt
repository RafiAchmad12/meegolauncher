package com.meego.launcher.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.meego.launcher.domain.model.RingerModeState
import com.meego.launcher.ui.home.MainActivity
import com.meego.launcher.ui.lock.MeeGoLockActivity
import com.meego.launcher.ui.settings.MeeGoPreferences
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoMotion
import com.meego.launcher.ui.theme.MeeGoTheme
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Module D: Global #000000 Status Bar Strip & #F2080808 Pull-Down Status Menu Curtain.
 * Zero-event AccessibilityService overlay consuming 0% idle CPU.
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
                    MeeGoOverlayHost(
                        statusBarHeightPx = statusBarHeightPx,
                        systemController = systemController,
                        onCurtainExpandedChange = { expanded -> updateOverlayBounds(expanded) },
                        onOpenEvents = {
                            startActivity(
                                Intent(this@MeeGoSystemOverlayService, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                    putExtra("open_pane", 0)
                                },
                            )
                        },
                        onOpenGlance = {
                            startActivity(
                                Intent(this@MeeGoSystemOverlayService, MeeGoLockActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                },
                            )
                        },
                    )
                }
            }
        }
        overlayView = composeView
        runCatching { windowManager.addView(composeView, params) }
        runCatching { registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_ON)) }
    }

    private fun updateOverlayBounds(expanded: Boolean) {
        val params = layoutParams ?: return
        val view = overlayView ?: return
        params.height = if (expanded) {
            WindowManager.LayoutParams.MATCH_PARENT
        } else {
            statusBarHeightPx
        }
        params.flags = if (expanded) {
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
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
private fun MeeGoOverlayHost(
    statusBarHeightPx: Int,
    systemController: SystemController,
    onCurtainExpandedChange: (Boolean) -> Unit,
    onOpenEvents: () -> Unit,
    onOpenGlance: () -> Unit,
) {
    val view = LocalView.current
    var curtainOpen by remember { mutableStateOf(false) }
    var quickState by remember { mutableStateOf(QuickSettingsState()) }
    var volumePercent by remember { mutableIntStateOf(60) }
    var wifiLabel by remember { mutableStateOf("Wi-Fi") }
    var cellularActive by remember { mutableStateOf(true) }
    var batteryPct by remember { mutableIntStateOf(100) }
    var isCharging by remember { mutableStateOf(false) }
    var clockText by remember { mutableStateOf("") }
    val notifications by MeeGoNotificationListener.notifications.collectAsState()

    val clockFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val density = LocalDensity.current
    val exactBarHeightDp = remember(statusBarHeightPx, density) {
        with(density) { statusBarHeightPx.toDp() }
    }

    LaunchedEffect(Unit) {
        while (true) {
            clockText = clockFormatter.format(Date())
            val (pct, charging) = systemController.readBatteryStatus()
            batteryPct = pct
            isCharging = charging
            quickState = systemController.readCurrentState()
            volumePercent = systemController.readMediaVolumePercent()
            wifiLabel = systemController.readWifiLabel()
            cellularActive = systemController.isCellularConnected()
            delay(15_000L)
        }
    }

    LaunchedEffect(curtainOpen) {
        if (curtainOpen) {
            quickState = systemController.readCurrentState()
            volumePercent = systemController.readMediaVolumePercent()
            wifiLabel = systemController.readWifiLabel()
            val (pct, charging) = systemController.readBatteryStatus()
            batteryPct = pct
            isCharging = charging
        }
        onCurtainExpandedChange(curtainOpen)
    }

    val unread = remember(notifications) { notifications.filter { it.isUnread } }

    Box(modifier = Modifier.fillMaxSize()) {
        // Resting #000000 Status Bar Strip (Section 5.1)
        if (!curtainOpen) {
            var dragAccumulator by remember { mutableFloatStateOf(0f) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(exactBarHeightDp)
                    .background(MeeGoColors.CanvasPureBlack)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = { dragAccumulator = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                dragAccumulator += dragAmount
                                if (dragAccumulator > 20f) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    curtainOpen = true
                                    dragAccumulator = 0f
                                }
                            },
                        )
                    }
                    .clickable {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        curtainOpen = true
                    }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Left Cluster: 5 cellular bars, Wi-Fi arcs / network badge, BT glyph
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CellularBarsIcon()
                    if (quickState.wifiEnabled) {
                        WifiArcsIcon()
                    } else if (cellularActive) {
                        BasicText(
                            text = "4G",
                            style = MeeGoTypography.SectionLabel.copy(
                                color = MeeGoColors.InkPrimary,
                                fontSize = 10.sp,
                            ),
                        )
                    }
                    if (quickState.bluetoothEnabled) {
                        BasicText(
                            text = "ᛒ",
                            style = MeeGoTypography.CardBody.copy(
                                color = MeeGoColors.InkSecondary,
                                fontSize = 11.sp,
                            ),
                        )
                    }
                }

                // Right Cluster: Unread dot, Battery Pill (green when charging), 13.sp Bold Clock
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (unread.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MeeGoColors.NokiaMeeGoBlue),
                        )
                    }
                    if (quickState.ringer == RingerModeState.SILENT) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MeeGoColors.AlertCrimson),
                        )
                    }
                    val batteryColor = when {
                        isCharging -> MeeGoColors.NotificationBadgeGreen
                        batteryPct < 15 -> MeeGoColors.AlertCrimson
                        else -> MeeGoColors.InkPrimary
                    }
                    Box(
                        modifier = Modifier
                            .width(20.dp)
                            .height(10.dp)
                            .border(1.dp, Color(0xFFBDBDBD), RoundedCornerShape(3.dp))
                            .padding(1.5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(batteryPct / 100f)
                                .height(7.dp)
                                .background(batteryColor, RoundedCornerShape(1.5.dp)),
                        )
                    }
                    BasicText(
                        text = clockText,
                        style = MeeGoTypography.StatusBarClock,
                    )
                }
            }
        }

        // Translucent #F2080808 Pull-Down Status Menu Curtain (Section 5.2)
        AnimatedVisibility(
            visible = curtainOpen,
            enter = slideInVertically(
                initialOffsetY = { -it },
                animationSpec = MeeGoMotion.harmattanSpring(),
            ),
            exit = slideOutVertically(
                targetOffsetY = { -it },
                animationSpec = MeeGoMotion.harmattanSpring(),
            ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable { curtainOpen = false },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
                        .background(MeeGoColors.StatusMenuCurtain)
                        .border(
                            1.dp,
                            MeeGoColors.DividerHairline,
                            RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
                        )
                        .clickable(enabled = false) {}
                        .padding(
                            top = exactBarHeightDp + 10.dp,
                            start = 16.dp,
                            end = 16.dp,
                            bottom = 14.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Top Row: Profile Pill + Glance Lock
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MeeGoColors.NotificationBadgeGreen),
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(
                                        if (quickState.ringer == RingerModeState.SILENT) {
                                            MeeGoColors.NokiaMeeGoBlue
                                        } else {
                                            MeeGoColors.CardElevated
                                        },
                                    )
                                    .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(99.dp))
                                    .clickable {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        val next = systemController.toggleRinger()
                                        quickState = quickState.copy(ringer = next)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                BasicText(
                                    text = if (quickState.ringer == RingerModeState.SILENT) {
                                        "Profile: Silent"
                                    } else {
                                        "Profile: Ringing"
                                    },
                                    style = MeeGoTypography.AppLabel,
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(MeeGoColors.CardDarkSurface)
                                .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(99.dp))
                                .clickable {
                                    curtainOpen = false
                                    onOpenGlance()
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            BasicText(
                                text = "Glance · $batteryPct%",
                                style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.MeeGoCyanGlow),
                            )
                        }
                    }

                    // Connectivity Row: Wi-Fi (SSID), Mobile Data, Bluetooth, Torch
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CurtainToggleTile(
                            label = if (quickState.wifiEnabled) wifiLabel else "Wi-Fi",
                            active = quickState.wifiEnabled,
                            modifier = Modifier.weight(1.15f),
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                curtainOpen = false
                                systemController.openWifiPanel()
                            },
                        )
                        CurtainToggleTile(
                            label = "Data",
                            active = cellularActive,
                            modifier = Modifier.weight(0.9f),
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                curtainOpen = false
                                systemController.openMobileDataSettings()
                            },
                        )
                        CurtainToggleTile(
                            label = "Bluetooth",
                            active = quickState.bluetoothEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                curtainOpen = false
                                systemController.openBluetoothSettings()
                            },
                        )
                        CurtainToggleTile(
                            label = "Torch",
                            active = quickState.flashlightEnabled,
                            modifier = Modifier.weight(0.85f),
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                val next = systemController.toggleTorch()
                                quickState = quickState.copy(flashlightEnabled = next)
                            },
                        )
                    }

                    // Middle Row: Volume & Brightness Sliders with Circular Thumb Handles
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MeeGoColors.CardDarkSurface)
                            .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HarmattanThumbSlider(
                            label = "Volume",
                            percent = volumePercent,
                            onPercentChange = { pct ->
                                volumePercent = pct
                                systemController.setMediaVolumePercent(pct)
                            },
                        )
                        HarmattanThumbSlider(
                            label = "Brightness",
                            percent = quickState.brightnessPercent,
                            onPercentChange = { pct ->
                                quickState = quickState.copy(brightnessPercent = pct)
                                systemController.setBrightnessPercent(pct)
                            },
                        )
                    }

                    // Bottom Section: Mini Events Preview
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = "Events (${unread.size})",
                            style = MeeGoTypography.SectionLabel,
                        )
                        BasicText(
                            text = "Open Events →",
                            style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.NokiaMeeGoBlue),
                            modifier = Modifier.clickable {
                                curtainOpen = false
                                onOpenEvents()
                            },
                        )
                    }

                    if (unread.isEmpty()) {
                        BasicText(
                            text = "No unread notifications",
                            style = MeeGoTypography.CardBody.copy(color = MeeGoColors.InkMuted),
                        )
                    } else {
                        unread.take(2).forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MeeGoColors.CardDarkSurface)
                                    .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(12.dp))
                                    .clickable {
                                        curtainOpen = false
                                        runCatching { item.contentIntent?.send() }
                                    }
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    BasicText(
                                        text = item.title,
                                        style = MeeGoTypography.NotificationTitle.copy(fontSize = 13.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    BasicText(
                                        text = item.body,
                                        style = MeeGoTypography.CardBody,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                BasicText(item.timeLabel, style = MeeGoTypography.CardBody)
                            }
                        }
                    }

                    // Close Bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { curtainOpen = false }
                            .padding(top = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(Color(0xFF444444)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CellularBarsIcon() {
    Canvas(modifier = Modifier.size(width = 18.dp, height = 11.dp)) {
        val barW = 2.2.dp.toPx()
        val gap = 1.5.dp.toPx()
        val heights = listOf(0.28f, 0.46f, 0.64f, 0.82f, 1.0f)
        heights.forEachIndexed { idx, frac ->
            val bh = size.height * frac
            drawRoundRect(
                color = MeeGoColors.InkPrimary,
                topLeft = Offset(idx * (barW + gap), size.height - bh),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(1f, 1f),
            )
        }
    }
}

@Composable
private fun WifiArcsIcon() {
    Canvas(modifier = Modifier.size(width = 14.dp, height = 11.dp)) {
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
        val cx = size.width / 2f
        val cy = size.height * 0.9f
        drawCircle(color = MeeGoColors.InkPrimary, radius = 1.3.dp.toPx(), center = Offset(cx, cy))
        drawArc(
            color = MeeGoColors.InkPrimary,
            startAngle = -135f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(cx - 4.5.dp.toPx(), cy - 4.5.dp.toPx()),
            size = Size(9.dp.toPx(), 9.dp.toPx()),
            style = stroke,
        )
        drawArc(
            color = MeeGoColors.InkPrimary,
            startAngle = -135f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(cx - 7.5.dp.toPx(), cy - 7.5.dp.toPx()),
            size = Size(15.dp.toPx(), 15.dp.toPx()),
            style = stroke,
        )
    }
}

@Composable
private fun HarmattanThumbSlider(
    label: String,
    percent: Int,
    onPercentChange: (Int) -> Unit,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val density = LocalDensity.current
    val thumbSizeDp = 16.dp
    val thumbPx = with(density) { thumbSizeDp.toPx() }
    val fraction = (percent.coerceIn(0, 100) / 100f)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(label, style = MeeGoTypography.CardBody)
            BasicText("$percent%", style = MeeGoTypography.AppLabel)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .onSizeChanged { size -> widthPx = size.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val pct = ((offset.x / widthPx) * 100f).toInt().coerceIn(0, 100)
                        onPercentChange(pct)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val pct = ((change.position.x / widthPx) * 100f).toInt().coerceIn(0, 100)
                        onPercentChange(pct)
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Inactive #333333 track + active #0072C6 track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0xFF333333)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(5.dp)
                        .background(MeeGoColors.NokiaMeeGoBlue, RoundedCornerShape(99.dp)),
                )
            }

            // Circular thumb handle
            val thumbOffsetPx = ((widthPx - thumbPx) * fraction).roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffsetPx, 0) }
                    .size(thumbSizeDp)
                    .clip(CircleShape)
                    .background(MeeGoColors.InkPrimary)
                    .border(2.dp, MeeGoColors.NokiaMeeGoBlue, CircleShape),
            )
        }
    }
}

@Composable
private fun CurtainToggleTile(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) MeeGoColors.NokiaMeeGoBlue else MeeGoColors.CardDarkSurface)
            .border(
                1.dp,
                if (active) MeeGoColors.MeeGoCyanGlow else MeeGoColors.DividerHairline,
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = MeeGoTypography.AppLabel.copy(
                fontWeight = FontWeight.Medium,
                color = if (active) MeeGoColors.InkPrimary else MeeGoColors.InkSecondary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
