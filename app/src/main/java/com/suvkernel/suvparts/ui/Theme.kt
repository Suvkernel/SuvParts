package com.suvkernel.suvparts.ui

import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ColorScheme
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

/** One set of SuvParts colours; [Ink] shows whichever is chosen */
data class Palette(
    val bg: Color, val panel: Color, val raised: Color, val line: Color,
    val text: Color, val muted: Color, val faint: Color,
    val lime: Color, val limeDim: Color, val amber: Color, val coral: Color, val sky: Color,
    val dark: Boolean,
)

/** The SuvParts look: warm charcoal like a powered-off panel, one lime accent for whatever is live or on */
val DarkPalette = Palette(
    bg = Color(0xFF0F110E), panel = Color(0xFF181B16), raised = Color(0xFF22261F), line = Color(0xFF2E332A),
    text = Color(0xFFEDEEE6), muted = Color(0xFF8E9487), faint = Color(0xFF5C6257),
    lime = Color(0xFFC8F25C), limeDim = Color(0xFF3B4A16), amber = Color(0xFFFFB547), coral = Color(0xFFFF6B5B),
    sky = Color(0xFF7CC4FF), dark = true,
)

/** The same look on paper: the accent darkens to olive so it still reads on white */
val LightPalette = Palette(
    bg = Color(0xFFF3F4EE), panel = Color(0xFFFFFFFF), raised = Color(0xFFE9ECE2), line = Color(0xFFD6DACD),
    text = Color(0xFF181B15), muted = Color(0xFF5B6155), faint = Color(0xFF8A9083),
    lime = Color(0xFF4E7A00), limeDim = Color(0xFFDCEDB4), amber = Color(0xFFA86200), coral = Color(0xFFC23B2B),
    sky = Color(0xFF1C6AB0), dark = false,
)

/** Material You: the wallpaper's colours in place of lime and charcoal; warning colours stay */
fun dynamicPalette(s: ColorScheme, base: Palette) = base.copy(
    bg = s.background, panel = s.surfaceContainer, raised = s.surfaceContainerHigh, line = s.outlineVariant,
    text = s.onSurface, muted = s.onSurfaceVariant, faint = s.outline,
    lime = s.primary, limeDim = s.primaryContainer, sky = s.tertiary,
)

/**
 * The colours every screen draws with. Backed by Compose state, so a theme
 * change redraws everything at once.
 */
object Ink {
    var current by mutableStateOf(DarkPalette)
    val Bg get() = current.bg
    val Panel get() = current.panel
    val Raised get() = current.raised
    val Line get() = current.line
    val Text get() = current.text
    val Muted get() = current.muted
    val Faint get() = current.faint
    val Lime get() = current.lime
    val LimeDim get() = current.limeDim
    val Amber get() = current.amber
    val Coral get() = current.coral
    val Sky get() = current.sky
}

/** Readouts in a fixed-width face so changing numbers don't jitter */
val Mono = FontFamily.Monospace

private fun scheme(p: Palette): ColorScheme {
    val base = if (p.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = p.lime, onPrimary = p.bg, primaryContainer = p.limeDim, onPrimaryContainer = p.lime,
        secondary = p.sky, background = p.bg, onBackground = p.text, surface = p.bg, onSurface = p.text,
        surfaceVariant = p.panel, onSurfaceVariant = p.muted, surfaceContainer = p.panel,
        surfaceContainerHigh = p.raised, surfaceContainerHighest = p.raised, outline = p.line,
        outlineVariant = p.line, error = p.coral,
    )
}

private val type = Typography().let { t ->
    t.copy(
        displaySmall = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 40.sp,
            letterSpacing = (-1).sp),
        headlineMedium = TextStyle(fontWeight = FontWeight.Black, fontSize = 30.sp, letterSpacing = (-0.5).sp),
        titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
        labelSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.6.sp),
    )
}

enum class ThemeMode { System, Dark, Light }

@Composable
fun SuvPartsTheme(mode: ThemeMode, materialYou: Boolean, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
    }
    val context = LocalContext.current
    val base = if (dark) DarkPalette else LightPalette
    val palette = if (materialYou) {
        dynamicPalette(if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context), base)
    } else base
    // Set during composition so the screens below already draw in the new colours
    Ink.current = palette
    MaterialTheme(colorScheme = scheme(palette), typography = type) {
        // No Surface sits under the screens, so text takes its colour from here
        CompositionLocalProvider(LocalContentColor provides palette.text, content = content)
    }
}
