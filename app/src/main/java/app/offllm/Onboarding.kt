package app.offllm

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ACT_KICKERS = listOf(
    "On device",
    "Private by design",
    "No servers",
    "Watch it think",
    "Ready when you are",
)
private val ACT_TITLES = listOf(
    "A mind that lives\nin your pocket.",
    "Private by design.",
    "Answers without\na server.",
    "Thinking, in the open.",
    "Meet your local dæmon.",
)
private val ACT_BODIES = listOf(
    "Your phone does the thinking. Offline by default, cited answers from your own PDFs, and HTTPS-only when you enable Online mode.",
    "Dæmon.Local has no telemetry or hidden uploads. Your chats, vault docs, and models stay in private storage on this phone; Online mode and pinned downloads use HTTPS only.",
    "The inference engine travels with you. Airplane mode is not a limitation: it is the point.",
    "Reasoning models think in the open. Watch the steps stream live, or switch to Fast mode for quick document lookups.",
    "Import a GGUF model, drop your PDFs into Vault, and start. Choose the look you want: you can switch it any time.",
)

@Composable
internal fun OnboardingScreen(vm: ChatStore) {
    val palette = LocalPalette.current
    val motion = remember { ValueAnimator.areAnimatorsEnabled() }
    var act by rememberSaveable { mutableStateOf(0) }
    val total = 5
    val next = { if (act < total - 1) act++ }
    val prev = { if (act > 0) act-- }
    BackHandler(enabled = act > 0) { prev() }

    val enter = tween<Float>(if (motion) 420 else 0, easing = FastOutSlowInEasing)
    val exit = tween<Float>(if (motion) 240 else 0)
    val slideEnter = tween<IntOffset>(if (motion) 420 else 0, easing = FastOutSlowInEasing)
    val slideExit = tween<IntOffset>(if (motion) 240 else 0)

    Box(
        Modifier.fillMaxSize().background(palette.bg).pointerInput(act) {
            var totalDrag = 0f
            detectHorizontalDragGestures(
                onDragStart = { totalDrag = 0f },
                onDragEnd = { if (totalDrag < -90f) next() else if (totalDrag > 90f) prev() },
                onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
            )
        },
    ) {
        DaemonScene(
            Modifier.matchParentSize(), palette, active = true, interactive = true,
            roamTop = 90.dp, roamBottom = 320.dp,
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.64f)
                .background(Brush.verticalGradient(listOf(Color.Transparent, palette.bg.copy(alpha = .9f), palette.bg))),
        )

        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0 until total) {
                        val on = i == act
                        Box(
                            Modifier.height(4.dp).width(if (on) 24.dp else 8.dp).clip(CircleShape)
                                .background(if (on) palette.tint else palette.border.copy(alpha = .7f)),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "Skip", color = palette.muted, fontSize = 13.5.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { vm.finishOnboarding() }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            AnimatedContent(
                targetState = act,
                transitionSpec = {
                    val forward = targetState > initialState
                    (fadeIn(enter) + slideInHorizontally(slideEnter) { if (forward) it / 8 else -it / 8 }) togetherWith
                        (fadeOut(exit) + slideOutHorizontally(slideExit) { if (forward) -it / 10 else it / 10 })
                },
                label = "onboarding act",
            ) { current ->
                val headingShadow = Shadow(palette.bg.copy(alpha = .62f), Offset(0f, 2f), 12f)
                val bodyShadow = Shadow(palette.bg.copy(alpha = .52f), Offset(0f, 1f), 7f)
                Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                    KickerFlag(ACT_KICKERS[current], palette, accent = true)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        ACT_TITLES[current], color = palette.text, fontFamily = Serif, fontSize = 38.sp,
                        fontWeight = FontWeight.Normal, lineHeight = 42.sp, letterSpacing = (-0.5).sp,
                        style = LocalTextStyle.current.copy(shadow = headingShadow),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        ACT_BODIES[current], color = palette.muted, fontSize = 14.5.sp, lineHeight = 22.sp,
                        style = LocalTextStyle.current.copy(shadow = bodyShadow),
                    )
                    Spacer(Modifier.height(22.dp))
                    if (current == 4) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ThemeChoice("Light", palette.light, palette, Modifier.weight(1f)) { vm.selectTheme(AppTheme.BITMAP) }
                            ThemeChoice("Dark", !palette.light, palette, Modifier.weight(1f)) { vm.selectTheme(AppTheme.OCEAN) }
                        }
                        Spacer(Modifier.height(12.dp))
                        PrimaryPill("Enter Dæmon.Local", palette, Modifier.fillMaxWidth()) { vm.finishOnboarding() }
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${current + 1} of $total", color = palette.muted, fontSize = 12.5.sp)
                            Spacer(Modifier.weight(1f))
                            if (current > 0) {
                                GhostPill("Back", palette) { prev() }
                                Spacer(Modifier.width(10.dp))
                            }
                            PrimaryPill(if (current == 3) "Almost there" else "Continue", palette) { next() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeChoice(label: String, selected: Boolean, palette: Palette, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(SmallCardShape)
            .background(if (selected) palette.raised else palette.surface.copy(alpha = .76f))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(20.dp).clip(CircleShape)
                .background(if (selected) palette.tint else palette.raised.copy(alpha = .7f)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Text("✓", color = palette.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = 14.sp)
        }
        Text(
            label, color = if (selected) palette.text else palette.muted, fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun PrimaryPill(label: String, palette: Palette, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(CircleShape).background(palette.accent)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 24.dp, vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = palette.onAccent, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .1.sp)
    }
}

@Composable
private fun GhostPill(label: String, palette: Palette, onClick: () -> Unit) {
    Box(
        Modifier.clip(CircleShape).background(palette.raised.copy(alpha = .7f))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
