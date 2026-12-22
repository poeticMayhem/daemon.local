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
import androidx.compose.ui.graphics.Shadow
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
        overlays -> 0.25f
        visibleCount == 0 -> 0.14f
        else -> 0f
    }
    val sceneDim by animateFloatAsState(dimTarget, tween(if (motion) 480 else 0, easing = FastOutSlowInEasing), label = "scene dim")
    val submit = { if (vm.send(draft)) { focus.clearFocus() } }
    val motionMs = { ms: Int -> if (motion) ms else 0 }

    DisposableEffect(vm.isGenerating) {
        view.keepScreenOn = vm.isGenerating
        onDispose { view.keepScreenOn = false }
    }

    BackHandler(enabled = sidebar) { sidebar = false }

    LaunchedEffect(vm.activeId, messages.size) {
        if (visibleCount > 0) {
            chatState.scrollToItem(visibleCount - 1)
        }
    }
    LaunchedEffect(visibleCount, live.text.length / 48) {
        if (visibleCount > 0) {
            val last = chatState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (last >= visibleCount - 2 || vm.isGenerating) {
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
        if (visibleCount == 0) {
            DaemonScene(
                modifier = Modifier.matchParentSize(),
                palette = palette,
                active = true,
                dim = sceneDim,
                generating = vm.isGenerating,
                interactive = !overlays,
                roamTop = 180.dp,
                roamBottom = 320.dp,
            )
        }

        Column(
            Modifier.widthIn(max = 700.dp).fillMaxSize().align(Alignment.TopCenter)
                .safeDrawingPadding().imePadding().padding(horizontal = 16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                GlassIconButton("≡", "Open chats and settings", palette) { focus.clearFocus(); sidebar = true }
                val headerLabel = when {
                    vm.activeMode == ChatMode.ONLINE -> vm.cloudConfig.model.ifBlank { "Online" }.take(22)
                    busy != null && busy.startsWith("Loading") -> "Loading…"
                    active != null -> active.label.take(22)
                    else -> "Choose model"
                }
                val headerSub = when {
                    vm.activeMode == ChatMode.ONLINE -> "HTTPS"
                    vm.activeMode == ChatMode.VAULT -> vm.vaultScope.ifBlank { "Vault" }
                    active != null -> shortContext(vm.effectiveContext)
                    else -> null
                }
                Row(
                    Modifier.clip(CircleShape).background(palette.surface)
                        .border(1.dp, palette.border.copy(alpha = .45f), CircleShape)
                        .clickable(role = Role.Button) {
                            focus.clearFocus()
                            if (vm.activeMode == ChatMode.ONLINE) settings = true else sheet = true
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(7.dp).background(if (active != null || vm.activeMode == ChatMode.ONLINE) palette.tint else palette.muted.copy(alpha = .5f), CircleShape))
                    Text(headerLabel, color = palette.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (headerSub != null) Text(headerSub, color = palette.muted, fontSize = 11.sp, maxLines = 1)
                    Text("▾", color = palette.muted, fontSize = 11.sp)
                }
                GlassIconButton("＋", "New chat", palette, enabled = !vm.isGenerating && busy == null) {
                    focus.clearFocus(); vm.newChat()
                }
            }

            AnimatedVisibility(busy != null) {
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    SignalDots(Modifier.size(width = 24.dp, height = 14.dp), palette)
                    Text(busy ?: "", color = palette.tint, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val problem = vm.error
            AnimatedVisibility(problem != null) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp)
                        .clickable(enabled = problem?.contains("Settings") == true) {
                            vm.clearError(); settings = true
                        },
                ) {
                    ErrorCard(problem ?: "", palette) { vm.clearError() }
                }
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
                    contentPadding = PaddingValues(top = 20.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    itemsIndexed(messages, key = { idx, _ -> "${vm.activeId}-$idx" }) { idx, item ->
                        val last = idx == messages.lastIndex
                        Message(
                            entry = item, streaming = false, palette = palette,
                            onCopy = { text -> clipboard.setText(AnnotatedString(text)) },
                            onShare = { text -> shareText(context, text) },
                            onSaveToVault = if (item.role == "assistant" && !vm.isGenerating && busy == null) ({
                                val title = messages.getOrNull(idx - 1)?.takeIf { it.role == "user" }?.text?.let { ChatRules.titleFor(it) } ?: "Saved artifact"
                                vm.saveArtifactToVault(ChatExport.answerWithSources(item), title)
                            }) else null,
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

            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ModeSelectorPill(vm.activeMode, palette) { vm.setMode(it) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (vm.activeMode != ChatMode.ONLINE) {
                        FastModePill(vm.fastMode, palette) { vm.toggleFastMode() }
                    }
                    Row(
                        Modifier.clip(CircleShape)
                            .background(if (vm.activeMode == ChatMode.VAULT) palette.tint.copy(alpha = .14f) else palette.surface)
                            .border(1.dp, if (vm.activeMode == ChatMode.VAULT) palette.tint.copy(alpha = .40f) else palette.border.copy(alpha = .32f), CircleShape)
                            .clickable(role = Role.Button) { focus.clearFocus(); vaultSheet = true }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("▤", color = palette.tint, fontSize = 10.sp)
                        val vLabel = if (vm.activeMode == ChatMode.VAULT && vm.vaultScope.isNotBlank()) vm.vaultScope.take(10) else "${vm.documents.size}"
                        Text(vLabel, color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }

            val isSlash = SlashCommands.parse(draft) != null
            val hasLocal = active != null || vm.models.isNotEmpty()
            val canSendWithoutLocal = vm.activeMode == ChatMode.ONLINE || isSlash
            val actionEnabled = if (vm.isGenerating) !vm.stopping else busy == null && ((!hasLocal && !canSendWithoutLocal) || draft.isNotBlank())
            val action: () -> Unit = {
                if (vm.isGenerating) vm.stop()
                else if (!hasLocal && !canSendWithoutLocal) { focus.clearFocus(); sheet = true }
                else submit()
            }
            val actionLabel = if (vm.isGenerating) "Stop generation" else if (!hasLocal && !canSendWithoutLocal) "Choose model" else "Send prompt"
            val placeholder = when {
                vm.activeMode == ChatMode.ONLINE -> "Ask Online…"
                vm.activeMode == ChatMode.VAULT -> if (vm.vaultScope.isNotBlank()) "Ask ${vm.vaultScope}…" else "Ask your Vault…"
                active != null -> "Message ${active.label.take(18)}…"
                hasLocal -> "Message…"
                else -> "Type /calc or pick a model…"
            }
            Composer(
                draft = draft, onDraft = { vm.updateDraft(it) },
                textEnabled = !vm.isGenerating && busy == null,
                placeholder = placeholder,
                generating = vm.isGenerating, actionEnabled = actionEnabled, actionLabel = actionLabel,
                onAction = action, palette = palette,
            )

            val footerText = when {
                vm.activeMode == ChatMode.ONLINE -> "Online · HTTPS · ${vm.cloudConfig.model.ifBlank { "not configured" }}"
                vm.activeMode == ChatMode.VAULT -> "Grounded · ${vm.vaultScope.ifBlank { "All docs" }} · cited answers"
                active != null -> "On-device · ${shortContext(vm.effectiveContext)} ctx" + (if (vm.fastMode) " · Fast" else " · Think")
                else -> "On-device · ready when a model is added"
            }
            Text(
                footerText, fontSize = 10.sp, letterSpacing = .1.sp,
                color = palette.muted.copy(alpha = .85f),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 7.dp, bottom = 8.dp),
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
        shape = DialogShape,
        containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
        title = { Text("Clear this conversation?", fontWeight = FontWeight.SemiBold) },
        text = { Text("Messages in this chat are removed. Your other chats and imported models stay on the phone.", lineHeight = 20.sp) },
        confirmButton = { TextButton(onClick = onConfirm, colors = ButtonDefaults.textButtonColors(contentColor = palette.accent)) { Text("Clear chat", fontWeight = FontWeight.SemiBold) } },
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
internal fun KickerFlag(text: String, palette: Palette, modifier: Modifier = Modifier, accent: Boolean = false, tone: Color = if (accent) palette.tint else palette.muted) {
    Text(
        text, color = tone, fontSize = 11.5.sp, letterSpacing = .1.sp, fontWeight = FontWeight.SemiBold,
        modifier = modifier.clip(CircleShape).background(tone.copy(alpha = .12f)).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
internal fun GlassIconButton(glyph: String, description: String, palette: Palette, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(palette.surface.copy(alpha = .86f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            glyph, color = if (enabled) palette.text else palette.muted.copy(alpha = .5f),
            fontSize = if (glyph == "＋") 22.sp else 19.sp, fontWeight = FontWeight.Medium, lineHeight = 24.sp,
        )
    }
}

@Composable
internal fun ErrorCard(message: String, palette: Palette, onDismiss: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(SmallCardShape)
            .background(palette.warn.copy(alpha = .11f))
            .padding(start = 14.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, Modifier.weight(1f), color = palette.warn, fontSize = 12.5.sp, lineHeight = 17.sp)
        TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = palette.warn)) {
            Text("Dismiss", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun ContextRail(snapshot: ContextSnapshot?, capacity: Int, palette: Palette, open: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(SmallCardShape).background(palette.surface.copy(alpha = .72f))
            .clickable(role = Role.Button, onClick = open).padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Context", color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            val caption = if (snapshot == null) "${shortContext(capacity)} window · waiting for the first message"
            else "${snapshot.tokens} of ${snapshot.limit} tokens · ${snapshot.reserve} reserved"
            Text(caption, color = palette.muted, fontSize = 11.5.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (snapshot != null && snapshot.dropped > 0) Text("${snapshot.dropped} skipped", color = palette.warn, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            else Text("Manage", color = palette.tint, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        }
        if (snapshot != null) {
            val usage = (snapshot.tokens.toFloat() / snapshot.limit.coerceAtLeast(1)).coerceIn(0f, 1f)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(palette.raised)) {
                if (usage > 0f) Box(Modifier.fillMaxWidth(usage).fillMaxHeight().clip(CircleShape).background(palette.tint))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FirstRun(ready: Boolean, free: Boolean, plan: SetupPlan, onSetup: () -> Unit, onPick: (String) -> Unit, palette: Palette) {
    val headingShadow = Shadow(palette.bg.copy(alpha = .62f), Offset(0f, 2f), 12f)
    val bodyShadow = Shadow(palette.bg.copy(alpha = .52f), Offset(0f, 1f), 7f)
    Column(Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 6.dp, bottom = 10.dp), horizontalAlignment = Alignment.Start) {
        Text(
            if (ready) "What’s on your mind?" else "Chat privately,\nright on your phone.",
            color = palette.text, fontFamily = Serif, fontSize = 36.sp, fontWeight = FontWeight.Normal,
            lineHeight = 41.sp, letterSpacing = (-0.5).sp,
            style = LocalTextStyle.current.copy(shadow = headingShadow),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            if (ready) "Your model is loaded and ready. Nothing you type leaves this phone."
            else "Add a GGUF model and start a conversation that stays entirely on this device.",
            color = palette.muted, fontSize = 14.5.sp, lineHeight = 21.sp,
            style = LocalTextStyle.current.copy(shadow = bodyShadow),
        )
        Spacer(Modifier.height(20.dp))
        if (!ready) {
            Row(
                Modifier.fillMaxWidth().clip(CardShape).background(palette.accent)
                    .clickable(enabled = free, role = Role.Button, onClick = onSetup)
                    .padding(start = 18.dp, end = 14.dp, top = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Set up a model", color = palette.onAccent, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("Pick a GGUF, or search your Vault offline", color = palette.onAccent.copy(alpha = .72f), fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
                }
                Box(Modifier.size(38.dp).clip(CircleShape).background(palette.onAccent.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                    Text("→", color = palette.onAccent, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(11.dp))
            val rec = plan.recommended
            if (plan.canRunModels && rec != null) {
                val v = rec.verification
                val detail = buildString {
                    append(rec.candidate.name).append(" · ").append(shortContext(rec.context)).append(" context")
                    if (v != null && rec.verdict == Verdict.PASS) append(" · verified ").append(formatTps(v.decodeTps)).append(" tok/s")
                    else append(" · not yet verified")
                }
                Text(
                    detail, color = palette.tint, fontSize = 11.5.sp, lineHeight = 16.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 10.dp, end = 4.dp),
                )
            } else {
                Text(
                    plan.warnings.firstOrNull() ?: plan.summary, color = palette.warn, fontSize = 12.sp, lineHeight = 17.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 10.dp, end = 4.dp),
                )
            }
            Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.size(5.dp).background(palette.tint, CircleShape))
                Text("No internet permission · no account · notes and export work offline", color = palette.muted, fontSize = 10.5.sp, lineHeight = 15.sp, modifier = Modifier.weight(1f))
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SuggestionPill("Explain an idea simply", palette) { onPick("Explain how a plane stays in the air in two sentences.") }
                SuggestionPill("Make a travel checklist", palette) { onPick("Make a short checklist for packing for a weekend trip.") }
                SuggestionPill("Plan a calm morning", palette) { onPick("Plan a focused two-hour morning routine with three concrete steps.") }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Tap the water to draw the shark. Tap the shark to make it dart.",
                color = palette.muted.copy(alpha = .88f), fontSize = 11.5.sp, lineHeight = 16.sp,
                style = LocalTextStyle.current.copy(shadow = bodyShadow),
            )
        }
    }
}

@Composable
private fun SuggestionPill(label: String, palette: Palette, onClick: () -> Unit) {
    Text(
        label, color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(CircleShape).background(palette.surface.copy(alpha = .86f))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 15.dp, vertical = 10.dp),
    )
}

@Composable
private fun ModeSelectorPill(active: ChatMode, palette: Palette, onSelect: (ChatMode) -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(palette.surface.copy(alpha = .86f))
            .border(1.dp, palette.border.copy(alpha = .28f), CircleShape).padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChatMode.entries.forEach { mode ->
            val selected = mode == active
            Text(
                mode.label,
                color = if (selected) palette.onAccent else palette.muted,
                fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier.clip(CircleShape)
                    .background(if (selected) palette.accent else Color.Transparent)
                    .clickable(role = Role.Button) { onSelect(mode) }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun PersonaPill(persona: Persona, palette: Palette, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(palette.surface.copy(alpha = .86f))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text("✦", color = palette.tint, fontSize = 10.sp)
        Text(persona.name, color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun FastModePill(fastMode: Boolean, palette: Palette, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape)
            .background(if (fastMode) palette.tint.copy(alpha = .14f) else palette.surface.copy(alpha = .86f))
            .border(1.dp, if (fastMode) palette.tint.copy(alpha = .40f) else palette.border.copy(alpha = .28f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(if (fastMode) "Fast" else "Think", color = if (fastMode) palette.text else palette.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier.fillMaxWidth().padding(top = 2.dp)
            .shadow(elevation = if (focused) 10.dp else 2.dp, shape = shape, clip = false)
            .clip(shape).background(palette.surface)
            .border(1.dp, if (focused) palette.tint.copy(alpha = .5f) else palette.border.copy(alpha = .42f), shape)
            .padding(6.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            TextField(
                draft, onDraft, Modifier.weight(1f), minLines = 1, maxLines = 5, enabled = textEnabled,
                placeholder = { Text(placeholder, fontSize = 15.sp, color = palette.muted) },
                textStyle = LocalTextStyle.current.copy(fontSize = 15.sp, color = palette.text, lineHeight = 21.sp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
                    cursorColor = palette.tint, focusedTextColor = palette.text, unfocusedTextColor = palette.text, disabledTextColor = palette.text,
                    focusedPlaceholderColor = palette.muted, unfocusedPlaceholderColor = palette.muted, disabledPlaceholderColor = palette.muted,
                ),
                interactionSource = interaction,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (actionEnabled && !generating) onAction() }),
            )
            Box(
                Modifier.padding(bottom = 3.dp, end = 2.dp).size(48.dp).clip(CircleShape)
                    .background(if (actionEnabled) palette.accent else palette.raised)
                    .clickable(enabled = actionEnabled, role = Role.Button, onClick = onAction)
                    .semantics { contentDescription = actionLabel },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (generating) "■" else "↑", color = if (actionEnabled) palette.onAccent else palette.muted,
                    fontSize = if (generating) 15.sp else 23.sp, fontWeight = FontWeight.SemiBold, lineHeight = 25.sp,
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
        Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Text(if (open) "⌄" else "›", color = palette.tint, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 15.sp)
        Text(label, color = palette.tint, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        if (chars > 0) Text("$chars chars", color = palette.muted, fontSize = 11.sp)
    }
}

@Composable
internal fun Message(entry: Entry, streaming: Boolean, palette: Palette, onCopy: (String) -> Unit, onShare: ((String) -> Unit)? = null, onSaveToVault: (() -> Boolean)? = null, onRegenerate: (() -> Unit)? = null) {
    val user = entry.role == "user"
    val share = onShare
    val display = if (user) ChatRules.DisplayText(entry.text, null) else ChatRules.display(entry.text)
    val reason = display.reasoning
    val thinking = streaming && display.reasoningOpen
    var userToggled by remember { mutableStateOf(false) }
    var userOpen by remember { mutableStateOf(false) }
    val open = if (userToggled) userOpen else thinking
    var copied by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1400); copied = false } }
    LaunchedEffect(saved) { if (saved) { delay(1600); saved = false } }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (user) Alignment.End else Alignment.Start) {
        Row(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (!user) Box(Modifier.size(6.dp).background(palette.tint, CircleShape))
            Text(
                if (user) "You" else "Dæmon", fontSize = 11.5.sp, fontWeight = FontWeight.Medium,
                letterSpacing = .1.sp, color = if (user) palette.muted else palette.tint,
            )
            if (streaming) SignalDots(Modifier.size(width = 21.dp, height = 10.dp), palette)
        }
        if (user) {
            val shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 8.dp)
            Column(Modifier.widthIn(max = 560.dp).clip(shape).background(palette.raised).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(entry.text, color = palette.text, fontSize = 15.sp, lineHeight = 22.sp)
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
                if (reason != null && (streaming || reason.isNotBlank())) {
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
                        Row(Modifier.padding(top = 3.dp, bottom = 8.dp).height(IntrinsicSize.Min)) {
                            Box(Modifier.width(3.dp).fillMaxHeight().background(palette.tint.copy(alpha = .55f), CircleShape))
                            Spacer(Modifier.width(10.dp))
                            Text(preview.takeLast(200), color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    AnimatedVisibility(
                        visible = open && reason.isNotBlank(),
                        enter = fadeIn(tween(160)) + expandVertically(tween(240)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(200)),
                    ) {
                        Row(Modifier.padding(bottom = 10.dp).height(IntrinsicSize.Min)) {
                            Box(Modifier.width(3.dp).fillMaxHeight().background(palette.tint.copy(alpha = .4f), CircleShape))
                            Spacer(Modifier.width(10.dp))
                            Text(reason, color = palette.muted, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                    }
                }
                val answer = display.answer
                if (answer.isNotBlank()) MarkdownView(answer, palette)
                if (!user && entry.citations.isNotEmpty() && !streaming) CitationSources(entry, palette)
                if (streaming && answer.isBlank() && reason == null) {
                    Text("Thinking on your device…", color = palette.muted, fontSize = 13.5.sp, modifier = Modifier.padding(top = 4.dp))
                }
                if (streaming) {
                    Text("▍", color = palette.tint, fontSize = 14.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 3.dp))
                }
                if (!streaming && reason != null && answer.isBlank()) {
                    Text("No final answer before generation stopped.", color = palette.muted, fontSize = 13.5.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        if (!user && !streaming) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                ActionChip(if (copied) "Copied" else "Copy", palette) {
                    onCopy(ChatExport.answerWithSources(entry)); copied = true
                }
                if (share != null) {
                    ActionChip("Share", palette) { share(ChatExport.answerWithSources(entry)) }
                }
                if (onSaveToVault != null) {
                    ActionChip(if (saved) "Saved" else "Save", palette) {
                        if (onSaveToVault()) saved = true
                    }
                }
                if (onRegenerate != null) ActionChip("Retry", palette, onRegenerate)
                val badge = when {
                    entry.origin == "online" -> "Online"
                    entry.origin == "utility" -> "Local tool"
                    entry.tps != null -> "${entry.tps} tok/s"
                    else -> null
                }
                if (badge != null) {
                    Spacer(Modifier.weight(1f))
                    Text(badge, color = palette.muted, fontSize = 10.5.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun ActionChip(label: String, palette: Palette, onClick: () -> Unit) {
    Text(
        label, color = palette.muted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 5.dp),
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
                    out.pushStyle(SpanStyle(fontFamily = Mono, background = palette.raised, color = palette.accentAlt))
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
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Paragraph -> Text(inlineMarkdown(block.text, palette), color = palette.text, fontSize = 15.sp, lineHeight = 23.sp)
                is MdBlock.Heading -> Text(
                    inlineMarkdown(block.text, palette), color = palette.text,
                    fontSize = when (block.level) { 1 -> 21.sp; 2 -> 18.sp; 3 -> 16.sp; else -> 15.sp },
                    fontWeight = FontWeight.SemiBold, lineHeight = 28.sp, letterSpacing = (-0.2).sp,
                )
                is MdBlock.Code -> Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.code)
                        .horizontalScroll(rememberScrollState()).padding(14.dp),
                ) {
                    Text(block.code, fontFamily = Mono, fontSize = 12.5.sp, lineHeight = 19.sp, color = palette.text, softWrap = false)
                }
                is MdBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    block.items.forEachIndexed { idx, item ->
                        Row {
                            Text(if (block.ordered) "${idx + 1}." else "•", color = palette.tint, fontSize = 14.sp, modifier = Modifier.width(24.dp))
                            Text(inlineMarkdown(item, palette), color = palette.text, fontSize = 15.sp, lineHeight = 22.sp)
                        }
                    }
                }
                is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(palette.tint.copy(alpha = .55f), CircleShape))
                    Spacer(Modifier.width(11.dp))
                    Text(inlineMarkdown(block.text, palette), color = palette.muted, fontSize = 14.sp, lineHeight = 21.sp)
                }
                MdBlock.Rule -> HorizontalDivider(color = palette.border.copy(alpha = .5f))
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
