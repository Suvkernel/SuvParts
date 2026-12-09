package com.suvkernel.suvparts.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * SuvParts has its own look instead of the wallpaper colours: a warm charcoal
 * like a powered-off panel, and one lime accent for whatever is live or on.
 */
object Ink {
    val Bg = Color(0xFF0F110E)
    val Panel = Color(0xFF181B16)
    val Raised = Color(0xFF22261F)
    val Line = Color(0xFF2E332A)
    val Text = Color(0xFFEDEEE6)
    val Muted = Color(0xFF8E9487)
    val Faint = Color(0xFF5C6257)
    val Lime = Color(0xFFC8F25C)
    val LimeDim = Color(0xFF3B4A16)
    val Amber = Color(0xFFFFB547)
    val Coral = Color(0xFFFF6B5B)
    val Sky = Color(0xFF7CC4FF)
}

/** Readouts in a fixed-width face so changing numbers don't jitter */
val Mono = FontFamily.Monospace

private val colors = darkColorScheme(
    primary = Ink.Lime,
    onPrimary = Color(0xFF14180C),
    primaryContainer = Ink.LimeDim,
    onPrimaryContainer = Ink.Lime,
    secondary = Ink.Sky,
    background = Ink.Bg,
    onBackground = Ink.Text,
    surface = Ink.Bg,
    onSurface = Ink.Text,
    surfaceVariant = Ink.Panel,
    onSurfaceVariant = Ink.Muted,
    surfaceContainer = Ink.Panel,
    surfaceContainerHigh = Ink.Raised,
    surfaceContainerHighest = Ink.Raised,
    outline = Ink.Line,
    outlineVariant = Ink.Line,
    error = Ink.Coral,
)

private val type = Typography().let { t ->
    t.copy(
        displaySmall = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 40.sp,
            letterSpacing = (-1).sp),
        headlineMedium = TextStyle(fontWeight = FontWeight.Black, fontSize = 30.sp, letterSpacing = (-0.5).sp),
        titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
        labelSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.6.sp),
    )
}

@Composable
fun SuvPartsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type) {
        // No Surface sits under the screens, so text takes its colour from here
        CompositionLocalProvider(LocalContentColor provides Ink.Text, content = content)
    }
}
