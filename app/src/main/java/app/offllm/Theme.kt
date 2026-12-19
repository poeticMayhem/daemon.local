package app.offllm

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

internal val Mono = FontFamily.Monospace
internal const val APP_VERSION = "0.4.0"

data class Palette(
    val light: Boolean,
    val bg: Color,
    val bgDeep: Color,
    val surface: Color,
    val raised: Color,
    val glass: Color,
    val border: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accentAlt: Color,
    val onAccent: Color,
    val warn: Color,
    val code: Color,
    val sceneInk: Color,
    val scrim: Color,
    val success: Color,
)

internal val Ocean = Palette(
    light = false,
    bg = Color(0xFF04090E), bgDeep = Color(0xFF07131C), surface = Color(0xFF0C1C28), raised = Color(0xFF122B3B),
    glass = Color(0xD90B1B28), border = Color(0xFF244A60), text = Color(0xFFE9F7FF), muted = Color(0xFF8FB2C6),
    accent = Color(0xFF5BE7D5), accentAlt = Color(0xFF7FB6FF), onAccent = Color(0xFF03201D), warn = Color(0xFFFFB86B),
    code = Color(0xFF08141E), sceneInk = Color(0xFFD8FBFF), scrim = Color(0xB3000000), success = Color(0xFF7FF0B0),
)

internal val Bitmap = Palette(
    light = true,
    bg = Color(0xFFF5F1E8), bgDeep = Color(0xFFEDE7DA), surface = Color(0xFFFFFCF5), raised = Color(0xFFE9E2D3),
    glass = Color(0xE6FFFCF5), border = Color(0xFFC7BEAE), text = Color(0xFF15130E), muted = Color(0xFF6A6354),
    accent = Color(0xFF15130E), accentAlt = Color(0xFF2E6F5F), onAccent = Color(0xFFFFFCF5), warn = Color(0xFFB4531A),
    code = Color(0xFFEFE9DC), sceneInk = Color(0xFF15130E), scrim = Color(0x66000000), success = Color(0xFF1F6B4A),
)

internal val LocalPalette = staticCompositionLocalOf { Ocean }

internal fun paletteFor(theme: AppTheme): Palette = if (theme == AppTheme.BITMAP) Bitmap else Ocean

@Composable
internal fun DaemonTheme(theme: AppTheme, content: @Composable () -> Unit) {
    val p = paletteFor(theme)
    val scheme = if (p.light) {
        lightColorScheme(
            primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.raised, onPrimaryContainer = p.text,
            secondary = p.accentAlt, onSecondary = p.onAccent, secondaryContainer = p.raised, onSecondaryContainer = p.text,
            tertiary = p.accentAlt, onTertiary = p.onAccent, background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text, surfaceVariant = p.raised, onSurfaceVariant = p.muted,
            error = p.warn, onError = p.onAccent, outline = p.border, outlineVariant = p.border,
            surfaceTint = p.accent, inverseSurface = p.text, inverseOnSurface = p.bg, inversePrimary = p.border,
            surfaceContainerLowest = p.surface, surfaceContainerLow = p.bg, surfaceContainer = p.surface,
            surfaceContainerHigh = p.raised, surfaceContainerHighest = p.raised,
        )
    } else {
        darkColorScheme(
            primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.raised, onPrimaryContainer = p.text,
            secondary = p.accentAlt, onSecondary = p.onAccent, secondaryContainer = p.raised, onSecondaryContainer = p.text,
            tertiary = p.accentAlt, onTertiary = p.onAccent, background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text, surfaceVariant = p.raised, onSurfaceVariant = p.muted,
            error = p.warn, onError = p.onAccent, outline = p.border, outlineVariant = p.border,
            surfaceTint = p.accent, inverseSurface = p.text, inverseOnSurface = p.bg, inversePrimary = p.border,
            surfaceContainerLowest = p.bg, surfaceContainerLow = p.surface, surfaceContainer = p.surface,
            surfaceContainerHigh = p.raised, surfaceContainerHighest = p.raised,
        )
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme) { content() }
    }
}

internal fun humanSize(bytes: Long): String = if (bytes >= 1_000_000_000L) {
    String.format(java.util.Locale.US, "%.2f GB", bytes / 1e9)
} else {
    String.format(java.util.Locale.US, "%.0f MB", bytes / 1e6)
}

internal fun shortContext(tokens: Int): String =
    if (tokens >= 1024 && tokens % 1024 == 0) "${tokens / 1024}K" else tokens.toString()
