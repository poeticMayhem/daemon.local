package app.offllm

import android.animation.ValueAnimator
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val RAMP = " .,:;-=+*#%@"
private val RAMP_CHARS = RAMP.map { it.toString() }
private val BAYER = floatArrayOf(
    0f, 8f, 2f, 10f,
    12f, 4f, 14f, 6f,
    3f, 11f, 1f, 9f,
    15f, 7f, 13f, 5f,
).map { it / 16f }.toFloatArray()

private val ACT_KICKERS = listOf(
    "ACT 01 / ON DEVICE",
    "ACT 02 / PRIVATE BY ARCHITECTURE",
    "ACT 03 / ZERO SERVERS",
    "ACT 04 / WATCH IT THINK",
    "ACT 05 / POCKET ENGINE READY",
)
private val ACT_TITLES = listOf(
    "A mind that\nlives in your pocket.",
    "Sealed by\ndesign.",
    "Answers to\nno server.",
    "Reasoning you\ncan watch.",
    "Meet your\nlocal dæmon.",
)
private val ACT_BODIES = listOf(
    "Your phone does the thinking. No account, no queue, no round trip to someone else's datacenter.",
    "No internet permission. No telemetry. Your chats and imported models stay in private storage on this phone.",
    "Dæmon.Local carries its own inference engine. Airplane mode is not a limitation — it is the point.",
    "Reasoning models think in the open. Watch the steps stream live, then fold them away when the answer arrives.",
    "Import a GGUF model, pick a context window, and start. Choose the look you want — you can switch it any time.",
)

private fun sat(x: Float): Float = x.coerceIn(0f, 1f)
private fun gauss(d: Float, s: Float): Float = exp(-(d * d) / (s * s)).toFloat()
private fun fract(x: Float): Float = x - floor(x)

/** Samplers for the four generated onboarding acts. Domain is roughly u,v in [-1.5, 1.5]. */
internal object ActScenes {
    fun globe(u: Float, v: Float, t: Float): Float {
        val dx = u; val dy = -v
        val r = sqrt(dx * dx + dy * dy)
        var b = 0f
        val ex = dx / 1.06f; val ey = (dy + 0.05f) / 0.38f
        val er = sqrt(ex * ex + ey * ey)
        if (abs(er - 1f) < 0.04f) b = maxOf(b, 0.18f)
        val orbA = t * 0.55f + 0.6f
        val sx = cos(orbA) * 1.06f; val sy = sin(orbA) * 0.38f - 0.05f
        val sat = gauss(sqrt((dx - sx) * (dx - sx) + (dy - sy) * (dy - sy)), 0.04f)
        if (r > 0.94f) return maxOf(b, sat)
        val z = sqrt((1f - r * r).coerceAtLeast(0f))
        val a = t * 0.42f
        val x1 = dx * cos(a) + z * sin(a)
        val z1 = -dx * sin(a) + z * cos(a)
        val tilt = 0.42f
        val y1 = dy * cos(tilt) - z1 * sin(tilt)
        val z2 = dy * sin(tilt) + z1 * cos(tilt)
        val lat = asin(y1.coerceIn(-1f, 1f))
        val lon = atan2(x1, z2)
        val land = sin(lon * 2.1f + 0.4f) * cos(lat * 2.6f) + 0.65f * sin(lon * 3.4f - lat * 2.2f + 0.7f) + 0.45f * cos(lat * 4.1f + lon * 1.2f)
        b = if (land > 0.12f) 0.66f + 0.2f * sin(lon * 9f + lat * 7f) else 0.12f + 0.08f * sin((lon + lat) * 6f)
        val grid = min(abs(sin(lat * 9f)), abs(sin(lon * 12f)))
        if (grid < 0.09f) b = maxOf(b, 0.34f)
        b += 0.36f * gauss(r - 0.90f, 0.07f)
        val nucleus = gauss(r, 0.085f) * (0.58f + 0.42f * sin(t * 4.2f))
        b = maxOf(b, nucleus * 0.85f)
        return sat(maxOf(b, sat))
    }

    fun vault(u: Float, v: Float, t: Float): Float {
        var b = 0f
        val r = sqrt(u * u + v * v)
        if (abs(r - 0.88f) < 0.016f) {
            val ang = atan2(v, u)
            val sweep = t * 1.5f
            val diff = abs(atan2(sin(ang - sweep), cos(ang - sweep)))
            b = 0.30f + 0.70f * gauss(diff, 0.5f)
        }
        val su = u; val sv = v + 0.10f
        val sr = sqrt(su * su + sv * sv)
        if (v < -0.06f && abs(sr - 0.33f) < 0.055f) {
            b = maxOf(b, 0.72f + 0.22f * sin(atan2(sv, su) * 18f))
        }
        if (v > -0.10f && v < 0.10f && abs(abs(u) - 0.33f) < 0.05f) b = maxOf(b, 0.82f)
        val qx = abs(u) - 0.56f + 0.12f
        val qy = abs(v - 0.40f) - 0.36f + 0.12f
        val sd = sqrt(maxOf(qx, 0f) * maxOf(qx, 0f) + maxOf(qy, 0f) * maxOf(qy, 0f)) + min(maxOf(qx, qy), 0f) - 0.12f
        if (sd < 0f) {
            if (sd > -0.04f) b = maxOf(b, 0.9f)
            else {
                val kr = sqrt(u * u + (v - 0.36f) * (v - 0.36f))
                val hole = kr < 0.10f || (abs(u) < 0.045f && v > 0.36f && v < 0.60f)
                if (hole) b = 0f
                else {
                    val edge = abs(kr - 0.10f) < 0.03f || (v > 0.36f && v < 0.61f && abs(abs(u) - 0.045f) < 0.022f)
                    if (edge) b = maxOf(b, 0.95f)
                    else {
                        b = maxOf(b, if (abs(sin((u + v) * 20f)) < 0.2f) 0.40f else 0.13f)
                        val line = 0.10f + 0.60f * fract(t * 0.22f)
                        if (abs(v - line) < 0.014f) b = maxOf(b, 0.72f)
                    }
                }
            }
        }
        return sat(b)
    }

    fun chip(u: Float, v: Float, t: Float): Float {
        var b = 0f
        val au = abs(u); val av = abs(v)
        for (k in -2..2) {
            val o = k * 0.14f
            if (abs(v - o) < 0.024f && au > 0.46f && au < 0.62f) b = maxOf(b, 0.86f)
            if (abs(u - o) < 0.024f && av > 0.46f && av < 0.62f) b = maxOf(b, 0.86f)
            if (abs(v - o) < 0.012f && au > 0.62f && au < 1.05f) {
                val ph = fract((au - 0.62f) * 2.6f - t * 1.1f + k * 0.17f)
                b = maxOf(b, 0.22f + if (ph < 0.32f) 0.6f else 0f)
            }
            if (abs(u - o) < 0.012f && av > 0.62f && av < 1.05f) {
                val ph = fract((av - 0.62f) * 2.6f - t * 1.1f + k * 0.17f)
                b = maxOf(b, 0.22f + if (ph < 0.32f) 0.6f else 0f)
            }
        }
        val qx = au - 0.42f + 0.07f; val qy = av - 0.42f + 0.07f
        val sd = sqrt(maxOf(qx, 0f) * maxOf(qx, 0f) + maxOf(qy, 0f) * maxOf(qy, 0f)) + min(maxOf(qx, qy), 0f) - 0.07f
        if (sd < 0f) {
            if (sd > -0.04f) b = maxOf(b, 0.95f)
            else if (au < 0.26f && av < 0.26f) {
                if (abs(au - 0.25f) < 0.02f || abs(av - 0.25f) < 0.02f) b = maxOf(b, 0.5f)
                val diamond = abs(au + av - 0.20f)
                if (diamond < 0.024f) b = maxOf(b, 0.92f)
                val nuc = gauss(sqrt(u * u + v * v), 0.07f) * (0.6f + 0.4f * sin(t * 5f))
                b = maxOf(b, nuc)
                if ((abs(u) < 0.014f || abs(v) < 0.014f) && au + av > 0.07f && au + av < 0.19f) b = maxOf(b, 0.55f)
            } else {
                val traces = if (abs(u) > 0.27f && abs(v) < 0.27f && abs(sin(v * 38f)) < 0.35f) 0.30f else 0f
                b = maxOf(b, maxOf(0.10f, traces))
            }
        }
        return sat(b)
    }

    fun wave(u: Float, v: Float, t: Float): Float {
        var b = 0f
        for (i in 0 until 3) {
            val phase = i * 1.35f
            val amp = 0.16f + 0.06f * i
            val yc = -0.34f + i * 0.34f + amp * sin(u * 2.3f + t * (1.2f + 0.25f * i) + phase) * (0.55f + 0.45f * cos(u * 1.1f - t * 0.5f + i))
            val band = gauss(v - yc, 0.085f) * (0.52f + 0.48f * sin(u * 3.1f + t * 1.4f + i * 1.7f))
            b = maxOf(b, band * gauss(u, 0.72f) * (0.72f + 0.28f * abs(sin(u * 13f + t * 2.6f + i))))
        }
        val echo = gauss(v - 0.86f + 0.06f * sin(u * 4f - t * 1.2f), 0.035f) * 0.35f * gauss(u, 0.8f)
        return sat(maxOf(b, echo))
    }
}

@Composable
internal fun OnboardingScreen(vm: ChatStore) {
    val palette = LocalPalette.current
    val motion = remember { ValueAnimator.areAnimatorsEnabled() }
    var act by rememberSaveable { mutableStateOf(0) }
    val total = 5
    val next = { if (act < total - 1) act++ }
    val prev = { if (act > 0) act-- }
    val assemble = remember { Animatable(0f) }
    LaunchedEffect(act, motion) {
        if (act == 4) {
            assemble.snapTo(0f)
            if (motion) assemble.animateTo(1f, tween(1500, easing = FastOutSlowInEasing)) else assemble.snapTo(1f)
        }
    }
    BackHandler(enabled = act > 0) { prev() }

    val enter = if (motion) tween<Float>(520, easing = FastOutSlowInEasing) else tween(0)
    val exit = if (motion) tween<Float>(300) else tween(0)
    val slideEnter = if (motion) tween<IntOffset>(520, easing = FastOutSlowInEasing) else tween(0)
    val slideExit = if (motion) tween<IntOffset>(300) else tween(0)
    Box(
        Modifier.fillMaxSize().background(palette.bg).pointerInput(act) {
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = { if (total < -90f) next() else if (total > 90f) prev() },
                onHorizontalDrag = { _, dragAmount -> total += dragAmount },
            )
        },
    ) {
        AnimatedContent(
            targetState = act,
            transitionSpec = {
                val forward = targetState > initialState
                (fadeIn(enter) + slideInHorizontally(slideEnter) { if (forward) it / 9 else -it / 9 }) togetherWith
                    (fadeOut(exit) + slideOutHorizontally(slideExit) { if (forward) -it / 12 else it / 12 })
            },
            label = "onboarding act",
            modifier = Modifier.fillMaxSize(),
        ) { current ->
            when (current) {
                0 -> AsciiActScene(ActScenes::globe, palette, Modifier.fillMaxSize())
                1 -> AsciiActScene(ActScenes::vault, palette, Modifier.fillMaxSize())
                2 -> AsciiActScene(ActScenes::chip, palette, Modifier.fillMaxSize())
                3 -> AsciiActScene(ActScenes::wave, palette, Modifier.fillMaxSize())
                else -> DaemonScene(Modifier.fillMaxSize(), palette, active = true, interactive = true, assemble = assemble.value)
            }
        }

        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.56f)
                .background(Brush.verticalGradient(listOf(Color.Transparent, palette.bg.copy(alpha = .86f), palette.bg))),
        )

        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0 until total) {
                        val on = i == act
                        Box(
                            Modifier.height(4.dp).width(if (on) 22.dp else 10.dp).clip(RoundedCornerShape(2.dp))
                                .background(if (on) palette.accent else palette.border.copy(alpha = .7f)),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "Skip", color = palette.muted, fontFamily = Mono, fontSize = 11.sp, letterSpacing = .8.sp,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { vm.finishOnboarding() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp)) {
                Text(ACT_KICKERS[act], color = palette.accent, fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.6.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    ACT_TITLES[act], color = palette.text, fontSize = 35.sp, fontWeight = FontWeight.SemiBold,
                    lineHeight = 37.sp, letterSpacing = (-1.4).sp,
                )
                Spacer(Modifier.height(10.dp))
                Text(ACT_BODIES[act], color = palette.muted, fontSize = 13.5.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(18.dp))
                if (act == 4) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeChoice("Ocean Dark", !palette.light, palette, Modifier.weight(1f)) { vm.selectTheme(AppTheme.OCEAN) }
                        ThemeChoice("Bitmap Light", palette.light, palette, Modifier.weight(1f)) { vm.selectTheme(AppTheme.BITMAP) }
                    }
                    Spacer(Modifier.height(10.dp))
                    PrimaryPill("Enter Dæmon.Local  →", palette, Modifier.fillMaxWidth()) { vm.finishOnboarding() }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${act + 1} / $total", color = palette.muted, fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.sp)
                        Spacer(Modifier.weight(1f))
                        if (act > 0) {
                            GhostPill("Back", palette) { prev() }
                            Spacer(Modifier.width(8.dp))
                        }
                        PrimaryPill(if (act == 3) "One last thing  →" else "Next  →", palette) { next() }
                    }
                }
            }
        }
    }
}

@Composable
private fun AsciiActScene(sampler: (Float, Float, Float) -> Float, palette: Palette, modifier: Modifier) {
    val animated = remember { ValueAnimator.areAnimatorsEnabled() }
    val time = rememberSceneTime(animated)
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.MONOSPACE
        }
    }
    val ripples = remember { mutableStateListOf<Ripple>() }
    LaunchedEffect(ripples.isNotEmpty()) {
        while (ripples.isNotEmpty()) {
            withFrameNanos { }
            val now = SystemClock.uptimeMillis()
            ripples.removeAll { now - it.start > 1600L }
        }
    }
    Canvas(
        modifier.pointerInput(Unit) {
            detectTapGestures { pos ->
                val now = SystemClock.uptimeMillis()
                ripples.add(Ripple(pos.x, pos.y, now))
                if (ripples.size > 6) ripples.removeAt(0)
            }
        },
    ) {
        val t = time.value
        val w = size.width; val h = size.height
        val cx = w * .5f; val cy = h * .40f
        val radiusUnit = min(w * .34f, h * .27f)
        val cols = 52
        val cellW = w / cols
        val cellH = cellW * 1.72f
        val rows = ceil(h / cellH).toInt()
        val ink = palette.sceneInk
        val light = palette.light
        val native = drawContext.canvas.nativeCanvas
        paint.textSize = cellW * 1.18f
        val now = SystemClock.uptimeMillis()
        val hitRadius = cellW * 1.7f
        for (r in 0 until rows) {
            val py = (r + .5f) * cellH
            val v = (py - cy) / radiusUnit
            if (v < -1.5f || v > 1.5f) continue
            for (c in 0 until cols) {
                val px = (c + .5f) * cellW
                val u = (px - cx) / radiusUnit
                if (u < -1.65f || u > 1.65f) continue
                var b = sampler(u, v, t)
                for (rp in ripples) {
                    val age = ((now - rp.start) / 1600f).coerceIn(0f, 1f)
                    val dx = px - rp.x; val dy = py - rp.y
                    val dist = sqrt(dx * dx + dy * dy)
                    val band = abs(dist - age * radiusUnit * 2.4f)
                    if (band < hitRadius) b += (1f - age) * (1f - band / hitRadius) * .9f
                }
                b = b.coerceIn(0f, 1f)
                if (b < 0.045f) continue
                if (light) {
                    val th = BAYER[(r and 3) * 4 + (c and 3)]
                    val lv = ((b - th * .82f) / (1f - th * .82f)).coerceIn(0f, 1f)
                    if (lv < .07f) continue
                    drawCircle(ink.copy(alpha = .16f + .84f * lv), cellW * .50f * sqrt(lv), Offset(px, py))
                } else {
                    val idx = (b * (RAMP.length - 1)).toInt().coerceIn(0, RAMP.length - 1)
                    val ch = RAMP_CHARS[idx]
                    if (ch == " ") continue
                    paint.color = (when {
                        b > .62f -> palette.accent
                        b > .32f -> palette.accentAlt
                        else -> palette.muted
                    }).toArgb()
                    paint.alpha = ((.35f + .65f * b) * 255).toInt().coerceIn(0, 255)
                    native.drawText(ch, px, py + cellW * .36f, paint)
                }
            }
        }
    }
}

@Composable
private fun ThemeChoice(label: String, selected: Boolean, palette: Palette, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(14.dp))
            .background(if (selected) palette.accent.copy(alpha = .16f) else palette.surface.copy(alpha = .7f))
            .border(1.dp, if (selected) palette.accent else palette.border.copy(alpha = .7f), RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).background(if (selected) palette.accent else palette.border, CircleShape))
        Text(label, color = if (selected) palette.text else palette.muted, fontSize = 12.5.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun PrimaryPill(label: String, palette: Palette, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(18.dp)).background(Brush.horizontalGradient(listOf(palette.accent, palette.accentAlt)))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = palette.onAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = .2.sp)
    }
}

@Composable
private fun GhostPill(label: String, palette: Palette, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(18.dp)).border(1.dp, palette.border, RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
