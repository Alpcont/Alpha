package com.alp.alpha.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.alp.alpha.R

/**
 * The only place colours live. Dark-only "calm trading terminal":
 * near-black background, green for good, soft red for bad, indigo for after-hours.
 */
object AlphaColors {
    val Bg = Color(0xFF0A0C0B)
    val Surface = Color(0xFF111513)
    val SurfaceHigh = Color(0xFF181D1A)
    val Outline = Color(0xFF242B27)
    val Grid = Color(0xFF1B211E)
    val Text = Color(0xFFE6ECE8)
    val TextDim = Color(0xFF8E9A93)
    val TextFaint = Color(0xFF5C6862)
    val Green = Color(0xFF3DDC97)
    val GreenDeep = Color(0xFF1F6F4D)
    val Red = Color(0xFFFF6B6B)
    val RedDeep = Color(0xFF7A3434)
    val Amber = Color(0xFFFFC65C)
    val Indigo = Color(0xFF8C7CFF)
    val Shade = Color(0x148C7CFF) // after-hours shading

    val Spending = Red
    val Investing = Green
    val Neutral = TextFaint

    /** Widget / notification ARGB ints. */
    const val GREEN_ARGB = 0xFF3DDC97.toInt()
    const val RED_ARGB = 0xFFFF6B6B.toInt()
    const val AMBER_ARGB = 0xFFFFC65C.toInt()
    const val TRACK_ARGB = 0xFF242B27.toInt()
}

/** Ring / status colour for a share of the budget. */
fun budgetColor(progress: Float): Color = when {
    progress >= 1f -> AlphaColors.Red
    progress >= 0.8f -> AlphaColors.Amber
    else -> AlphaColors.Green
}

/** Tabular, monospaced numerals for every figure. */
val Mono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

object Figures {
    val hero = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 44.sp, letterSpacing = (-1).sp)
    val large = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 26.sp, letterSpacing = (-0.5).sp)
    val medium = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 17.sp)
    val small = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Normal, fontSize = 13.sp)
    val tiny = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Normal, fontSize = 11.sp)
    val label = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, letterSpacing = 1.4.sp)
}

private val scheme = darkColorScheme(
    primary = AlphaColors.Green,
    onPrimary = AlphaColors.Bg,
    primaryContainer = AlphaColors.GreenDeep,
    onPrimaryContainer = AlphaColors.Text,
    secondary = AlphaColors.Indigo,
    onSecondary = AlphaColors.Bg,
    tertiary = AlphaColors.Amber,
    background = AlphaColors.Bg,
    onBackground = AlphaColors.Text,
    surface = AlphaColors.Bg,
    onSurface = AlphaColors.Text,
    surfaceVariant = AlphaColors.SurfaceHigh,
    onSurfaceVariant = AlphaColors.TextDim,
    surfaceContainerLowest = AlphaColors.Bg,
    surfaceContainerLow = AlphaColors.Surface,
    surfaceContainer = AlphaColors.Surface,
    surfaceContainerHigh = AlphaColors.SurfaceHigh,
    surfaceContainerHighest = AlphaColors.SurfaceHigh,
    outline = AlphaColors.Outline,
    outlineVariant = AlphaColors.Grid,
    error = AlphaColors.Red,
    onError = AlphaColors.Bg,
)

private val base = Typography()
private val typography = base.copy(
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
)

@Composable
fun AlphaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
