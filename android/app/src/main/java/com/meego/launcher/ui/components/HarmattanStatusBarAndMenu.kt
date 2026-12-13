package com.meego.launcher.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.meego.launcher.domain.model.QuickSettingsState
import com.meego.launcher.domain.model.RingerModeState
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoMotion
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlin.math.roundToInt

/**
 * Monochrome MeeGo 1.2 Harmattan Status Bar (Section 5.1 & Directive Task 7).
 * Zero colored dots: active vectors use #FFFFFF, idle indicators use #8C8C8C.
 */
@Composable
fun HarmattanStatusBar(
    barHeight: Dp,
    clockText: String,
    batteryPct: Int,
    isCharging: Boolean,
    hasUnread: Boolean,
    quickState: QuickSettingsState,
    onToggleMenu: () -> Unit,
    onPullDownMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    var dragAcc by remember { mutableFloatStateOf(0f) }

    Row(
        modifier = modifier
            .zIndex(10f)
            .fillMaxWidth()
            .height(barHeight)
            .background(MeeGoColors.CanvasPureBlack)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { dragAcc = 0f },
                    onDragCancel = { dragAcc = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        dragAcc += dragAmount
                        if (dragAcc > 20f) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onPullDownMenu()
                            dragAcc = 0f
                        }
                    },
                )
            }
            .clickable {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onToggleMenu()
            }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Left Cluster (before center cutout): Signal bars + Wi-Fi arcs / 4G + BT monochrome
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            MonochromeCellularBars()
            if (quickState.wifiEnabled) {
                MonochromeWifiArcs()
            } else if (quickState.mobileDataActive) {
                BasicText(
                    text = "4G",
                    style = MeeGoTypography.StatusBarClock.copy(fontSize = 10.sp),
                )
            }
            if (quickState.bluetoothEnabled) {
                MonochromeBluetoothGlyph(active = true)
            }
        }

        // Right Cluster (after center cutout): Strictly monochrome vectors + battery pill + 13.sp Bold clock
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (hasUnread) {
                MonochromeMessageGlyph(tint = MeeGoColors.InkPrimary)
            }
            if (quickState.ringer != RingerModeState.GENERAL) {
                MonochromeSilentGlyph(tint = MeeGoColors.InkPrimary)
            }
            MonochromeBatteryPill(
                percent = batteryPct,
                isCharging = isCharging,
            )
            BasicText(
                text = clockText,
                style = MeeGoTypography.StatusBarClock,
            )
        }
    }
}

/**
 * In-tree Pull-Down Status Menu (~35% screen height, #0D0D0D surface, 1dp #262626 bottom border,
 * 16dp bottom radius, Profile segmented pill, Wi-Fi/Data/Bluetooth pills, Brightness & Volume sliders).
 * Zero duplicated Events list and zero Dialog/ModalBottomSheet windows.
 */
@Composable
fun HarmattanStatusMenuOverlay(
    visible: Boolean,
    topOffset: Dp,
    quickState: QuickSettingsState,
    volumePercent: Int,
    accessibilityActive: Boolean,
    onDismiss: () -> Unit,
    onSelectProfile: (RingerModeState) -> Unit,
    onWifiClick: () -> Unit,
    onMobileDataClick: () -> Unit,
    onBluetoothClick: () -> Unit,
    onBrightnessChange: (Int) -> Unit,
    onVolumeChange: (Int) -> Unit,
    onBankingSafeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(MeeGoMotion.harmattanSpring()),
        exit = fadeOut(MeeGoMotion.harmattanSpring()),
        modifier = modifier
            .zIndex(9f)
            .fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x88000000))
                .clickable(onClick = onDismiss),
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { -it },
            animationSpec = tween(260, easing = MeeGoMotion.MeeGoOvershootEasing),
        ),
        exit = slideOutVertically(
            targetOffsetY = { -it },
            animationSpec = tween(200, easing = MeeGoMotion.MeeGoDecelerateEasing),
        ),
        modifier = modifier
            .zIndex(9.5f)
            .fillMaxWidth(),
    ) {
        val bottomShape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(bottomShape)
                .background(MeeGoColors.StatusMenuSurface)
                .border(1.dp, MeeGoColors.DividerHairline, bottomShape)
                .clickable(enabled = false) {}
                .pointerInput(Unit) {
                    detectVerticalDragGestures { _, dragAmount ->
                        if (dragAmount < -24f) onDismiss()
                    }
                }
                .padding(
                    top = topOffset + 10.dp,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = 14.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Profile Selector Row: Segmented Pill (General | Silent | Beep)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MeeGoColors.CardDarkSurface)
                    .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(10.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                listOf(
                    RingerModeState.GENERAL to "General",
                    RingerModeState.SILENT to "Silent",
                    RingerModeState.BEEP to "Beep",
                ).forEach { (mode, label) ->
                    val selected = quickState.ringer == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) MeeGoColors.NokiaMeeGoBlue else Color.Transparent)
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onSelectProfile(mode)
                            }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = label,
                            style = MeeGoTypography.AppLabel.copy(
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                color = if (selected) MeeGoColors.InkPrimary else MeeGoColors.InkSecondary,
                            ),
                        )
                    }
                }
            }

            // 2. Connectivity Row: Wi-Fi (SSID) | Mobile Data | Bluetooth
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConnectivityPill(
                    label = if (quickState.wifiEnabled && !quickState.wifiSsid.isNullOrBlank()) {
                        quickState.wifiSsid
                    } else {
                        "Wi-Fi"
                    },
                    active = quickState.wifiEnabled,
                    modifier = Modifier.weight(1.2f),
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onWifiClick()
                    },
                )
                ConnectivityPill(
                    label = "Mobile Data",
                    active = quickState.mobileDataActive,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onMobileDataClick()
                    },
                )
                ConnectivityPill(
                    label = "Bluetooth",
                    active = quickState.bluetoothEnabled,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onBluetoothClick()
                    },
                )
            }

            // 3. Slim Harmattan Sliders: Brightness & Volume (#0072C6 active, #262626 track, 16dp white thumb)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HarmattanSlider(
                    label = "Brightness",
                    percent = quickState.brightnessPercent,
                    onPercentChange = onBrightnessChange,
                )
                HarmattanSlider(
                    label = "Volume",
                    percent = volumePercent,
                    onPercentChange = onVolumeChange,
                )
            }

            // 4. One-Tap Banking Safe Mode Pill (calls AccessibilityService.disableSelf() immediately)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (accessibilityActive) Color(0xFF231214) else MeeGoColors.CardDarkSurface,
                    )
                    .border(
                        1.dp,
                        if (accessibilityActive) MeeGoColors.AlertCrimson else MeeGoColors.DividerHairline,
                        RoundedCornerShape(10.dp),
                    )
                    .clickable(enabled = accessibilityActive) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onBankingSafeClick()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                if (accessibilityActive) MeeGoColors.AlertCrimson else MeeGoColors.PresenceAvailableGreen,
                            ),
                    )
                    BasicText(
                        text = if (accessibilityActive) {
                            "Optional Overlay Active"
                        } else {
                            "Banking Safe · Zero Accessibility"
                        },
                        style = MeeGoTypography.AppLabel.copy(
                            color = if (accessibilityActive) MeeGoColors.InkPrimary else MeeGoColors.InkSecondary,
                        ),
                    )
                }
                BasicText(
                    text = if (accessibilityActive) "Disable Now" else "Safe",
                    style = MeeGoTypography.AppLabel.copy(
                        fontWeight = FontWeight.Medium,
                        color = if (accessibilityActive) MeeGoColors.AlertCrimson else MeeGoColors.PresenceAvailableGreen,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ConnectivityPill(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) MeeGoColors.NokiaMeeGoBlue else MeeGoColors.CardDarkSurface)
            .border(
                1.dp,
                if (active) MeeGoColors.NokiaMeeGoBlue else MeeGoColors.DividerHairline,
                RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = MeeGoTypography.AppLabel.copy(
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                color = if (active) MeeGoColors.InkPrimary else MeeGoColors.InkSecondary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HarmattanSlider(
    label: String,
    percent: Int,
    onPercentChange: (Int) -> Unit,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val density = LocalDensity.current
    val thumbSize = 16.dp
    val thumbPx = with(density) { thumbSize.toPx() }
    val fraction = (percent.coerceIn(0, 100) / 100f)

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(label, style = MeeGoTypography.CardBody)
            BasicText("$percent%", style = MeeGoTypography.CardBody.copy(color = MeeGoColors.InkPrimary))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        onPercentChange(((offset.x / widthPx) * 100f).toInt().coerceIn(0, 100))
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        onPercentChange(((change.position.x / widthPx) * 100f).toInt().coerceIn(0, 100))
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(MeeGoColors.DividerHairline),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(4.dp)
                        .background(MeeGoColors.NokiaMeeGoBlue, RoundedCornerShape(99.dp)),
                )
            }

            val thumbOffsetPx = ((widthPx - thumbPx) * fraction).roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffsetPx, 0) }
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(MeeGoColors.InkPrimary),
            )
        }
    }
}

@Composable
private fun MonochromeCellularBars() {
    Canvas(modifier = Modifier.size(width = 16.dp, height = 10.dp)) {
        val barW = 2.dp.toPx()
        val gap = 1.4.dp.toPx()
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
private fun MonochromeWifiArcs() {
    Canvas(modifier = Modifier.size(width = 14.dp, height = 10.dp)) {
        val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
        val cx = size.width / 2f
        val cy = size.height * 0.9f
        drawCircle(color = MeeGoColors.InkPrimary, radius = 1.2.dp.toPx(), center = Offset(cx, cy))
        drawArc(
            color = MeeGoColors.InkPrimary,
            startAngle = -135f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(cx - 4.2.dp.toPx(), cy - 4.2.dp.toPx()),
            size = Size(8.4.dp.toPx(), 8.4.dp.toPx()),
            style = stroke,
        )
        drawArc(
            color = MeeGoColors.InkPrimary,
            startAngle = -135f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(cx - 7.dp.toPx(), cy - 7.dp.toPx()),
            size = Size(14.dp.toPx(), 14.dp.toPx()),
            style = stroke,
        )
    }
}

@Composable
private fun MonochromeBluetoothGlyph(active: Boolean) {
    val tint = if (active) MeeGoColors.InkPrimary else MeeGoColors.StatusIdleGrey
    Canvas(modifier = Modifier.size(width = 8.dp, height = 11.dp)) {
        val stroke = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round)
        val path = Path().apply {
            moveTo(size.width * 0.2f, size.height * 0.25f)
            lineTo(size.width * 0.85f, size.height * 0.7f)
            lineTo(size.width * 0.5f, size.height * 0.95f)
            lineTo(size.width * 0.5f, size.height * 0.05f)
            lineTo(size.width * 0.85f, size.height * 0.3f)
            lineTo(size.width * 0.2f, size.height * 0.75f)
        }
        drawPath(path, color = tint, style = stroke)
    }
}

@Composable
private fun MonochromeMessageGlyph(tint: Color) {
    Canvas(modifier = Modifier.size(width = 12.dp, height = 9.dp)) {
        val stroke = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = stroke,
        )
        val path = Path().apply {
            moveTo(1.dp.toPx(), 1.5.dp.toPx())
            lineTo(size.width / 2f, size.height * 0.58f)
            lineTo(size.width - 1.dp.toPx(), 1.5.dp.toPx())
        }
        drawPath(path, color = tint, style = stroke)
    }
}

@Composable
private fun MonochromeSilentGlyph(tint: Color) {
    Canvas(modifier = Modifier.size(10.dp)) {
        val stroke = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(color = tint, radius = size.minDimension / 2f - 1.dp.toPx(), style = stroke)
        drawLine(
            color = tint,
            start = Offset(2.dp.toPx(), 2.dp.toPx()),
            end = Offset(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
            strokeWidth = 1.3.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun MonochromeBatteryPill(
    percent: Int,
    isCharging: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(20.dp)
                .height(10.dp)
                .border(1.dp, MeeGoColors.StatusIdleGrey, RoundedCornerShape(2.5.dp))
                .padding(1.5.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(percent.coerceIn(5, 100) / 100f)
                    .height(7.dp)
                    .background(MeeGoColors.InkPrimary, RoundedCornerShape(1.dp)),
            )
        }
        if (isCharging) {
            Box(
                modifier = Modifier
                    .padding(start = 1.dp)
                    .width(2.dp)
                    .height(4.dp)
                    .background(MeeGoColors.InkPrimary),
            )
        }
    }
}
