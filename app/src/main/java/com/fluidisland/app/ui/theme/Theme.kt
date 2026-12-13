package com.fluidisland.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object FluidColors {
    val DarkGlass = Color(0xFF0A0A0C)          // used at 85% opacity
    val AccentCyan = Color(0xFF00E5FF)
    val AlertAmber = Color(0xFFFF9500)
    val ActiveGreen = Color(0xFF34C759)
    val AlertRed = Color(0xFFFF3B30)
    val TextWhite = Color(0xFFFFFFFF)
    val Bg = Color(0xFF06070B)
    val Bg2 = Color(0xFF0D1220)
    val GlassFill = Color(0x14FFFFFF)
    val GlassStroke = Color(0x2EFFFFFF)
}

private val Sans = FontFamily.SansSerif

val FluidTypography = Typography(
    displayLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, letterSpacing = (-0.1).sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 15.sp, letterSpacing = 0.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 13.sp, letterSpacing = 0.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.3.sp)
)

private val FluidDarkScheme = darkColorScheme(
    primary = FluidColors.AccentCyan,
    onPrimary = Color(0xFF00363D),
    secondary = FluidColors.ActiveGreen,
    tertiary = FluidColors.AlertAmber,
    background = FluidColors.Bg,
    onBackground = FluidColors.TextWhite,
    surface = FluidColors.Bg2,
    onSurface = FluidColors.TextWhite,
    error = FluidColors.AlertRed
)

/** The app is dark-glass only: it mirrors the island aesthetic whatever the system theme is. */
@Composable
fun FluidTheme(content: @Composable () -> Unit) {
    @Suppress("UNUSED_VARIABLE")
    val ignored = isSystemInDarkTheme()
    MaterialTheme(colorScheme = FluidDarkScheme, typography = FluidTypography, content = content)
}
