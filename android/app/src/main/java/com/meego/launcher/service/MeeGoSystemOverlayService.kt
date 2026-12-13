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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.meego.launcher.ui.theme.MeeGoTheme
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Module D: Global #000000 Status Bar Strip & Pull-Down Quick-Settings Curtain.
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
    var curtainOpen by remember { mutableStateOf(false) }
    var quickState by remember { mutableStateOf(QuickSettingsState()) }
    var batteryPct by remember { mutableIntStateOf(100) }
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
            batteryPct = systemController.readBatteryPercent()
            quickState = systemController.readCurrentState()
            delay(15_000L)
        }
    }

    LaunchedEffect(curtainOpen) {
        if (curtainOpen) {
            quickState = systemController.readCurrentState()
            batteryPct = systemController.readBatteryPercent()
        }
        onCurtainExpandedChange(curtainOpen)
    }

    val unread = remember(notifications) { notifications.filter { it.isUnread } }

    Box(modifier = Modifier.fillMaxSize()) {
        // Resting #000000 Status Bar Strip (exact pixel match, cutout-aware left/right split)
        if (!curtainOpen) {
            var dragAccumulator by remember { mutableFloatStateOf(0f) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(exactBarHeightDp)
                    .background(MeeGoColors.BackgroundPrimary)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = { dragAccumulator = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                dragAccumulator += dragAmount
                                if (dragAccumulator > 20f) {
                                    curtainOpen = true
                                    dragAccumulator = 0f
                                }
                            },
                        )
                    }
                    .clickable { curtainOpen = true }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Left of center camera cutout: minimal N9 signal bars + Wi-Fi + unread cyan dot
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Canvas(modifier = Modifier.size(width = 16.dp, height = 10.dp)) {
                        val barW = 2.4.dp.toPx()
                        val gap = 1.6.dp.toPx()
                        val heights = listOf(0.35f, 0.55f, 0.78f, 1.0f)
                        heights.forEachIndexed { idx, frac ->
                            val bh = size.height * frac
                            drawRoundRect(
                                color = Color(0xFFE0E0E0),
                                topLeft = Offset(idx * (barW + gap), size.height - bh),
                                size = Size(barW, bh),
                                cornerRadius = CornerRadius(1f, 1f),
                            )
                        }
                    }
                    if (quickState.wifiEnabled) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFDCDCDC)),
                        )
                    }
                    if (unread.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MeeGoColors.AccentBlue),
                        )
                    }
                }

                // Right of center camera cutout: minimal N9 clock + battery pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (quickState.ringer == RingerModeState.SILENT) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MeeGoColors.AccentBlue),
                        )
                    }
                    BasicText(
                        text = clockText,
                        style = MeeGoTypography.AppLabel.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal,
                            color = Color(0xFFEAEAEA),
                        ),
                    )
                    // N9 Battery Pill
                    Box(
                        modifier = Modifier
                            .width(19.dp)
                            .height(9.dp)
                            .border(1.dp, Color(0xFFAAAAAA), RoundedCornerShape(2.5.dp))
                            .padding(1.5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(batteryPct / 100f)
                                .height(6.dp)
                                .background(Color(0xFFEAEAEA), RoundedCornerShape(1.dp)),
                        )
                    }
                }
            }
        }

        // Translucent #E60A0A0A Pull-Down Curtain
        AnimatedVisibility(
            visible = curtainOpen,
            enter = slideInVertically(
                initialOffsetY = { -it },
                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
            ),
            exit = slideOutVertically(
                targetOffsetY = { -it },
                animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium),
            ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x88000000))
                    .clickable { curtainOpen = false },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
                        .background(MeeGoColors.SurfaceOverlay)
                        .border(
                            1.dp,
                            MeeGoColors.BorderCard,
                            RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
                        )
                        .clickable(enabled = false) {}
                        .padding(
                            top = exactBarHeightDp + 10.dp,
                            start = 16.dp,
                            end = 16.dp,
                            bottom = 14.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Curtain Top Header (Clock, Battery, Glance Shortcut)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = "$clockText · $batteryPct%",
                            style = MeeGoTypography.PaneTitle.copy(fontSize = 18.sp),
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(MeeGoColors.SurfaceCard)
                                .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(99.dp))
                                .clickable {
                                    curtainOpen = false
                                    onOpenGlance()
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            BasicText(
                                text = "Glance Lock",
                                style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.AccentBlue),
                            )
                        }
                    }

                    // Top Row: 4 Quick Toggles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CurtainToggleTile(
                            label = if (quickState.ringer == RingerModeState.SILENT) "Silent" else "Ringer",
                            active = quickState.ringer == RingerModeState.SILENT,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val next = systemController.toggleRinger()
                                quickState = quickState.copy(ringer = next)
                            },
                        )
                        CurtainToggleTile(
                            label = "Wi-Fi",
                            active = quickState.wifiEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                curtainOpen = false
                                systemController.openWifiPanel()
                            },
                        )
                        CurtainToggleTile(
                            label = "Bluetooth",
                            active = quickState.bluetoothEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                curtainOpen = false
                                systemController.openBluetoothSettings()
                            },
                        )
                        CurtainToggleTile(
                            label = "Torch",
                            active = quickState.flashlightEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val next = systemController.toggleTorch()
                                quickState = quickState.copy(flashlightEnabled = next)
                            },
                        )
                    }

                    // Continuous Draggable N9 Brightness Slider
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MeeGoColors.SurfaceCard)
                            .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            BasicText("Display Brightness", style = MeeGoTypography.CardBody)
                            BasicText("${quickState.brightnessPercent}%", style = MeeGoTypography.AppLabel)
                        }
                        ContinuousBrightnessSlider(
                            percent = quickState.brightnessPercent,
                            onPercentChange = { pct ->
                                quickState = quickState.copy(brightnessPercent = pct)
                                systemController.setBrightnessPercent(pct)
                            },
                        )
                    }

                    // Compact Unread Notifications Mirror
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            "UNREAD NOTIFICATIONS (${unread.size})",
                            style = MeeGoTypography.SectionLabel,
                        )
                        BasicText(
                            text = "Events →",
                            style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.AccentBlue),
                            modifier = Modifier.clickable {
                                curtainOpen = false
                                onOpenEvents()
                            },
                        )
                    }

                    if (unread.isEmpty()) {
                        BasicText(
                            text = "All caught up",
                            style = MeeGoTypography.CardBody,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    } else {
                        unread.take(3).forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MeeGoColors.SurfaceCard)
                                    .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(10.dp))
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
                                        style = MeeGoTypography.CardTitle.copy(fontSize = 13.sp),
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

                    // Drag-up Handle
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { curtainOpen = false }
                            .padding(top = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(44.dp)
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
private fun ContinuousBrightnessSlider(
    percent: Int,
    onPercentChange: (Int) -> Unit,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val fraction = (percent.coerceIn(5, 100) / 100f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .onSizeChanged { size -> widthPx = size.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val pct = ((offset.x / widthPx) * 100f).toInt().coerceIn(5, 100)
                    onPercentChange(pct)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val pct = ((change.position.x / widthPx) * 100f).toInt().coerceIn(5, 100)
                    onPercentChange(pct)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Color(0xFF232323)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(8.dp)
                    .background(MeeGoColors.AccentBlue, RoundedCornerShape(99.dp)),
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
            .background(if (active) MeeGoColors.AccentBlue else MeeGoColors.SurfaceCard)
            .border(
                1.dp,
                if (active) Color(0xFF2196F3) else MeeGoColors.BorderCard,
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = MeeGoTypography.AppLabel.copy(
                fontWeight = FontWeight.Medium,
                color = if (active) MeeGoColors.TextPrimary else MeeGoColors.TextSecondary,
            ),
            maxLines = 1,
        )
    }
}
