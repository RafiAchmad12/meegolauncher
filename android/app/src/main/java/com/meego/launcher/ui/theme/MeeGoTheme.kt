package com.meego.launcher.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Nokia N9 MeeGo 1.2 Harmattan AMOLED Design Tokens.
 * Material3 is intentionally omitted to eliminate extra ripple/theme overhead.
 */
object MeeGoColors {
    val BackgroundPrimary = Color(0xFF000000)
    val SurfaceCard = Color(0xFF121212)
    val SurfaceCardElevated = Color(0xFF1A1A1A)
    val BorderCard = Color(0xFF262626)
    val SurfaceOverlay = Color(0xE60A0A0A)
    val AccentBlue = Color(0xFF0072C6)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF9E9E9E)
    val DangerRed = Color(0xFFEF5350)
}

object MeeGoTypography {
    private val HarmattanSans = FontFamily.SansSerif

    val ClockHero = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Light,
        fontSize = 52.sp,
        lineHeight = 54.sp,
        letterSpacing = (-1).sp,
        color = MeeGoColors.TextPrimary,
    )

    val PaneTitle = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Light,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        color = MeeGoColors.TextPrimary,
    )

    val CardTitle = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = MeeGoColors.TextPrimary,
    )

    val CardBody = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = MeeGoColors.TextSecondary,
    )

    val AppLabel = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 14.sp,
        color = MeeGoColors.TextPrimary,
    )

    val SectionLabel = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
        color = MeeGoColors.TextSecondary,
    )
}

@Composable
fun MeeGoTheme(content: @Composable () -> Unit) {
    content()
}
