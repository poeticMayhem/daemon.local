package app.offllm

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
internal fun SidebarPanel(
    vm: ChatStore,
    width: Dp,
    onClose: () -> Unit,
    onModels: () -> Unit,
    onPersonas: () -> Unit,
    onReplay: () -> Unit,
    onAbout: () -> Unit,
) {
    val palette = LocalPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    var pinnedOnly by rememberSaveable { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Chat?>(null) }
    val locked = vm.isGenerating || vm.busy != null
    val pinnedCount = vm.chats.count { it.pinned }
    val filtered = query.trim()
    val visible = vm.chats
        .filter { if (pinnedOnly) it.pinned else true }
        .filter { c ->
            filtered.isEmpty() || c.title.contains(filtered, true) || c.messages.any { it.text.contains(filtered, true) }
        }
        .sortedWith(compareByDescending<Chat> { it.pinned }.thenByDescending { it.updatedAt })

    Row(Modifier.fillMaxHeight().width(width).background(palette.surface)) {
        Column(Modifier.weight(1f).fillMaxHeight().safeDrawingPadding().padding(horizontal = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Dæmon.Local", color = palette.text, fontSize = 20.sp, letterSpacing = (-0.8).sp, fontWeight = FontWeight.Bold, lineHeight = 22.sp)
                    Text(
                        "CHATS  /  ${vm.chats.size} ON THIS PHONE", color = palette.muted, fontFamily = Mono,
                        fontSize = 8.sp, letterSpacing = 1.15.sp,
                    )
                }
                GlassIconButton("×", "Close chats", palette, onClick = onClose)
            }

            Row(
                Modifier.fillMaxWidth().alpha(if (locked) .45f else 1f).clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(palette.accent, palette.accentAlt)))
                    .clickable(enabled = !locked, role = Role.Button) { vm.newChat(); onClose() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("＋", color = palette.onAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 18.sp)
                Spacer(Modifier.width(8.dp))
                Text("New chat", color = palette.onAccent, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("⌘ NEW", color = palette.onAccent.copy(alpha = .65f), fontFamily = Mono, fontSize = 8.sp, letterSpacing = .8.sp)
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp)).background(palette.bg)
                    .border(1.dp, palette.border.copy(alpha = .6f), RoundedCornerShape(14.dp)).padding(start = 11.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("⌕", color = palette.muted, fontSize = 15.sp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it.take(80) },
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 11.dp),
                    singleLine = true,
                    textStyle = TextStyle(color = palette.text, fontSize = 13.sp),
                    cursorBrush = SolidColor(palette.accent),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("Search chats", color = palette.muted, fontSize = 13.sp)
                        inner()
                    },
                )
                if (query.isNotEmpty()) {
                    Text(
                        "×", color = palette.muted, fontSize = 16.sp,
                        modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { query = "" }
                            .semantics { contentDescription = "Clear search" }.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                FilterPill("All  ${vm.chats.size}", !pinnedOnly, palette) { pinnedOnly = false }
                FilterPill("Pinned  $pinnedCount", pinnedOnly, palette) { pinnedOnly = true }
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                if (visible.isEmpty()) {
                    item {
                        Text(
                            when {
                                vm.chats.isEmpty() -> "No chats yet. Start one and it will live here — on this phone only."
                                pinnedOnly -> "No pinned chats. Pin the ones you want to keep close."
                                else -> "No chats match that search."
                            },
                            color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 16.dp, start = 4.dp, end = 4.dp),
                        )
                    }
                }
                items(visible, key = { it.id }) { chat ->
                    ChatRow(
                        chat = chat,
                        active = chat.id == vm.activeId,
                        streaming = vm.isGenerating && chat.id == vm.activeId,
                        locked = locked,
                        palette = palette,
                        onOpen = { if (chat.id != vm.activeId) vm.switchChat(chat.id); onClose() },
                        onPin = { vm.togglePin(chat.id) },
                        onDelete = { pendingDelete = chat },
                    )
                }
            }

            HorizontalDivider(color = palette.border.copy(alpha = .5f))
            Column(Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SidebarTile("Models", "GGUF & context", palette, Modifier.weight(1f), onClick = onModels)
                    SidebarTile("Personas", vm.persona.name, palette, Modifier.weight(1f), onClick = onPersonas)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SidebarTile("Theme", if (palette.light) "Bitmap Light" else "Ocean Dark", palette, Modifier.weight(1f)) { vm.toggleTheme() }
                    SidebarTile("Replay intro", "5 acts", palette, Modifier.weight(1f), enabled = !locked, onClick = onReplay)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SidebarTile("About", "v$APP_VERSION", palette, Modifier.weight(1f), onClick = onAbout)
                    SidebarTile(
                        "Clear chat", "This chat only", palette, Modifier.weight(1f),
                        enabled = vm.messages.isNotEmpty() && !locked,
                    ) { confirmClear = true }
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(palette.border.copy(alpha = .55f)))
    }

    val doomed = pendingDelete
    if (doomed != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = { Text("Delete this chat?") },
            text = { Text("“${doomed.title}” and its messages are removed from this phone. Imported models stay.") },
            confirmButton = {
                TextButton(
                    onClick = { vm.deleteChat(doomed.id); pendingDelete = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.warn),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }, colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)) { Text("Keep it") }
            },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = { Text("Clear this chat?") },
            text = { Text("Messages in the open chat are removed. Your other chats and imported models stay on the phone.") },
            confirmButton = {
                TextButton(
                    onClick = { vm.clearChat(); confirmClear = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent),
                ) { Text("Clear chat") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }, colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)) { Text("Keep it") }
            },
        )
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, palette: Palette, onClick: () -> Unit) {
    Text(
        label, color = if (selected) palette.text else palette.muted, fontSize = 11.5.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier.clip(CircleShape)
            .background(if (selected) palette.accent.copy(alpha = .15f) else Color.Transparent)
            .border(1.dp, if (selected) palette.accent.copy(alpha = .5f) else palette.border.copy(alpha = .55f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun ChatRow(
    chat: Chat,
    active: Boolean,
    streaming: Boolean,
    locked: Boolean,
    palette: Palette,
    onOpen: () -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(15.dp)
    val snippet = remember(chat.messages) { ChatRules.snippet(chat.messages) }
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (active) palette.accent.copy(alpha = .11f) else Color.Transparent)
            .border(1.dp, if (active) palette.accent.copy(alpha = .45f) else Color.Transparent, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f).clickable(enabled = !locked || active, role = Role.Button, onClick = onOpen)
                .padding(start = 12.dp, top = 9.dp, bottom = 9.dp, end = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (chat.pinned) Text("◆", color = palette.accent, fontSize = 8.sp, modifier = Modifier.padding(end = 5.dp))
                Text(
                    chat.title, color = palette.text, fontSize = 13.5.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (snippet.isNotEmpty()) {
                Text(
                    snippet, color = palette.muted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(timeAgo(chat.updatedAt), color = palette.muted, fontFamily = Mono, fontSize = 8.5.sp)
                if (chat.messages.isNotEmpty()) {
                    Text("  ·  ${chat.messages.size} msg", color = palette.muted, fontFamily = Mono, fontSize = 8.5.sp)
                }
                if (streaming) Text("  ·  STREAMING", color = palette.accent, fontFamily = Mono, fontSize = 8.5.sp, letterSpacing = .6.sp)
            }
        }
        Text(
            if (chat.pinned) "◆" else "◇", color = if (chat.pinned) palette.accent else palette.muted, fontSize = 12.sp,
            modifier = Modifier.alpha(if (locked) .35f else 1f).clip(CircleShape)
                .clickable(enabled = !locked, role = Role.Button, onClick = onPin)
                .semantics { contentDescription = if (chat.pinned) "Unpin chat" else "Pin chat" }
                .padding(horizontal = 7.dp, vertical = 9.dp),
        )
        Text(
            "×", color = palette.muted, fontSize = 16.sp,
            modifier = Modifier.alpha(if (locked) .35f else 1f).clip(CircleShape)
                .clickable(enabled = !locked, role = Role.Button, onClick = onDelete)
                .semantics { contentDescription = "Delete chat" }
                .padding(start = 5.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
        )
    }
}

@Composable
private fun SidebarTile(
    title: String,
    subtitle: String,
    palette: Palette,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.alpha(if (enabled) 1f else .45f).clip(shape).background(palette.raised.copy(alpha = .75f))
            .border(1.dp, palette.border.copy(alpha = .45f), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 8.dp),
    ) {
        Text(
            title, color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            subtitle, color = palette.muted, fontFamily = Mono, fontSize = 8.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelsSheet(vm: ChatStore, onClose: () -> Unit, onPick: () -> Unit, palette: Palette) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var remove by remember { mutableStateOf<Weight?>(null) }
    var copied by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(copied) {
        if (copied != null) {
            delay(1600)
            copied = null
        }
    }
    val locked = vm.busy != null || vm.isGenerating

    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = palette.surface,
        contentColor = palette.text,
        scrimColor = palette.scrim,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { BottomSheetDefaults.DragHandle(color = palette.border) },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            KickerFlag("PRIVATE STORAGE", palette, accent = true)
            Spacer(Modifier.height(10.dp))
            Text("Models", color = palette.text, fontSize = 29.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
            Text(
                "Import a text Instruct GGUF, choose a context window, then start. Files are copied into private storage on this phone.",
                color = palette.muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(14.dp))

            Row(
                Modifier.fillMaxWidth().alpha(if (locked) .45f else 1f).clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(palette.accent, palette.accentAlt)))
                    .clickable(enabled = !locked, role = Role.Button, onClick = onPick)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("＋", color = palette.onAccent, fontSize = 17.sp, fontWeight = FontWeight.Bold, lineHeight = 19.sp)
                Spacer(Modifier.width(8.dp))
                Text("Import GGUF", color = palette.onAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("from this phone", color = palette.onAccent.copy(alpha = .7f), fontSize = 11.sp)
            }

            val busyText = vm.busy
            if (busyText != null) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    SignalDots(Modifier.size(width = 24.dp, height = 14.dp), palette)
                    Text(busyText, color = palette.accent, fontSize = 12.sp)
                }
            }
            val problem = vm.error
            if (problem != null) ErrorCard(problem, palette) { vm.clearError() }

            SectionLabel("ON THIS PHONE", palette)
            if (vm.models.isEmpty()) {
                Text(
                    "No models imported yet. Try the tiny smoke-test model below, or import a GGUF you already downloaded.",
                    color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(palette.bg.copy(alpha = .55f))
                        .border(1.dp, palette.border.copy(alpha = .5f), RoundedCornerShape(14.dp)).padding(13.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    vm.models.forEach { w ->
                        val ready = w == vm.current
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(if (ready) palette.accent.copy(alpha = .10f) else palette.raised)
                                .border(1.dp, if (ready) palette.accent.copy(alpha = .45f) else Color.Transparent, RoundedCornerShape(14.dp))
                                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                Modifier.weight(1f).clickable(enabled = !locked && !ready, role = Role.Button) {
                                    if (ready) onClose() else vm.load(w)
                                },
                            ) {
                                Text(
                                    w.label, color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    (if (ready) "READY  ·  " else "") + humanSize(w.bytes), color = if (ready) palette.accent else palette.muted,
                                    fontFamily = Mono, fontSize = 9.sp, letterSpacing = .4.sp, modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            SheetPill(
                                label = if (ready) "Open" else "Load", palette = palette,
                                enabled = !locked || ready, accent = !ready,
                            ) { if (ready) onClose() else vm.load(w) }
                            Text(
                                "×", color = palette.muted, fontSize = 18.sp,
                                modifier = Modifier.alpha(if (locked) .35f else 1f).clip(CircleShape)
                                    .clickable(enabled = !locked, role = Role.Button) { remove = w }
                                    .semantics { contentDescription = "Remove model" }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            SectionLabel("STARTER MODELS", palette)
            Text(
                "Dæmon.Local has no internet permission. Open a page in your browser, download a text Instruct GGUF (Q4 or smaller) — not an mmproj file — then import it here.",
                color = palette.muted, fontSize = 11.5.sp, lineHeight = 17.sp, modifier = Modifier.padding(bottom = 9.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Starters.all.forEach { starter ->
                    StarterCard(
                        starter = starter, palette = palette, copied = copied == starter.url,
                        onCopy = {
                            clipboard.setText(AnnotatedString(starter.url))
                            copied = starter.url
                        },
                        onOpen = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(starter.url))) }
                        },
                    )
                }
            }

            SectionLabel("CONTEXT WINDOW", palette)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                for (n in listOf(1024, 2048, 4096, 8192, 16384)) {
                    val on = vm.context == n
                    Text(
                        shortContext(n) + if (n > 4096) " ✦" else "", fontSize = 12.sp,
                        color = if (on) palette.onAccent else palette.text, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.alpha(if (vm.isGenerating) .45f else 1f).clip(CircleShape)
                            .background(if (on) palette.accent else palette.raised)
                            .border(1.dp, if (on) Color.Transparent else palette.border.copy(alpha = .6f), CircleShape)
                            .clickable(enabled = !vm.isGenerating, role = Role.Button) { vm.updateContext(n) }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val stats = vm.contextSnapshot
            if (vm.current != null && vm.effectiveContext < vm.context) {
                Text(
                    "This model declares a limit of ${shortContext(vm.effectiveContext)} tokens; the larger window will be clipped.",
                    color = palette.warn, fontSize = 11.sp, lineHeight = 16.sp,
                )
            }
            if (stats != null) {
                Text(
                    "Last run: ${stats.tokens} / ${stats.limit} prompt tokens, ${stats.reserve} reserved for the reply" +
                        if (stats.dropped > 0) ", ${stats.dropped} older messages skipped." else ".",
                    color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp,
                )
            }
            Text(
                if (vm.context > 4096) "Experimental. A larger window costs RAM and takes longer to process. Drop back to 2K if the phone struggles."
                else "2K is a safe starting point. Longer contexts use more memory and take longer to process.",
                color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp),
            )
        }
    }

    val target = remove
    if (target != null) {
        AlertDialog(
            onDismissRequest = { remove = null },
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = { Text("Remove model?") },
            text = { Text("This deletes the app’s private copy of ${target.label}, not the original file.") },
            confirmButton = {
                TextButton(
                    onClick = { vm.remove(target); remove = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.warn),
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { remove = null }, colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)) { Text("Keep it") }
            },
        )
    }
}

@Composable
private fun SectionLabel(text: String, palette: Palette) {
    Text(
        text, color = palette.muted, fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.2.sp,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp),
    )
}

@Composable
private fun SheetPill(label: String, palette: Palette, enabled: Boolean = true, accent: Boolean = false, onClick: () -> Unit) {
    Text(
        label, color = if (!enabled) palette.muted.copy(alpha = .5f) else if (accent) palette.onAccent else palette.text,
        fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(CircleShape).background(if (accent && enabled) palette.accent else palette.raised)
            .border(1.dp, if (accent) Color.Transparent else palette.border.copy(alpha = .6f), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    )
}

@Composable
private fun StarterCard(
    starter: StarterModel,
    palette: Palette,
    copied: Boolean,
    onCopy: () -> Unit,
    onOpen: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.bg.copy(alpha = .6f))
            .border(1.dp, palette.border.copy(alpha = .55f), RoundedCornerShape(16.dp)).padding(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(starter.name, color = palette.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text(starter.detail, color = palette.accent, fontFamily = Mono, fontSize = 9.sp, letterSpacing = .3.sp, modifier = Modifier.padding(top = 2.dp))
            }
            Spacer(Modifier.width(8.dp))
            SheetPill(if (copied) "Copied" else "Copy link", palette, accent = copied, onClick = onCopy)
        }
        Text(starter.note, color = palette.muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 7.dp))
        Text(
            "Open page ↗", color = palette.accent, fontSize = 11.5.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 7.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onOpen)
                .padding(vertical = 3.dp, horizontal = 2.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonasSheet(vm: ChatStore, onClose: () -> Unit, palette: Palette) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = palette.surface,
        contentColor = palette.text,
        scrimColor = palette.scrim,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { BottomSheetDefaults.DragHandle(color = palette.border) },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            KickerFlag("VOICE / TEMPERATURE", palette, accent = true)
            Spacer(Modifier.height(10.dp))
            Text("Personas", color = palette.text, fontSize = 29.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
            Text(
                "A persona sets the system prompt and sampling temperature for every reply in all chats. Switching mid-chat changes the next answer, not the history.",
                color = palette.muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Personas.all.forEach { p ->
                    val on = p.id == vm.persona.id
                    val shape = RoundedCornerShape(16.dp)
                    Column(
                        Modifier.fillMaxWidth().clip(shape)
                            .background(if (on) palette.accent.copy(alpha = .11f) else palette.raised)
                            .border(1.dp, if (on) palette.accent.copy(alpha = .5f) else palette.border.copy(alpha = .4f), shape)
                            .clickable(role = Role.Button) { vm.selectPersona(p.id); onClose() }
                            .padding(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p.name, color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            if (on) {
                                Spacer(Modifier.width(8.dp))
                                Text("SELECTED", color = palette.accent, fontFamily = Mono, fontSize = 8.sp, letterSpacing = 1.sp)
                            }
                            Spacer(Modifier.weight(1f))
                            Text(
                                String.format(Locale.US, "TEMP %.2f", p.temperature), color = palette.muted,
                                fontFamily = Mono, fontSize = 9.sp, letterSpacing = .4.sp,
                            )
                        }
                        Text(p.tagline, color = palette.muted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
                        Text(
                            p.systemPrompt, color = palette.muted.copy(alpha = .72f), fontSize = 11.sp, lineHeight = 16.sp,
                            fontStyle = FontStyle.Italic, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
            Text(
                "Temperature is clamped between 0 and 1.5 on device. Lower is steadier; higher is more varied and more likely to drift.",
                color = palette.muted, fontSize = 10.5.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
internal fun AboutDialog(onClose: () -> Unit, palette: Palette) {
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(palette.accent.copy(alpha = .14f)),
                    contentAlignment = Alignment.Center,
                ) { Mark(Modifier.size(28.dp), palette.accent) }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Dæmon.Local", fontWeight = FontWeight.Bold, fontSize = 19.sp, letterSpacing = (-0.5).sp)
                    Text(
                        "VERSION $APP_VERSION  /  ON DEVICE", fontFamily = Mono, fontSize = 8.5.sp,
                        letterSpacing = 1.1.sp, color = palette.muted,
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(
                    "A pocket-sized local model runner. Your prompts, chats, and imported GGUF files stay in this app’s private storage.",
                    fontSize = 13.sp, lineHeight = 19.sp,
                )
                AboutLine("No internet permission", "Nothing is uploaded, synced, or downloaded by the app.", palette)
                AboutLine("Runs on CPU", "Inference is powered by a pinned llama.cpp build.", palette)
                AboutLine("Bring your own model", "Import a text Instruct GGUF; no weights are bundled.", palette)
                Text(
                    "llama.cpp is MIT licensed. See third_party/llama.cpp.LICENSE in the source tree.",
                    fontFamily = Mono, fontSize = 9.sp, lineHeight = 14.sp, color = palette.muted.copy(alpha = .8f),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onClose, colors = ButtonDefaults.textButtonColors(contentColor = palette.accent)) { Text("Close") }
        },
    )
}

@Composable
private fun AboutLine(title: String, body: String, palette: Palette) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 5.dp).size(5.dp).background(palette.accent, CircleShape))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title, color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            Text(body, color = palette.muted, fontSize = 11.5.sp, lineHeight = 16.sp)
        }
    }
}
