package app.offllm

import android.animation.ValueAnimator
import android.graphics.Bitmap as AndroidBitmap
import android.graphics.Canvas as NativeCanvas
import android.graphics.Color as NativeColor
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun daemonPhase(active: Boolean, cycleMs: Int): Float {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "daemon-phase")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(cycleMs, easing = androidx.compose.animation.core.LinearEasing),
        ),
        label = "daemon-phase-value",
    )
    return if (active && ValueAnimator.areAnimatorsEnabled()) phase else 0f
}

@Composable
internal fun SignalDots(modifier: Modifier = Modifier, palette: Palette) {
    val phase = daemonPhase(true, 1050)
    Canvas(modifier) {
        val step = size.width / 3f
        for (i in 0..2) {
            val wave = ((phase + i * 0.2f) % 1f)
            val alpha = 0.28f + 0.72f * ((1f - kotlin.math.abs(wave * 2f - 1f)).coerceIn(0f, 1f))
            drawCircle(color = palette.tint.copy(alpha = alpha), radius = size.height * 0.29f, center = Offset(step * (i + 0.5f), size.height * 0.5f))
        }
    }
}

/**
 * Full-bleed interactive underwater field: an ASCII/Bitmap shark school built from
 * 1,280 weighted surface samples, swimming over a micro-dot grid in dp coordinates.
 * The shark wanders on its own, chases taps in open water with a glyph ripple, and
 * bursts away with bubbles when touched. It dims and stops taking input once a
 * conversation begins, exactly like Blorple's reference scene.
 */
@Composable
internal fun DaemonScene(
    modifier: Modifier,
    palette: Palette,
    active: Boolean,
    dim: Float = 1f,
    generating: Boolean = false,
    interactive: Boolean = true,
    roamTop: Dp = 110.dp,
    roamBottom: Dp = 205.dp,
) {
    val animated = remember { ValueAnimator.areAnimatorsEnabled() }
    val sim = remember { SharkSimulation() }
    val renderer = remember { SharkRenderer() }
    val density = LocalDensity.current.density
    val view = LocalView.current
    val roamTopDp = with(LocalDensity.current) { roamTop.toPx() } / density
    val roamBottomDp = with(LocalDensity.current) { roamBottom.toPx() } / density
    var sceneSize by remember { mutableStateOf(IntSize.Zero) }
    var tick by remember { mutableIntStateOf(0) }
    val widthDp = sceneSize.width / density
    val heightDp = sceneSize.height / density

    LaunchedEffect(active, animated, sceneSize) {
        if (!active || !animated || sceneSize.width == 0) return@LaunchedEffect
        var last = 0L
        var pending = 0f
        while (true) {
            withFrameNanos { now ->
                if (last == 0L) {
                    last = now
                    pending = 0.016f
                } else {
                    val dt = ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.04f)
                    last = now
                    pending += dt
                    if (pending >= 1f / 30f) {
                        val step = pending.coerceIn(0.001f, 0.05f)
                        pending = 0f
                        sim.step(step, widthDp, heightDp, roamTopDp, roamBottomDp)
                        tick++
                    }
                }
            }
        }
    }

    val haptic: (Boolean) -> Unit = { burst ->
        val kind = if (burst) HapticFeedbackConstants.VIRTUAL_KEY else HapticFeedbackConstants.CLOCK_TICK
        view.performHapticFeedback(kind)
    }
    val input = if (interactive) {
        Modifier.pointerInput(interactive, widthDp, heightDp, roamTopDp, roamBottomDp, density) {
            detectTapGestures { pos ->
                sim.handleTap(
                    pos.x / density, pos.y / density,
                    widthDp, heightDp, roamTopDp, roamBottomDp, haptic,
                )
                tick++
            }
        }
    } else {
        Modifier
    }

    Canvas(modifier.onSizeChanged { sceneSize = it }.then(input)) {
        tick
        val d = dim.coerceIn(0f, 1f)
        drawRect(
            Brush.verticalGradient(
                0f to palette.bg,
                0.55f to palette.bgDeep,
                1f to palette.bg,
            ),
        )
        if (d <= 0.005f) return@Canvas

        val breathe = if (generating) 0.06f * sin(sim.timeSec * 2.2f) else 0f
        val washAlpha = (if (palette.light) 0.085f else 0.20f) * d * (1f + breathe)
        val centre = Offset(size.width * 0.5f, -size.height * 0.04f)
        val wash = Brush.radialGradient(
            colors = listOf(
                palette.tint.copy(alpha = washAlpha),
                palette.tint.copy(alpha = washAlpha * 0.34f),
                Color.Transparent,
            ),
            center = centre,
            radius = size.width * 0.96f,
        )
        scale(scaleX = 1f, scaleY = 0.68f, pivot = centre) {
            drawCircle(brush = wash, radius = size.width * 0.96f, center = centre)
        }

        sim.ensureSeeded(widthDp, heightDp, roamTopDp, roamBottomDp)
        drawIntoCanvas { canvas ->
            renderer.draw(canvas, size, density, sim, palette, d)
        }
    }
}

private fun argb(a: Float, r: Int, g: Int, b: Int): Int =
    (a.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255).shl(24) or
        ((r and 255) shl 16) or ((g and 255) shl 8) or (b and 255)

private fun mixChannel(from: Int, to: Int, t: Float): Int =
    (from + (to - from) * t).roundToInt().coerceIn(0, 255)

private class SharkRenderer {
    private var cols = 0
    private var rows = 0
    private var cellPx = 0f
    private var field = FloatArray(0)
    private var dotPoints = FloatArray(0)
    private var dotCount = 0
    private var glow: AndroidBitmap? = null
    private var bloomKey = 0
    private val bloomFilters = arrayOfNulls<PorterDuffColorFilter>(4)

    private val dotPaint = Paint().apply {
        strokeCap = Paint.Cap.SQUARE
        isAntiAlias = false
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
        isSubpixelText = true
    }
    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val dst = RectF()
    private val rampGlyphs = SharkField.RAMP.map(Char::toString)
    private val fieldFm = Paint.FontMetrics()
    private val waterFm = Paint.FontMetrics()
    private val bayer = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

    private fun ensureGrid(w: Float, h: Float, cell: Float) {
        if (w <= 0f || h <= 0f) return
        val c = ceil(w / cell).toInt().coerceAtLeast(4)
        val r = ceil(h / cell).toInt().coerceAtLeast(4)
        if (c == cols && r == rows && cell == cellPx) return
        cols = c
        rows = r
        cellPx = cell
        field = FloatArray(c * r)
        var count = 0
        for (row in 1 until r step 2) {
            for (col in 1 until c step 2) count++
        }
        dotPoints = FloatArray(count * 2)
        var i = 0
        for (row in 1 until r step 2) {
            for (col in 1 until c step 2) {
                dotPoints[i++] = col * cell + cell * 0.5f
                dotPoints[i++] = row * cell + cell * 0.5f
            }
        }
        dotCount = count
    }

    private fun ensureGlow() {
        if (glow != null) return
        val bitmap = AndroidBitmap.createBitmap(64, 64, AndroidBitmap.Config.ARGB_8888)
        val c = NativeCanvas(bitmap)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            32f, 32f, 32f,
            intArrayOf(
                NativeColor.argb(255, 255, 255, 255),
                NativeColor.argb(90, 255, 255, 255),
                NativeColor.argb(0, 255, 255, 255),
            ),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(32f, 32f, 32f, p)
        glow = bitmap
    }

    private fun updateBloomFilters(tr: Int, tg: Int, tb: Int) {
        val key = (tr shl 16) or (tg shl 8) or tb
        if (key == bloomKey && bloomFilters[0] != null) return
        bloomKey = key
        bloomFilters[0] = PorterDuffColorFilter(NativeColor.rgb(249, 249, 249), PorterDuff.Mode.SRC_IN)
        bloomFilters[1] = PorterDuffColorFilter(
            NativeColor.rgb(min(255, tr + 80), min(255, tg + 80), min(255, tb + 80)),
            PorterDuff.Mode.SRC_IN,
        )
        bloomFilters[2] = PorterDuffColorFilter(NativeColor.rgb(tr, tg, tb), PorterDuff.Mode.SRC_IN)
    }

    private fun bloom(
        native: NativeCanvas,
        cx: Float, cy: Float,
        diameter: Float, tier: Int, alpha: Float,
    ) {
        if (alpha <= 0.003f) return
        val bitmap = glow ?: return
        val filter = bloomFilters[tier] ?: return
        glowPaint.colorFilter = filter
        glowPaint.alpha = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        dst.set(cx - diameter * 0.5f, cy - diameter * 0.5f, cx + diameter * 0.5f, cy + diameter * 0.5f)
        native.drawBitmap(bitmap, null, dst, glowPaint)
    }

    fun draw(
        canvas: androidx.compose.ui.graphics.Canvas,
        size: Size,
        density: Float,
        sim: SharkSimulation,
        palette: Palette,
        dim: Float,
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return
        val native = canvas.nativeCanvas
        val cell = SharkField.CELL_DP * density
        ensureGrid(w, h, cell)
        val colsL = cols
        val rowsL = rows
        val cellL = cellPx

        val tr = (palette.tint.red * 255f).roundToInt().coerceIn(0, 255)
        val tg = (palette.tint.green * 255f).roundToInt().coerceIn(0, 255)
        val tb = (palette.tint.blue * 255f).roundToInt().coerceIn(0, 255)
        val inkR = 20
        val inkG = 20
        val inkB = 20
        val waterR = min(255, tr + ((255 - tr) * 0.36f).roundToInt())
        val waterG = min(255, tg + ((255 - tg) * 0.36f).roundToInt())
        val waterB = min(255, tb + ((255 - tb) * 0.36f).roundToInt())
        val rampLen = SharkField.RAMP.length
        val darkTier0R = 249
        val darkTier0G = 249
        val darkTier0B = 249
        val darkTier1R = min(255, tr + 80)
        val darkTier1G = min(255, tg + 80)
        val darkTier1B = min(255, tb + 80)

        if (dotCount > 0) {
            dotPaint.strokeWidth = 1.25f * density
            dotPaint.color = if (palette.light) {
                argb(0.12f * dim, inkR, inkG, inkB)
            } else {
                argb(0.18f * dim, waterR, waterG, waterB)
            }
            native.drawPoints(dotPoints, 0, dotCount * 2, dotPaint)
        }

        java.util.Arrays.fill(field, 0f)
        val rot = sim.heading + PI.toFloat()
        val cosA = cos(rot)
        val sinA = sin(rot)
        val sharkScale = min(w, h) * 0.37f
        val originX = sim.x * density
        val originY = sim.y * density
        for (sp in SharkField.points) {
            val spineNorm = ((sp.u + 0.96f) / 2.28f).coerceIn(0f, 1f)
            val tailSwing = sin(sim.swimPhase - sp.u * 2.9f) * (0.015f + spineNorm.pow(1.8f) * 0.25f)
            val turnBend = -sim.turnRate * 0.13f * (sp.u * sp.u)
            val localV = sp.v + tailSwing + turnBend
            val px = originX + (sp.u * cosA - localV * sinA) * sharkScale
            val py = originY + (sp.u * sinA + localV * cosA) * sharkScale
            val gx = floor(px / cellL).toInt()
            val gy = floor(py / cellL).toInt()
            if (gx < 1 || gx >= colsL - 1 || gy < 1 || gy >= rowsL - 1) continue
            val idx = gy * colsL + gx
            val weight = sp.w
            field[idx] += weight * 0.62f
            field[idx - 1] += weight * 0.14f
            field[idx + 1] += weight * 0.14f
            field[idx - colsL] += weight * 0.14f
            field[idx + colsL] += weight * 0.14f
        }

        textPaint.textSize = cellL * 1.36f
        textPaint.getFontMetrics(fieldFm)
        val baselineOffset = -(fieldFm.ascent + fieldFm.descent) * 0.5f
        val dark = !palette.light
        if (dark) {
            ensureGlow()
            updateBloomFilters(tr, tg, tb)
        }
        val globalFade = 0.94f

        for (r in 0 until rowsL) {
            val rowOff = r * colsL
            val py = r * cellL + cellL * 0.5f
            val bayerRow = (r and 3) * 4
            for (c in 0 until colsL) {
                val raw = field[rowOff + c]
                if (raw < 0.09f) continue
                val d = (raw / 1.32f).coerceIn(0f, 1f)
                val charIdx = (min(d, 0.999f) * rampLen).toInt()
                val px = c * cellL + cellL * 0.5f
                if (!dark) {
                    val thresh = (bayer[bayerRow + (c and 3)] + 0.5f) / 16f
                    if (d > 0.52f && d > thresh) {
                        val square = cellL * (0.42f + d * 0.50f).coerceIn(0.42f, 0.90f)
                        val t = if (d > 0.78f) 0f else 0.28f
                        shapePaint.color = argb(
                            (if (d > 0.76f) 0.96f else 0.90f) * globalFade * dim,
                            mixChannel(inkR, tr, t), mixChannel(inkG, tg, t), mixChannel(inkB, tb, t),
                        )
                        native.drawRect(px - square * 0.5f, py - square * 0.5f, px + square * 0.5f, py + square * 0.5f, shapePaint)
                    } else {
                        val t = if (d > 0.38f) 0f else 0.44f
                        textPaint.color = argb(
                            (if (d > 0.38f) 0.88f else 0.36f + d * 0.54f) * globalFade * dim,
                            mixChannel(inkR, tr, t), mixChannel(inkG, tg, t), mixChannel(inkB, tb, t),
                        )
                        native.drawText(rampGlyphs[charIdx], px, py + baselineOffset, textPaint)
                    }
                } else {
                    val tier: Int
                    val cr: Int
                    val cg: Int
                    val cb: Int
                    val alpha: Float
                    when {
                        d > 0.76f -> {
                            tier = 0; cr = darkTier0R; cg = darkTier0G; cb = darkTier0B; alpha = 0.98f
                        }
                        d > 0.48f -> {
                            tier = 1; cr = darkTier1R; cg = darkTier1G; cb = darkTier1B; alpha = 0.94f
                        }
                        else -> {
                            tier = 2; cr = tr; cg = tg; cb = tb; alpha = if (d > 0.22f) 0.84f else 0.30f + d * 0.65f
                        }
                    }
                    textPaint.color = argb(alpha * globalFade * dim, cr, cg, cb)
                    native.drawText(rampGlyphs[charIdx], px, py + baselineOffset, textPaint)
                    if (d > 0.30f) {
                        bloom(native, px, py, cellL * (3.0f + d * 2.4f), tier, d * 0.20f * globalFade * dim)
                    }
                }
            }
        }

        val waterSize = 12f * density
        val waterAlphaBase = if (dark) 0.62f else 0.44f
        textPaint.textSize = waterSize
        textPaint.getFontMetrics(waterFm)
        val waterBaseline = -(waterFm.ascent + waterFm.descent) * 0.5f
        for (rp in sim.ripples) {
            val alpha = (rp.life * waterAlphaBase * dim).coerceIn(0f, 1f)
            if (alpha <= 0.01f) continue
            val color = argb(alpha, waterR, waterG, waterB)
            val rc = rp.x * density
            val ry = rp.y * density
            val radius = rp.r * density
            for (j in 0 until 16) {
                val a = (j / 16f) * (PI * 2.0).toFloat() + rp.r * 0.02f
                val wx = rc + cos(a) * radius
                val wy = ry + sin(a) * radius
                if (wx < 0f || wy < 0f || wx > w || wy > h) continue
                val glyph = if (j % 2 == 0) 5 else 1
                textPaint.color = color
                native.drawText(
                    SharkField.WATER_GLYPHS, glyph, 1,
                    wx, wy + waterBaseline, textPaint,
                )
            }
        }
        for (b in sim.bubbles) {
            val alpha = (b.life * (if (dark) 0.66f else 0.48f) * dim).coerceIn(0f, 1f)
            if (alpha <= 0.01f) continue
            val bx = b.x * density
            val by = b.y * density
            if (bx < 0f || by < 0f || bx > w || by > h) continue
            textPaint.textSize = waterSize * (0.82f + (1f - b.life) * 0.34f)
            textPaint.getFontMetrics(waterFm)
            textPaint.color = argb(alpha, waterR, waterG, waterB)
            native.drawText(
                SharkField.WATER_GLYPHS, b.glyphIdx, 1,
                bx, by - (waterFm.ascent + waterFm.descent) * 0.5f, textPaint,
            )
        }
    }
}
