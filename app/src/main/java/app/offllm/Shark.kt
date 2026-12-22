package app.offllm

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

internal data class SharkPoint(val u: Float, val v: Float, val w: Float)

internal data class SharkRipple(
    val x: Float,
    val y: Float,
    var r: Float,
    val maxR: Float,
    var life: Float = 1f,
)

internal data class SharkBubble(
    var x: Float,
    var y: Float,
    val vx: Float,
    val vy: Float,
    val glyphIdx: Int,
    var life: Float = 1f,
)

private fun clampF(v: Float, lo: Float, hi: Float): Float = if (v < lo) lo else if (v > hi) hi else v

/** Exact 32-bit Mulberry32 stream, matching Blorple's reference sampler. */
internal class Mulberry32(seed: Int) {
    private var a: Int = seed

    fun nextDouble(): Double {
        a += 0x6D2B79F5
        var t = (a xor (a ushr 15)) * (1 or a)
        t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
        return ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0
    }
}

/**
 * Top-down hydrodynamic shark outline, sampled into 1,280 weighted points.
 * Ported from Blorple's ASCII engine (MIT); attribution lives in THIRD_PARTY_NOTICES.md.
 */
internal object SharkField {
    const val POINT_COUNT = 1280
    const val CELL_DP = 8.2f
    const val RAMP = ".,:;~!/|(){}[]?1750dSX%968W#@"
    val WATER_GLYPHS = charArrayOf('*', 'o', '°', '~', ':', '·')

    val points: List<SharkPoint> by lazy { sample() }

    private fun sample(): List<SharkPoint> {
        val pts = ArrayList<SharkPoint>(POINT_COUNT)
        val rng = Mulberry32(505)
        var tries = 0
        while (pts.size < POINT_COUNT && tries < 130_000) {
            tries++
            val u = (-1.0 + rng.nextDouble() * 2.34).toFloat()
            val v = ((rng.nextDouble() * 2.0 - 1.0) * 0.75).toFloat()
            val d = sdf(u, v)
            if (d <= 0.013f) {
                val coreW = clampF((-d + 0.02f) / 0.20f, 0.42f, 1.28f)
                pts.add(SharkPoint(u, v, coreW))
            }
        }
        if (pts.size < POINT_COUNT) {
            val original = pts.size
            val fallback = SharkPoint(0f, 0f, 0.85f)
            while (pts.size < POINT_COUNT) {
                pts.add(if (original > 0) pts[pts.size % original] else fallback)
            }
        }
        return pts
    }

    private fun sdTri(
        px: Float, py: Float,
        ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float,
    ): Float {
        val e0x = bx - ax; val e0y = by - ay
        val e1x = cx - bx; val e1y = cy - by
        val e2x = ax - cx; val e2y = ay - cy
        val v0x = px - ax; val v0y = py - ay
        val v1x = px - bx; val v1y = py - by
        val v2x = px - cx; val v2y = py - cy
        val c0 = clampF((v0x * e0x + v0y * e0y) / (e0x * e0x + e0y * e0y), 0f, 1f)
        val c1 = clampF((v1x * e1x + v1y * e1y) / (e1x * e1x + e1y * e1y), 0f, 1f)
        val c2 = clampF((v2x * e2x + v2y * e2y) / (e2x * e2x + e2y * e2y), 0f, 1f)
        val p0x = v0x - e0x * c0; val p0y = v0y - e0y * c0
        val p1x = v1x - e1x * c1; val p1y = v1y - e1y * c1
        val p2x = v2x - e2x * c2; val p2y = v2y - e2y * c2
        val d0 = p0x * p0x + p0y * p0y
        val d1 = p1x * p1x + p1y * p1y
        val d2 = p2x * p2x + p2y * p2y
        val s = if (e0x * e2y - e0y * e2x >= 0f) 1f else -1f
        val s0 = s * (v0x * e0y - v0y * e0x)
        val s1 = s * (v1x * e1y - v1y * e1x)
        val s2 = s * (v2x * e2y - v2y * e2x)
        val minS = min(s0, min(s1, s2))
        val minD = min(d0, min(d1, d2))
        return -sqrt(minD) * if (minS >= 0f) 1f else -1f
    }

    fun sdf(u: Float, v: Float): Float {
        val p = clampF((u + 0.94f) / 1.92f, 0f, 1f)
        val halfW = if (p < 0.27f) {
            (p / 0.27f).toDouble().pow(0.56).toFloat() * 0.24f
        } else {
            0.24f * (1f - (p - 0.27f) / 0.73f).coerceAtLeast(0f).toDouble().pow(1.35).toFloat() + 0.034f
        }
        var d = abs(v) - halfW
        if (u < -0.94f) {
            val dv = max(0f, abs(v) - 0.02f)
            d = sqrt((u + 0.94f) * (u + 0.94f) + dv * dv) - 0.02f
        }
        if (u > 0.98f) {
            val dv = max(0f, abs(v) - 0.03f)
            d = sqrt((u - 0.98f) * (u - 0.98f) + dv * dv) - 0.03f
        }
        d = min(d, sdTri(u, v, -0.42f, 0.13f, 0.08f, 0.72f, 0.11f, 0.10f))
        d = min(d, sdTri(u, v, -0.42f, -0.13f, 0.08f, -0.72f, 0.11f, -0.10f))
        d = min(d, sdTri(u, v, 0.22f, 0.07f, 0.46f, 0.30f, 0.48f, 0.05f))
        d = min(d, sdTri(u, v, 0.22f, -0.07f, 0.46f, -0.30f, 0.48f, -0.05f))
        d = min(d, sdTri(u, v, 0.85f, 0.02f, 1.28f, 0.36f, 1.08f, 0.0f))
        d = min(d, sdTri(u, v, 0.87f, -0.02f, 1.18f, -0.24f, 1.05f, 0.0f))
        return d
    }
}

/**
 * Autonomous, touch-reactive shark. Coordinates are density-independent dp;
 * the renderer scales to the canvas. Mirrors Blorple's steering, burst-dart,
 * attraction, ripple, and bubble behaviour.
 */
internal class SharkSimulation {
    var x = 205f; private set
    var y = 300f; private set
    var heading = -2.85f
    var turnRate = 0f
    var speed = 58f
    var swimPhase = 0f
    var burstTimer = 0f
    var timeSec = 0f

    var attractX: Float? = null; private set
    var attractY: Float? = null; private set
    private var attractLife = 0f
    private var wanderX = 0f
    private var wanderY = 0f
    private var wanderTimer = 0f
    private var seeded = false
    private val rng = Random(5058)
    val ripples = ArrayList<SharkRipple>()
    val bubbles = ArrayList<SharkBubble>()

    fun ensureSeeded(w: Float, h: Float, top: Float, bottom: Float) {
        if (seeded || w <= 0f || h <= 0f) return
        seeded = true
        x = w * 0.52f
        val bottomY = (h - bottom).coerceAtLeast(top + 120f).coerceAtMost(h - 40f)
        val topY = top.coerceIn(40f, (bottomY - 80f).coerceAtLeast(40f))
        y = topY + (bottomY - topY) * 0.36f
        heading = -2.85f
    }

    /**
     * Tapping within 66dp of the shark triggers a burst-dart and bubble spray.
     * Tapping open water leaves a ripple and attracts the shark for a few seconds.
     */
    fun handleTap(tx: Float, ty: Float, w: Float, h: Float, top: Float, bottom: Float, haptic: (Boolean) -> Unit = {}) {
        ensureSeeded(w, h, top, bottom)
        val dist = hypot(tx - x, ty - y)
        if (dist < 66f) {
            haptic(true)
            val away = atan2((y - ty).toDouble(), (x - tx).toDouble()).toFloat()
            heading = away + (rng.nextFloat() - 0.5f) * 0.45f
            speed = 238f
            burstTimer = 0.85f
            attractLife = 0f
            attractX = null
            attractY = null
            ripples.add(SharkRipple(tx, ty, 8f, 122f))
            repeat(9) { i ->
                val a = away + Math.PI.toFloat() + (rng.nextFloat() - 0.5f) * 1.25f
                val spd = 28f + rng.nextFloat() * 54f
                bubbles.add(
                    SharkBubble(
                        x = x, y = y,
                        vx = cos(a) * spd, vy = sin(a) * spd,
                        glyphIdx = i % SharkField.WATER_GLYPHS.size,
                    ),
                )
            }
        } else {
            haptic(false)
            ripples.add(SharkRipple(tx, ty, 6f, 92f))
            attractX = tx
            attractY = ty
            attractLife = 3.2f
            speed = max(speed, 140f)
        }
    }

    fun step(dt: Float, w: Float, h: Float, top: Float, bottom: Float) {
        if (w <= 0f || h <= 0f) return
        ensureSeeded(w, h, top, bottom)
        timeSec += dt

        val bottomY = (h - bottom).coerceAtLeast(top + 120f).coerceAtMost(h - 40f)
        val topY = top.coerceIn(40f, (bottomY - 80f).coerceAtLeast(40f))

        if (burstTimer > 0f) burstTimer = max(0f, burstTimer - dt)
        val ax = attractX
        val ay = attractY
        val hasAttract = attractLife > 0f && ax != null && ay != null
        val desiredSpd = when {
            burstTimer > 0f -> 212f
            hasAttract -> 132f
            else -> 56f + sin(timeSec * 0.7f) * 10f
        }
        speed += (desiredSpd - speed) * (1f - exp(-3.5f * dt))
        swimPhase += dt * (3.2f + (speed / 60f) * 3.2f)

        var desiredH = heading
        if (hasAttract) {
            attractLife -= dt
            val dx = ax - x
            val dy = ay - y
            if (hypot(dx, dy) < 26f || attractLife <= 0f) {
                attractLife = 0f
                attractX = null
                attractY = null
            } else {
                desiredH = atan2(dy.toDouble(), dx.toDouble()).toFloat()
            }
        }
        if (!hasAttract && burstTimer <= 0f) {
            wanderTimer -= dt
            val dx = wanderX - x
            val dy = wanderY - y
            if (wanderTimer <= 0f || hypot(dx, dy) < 26f) {
                wanderX = 30f + rng.nextFloat() * (w - 60f).coerceAtLeast(1f)
                wanderY = topY + rng.nextFloat() * (bottomY - topY).coerceAtLeast(1f)
                wanderTimer = 3.4f + rng.nextFloat() * 3.8f
            } else {
                desiredH = atan2(dy.toDouble(), dx.toDouble()).toFloat()
            }
        }

        var sx = cos(desiredH)
        var sy = sin(desiredH)
        val padX = 70f
        if (x < padX) {
            sx += ((padX - x) / padX) * 2.2f
        } else if (x > w - padX) {
            sx -= ((x - (w - padX)) / padX) * 2.2f
        }
        if (y < topY) {
            sy += ((topY - y) / max(1f, topY)) * 2.2f
        } else if (y > bottomY) {
            sy -= ((y - bottomY) / max(1f, bottomY - topY)) * 2.4f
        }

        var err = atan2(sy.toDouble(), sx.toDouble()).toFloat() - heading
        while (err > Math.PI.toFloat()) err -= (Math.PI * 2.0).toFloat()
        while (err < -Math.PI.toFloat()) err += (Math.PI * 2.0).toFloat()
        val maxTurn = if (burstTimer > 0f) 4.4f else 2.5f
        turnRate += (clampF(err * 3.2f, -maxTurn, maxTurn) - turnRate) * (1f - exp(-7.0f * dt))
        heading += turnRate * dt
        x = clampF(x + cos(heading) * speed * dt, 24f, max(24f, w - 24f))
        y = clampF(y + sin(heading) * speed * dt, 40f, max(40f, h - 40f))

        val rIt = ripples.iterator()
        while (rIt.hasNext()) {
            val rp = rIt.next()
            rp.life -= dt * 0.95f
            rp.r += (rp.maxR - rp.r) * (1f - exp(-4.2f * dt))
            if (rp.life <= 0f) rIt.remove()
        }
        val bIt = bubbles.iterator()
        while (bIt.hasNext()) {
            val b = bIt.next()
            b.life -= dt * 0.78f
            b.x += b.vx * dt
            b.y += b.vy * dt
            if (b.life <= 0f) bIt.remove()
        }
    }
}
