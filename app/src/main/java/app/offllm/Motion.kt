package app.offllm

import android.animation.ValueAnimator
import android.graphics.Paint
import android.graphics.PathMeasure
import android.graphics.Typeface
import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val TAU = 2 * PI
private val marks = arrayOf(".", ":", "+", "-", "=", "|", "/", "\\")

private data class Grain(val x: Float, val y: Float, val light: Float, val phase: Float)
private data class Rune(val x: Float, val y: Float, val weight: Float, val char: String, val phase: Float)
internal data class Ripple(val x: Float, val y: Float, val start: Long)

private val grain = Random(426).let { r ->
    List(55) { Grain(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat()) }
}

private class Etching {
    private val rng = Random(518)
    private val ink = ArrayList<Rune>(450)
    private val position = FloatArray(2)
    private val tangent = FloatArray(2)
    fun line(weight: Float, step: Float = 3.0f, draw: android.graphics.Path.() -> Unit) {
        val m = PathMeasure(android.graphics.Path().apply(draw), false)
        var d = 0f
        while (d < m.length && m.getPosTan(d, position, tangent)) {
            val dx = tangent[0]; val dy = tangent[1]
            val kind = when {
                rng.nextFloat() < .25f -> rng.nextInt(0, 3)
                abs(dy) < .34f -> if (rng.nextFloat() < .25f) 4 else 3
                abs(dx) < .36f -> 5
                dx * dy < 0 -> 6
                else -> 7
            }
            ink.add(Rune(position[0], position[1], weight * (.73f + .27f * rng.nextFloat()), marks[kind], rng.nextFloat()))
            d += step * (.86f + .31f * rng.nextFloat())
        }
    }
    fun finish(): List<Rune> = ink
}

// Original vector contours sampled into individual monospace characters; no image is embedded.
private fun ramEtching(): List<Rune> = Etching().apply {
    // Left horn: tight receding curl.
    line(.83f) {
        moveTo(77f, 94f); cubicTo(65f, 71f, 64f, 36f, 47f, 25f); cubicTo(27f, 11f, 8f, 23f, 8f, 47f)
        cubicTo(6f, 71f, 24f, 96f, 40f, 106f); cubicTo(49f, 114f, 57f, 109f, 58f, 102f)
        cubicTo(59f, 98f, 55f, 92f, 50f, 90f)
    }
    line(.69f) {
        moveTo(50f, 90f); cubicTo(48f, 98f, 44f, 96f, 40f, 92f); cubicTo(26f, 80f, 21f, 62f, 24f, 50f)
        cubicTo(28f, 32f, 38f, 31f, 48f, 41f); cubicTo(62f, 56f, 57f, 77f, 70f, 99f)
    }
    line(.37f, 3.5f) {
        moveTo(73f, 92f); cubicTo(63f, 69f, 65f, 48f, 52f, 35f); cubicTo(34f, 16f, 17f, 29f, 17f, 49f)
        cubicTo(16f, 72f, 32f, 93f, 45f, 101f)
    }
    // Right horn: a long sweeping outer ridge, with an exposed, hollow curl.
    line(.96f, 2.8f) {
        moveTo(91f, 89f); cubicTo(96f, 56f, 124f, 16f, 157f, 12f); cubicTo(191f, 8f, 210f, 31f, 210f, 62f)
        cubicTo(209f, 91f, 195f, 122f, 177f, 129f); cubicTo(169f, 132f, 163f, 126f, 160f, 117f)
        lineTo(164f, 112f); lineTo(169f, 118f); cubicTo(177f, 125f, 187f, 106f, 190f, 94f)
        cubicTo(199f, 63f, 188f, 46f, 168f, 45f); cubicTo(153f, 43f, 142f, 55f, 138f, 72f)
        cubicTo(136f, 81f, 134f, 91f, 125f, 100f)
    }
    line(.56f, 3.2f) {
        moveTo(97f, 90f); cubicTo(106f, 54f, 134f, 24f, 158f, 20f); cubicTo(184f, 16f, 202f, 31f, 202f, 58f)
        cubicTo(205f, 83f, 189f, 119f, 178f, 123f)
    }
    line(.48f, 3.2f) {
        moveTo(106f, 95f); cubicTo(117f, 71f, 124f, 43f, 146f, 34f); cubicTo(171f, 22f, 195f, 39f, 195f, 61f)
        cubicTo(196f, 72f, 194f, 83f, 191f, 92f)
    }
    line(.26f, 3.9f) {
        moveTo(117f, 89f); cubicTo(130f, 71f, 128f, 51f, 146f, 43f); cubicTo(157f, 37f, 168f, 37f, 178f, 41f)
    }
    // Broken cross ribs follow the curvature without coloring in the negative space.
    for ((x, y, dx, dy) in listOf(
        listOf(13, 45, 8, 5), listOf(17, 63, 7, 2), listOf(25, 77, 7, 0), listOf(34, 89, 7, -3),
        listOf(58, 50, -8, 5), listOf(64, 69, -8, 4), listOf(67, 81, -8, 2),
        listOf(107, 56, 14, 7), listOf(115, 44, 13, 9), listOf(126, 33, 9, 9), listOf(136, 25, 7, 10),
        listOf(101, 70, 12, 5), listOf(111, 82, 11, 4), listOf(200, 66, -8, 0),
        listOf(197, 83, -7, -2), listOf(193, 97, -7, -4), listOf(187, 110, -6, -4),
    )) {
        line(.39f, 2.6f) {
            moveTo(x.toFloat(), y.toFloat()); lineTo((x + dx).toFloat(), (y + dy).toFloat())
        }
    }
    // Bony crown, angular eye sockets, long cheekbones and split jaw.
    line(.90f, 2.55f) {
        moveTo(66f, 106f); lineTo(76f, 92f); lineTo(92f, 89f); lineTo(107f, 100f); lineTo(125f, 95f)
        lineTo(145f, 102f); lineTo(153f, 117f); lineTo(168f, 126f); lineTo(164f, 133f)
        lineTo(148f, 132f); lineTo(140f, 145f); lineTo(128f, 155f); lineTo(121f, 177f)
        lineTo(109f, 196f); lineTo(99f, 195f); lineTo(94f, 189f); lineTo(88f, 194f); lineTo(78f, 192f)
        lineTo(69f, 172f); lineTo(68f, 157f); lineTo(57f, 146f); lineTo(49f, 130f); lineTo(34f, 129f)
        lineTo(27f, 124f); lineTo(31f, 119f); lineTo(50f, 117f); lineTo(59f, 108f); lineTo(66f, 106f)
    }
    line(.89f, 2.4f) {
        moveTo(59f, 123f); lineTo(66f, 115f); lineTo(80f, 116f); lineTo(90f, 123f); lineTo(84f, 135f)
        lineTo(69f, 137f); lineTo(62f, 132f); lineTo(59f, 123f)
    }
    line(.89f, 2.4f) {
        moveTo(106f, 124f); lineTo(119f, 115f); lineTo(137f, 115f); lineTo(144f, 123f); lineTo(137f, 136f)
        lineTo(124f, 141f); lineTo(112f, 138f); lineTo(106f, 124f)
    }
    line(.65f, 2.4f) {
        moveTo(97f, 130f); lineTo(94f, 143f); lineTo(87f, 155f); lineTo(94f, 159f)
        lineTo(99f, 153f); lineTo(105f, 158f); lineTo(110f, 152f); lineTo(103f, 138f); lineTo(100f, 132f)
    }
    line(.54f, 2.6f) {
        moveTo(69f, 143f); lineTo(77f, 149f); lineTo(76f, 163f); lineTo(80f, 177f); lineTo(91f, 180f)
        lineTo(107f, 178f); lineTo(115f, 169f); lineTo(117f, 157f); lineTo(131f, 148f)
    }
    line(.64f, 2.2f) {
        moveTo(81f, 185f); lineTo(88f, 185f); lineTo(96f, 183f); lineTo(105f, 185f); lineTo(113f, 181f)
    }
    line(.35f, 2.7f) { moveTo(73f, 107f); lineTo(88f, 101f); lineTo(97f, 105f); lineTo(100f, 118f) }
    line(.35f, 2.7f) { moveTo(111f, 108f); lineTo(124f, 104f); lineTo(138f, 108f) }
    line(.29f, 2.7f) { moveTo(53f, 129f); lineTo(60f, 140f); lineTo(67f, 145f) }
    line(.29f, 2.7f) { moveTo(147f, 127f); lineTo(142f, 138f); lineTo(131f, 144f) }
}.finish()

@Composable
internal fun phase(active: Boolean, cycleMs: Int): State<Float> {
    val enabled = remember { ValueAnimator.areAnimatorsEnabled() }
    val still = remember { mutableFloatStateOf(.15f) }
    if (!active || !enabled) return still
    return rememberInfiniteTransition(label = "Dæmon rhythm").animateFloat(
        0f, 1f, infiniteRepeatable(tween(cycleMs, easing = LinearEasing)), label = "phase",
    )
}

/** Continuous scene clock in seconds; freezes when the scene is inactive or animations are disabled. */
@Composable
internal fun rememberSceneTime(active: Boolean): State<Float> {
    val enabled = remember { ValueAnimator.areAnimatorsEnabled() }
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active, enabled) {
        if (!active || !enabled) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now -> time.floatValue = (now - start) / 1_000_000_000f }
        }
    }
    return time
}

/**
 * The live ASCII dæmon: an original ram-skull glyph etching floating in a halftone current.
 * Tapping sends ripples through the field and gently pulls the etching toward the touch.
 */
@Composable
internal fun DaemonScene(
    modifier: Modifier,
    palette: Palette,
    active: Boolean,
    dim: Float = 1f,
    generating: Boolean = false,
    interactive: Boolean = true,
    assemble: Float = 1f,
) {
    val animated = remember { ValueAnimator.areAnimatorsEnabled() }
    val time = rememberSceneTime(active && animated)
    var target by remember { mutableStateOf(Offset.Zero) }
    val drift = animateOffsetAsState(
        targetValue = target,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow),
        label = "ambient drift",
    )
    val tapModifier = if (interactive) Modifier.pointerInput(Unit) {
        detectTapGestures { pos ->
            val w = size.width.toFloat(); val h = size.height.toFloat()
            target = Offset(
                ((pos.x - w * .5f) / w * 26f).coerceIn(-16f, 16f),
                ((pos.y - h * .42f) / h * 20f).coerceIn(-12f, 12f),
            )
        }
    } else Modifier

    val background = modifier.then(tapModifier).drawWithCache {
        val wash = Brush.verticalGradient(0f to palette.bg, 0.55f to palette.bgDeep, 1f to palette.bg)
        onDrawBehind { drawRect(wash) }
    }

    Canvas(background) {
        val t = time.value
        val w = size.width
        val h = size.height
        val d = dim.coerceIn(0f, 1f)
        val breathe = 1f + (if (generating) .10f * sin(t * 2.2f).toFloat() else .025f * sin(t * .7f).toFloat())

        val topRadius = min(w, h) * .72f
        val topCentre = Offset(w * .88f + drift.value.x * .7f, h * .10f + drift.value.y)
        drawCircle(
            Brush.radialGradient(
                listOf(palette.tint.copy(alpha = .22f * d * breathe), palette.tint.copy(alpha = .07f * d), Color.Transparent),
                center = topCentre, radius = topRadius,
            ),
            radius = topRadius, center = topCentre,
        )

        val lowRadius = min(w, h) * .62f
        val lowCentre = Offset(w * .06f - drift.value.x * .5f, h * .88f - drift.value.y)
        drawCircle(
            Brush.radialGradient(
                listOf(palette.accentAlt.copy(alpha = .12f * d), Color.Transparent),
                center = lowCentre, radius = lowRadius,
            ),
            radius = lowRadius, center = lowCentre,
        )

        for (i in 0 until 9) {
            val ph = t * .07f + i * 1.71f
            val fx = (i * .37f + .06f * sin(ph) + 1f) % 1f
            val fy = (i * .61f + .05f * cos(ph * .8f) + 1f) % 1f
            val rise = if (generating) (1f - ((t * .035f + i * .17f) % 1f)).let { it * .08f } else 0f
            val centre = Offset((.12f + .76f * fx) * w + drift.value.x, (.16f + .68f * (fy - rise + 1f) % 1f) * h)
            drawCircle(
                palette.tint.copy(alpha = (.13f + .06f * sin(ph).toFloat()) * d),
                radius = (2.2f + (i % 3) * 1.5f).dp.toPx(),
                center = centre,
            )
        }

        if (generating) {
            val ring = min(w, h) * (.30f + .012f * sin(t * 1.7f).toFloat())
            drawCircle(
                palette.tint.copy(alpha = .10f * d), radius = ring,
                center = Offset(w * .5f, h * .40f), style = Stroke(1.2.dp.toPx()),
            )
        }
    }
}

@Composable
internal fun SignalDots(modifier: Modifier, palette: Palette) {
    val rhythm = phase(true, 1500)
    Canvas(modifier) {
        val p = rhythm.value * TAU
        for (i in 0..2) {
            val amplitude = (sin(p - i * 1.0) + 1).toFloat() / 2f
            val x = size.width * (.18f + i * .31f)
            val y = size.height * (.58f - amplitude * .14f)
            val span = size.height * .13f
            val ink = palette.accent.copy(alpha = .26f + .67f * amplitude)
            drawLine(ink, Offset(x - span, y), Offset(x + span, y), strokeWidth = 1.4f)
            drawLine(ink, Offset(x, y - span), Offset(x, y + span), strokeWidth = 1.4f)
        }
    }
}
