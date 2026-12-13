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
import androidx.compose.ui.unit.sp
import com.meego.launcher.R

/**
 * Nokia N9 MeeGo 1.2 Harmattan (Blanco theme) AMOLED Design Tokens & Ubuntu (Nokia Pure match) Typography.
 */
object MeeGoColors {
    val CanvasPureBlack = Color(0xFF000000)
    val StatusMenuSurface = Color(0xF20A0A0A)
    val CardDarkSurface = Color(0xFF121212)
    val CardElevated = Color(0xFF1C1C1C)
    val DividerHairline = Color(0xFF262626)

    val NokiaMeeGoBlue = Color(0xFF0072C6)
    val MeeGoCyanGlow = Color(0xFF1A9FFF)
    val PresenceAvailableGreen = Color(0xFF4EA81E)
    val AlertCrimson = Color(0xFFD92B2B)

    val InkPrimary = Color(0xFFFFFFFF)
    val AppLabelInk = Color(0xFFE6E6E6)
    val InkSecondary = Color(0xFF999999)
    val StatusIdleGrey = Color(0xFF8C8C8C)
    val InkMuted = Color(0xFF595959)

    val BackgroundPrimary = CanvasPureBlack
    val SurfaceCard = CardDarkSurface
    val BorderCard = DividerHairline
    val AccentBlue = NokiaMeeGoBlue
    val TextPrimary = InkPrimary
    val TextSecondary = InkSecondary
    val DangerRed = AlertCrimson
}

object MeeGoMotion {
    // Decoded from libmeegotouchcore.so (overshotbezier & decelerate)
    val MeeGoOvershootEasing = CubicBezierEasing(0.18f, 0.89f, 0.32f, 1.03f)
    val MeeGoDecelerateEasing = CubicBezierEasing(0.20f, 0.00f, 0.00f, 1.00f)
    val HarmattanEasing = MeeGoDecelerateEasing

    fun <T> harmattanSpring() = spring<T>(
        dampingRatio = 0.92f,
        stiffness = Spring.StiffnessMediumLow,
    )
}

object MeeGoTypography {
    val UbuntuHarmattan = FontFamily(
        Font(R.font.ubuntu_light, FontWeight.Light),
        Font(R.font.ubuntu_regular, FontWeight.Normal),
        Font(R.font.ubuntu_medium, FontWeight.Medium),
        Font(R.font.ubuntu_bold, FontWeight.Bold),
    )

    val ClockGlance = TextStyle(
        fontFamily = UbuntuHarmattan,
        fontWeight = FontWeight.Light,
        fontSize = 60.sp,
        lineHeight = 62.sp,
        letterSpacing = (-0.015).sp,
        fontFeatureSettings = "tnum",
        color = MeeGoColors.InkPrimary,
    )

    val SectionHeader = TextStyle(
        fontFamily = UbuntuHarmattan,
        fontWeight = FontWeight.Light,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.015).sp,
        color = MeeGoColors.InkPrimary,
    )

    val ViewHeaderTitle = SectionHeader

    val NotificationTitle = TextStyle(
        fontFamily = UbuntuHarmattan,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = MeeGoColors.InkPrimary,
    )

    val NotificationBody = TextStyle(
        fontFamily = UbuntuHarmattan,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        color = MeeGoColors.InkSecondary,
    )

    val CardBody = TextStyle(
        fontFamily = UbuntuHarmattan,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
        color = MeeGoColors.InkSecondary,
    )

    val AppLabel = TextStyle(
        fontFamily = UbuntuHarmattan,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        color = MeeGoColors.AppLabelInk,
    )

    val StatusBarClock = TextStyle(
        fontFamily = UbuntuHarmattan,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum",
        color = MeeGoColors.InkPrimary,
    )

    val BadgeDigit = TextStyle(
        fontFamily = UbuntuHarmattan,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 12.sp,
        fontFeatureSettings = "tnum",
        color = MeeGoColors.InkPrimary,
    )

    val SectionLabel = TextStyle(
        fontFamily = UbuntuHarmattan,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.6.sp,
        color = MeeGoColors.InkSecondary,
    )
}

@Composable
fun MeeGoTheme(content: @Composable () -> Unit) {
    content()
}
