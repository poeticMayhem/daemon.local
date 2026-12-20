package app.offllm

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
internal fun OffChat(vm: ChatStore) {
    val motion = remember { ValueAnimator.areAnimatorsEnabled() }
    Crossfade(
        targetState = vm.showOnboarding,
        animationSpec = tween(if (motion) 560 else 0, easing = FastOutSlowInEasing),
        label = "onboarding handoff",
    ) { onboarding ->
        if (onboarding) OnboardingScreen(vm) else ChatScreen(vm)
    }
}

@Composable
internal fun ChatScreen(vm: ChatStore) {
    val palette = LocalPalette.current
    val motion = remember { ValueAnimator.areAnimatorsEnabled() }
    var sheet by rememberSaveable { mutableStateOf(false) }
    var personasSheet by rememberSaveable { mutableStateOf(false) }
    var notesSheet by rememberSaveable { mutableStateOf(false) }
    var vaultSheet by rememberSaveable { mutableStateOf(false) }
    var sidebar by rememberSaveable { mutableStateOf(false) }
    var about by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var clear by rememberSaveable { mutableStateOf(false) }
    val draft = vm.draftFor(vm.activeId)
    val live by vm.live.collectAsState()
    val focus = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val view = LocalView.current
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri -> if (uri != null) vm.imported(uri) }
    val openFile = { picker.launch(arrayOf("*/*")) }
    var exportText by remember { mutableStateOf("") }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null) {
            val ok = runCatching {
                val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("Could not open the file.")
                out.use { it.write(exportText.toByteArray(Charsets.UTF_8)) }
            }.isSuccess
            Toast.makeText(context, if (ok) "Exported as Markdown" else "Export failed — try another folder", Toast.LENGTH_SHORT).show()
        }
    }
    val startExport: (String, String) -> Unit = { text, name ->
        exportText = text
        runCatching { exportLauncher.launch(name) }.onFailure {
            Toast.makeText(context, "No file picker available for export", Toast.LENGTH_SHORT).show()
        }
    }
    val chatState = rememberLazyListState()
    val active = vm.current
    val busy = vm.busy
    val messages = vm.messages
    val plan = vm.plan
    val visibleCount = messages.size + if (vm.isGenerating) 1 else 0
    val overlays = sheet || personasSheet || notesSheet || vaultSheet || sidebar || about || settings
    val dimTarget = when {
        overlays -> 0.40f
        visibleCount == 0 -> 1f
        else -> 0.26f
    }
    val sceneDim by animateFloatAsState(dimTarget, tween(if (motion) 480 else 0, easing = FastOutSlowInEasing), label = "scene dim")
    val submit = { if (vm.send(draft)) { focus.clearFocus() } }
    val motionMs = { ms: Int -> if (motion) ms else 0 }

    DisposableEffect(vm.isGenerating) {
        view.keepScreenOn = vm.isGenerating
        onDispose { view.keepScreenOn = false }
    }

    BackHandler(enabled = sidebar) { sidebar = false }

    LaunchedEffect(visibleCount, live.text.length / 48) {
        if (visibleCount > 0) {
            val last = chatState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (last >= visibleCount - 2) {
                chatState.scrollToItem(visibleCount - 1)
                val info = chatState.layoutInfo
                val end = info.visibleItemsInfo.lastOrNull()
                if (end != null && end.index == visibleCount - 1) {
                    val spill = end.offset + end.size - info.viewportEndOffset
                    if (spill > 0) chatState.scrollBy(spill.toFloat())
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(palette.bg)) {
        val panelWidth = minOf(maxWidth * .86f, 340.dp)
        DaemonScene(
            modifier = Modifier.matchParentSize(),
            palette = palette,
            active = true,
            dim = sceneDim,
            generating = vm.isGenerating,
            interactive = !overlays,
        )

        Column(
            Modifier.widthIn(max = 670.dp).fillMaxSize().align(Alignment.TopCenter)
                .safeDrawingPadding().imePadding().padding(horizontal = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton("≡", "Open chats and settings", palette) { focus.clearFocus(); sidebar = true }
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text("Dæmon.Local", color = palette.text, fontSize = 21.sp, letterSpacing = (-0.8).sp, fontWeight = FontWeight.Bold, lineHeight = 22.sp)
                    Text("LOCAL MODEL RUNNER", color = palette.muted, fontFamily = Mono, fontSize = 7.5.sp, letterSpacing = 1.35.sp)
                }
                GlassIconButton("＋", "New chat", palette, enabled = !vm.isGenerating && busy == null) {
                    focus.clearFocus(); vm.newChat()
                }
            }

            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(palette.glass)
                    .border(1.dp, palette.border.copy(alpha = .65f), RoundedCornerShape(18.dp))
                    .clickable(role = Role.Button) { focus.clearFocus(); sheet = true }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(31.dp).background(palette.accent.copy(alpha = .14f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    Mark(Modifier.size(20.dp), palette.accent)
                }
                Spacer(Modifier.width(10.dp))
                Crossfade(active, modifier = Modifier.weight(1f), animationSpec = tween(220), label = "model status") { selected ->
                    Column {
                        Text(selected?.label ?: "Set up a model", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (selected == null) "Import a GGUF to get started" else "GGUF  /  CPU  /  ${shortContext(vm.effectiveContext)} CONTEXT",
                            color = palette.muted, fontFamily = Mono, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text("Models  ›", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }

            if (active != null) ContextRail(vm.contextSnapshot, vm.effectiveContext, palette) { focus.clearFocus(); sheet = true }

            AnimatedVisibility(busy != null) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    SignalDots(Modifier.size(width = 24.dp, height = 14.dp), palette)
                    Text(busy ?: "", color = palette.accent, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val problem = vm.error
            AnimatedVisibility(problem != null) {
                ErrorCard(problem ?: "", palette) { vm.clearError() }
            }

            if (visibleCount == 0) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Bottom) {
                    item {
                        FirstRun(
                            ready = active != null, free = busy == null, plan = plan, palette = palette,
                            onSetup = { focus.clearFocus(); sheet = true }, onPick = { vm.updateDraft(it) },
                        )
                    }
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(), state = chatState,
                    contentPadding = PaddingValues(top = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    itemsIndexed(messages, key = { idx, _ -> "${vm.activeId}-$idx" }) { idx, item ->
                        val last = idx == messages.lastIndex
                        Message(
                            entry = item, streaming = false, palette = palette,
                            onCopy = { text -> clipboard.setText(AnnotatedString(text)) },
                            onShare = { text -> shareText(context, text) },
                            onRegenerate = if (last && item.role == "assistant" && !vm.isGenerating && busy == null) ({ vm.regenerate() }) else null,
                        )
                    }
                    if (vm.isGenerating) {
                        item(key = "${vm.activeId}-streaming") {
                            Message(Entry("assistant", live.text), true, palette, onCopy = {})
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                PersonaPill(vm.persona, palette) { focus.clearFocus(); personasSheet = true }
                Spacer(Modifier.width(7.dp))
                VaultPill(vm.documents.size, palette) { focus.clearFocus(); vaultSheet = true }
                Spacer(Modifier.weight(1f))
                if (vm.firstMs != null || vm.speed != null) {
                    val rate = vm.speed?.let { "$it tok/s" }
                    val first = vm.firstMs?.let { "${it} ms to first token" }
                    Text(
                        listOfNotNull(rate, first).joinToString("  ·  "), color = palette.muted, fontFamily = Mono,
                        fontSize = 8.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }

            val actionEnabled = if (vm.isGenerating) !vm.stopping else busy == null && (active == null || draft.isNotBlank())
            val action: () -> Unit = {
                if (vm.isGenerating) vm.stop()
                else if (active == null) { focus.clearFocus(); sheet = true }
                else submit()
            }
            val actionLabel = if (vm.isGenerating) "Stop generation" else if (active == null) "Choose model" else "Send prompt"
            Composer(
                draft = draft, onDraft = { vm.updateDraft(it) },
                textEnabled = !vm.isGenerating && active != null && busy == null,
                placeholder = if (active == null) "Import a model to start" else "Ask ${vm.persona.name}…",
                generating = vm.isGenerating, actionEnabled = actionEnabled, actionLabel = actionLabel,
                onAction = action, palette = palette,
            )

            Text(
                "NO ACCOUNT   /   NO CLOUD   /   JUST YOUR PHONE", fontSize = 8.sp, letterSpacing = 1.sp,
                fontFamily = Mono, color = palette.muted,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 9.dp),
            )
        }

        AnimatedVisibility(
            visible = sidebar,
            enter = fadeIn(tween(motionMs(220))),
            exit = fadeOut(tween(motionMs(200))),
        ) {
            Box(
                Modifier.matchParentSize().background(palette.scrim)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { sidebar = false },
            )
        }
        AnimatedVisibility(
            visible = sidebar,
            enter = slideInHorizontally(tween(motionMs(320), easing = FastOutSlowInEasing)) { -it } + fadeIn(tween(motionMs(180))),
            exit = slideOutHorizontally(tween(motionMs(240))) { -it } + fadeOut(tween(motionMs(160))),
        ) {
            SidebarPanel(
                vm = vm, width = panelWidth,
                onClose = { sidebar = false },
                onModels = { sidebar = false; sheet = true },
                onPersonas = { sidebar = false; personasSheet = true },
                onVault = { sidebar = false; vaultSheet = true },
                onNotes = { sidebar = false; notesSheet = true },
                onExport = {
                    sidebar = false
                    val chat = vm.chats.firstOrNull { it.id == vm.activeId }
                    if (chat != null && chat.messages.isNotEmpty()) {
                        val now = System.currentTimeMillis()
                        startExport(ChatExport.chatMarkdown(chat, vm.persona, now), ChatExport.fileName(chat.title, now))
                    }
                },
                onExportAll = {
                    sidebar = false
                    val now = System.currentTimeMillis()
                    if (vm.chats.any { it.messages.isNotEmpty() } || vm.notes.isNotEmpty()) {
                        startExport(ChatExport.allMarkdown(vm.chats, vm.notes, vm.persona, now), ChatExport.backupFileName(now))
                    }
                },
                onSettings = { sidebar = false; settings = true },
                onReplay = { sidebar = false; vm.replayOnboarding() },
                onAbout = { sidebar = false; about = true },
            )
        }
    }

    if (sheet) ModelsSheet(vm, onClose = { sheet = false }, onPick = openFile, palette = palette)
    if (personasSheet) PersonasSheet(vm, onClose = { personasSheet = false }, palette = palette)
    if (notesSheet) NotesSheet(vm, onClose = { notesSheet = false }, palette = palette) { text, name -> startExport(text, name) }
    if (vaultSheet) VaultSheet(vm, onClose = { vaultSheet = false }, palette = palette)
    if (about) AboutDialog(onClose = { about = false }, palette = palette)
    if (settings) SettingsSheet(vm, onClose = { settings = false }, palette = palette)
    if (clear) {
        ClearChatDialog(
            palette = palette,
            onConfirm = { vm.clearChat(); clear = false },
            onDismiss = { clear = false },
        )
    }
}

@Composable
private fun ClearChatDialog(palette: Palette, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
        title = { Text("Clear this conversation?") },
        text = { Text("Messages in this chat are removed. Your other chats and imported models stay on the phone.") },
        confirmButton = { TextButton(onClick = onConfirm, colors = ButtonDefaults.textButtonColors(contentColor = palette.accent)) { Text("Clear chat") } },
        dismissButton = { TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)) { Text("Keep it") } },
    )
}

@Composable
internal fun Mark(modifier: Modifier = Modifier, tone: Color = Color.Black) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        for (x in listOf(.10f, .40f)) {
            val p = Path().apply {
                moveTo(w * x, h * .78f); lineTo(w * (x + .32f), h * .24f); lineTo(w * (x + .48f), h * .24f)
                lineTo(w * (x + .16f), h * .78f); close()
            }
            drawPath(p, tone)
        }
    }
}

@Composable
internal fun KickerFlag(text: String, palette: Palette, modifier: Modifier = Modifier, accent: Boolean = false, tone: Color = if (accent) palette.accent else palette.muted) {
    Row(
        modifier.clip(CircleShape).background(tone.copy(alpha = .10f)).border(1.dp, tone.copy(alpha = .22f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(5.dp).background(tone, CircleShape))
        Text(text, color = tone, fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.1.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun GlassIconButton(glyph: String, description: String, palette: Palette, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(15.dp)
    Box(
        Modifier.size(42.dp).clip(shape).background(palette.glass).border(1.dp, palette.border.copy(alpha = .65f), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            glyph, color = if (enabled) palette.text else palette.muted.copy(alpha = .5f),
            fontSize = if (glyph == "＋") 21.sp else 19.sp, fontWeight = FontWeight.Medium, lineHeight = 23.sp,
        )
    }
}

@Composable
internal fun ErrorCard(message: String, palette: Palette, onDismiss: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 7.dp).clip(RoundedCornerShape(14.dp))
            .background(palette.warn.copy(alpha = .12f)).border(1.dp, palette.warn.copy(alpha = .35f), RoundedCornerShape(14.dp))
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, Modifier.weight(1f), color = palette.warn, fontSize = 12.sp, lineHeight = 16.sp)
        TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = palette.warn)) {
            Text("Dismiss", fontSize = 11.sp)
        }
    }
}

@Composable
internal fun ContextRail(snapshot: ContextSnapshot?, capacity: Int, palette: Palette, open: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = open)
                .padding(horizontal = 5.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val caption = if (snapshot == null) "${shortContext(capacity)} window  ·  no runs yet"
            else "${snapshot.tokens} / ${snapshot.limit} prompt tokens  ·  ${snapshot.reserve} reserved"
            Text(caption, color = palette.muted, fontFamily = Mono, fontSize = 9.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (snapshot != null && snapshot.dropped > 0) Text("${snapshot.dropped} skipped", color = palette.warn, fontFamily = Mono, fontSize = 9.sp)
            else Text("Context ›", color = palette.accent, fontFamily = Mono, fontSize = 9.sp)
        }
        if (snapshot != null) {
            val usage = (snapshot.tokens.toFloat() / snapshot.limit.coerceAtLeast(1)).coerceIn(0f, 1f)
            Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(22) { i ->
                    Box(Modifier.weight(1f).height(2.dp).background(if ((i + 1) / 22f <= usage) palette.accent else palette.border.copy(alpha = .65f), CircleShape))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FirstRun(ready: Boolean, free: Boolean, plan: SetupPlan, onSetup: () -> Unit, onPick: (String) -> Unit, palette: Palette) {
    Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 34.dp, bottom = 14.dp), horizontalAlignment = Alignment.Start) {
        KickerFlag(if (ready) "LOCAL SESSION / READY" else "LOCAL SESSION / 00", palette, accent = true)
        Spacer(Modifier.height(12.dp))
        Text(
            if (ready) "Your move." else "No signal.\nStill thinking.", color = palette.text, fontSize = 38.sp,
            fontWeight = FontWeight.SemiBold, lineHeight = 39.sp, letterSpacing = (-1.7).sp,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            if (ready) "The model is loaded on this device. Nothing you type leaves your phone."
            else "Load a GGUF. The conversation stays here — even in airplane mode.",
            color = palette.muted, fontSize = 13.5.sp, lineHeight = 20.sp,
        )
        Spacer(Modifier.height(16.dp))
        if (!ready) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(palette.glass)
                    .border(1.dp, palette.border.copy(alpha = .65f), RoundedCornerShape(18.dp))
                    .clickable(enabled = free, role = Role.Button, onClick = onSetup)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Set up a model", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("Import a GGUF from this phone", color = palette.muted, fontSize = 11.5.sp)
                }
                Text("↗", color = palette.accent, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(9.dp))
            val rec = plan.recommended
            if (plan.canRunModels && rec != null) {
                val v = rec.verification
                val detail = buildString {
                    append(rec.candidate.name).append(" · ").append(shortContext(rec.context)).append(" context")
                    if (v != null && rec.verdict == Verdict.PASS) append(" · verified ").append(formatTps(v.decodeTps)).append(" tok/s")
                    else append(" · not yet verified")
                }
                Text(
                    detail, color = palette.accent, fontFamily = Mono, fontSize = 9.sp, lineHeight = 13.sp,
                    letterSpacing = .2.sp, modifier = Modifier.padding(start = 2.dp, bottom = 9.dp),
                )
            } else {
                Text(
                    plan.warnings.firstOrNull() ?: plan.summary, color = palette.warn, fontSize = 11.sp, lineHeight = 16.sp,
                    modifier = Modifier.padding(start = 2.dp, bottom = 9.dp, end = 8.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(6.dp).background(palette.accent, CircleShape))
                Text("No internet permission  ·  no account  ·  works without a model: notes, history, export", color = palette.muted, fontFamily = Mono, fontSize = 8.5.sp, letterSpacing = .2.sp)
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SuggestionPill("Explain an idea", palette) { onPick("Explain how a plane stays in the air in two sentences.") }
                SuggestionPill("Make a checklist", palette) { onPick("Make a short checklist for packing for a weekend trip.") }
                SuggestionPill("Plan my morning", palette) { onPick("Plan a focused two-hour morning routine with three concrete steps.") }
            }
        }
    }
}

@Composable
private fun SuggestionPill(label: String, palette: Palette, onClick: () -> Unit) {
    Text(
        label, color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(palette.glass)
            .border(1.dp, palette.border.copy(alpha = .65f), RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 13.dp, vertical = 9.dp),
    )
}

@Composable
private fun PersonaPill(persona: Persona, palette: Palette, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(palette.glass).border(1.dp, palette.border.copy(alpha = .6f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("✦", color = palette.accent, fontSize = 10.sp)
        Text(persona.name, color = palette.text, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        Text(String.format(Locale.US, "TEMP %.2f", persona.temperature), color = palette.muted, fontFamily = Mono, fontSize = 8.5.sp, letterSpacing = .4.sp)
    }
}

@Composable
private fun Composer(
    draft: String,
    onDraft: (String) -> Unit,
    textEnabled: Boolean,
    placeholder: String,
    generating: Boolean,
    actionEnabled: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    palette: Palette,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val lift by animateFloatAsState(
        if (focused) 1f else 0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), label = "composer focus",
    )
    val shape = RoundedCornerShape(26.dp)
    val actionBg: Brush = if (actionEnabled) Brush.linearGradient(listOf(palette.accent, palette.accentAlt)) else SolidColor(palette.raised)
    Box(
        Modifier.fillMaxWidth().padding(top = 2.dp).graphicsLayer {
            translationY = -3.dp.toPx() * lift
            scaleX = 1f + .012f * lift
            scaleY = 1f + .012f * lift
        }.shadow(elevation = 14.dp * lift, shape = shape, clip = false)
            .clip(shape).background(palette.glass)
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(
                        palette.accent.copy(alpha = .55f + .3f * lift), palette.border.copy(alpha = .55f),
                        palette.accentAlt.copy(alpha = .45f + .3f * lift),
                    ),
                ),
                shape,
            ).padding(6.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            TextField(
                draft, onDraft, Modifier.weight(1f), minLines = 1, maxLines = 5, enabled = textEnabled,
                placeholder = { Text(placeholder, fontSize = 14.sp, color = palette.muted) },
                textStyle = LocalTextStyle.current.copy(fontSize = 14.sp, color = palette.text, lineHeight = 20.sp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
                    cursorColor = palette.accent, focusedTextColor = palette.text, unfocusedTextColor = palette.text, disabledTextColor = palette.text,
                    focusedPlaceholderColor = palette.muted, unfocusedPlaceholderColor = palette.muted, disabledPlaceholderColor = palette.muted,
                ),
                interactionSource = interaction,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (actionEnabled && !generating) onAction() }),
            )
            Box(
                Modifier.padding(bottom = 4.dp, end = 2.dp).size(46.dp).clip(RoundedCornerShape(17.dp))
                    .background(actionBg).clickable(enabled = actionEnabled, role = Role.Button, onClick = onAction)
                    .semantics { contentDescription = actionLabel },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (generating) "■" else "↑", color = if (actionEnabled) palette.onAccent else palette.muted,
                    fontSize = if (generating) 15.sp else 22.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp,
                )
            }
        }
    }
}

@Composable
private fun ReasoningHeader(
    open: Boolean, thinking: Boolean, label: String, chars: Int, palette: Palette, onClick: () -> Unit,
) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(7.dp).rotate(45f).border(1.dp, palette.accent, RoundedCornerShape(1.dp))
                .background(if (open || thinking) palette.accent else Color.Transparent),
        )
        Text(label, color = palette.accent, fontFamily = Mono, fontSize = 10.sp, letterSpacing = .6.sp)
        if (chars > 0) Text("$chars chars", color = palette.muted, fontFamily = Mono, fontSize = 9.sp)
    }
}

@Composable
internal fun Message(entry: Entry, streaming: Boolean, palette: Palette, onCopy: (String) -> Unit, onShare: ((String) -> Unit)? = null, onRegenerate: (() -> Unit)? = null) {
    val user = entry.role == "user"
    val share = onShare
    val display = if (user) ChatRules.DisplayText(entry.text, null) else ChatRules.display(entry.text)
    val reason = display.reasoning
    val thinking = streaming && display.reasoningOpen
    var userToggled by remember { mutableStateOf(false) }
    var userOpen by remember { mutableStateOf(false) }
    val open = if (userToggled) userOpen else thinking
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1400); copied = false } }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (user) Alignment.End else Alignment.Start) {
        Row(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (!user) Box(Modifier.size(6.dp).background(if (streaming) palette.accent else palette.accent.copy(alpha = .55f), CircleShape))
            Text(if (user) "YOU" else "DÆMON.LOCAL", fontFamily = Mono, fontSize = 9.sp, letterSpacing = .9.sp, color = if (user) palette.muted else palette.accent)
            if (streaming) SignalDots(Modifier.size(width = 21.dp, height = 10.dp), palette)
        }
        if (user) {
            val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
            Column(Modifier.widthIn(max = 560.dp).clip(shape).background(palette.raised).border(1.dp, palette.border.copy(alpha = .55f), shape).padding(horizontal = 14.dp, vertical = 11.dp)) {
                Text(entry.text, color = palette.text, fontSize = 14.sp, lineHeight = 22.sp)
            }
        } else {
            val shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
            Column(Modifier.fillMaxWidth().clip(shape).background(palette.glass).border(1.dp, palette.border.copy(alpha = .55f), shape).padding(horizontal = 14.dp, vertical = 12.dp)) {
                if (reason != null) {
                    val label = when {
                        open -> "Hide thinking"
                        thinking -> "Thinking on device…"
                        reason.isBlank() -> "Thinking…"
                        else -> "Show thinking"
                    }
                    ReasoningHeader(open = open, thinking = thinking, label = label, chars = if (reason.isNotBlank()) reason.length else 0, palette = palette) {
                        userToggled = true; userOpen = !open
                    }
                    if (thinking && !open && reason.isNotBlank()) {
                        val preview = reason.trim().lines().lastOrNull { it.isNotBlank() } ?: reason
                        Row(Modifier.padding(top = 2.dp, bottom = 6.dp).height(IntrinsicSize.Min)) {
                            Box(Modifier.width(2.dp).fillMaxHeight().background(Brush.verticalGradient(listOf(palette.accent, palette.accent.copy(alpha = .12f))), RoundedCornerShape(1.dp)))
                            Spacer(Modifier.width(9.dp))
                            Text(preview.takeLast(200), color = palette.muted, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    AnimatedVisibility(
                        visible = open && reason.isNotBlank(),
                        enter = fadeIn(tween(160)) + expandVertically(tween(240)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(200)),
                    ) {
                        Row(Modifier.padding(bottom = 9.dp).height(IntrinsicSize.Min)) {
                            Box(Modifier.width(2.dp).fillMaxHeight().background(Brush.verticalGradient(listOf(palette.accent.copy(alpha = .8f), palette.accentAlt.copy(alpha = .25f))), RoundedCornerShape(1.dp)))
                            Spacer(Modifier.width(9.dp))
                            Text(reason, color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp)
                        }
                    }
                }
                val answer = display.answer
                if (answer.isNotBlank()) MarkdownView(answer, palette)
                if (!user && entry.citations.isNotEmpty() && !streaming) CitationSources(entry, palette)
                if (streaming && answer.isBlank() && reason == null) {
                    Text("Thinking on your device…", color = palette.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                }
                if (streaming) {
                    Text("▍", color = palette.accent, fontSize = 13.sp, lineHeight = 13.sp, modifier = Modifier.padding(top = 3.dp))
                }
                if (!streaming && reason != null && answer.isBlank()) {
                    Text("No final answer before generation stopped.", color = palette.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        if (!user && !streaming) {
            Row(Modifier.padding(top = 2.dp, start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionChip(if (copied) "Copied" else "Copy", palette) {
                    onCopy(ChatExport.answerWithSources(entry)); copied = true
                }
                if (share != null) {
                    ActionChip("Share", palette) { share(ChatExport.answerWithSources(entry)) }
                }
                if (onRegenerate != null) ActionChip("Regenerate", palette, onRegenerate)
            }
        }
    }
}

@Composable
private fun ActionChip(label: String, palette: Palette, onClick: () -> Unit) {
    Text(
        label, color = palette.muted, fontFamily = Mono, fontSize = 10.sp, letterSpacing = .3.sp,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

private fun shareText(context: Context, text: String) {
    val body = text.trim()
    if (body.isEmpty()) return
    runCatching {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
        context.startActivity(Intent.createChooser(send, "Share reply"))
    }
}

internal fun inlineMarkdown(raw: String, palette: Palette): AnnotatedString {
    val out = AnnotatedString.Builder()
    var i = 0
    while (i < raw.length) {
        when {
            raw.startsWith("**", i) || raw.startsWith("__", i) -> {
                val end = raw.indexOf(raw.substring(i, i + 2), i + 2)
                if (end > i + 2) {
                    out.pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = palette.text))
                    out.append(raw.substring(i + 2, end)); out.pop(); i = end + 2
                } else { out.append(raw[i]); i++ }
            }
            raw.startsWith("`", i) -> {
                val end = raw.indexOf('`', i + 1)
                if (end > i + 1) {
                    out.pushStyle(SpanStyle(fontFamily = Mono, background = palette.code, color = palette.accent))
                    out.append(" " + raw.substring(i + 1, end) + " "); out.pop(); i = end + 1
                } else { out.append(raw[i]); i++ }
            }
            raw[i] == '*' || raw[i] == '_' -> {
                val marker = raw[i]
                val end = raw.indexOf(marker, i + 1)
                if (end > i + 1) {
                    out.pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    out.append(raw.substring(i + 1, end)); out.pop(); i = end + 1
                } else { out.append(raw[i]); i++ }
            }
            raw.startsWith("[", i) -> {
                val close = raw.indexOf(']', i + 1)
                val openParen = if (close > 0 && close + 1 < raw.length && raw[close + 1] == '(') close + 1 else -1
                val end = if (openParen > 0) raw.indexOf(')', openParen) else -1
                if (close > i + 1 && end > openParen + 1) {
                    val label = raw.substring(i + 1, close)
                    val url = raw.substring(openParen + 1, end)
                    out.pushStringAnnotation("URL", url)
                    out.pushStyle(SpanStyle(color = palette.accentAlt, textDecoration = TextDecoration.Underline))
                    out.append(label); out.pop(); out.pop(); i = end + 1
                } else { out.append(raw[i]); i++ }
            }
            else -> { out.append(raw[i]); i++ }
        }
    }
    return out.toAnnotatedString()
}

@Composable
internal fun MarkdownView(source: String, palette: Palette) {
    val blocks = remember(source) { Markdown.parse(source) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Paragraph -> Text(inlineMarkdown(block.text, palette), color = palette.text, fontSize = 14.sp, lineHeight = 22.sp)
                is MdBlock.Heading -> Text(
                    inlineMarkdown(block.text, palette), color = palette.text,
                    fontSize = when (block.level) { 1 -> 19.sp; 2 -> 17.sp; 3 -> 15.sp; else -> 14.sp },
                    fontWeight = FontWeight.Bold, lineHeight = 24.sp,
                )
                is MdBlock.Code -> Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(palette.code)
                        .border(1.dp, palette.border.copy(alpha = .6f), RoundedCornerShape(12.dp))
                        .horizontalScroll(rememberScrollState()).padding(12.dp),
                ) {
                    Text(block.code, fontFamily = Mono, fontSize = 12.sp, lineHeight = 18.sp, color = palette.text, softWrap = false)
                }
                is MdBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    block.items.forEachIndexed { idx, item ->
                        Row {
                            Text(if (block.ordered) "${idx + 1}." else "•", color = palette.accent, fontSize = 13.sp, modifier = Modifier.width(22.dp))
                            Text(inlineMarkdown(item, palette), color = palette.text, fontSize = 14.sp, lineHeight = 21.sp)
                        }
                    }
                }
                is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(2.dp).fillMaxHeight().background(palette.accent.copy(alpha = .6f), RoundedCornerShape(1.dp)))
                    Spacer(Modifier.width(9.dp))
                    Text(inlineMarkdown(block.text, palette), color = palette.muted, fontSize = 13.5.sp, lineHeight = 20.sp)
                }
                MdBlock.Rule -> HorizontalDivider(color = palette.border.copy(alpha = .6f))
            }
        }
    }
}

internal fun timeAgo(ms: Long): String {
    if (ms <= 0L) return ""
    val d = System.currentTimeMillis() - ms
    return when {
        d < 60_000L -> "just now"
        d < 3_600_000L -> "${d / 60_000L}m ago"
        d < 86_400_000L -> "${d / 3_600_000L}h ago"
        d < 7 * 86_400_000L -> "${d / 86_400_000L}d ago"
        else -> SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(ms))
    }
}
