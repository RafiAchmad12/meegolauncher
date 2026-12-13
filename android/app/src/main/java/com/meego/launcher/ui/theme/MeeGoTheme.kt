package com.meego.launcher.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.meego.launcher.R

/**
 * Nokia N9 MeeGo 1.2 Harmattan AMOLED Design Tokens (Design Bible v1).
 * Uses bundled Fira Sans (Light 300, Regular 400, Medium 500, Bold 700)
 * with +0.015em wide aperture tracking.
 */
object MeeGoColors {
    val CanvasPureBlack = Color(0xFF000000)
    val CardDarkSurface = Color(0xFF141414)
    val CardElevated = Color(0xFF1F1F1F)
    val StatusMenuCurtain = Color(0xF2080808)
    val DividerHairline = Color(0xFF262626)

    val NokiaMeeGoBlue = Color(0xFF0072C6)
    val MeeGoCyanGlow = Color(0xFF1A9FFF)
    val NotificationBadgeGreen = Color(0xFF4EA81E)
    val AlertCrimson = Color(0xFFD92B2B)

    val InkPrimary = Color(0xFFFFFFFF)
    val InkSecondary = Color(0xFF999999)
    val InkMuted = Color(0xFF595959)

    // Backwards-compatible aliases
    val BackgroundPrimary = CanvasPureBlack
    val SurfaceCard = CardDarkSurface
    val SurfaceCardElevated = CardElevated
    val BorderCard = DividerHairline
    val SurfaceOverlay = StatusMenuCurtain
    val AccentBlue = NokiaMeeGoBlue
    val AccentBlueSoft = Color(0x330072C6)
    val TextPrimary = InkPrimary
    val TextSecondary = InkSecondary
    val TextMuted = InkMuted
    val DangerRed = AlertCrimson
}

object MeeGoMotion {
    val HarmattanEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    fun <T> harmattanSpring() = spring<T>(
        dampingRatio = 0.92f,
        stiffness = Spring.StiffnessMediumLow,
    )
}

object MeeGoTypography {
    val HarmattanSans = FontFamily(
        Font(R.font.fira_sans_light, FontWeight.Light),
        Font(R.font.fira_sans_regular, FontWeight.Normal),
        Font(R.font.fira_sans_medium, FontWeight.Medium),
        Font(R.font.fira_sans_bold, FontWeight.Bold),
    )

    val ClockGlance = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Light,
        fontSize = 64.sp,
        lineHeight = 66.sp,
        letterSpacing = (-1.5).sp,
        color = MeeGoColors.InkPrimary,
    )

    val ClockHero = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Light,
        fontSize = 56.sp,
        lineHeight = 58.sp,
        letterSpacing = (-1.0).sp,
        color = MeeGoColors.InkPrimary,
    )

    val ViewHeaderTitle = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Light,
        fontSize = 26.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.015.em,
        color = MeeGoColors.InkPrimary,
    )

    val PaneTitle = ViewHeaderTitle

    val NotificationTitle = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.015.em,
        color = MeeGoColors.InkPrimary,
    )

    val CardTitle = NotificationTitle

    val NotificationBody = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.015.em,
        color = MeeGoColors.InkSecondary,
    )

    val CardBody = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.015.em,
        color = MeeGoColors.InkSecondary,
    )

    val AppLabel = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.015.em,
        color = MeeGoColors.InkPrimary,
    )

    val StatusBarClock = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.015.em,
        color = MeeGoColors.InkPrimary,
    )

    val SectionLabel = TextStyle(
        fontFamily = HarmattanSans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
        color = MeeGoColors.InkSecondary,
    )
}

@Composable
fun MeeGoTheme(content: @Composable () -> Unit) {
    content()
}
