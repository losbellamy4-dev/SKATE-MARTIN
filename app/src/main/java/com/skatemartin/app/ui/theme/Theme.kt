package com.skatemartin.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Typeface
import androidx.compose.ui.unit.sp

/** Colors used directly by custom components (beyond the Material scheme). */
data class SkateColors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val accent: Color,
    val accent2: Color,
    val text: Color,
    val muted: Color,
    val onAccent: Color,
    val good: Color = Color(0xFF5BE38C),
    val warn: Color = Color(0xFFFFC23D),
    val bad: Color = Color(0xFFFF4D5A),
    val dark: Boolean,
)

val LocalSkateColors = staticCompositionLocalOf {
    SkateColors(
        Color(0xFF0E0F12), Color(0xFF17191E), Color(0xFF22252C), Color(0xFFC6FF3D), Color(0xFFFF4D5A),
        Color(0xFFF4F1EA), Color(0xFF8C9099), Color(0xFF0E0F12), dark = true,
    )
}

/** Condensed system sans for display text (no bundled fonts → no licensing issues). */
val Condensed: FontFamily = FontFamily(Typeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)))
val Mono: FontFamily = FontFamily.Monospace

private fun typography(): Typography {
    val base = Typography()
    return base.copy(
        displayLarge = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Black, fontSize = 60.sp, letterSpacing = (-1).sp, lineHeight = 60.sp),
        displayMedium = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Black, fontSize = 44.sp, letterSpacing = (-0.5).sp, lineHeight = 46.sp),
        displaySmall = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Black, fontSize = 32.sp, lineHeight = 36.sp),
        headlineMedium = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 30.sp),
        headlineSmall = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 26.sp),
        titleLarge = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp),
        titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 20.sp),
        labelLarge = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.2.sp),
        labelMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 1.sp),
        labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.8.sp),
        bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
        bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    )
}

private fun Int.c() = Color(this)

fun colorsFor(t: ThemeSpec) = SkateColors(
    bg = t.bg.c(), surface = t.surface.c(), surface2 = t.surface2.c(), accent = t.accent.c(), accent2 = t.accent2.c(),
    text = t.text.c(), muted = t.muted.c(), onAccent = if (t.dark) t.bg.c() else Color.White, dark = t.dark,
)

private fun schemeFor(t: ThemeSpec): ColorScheme {
    val c = colorsFor(t)
    return if (t.dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = c.onAccent, secondary = c.accent2, onSecondary = c.bg,
            background = c.bg, onBackground = c.text, surface = c.surface, onSurface = c.text,
            surfaceVariant = c.surface2, onSurfaceVariant = c.muted, outline = c.muted, error = c.bad,
            surfaceContainer = c.surface, surfaceContainerHigh = c.surface2, surfaceContainerHighest = c.surface2,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = c.onAccent, secondary = c.accent2, onSecondary = Color.White,
            background = c.bg, onBackground = c.text, surface = c.surface, onSurface = c.text,
            surfaceVariant = c.surface2, onSurfaceVariant = c.muted, outline = c.muted, error = c.bad,
            surfaceContainer = c.surface, surfaceContainerHigh = c.surface2, surfaceContainerHighest = c.surface2,
        )
    }
}

@Composable
fun SkateTheme(themeId: String, content: @Composable () -> Unit) {
    val spec = ThemeSpec.of(themeId)
    CompositionLocalProvider(LocalSkateColors provides colorsFor(spec)) {
        MaterialTheme(colorScheme = schemeFor(spec), typography = typography(), content = content)
    }
}

object Skate {
    val colors: SkateColors
        @Composable get() = LocalSkateColors.current
}
