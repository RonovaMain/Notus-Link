package dev.ronova.notus.link.ui

import android.app.Activity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Same palettes as the desktop Notus (notus/ui/theme.py), so both apps look alike. */
data class NotusPalette(
    val key: String,
    val dark: Boolean,
    val accent: String,                 // name of the accent that suits the theme best
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val border: Color,
    val text: Color,
    val muted: Color,
    val userBubble: Color,
    val codeBg: Color,
    val codeFg: Color,
    val inlineBg: Color,
    val grad: List<Color> = emptyList(),    // optional gradient for the send button (Aurora)
    val primaryText: Color? = null,
)

data class AccentColors(val accent: Color, val onAccent: Color, val grad: List<Color>)

object Palettes {
    val accents: LinkedHashMap<String, Color> = linkedMapOf(
        "violet" to Color(0xFF7C5CFF),
        "cyan" to Color(0xFF1FB6D4),
        "green" to Color(0xFF2FBF71),
        "orange" to Color(0xFFFF8A3D),
        "pink" to Color(0xFFFF5C9D),
        "coral" to Color(0xFFE8664D),
        "sky" to Color(0xFF93C5FD),
        "blue" to Color(0xFF4F8CFF),
        "teal" to Color(0xFF1FBFAE),
        "amber" to Color(0xFFF5A524),
        "rose" to Color(0xFFFF5C7A)
    )

    val themes: List<NotusPalette> = listOf(
        NotusPalette(
            key = "notus", dark = true, accent = "sky",
            bg = Color(0xFF0B0F19), surface = Color(0xFF111726), surface2 = Color(0xFF171E36), border = Color(0xFF273153),
            text = Color(0xFFE6ECF7), muted = Color(0xFF8B97B3), userBubble = Color(0xFF1B2544),
            codeBg = Color(0xFF080B13), codeFg = Color(0xFFD6E0F5), inlineBg = Color(0xFF1A2240),
        ),
        NotusPalette(
            key = "graphite", dark = true, accent = "sky",
            bg = Color(0xFF121316), surface = Color(0xFF181A1E), surface2 = Color(0xFF202328), border = Color(0xFF30343B),
            text = Color(0xFFE8E9EC), muted = Color(0xFF8D929C), userBubble = Color(0xFF262A31),
            codeBg = Color(0xFF0E0F12), codeFg = Color(0xFFD9DCE2), inlineBg = Color(0xFF25282E),
        ),
        NotusPalette(
            key = "ash", dark = true, accent = "coral",
            bg = Color(0xFF1A1918), surface = Color(0xFF222120), surface2 = Color(0xFF2B2A28), border = Color(0xFF3B3936),
            text = Color(0xFFECE8E4), muted = Color(0xFF9B958D), userBubble = Color(0xFF302E2B),
            codeBg = Color(0xFF141312), codeFg = Color(0xFFE3DED8), inlineBg = Color(0xFF2E2C29),
        ),
        NotusPalette(
            key = "amoled", dark = true, accent = "sky",
            bg = Color(0xFF000000), surface = Color(0xFF07080B), surface2 = Color(0xFF101217), border = Color(0xFF20242C),
            text = Color(0xFFECEEF2), muted = Color(0xFF8A909C), userBubble = Color(0xFF14171E),
            codeBg = Color(0xFF000000), codeFg = Color(0xFFD9DDE6), inlineBg = Color(0xFF14171E),
        ),
        NotusPalette(
            key = "ocean", dark = true, accent = "blue",
            bg = Color(0xFF0A1420), surface = Color(0xFF0F1C2C), surface2 = Color(0xFF152739), border = Color(0xFF223F5A),
            text = Color(0xFFE3EEFA), muted = Color(0xFF7F9BB8), userBubble = Color(0xFF173049),
            codeBg = Color(0xFF07101A), codeFg = Color(0xFFD6E6F7), inlineBg = Color(0xFF14283C),
        ),
        NotusPalette(
            key = "forest", dark = true, accent = "green",
            bg = Color(0xFF0B1410), surface = Color(0xFF101C16), surface2 = Color(0xFF16261F), border = Color(0xFF24402E),
            text = Color(0xFFE4F2EA), muted = Color(0xFF85A595), userBubble = Color(0xFF193225),
            codeBg = Color(0xFF070F0B), codeFg = Color(0xFFD6EADD), inlineBg = Color(0xFF162F23),
        ),
        NotusPalette(
            key = "rose", dark = true, accent = "rose",
            bg = Color(0xFF190F13), surface = Color(0xFF21141A), surface2 = Color(0xFF2B1A21), border = Color(0xFF462B35),
            text = Color(0xFFF8E8EE), muted = Color(0xFFB58D9C), userBubble = Color(0xFF34202A),
            codeBg = Color(0xFF11090C), codeFg = Color(0xFFF0DCE3), inlineBg = Color(0xFF321E27),
        ),
        NotusPalette(
            key = "aurora", dark = true, accent = "pink",
            bg = Color(0xFF120E1F), surface = Color(0xFF191428), surface2 = Color(0xFF221B36), border = Color(0xFF382E56),
            text = Color(0xFFEFEAFF), muted = Color(0xFFA59CC4), userBubble = Color(0xFF2B2246),
            codeBg = Color(0xFF0D0918), codeFg = Color(0xFFE6E0FA), inlineBg = Color(0xFF292043), grad = listOf(Color(0xFFFF7AC0), Color(0xFFA98BFF), Color(0xFF59C8FF)), primaryText = Color(0xFF1B1230),
        ),
        NotusPalette(
            key = "dark", dark = true, accent = "violet",
            bg = Color(0xFF0D0F15), surface = Color(0xFF141720), surface2 = Color(0xFF1B1F2B), border = Color(0xFF2A3040),
            text = Color(0xFFE7EAF3), muted = Color(0xFF8B94AA), userBubble = Color(0xFF252A3D),
            codeBg = Color(0xFF0A0C11), codeFg = Color(0xFFD7DCEC), inlineBg = Color(0xFF232838),
        ),
        NotusPalette(
            key = "cloud", dark = false, accent = "blue",
            bg = Color(0xFFEEF3FB), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFE6EDF8), border = Color(0xFFD1DBED),
            text = Color(0xFF0F1730), muted = Color(0xFF5F6C8A), userBubble = Color(0xFFDBE6FA),
            codeBg = Color(0xFFE9EFF9), codeFg = Color(0xFF0F1730), inlineBg = Color(0xFFE0E8F6),
        ),
        NotusPalette(
            key = "cream", dark = false, accent = "coral",
            bg = Color(0xFFF8F0DC), surface = Color(0xFFFFFAF0), surface2 = Color(0xFFF1E7CF), border = Color(0xFFE3D6B6),
            text = Color(0xFF2B2418), muted = Color(0xFF7D705A), userBubble = Color(0xFFF0E3C2),
            codeBg = Color(0xFFF3EAD3), codeFg = Color(0xFF2B2418), inlineBg = Color(0xFFEEE2C3),
        ),
        NotusPalette(
            key = "light", dark = false, accent = "violet",
            bg = Color(0xFFF3F4F8), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFECEFF6), border = Color(0xFFD9DEEA),
            text = Color(0xFF1B2030), muted = Color(0xFF667089), userBubble = Color(0xFFE4E8F6),
            codeBg = Color(0xFFEEF0F7), codeFg = Color(0xFF1B2030), inlineBg = Color(0xFFE6E9F3),
        ),
    )

    fun theme(key: String): NotusPalette = themes.firstOrNull { it.key == key } ?: themes.first()

    fun accentColor(name: String, palette: NotusPalette): Color = accents[name] ?: accents[palette.accent] ?: Color(0xFF93C5FD)

    /** White text on strong colours, dark text on light ones (sky blue, amber, teal), like the desktop app. */
    fun onAccent(accent: Color, palette: NotusPalette): Color =
        palette.primaryText ?: if (accent.luminance() > 0.40f) (if (palette.dark) palette.bg else palette.text) else Color.White
}

val LocalPalette = staticCompositionLocalOf { Palettes.theme("notus") }
val LocalAccent = staticCompositionLocalOf { AccentColors(Color(0xFF93C5FD), Color(0xFF0B0F19), emptyList()) }

private fun scheme(p: NotusPalette, accent: Color, onAccent: Color): ColorScheme {
    val base = if (p.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = p.userBubble,
        onPrimaryContainer = p.text,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = p.userBubble,
        onSecondaryContainer = p.text,
        tertiary = accent,
        background = p.bg,
        onBackground = p.text,
        surface = p.surface,
        onSurface = p.text,
        surfaceVariant = p.surface2,
        onSurfaceVariant = p.muted,
        surfaceTint = accent,
        outline = p.muted,
        outlineVariant = p.border,
        error = Color(0xFFE5484D),
        onError = Color.White,
        surfaceContainerLowest = p.bg,
        surfaceContainerLow = p.surface,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surface2,
        surfaceContainerHighest = p.surface2,
    )
}

@Composable
fun NotusLinkTheme(themeKey: String, accentKey: String, content: @Composable () -> Unit) {
    val p = Palettes.theme(themeKey)
    val accent = Palettes.accentColor(accentKey, p)
    val onAccent = Palettes.onAccent(accent, p)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !p.dark
                controller.isAppearanceLightNavigationBars = !p.dark
            }
        }
    }
    CompositionLocalProvider(
        LocalPalette provides p,
        LocalAccent provides AccentColors(accent, onAccent, p.grad),
    ) {
        MaterialTheme(colorScheme = scheme(p, accent, onAccent), content = content)
    }
}
