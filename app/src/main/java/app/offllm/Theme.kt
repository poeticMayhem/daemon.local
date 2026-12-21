package app.offllm

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

internal val Mono = FontFamily.Monospace
internal val Serif = FontFamily.Serif
internal const val APP_VERSION = "0.6.0"

internal val CardShape = RoundedCornerShape(24.dp)
internal val SmallCardShape = RoundedCornerShape(20.dp)
internal val FieldShape = RoundedCornerShape(22.dp)
internal val ModalSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
internal val DialogShape = RoundedCornerShape(28.dp)
internal val PillShape = CircleShape

internal fun sentenceLabel(text: String): String =
    text.lowercase().replaceFirstChar { it.uppercase() }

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
    val tint: Color,
    val warn: Color,
    val code: Color,
    val sceneInk: Color,
    val scrim: Color,
    val success: Color,
)

internal val Ocean = Palette(
    light = false,
    bg = Color(0xFF0B0A10), bgDeep = Color(0xFF13101C), surface = Color(0xFF16131F), raised = Color(0xFF221E2E),
    glass = Color(0xE61A1724), border = Color(0xFF342E43), text = Color(0xFFF3EFF9), muted = Color(0xFFADA5BC),
    accent = Color(0xFFE8DFFC), accentAlt = Color(0xFFC9B7F2), onAccent = Color(0xFF241C36), tint = Color(0xFFB09CE0),
    warn = Color(0xFFFFB68D), code = Color(0xFF100D18), sceneInk = Color(0xFFE9DFFF), scrim = Color(0x99000000),
    success = Color(0xFF92D9B8),
)

internal val Bitmap = Palette(
    light = true,
    bg = Color(0xFFF7F4FA), bgDeep = Color(0xFFEFE9F7), surface = Color(0xFFFFFDFE), raised = Color(0xFFEDE6F6),
    glass = Color(0xF7FFFDFE), border = Color(0xFFD9D0E5), text = Color(0xFF1D1A24), muted = Color(0xFF6B6477),
    accent = Color(0xFF1E1A26), accentAlt = Color(0xFF65558F), onAccent = Color(0xFFFFFFFF), tint = Color(0xFF6E5C9A),
    warn = Color(0xFFA94E20), code = Color(0xFFF0EAF7), sceneInk = Color(0xFF2A2238), scrim = Color(0x660F0A18),
    success = Color(0xFF2A6B50),
)

internal val LocalPalette = staticCompositionLocalOf { Bitmap }

internal fun paletteFor(theme: AppTheme): Palette = if (theme == AppTheme.BITMAP) Bitmap else Ocean

@Composable
internal fun DaemonTheme(theme: AppTheme, content: @Composable () -> Unit) {
    val p = paletteFor(theme)
    val scheme = if (p.light) {
        lightColorScheme(
            primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.raised, onPrimaryContainer = p.text,
            secondary = p.accentAlt, onSecondary = p.onAccent, secondaryContainer = p.raised, onSecondaryContainer = p.text,
            tertiary = p.tint, onTertiary = p.surface, background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text, surfaceVariant = p.raised, onSurfaceVariant = p.muted,
            error = p.warn, onError = p.surface, outline = p.border, outlineVariant = p.border,
            surfaceTint = p.tint, inverseSurface = p.text, inverseOnSurface = p.bg, inversePrimary = p.border,
            surfaceContainerLowest = p.surface, surfaceContainerLow = p.bg, surfaceContainer = p.surface,
            surfaceContainerHigh = p.raised, surfaceContainerHighest = p.raised,
        )
    } else {
        darkColorScheme(
            primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.raised, onPrimaryContainer = p.text,
            secondary = p.accentAlt, onSecondary = p.onAccent, secondaryContainer = p.raised, onSecondaryContainer = p.text,
            tertiary = p.tint, onTertiary = p.onAccent, background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text, surfaceVariant = p.raised, onSurfaceVariant = p.muted,
            error = p.warn, onError = p.onAccent, outline = p.border, outlineVariant = p.border,
            surfaceTint = p.tint, inverseSurface = p.text, inverseOnSurface = p.bg, inversePrimary = p.border,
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
