package app.offllm

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
    onVault: () -> Unit,
    onNotes: () -> Unit,
    onExport: () -> Unit,
    onExportAll: () -> Unit,
    onSettings: () -> Unit,
    onReplay: () -> Unit,
    onAbout: () -> Unit,
) {
    val palette = LocalPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    var pinnedOnly by rememberSaveable { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Chat?>(null) }
    var renaming by remember { mutableStateOf<Chat?>(null) }
    var renameText by remember { mutableStateOf("") }
    var undone by remember { mutableStateOf<Chat?>(null) }
    LaunchedEffect(undone) {
        if (undone != null) { delay(7000); undone = null }
    }
    val locked = vm.isGenerating || vm.busy != null
    val pinnedCount = vm.chats.count { it.pinned }
    val filtered = query.trim()
    val noteHits = if (filtered.isEmpty()) emptyList() else vm.notes.filter { it.text.contains(filtered, true) }
    val visible = vm.chats
        .filter { if (pinnedOnly) it.pinned else true }
        .filter { c ->
            filtered.isEmpty() || c.title.contains(filtered, true) || c.messages.any { it.text.contains(filtered, true) }
        }
        .sortedWith(compareByDescending<Chat> { it.pinned }.thenByDescending { it.updatedAt })

    Row(Modifier.fillMaxHeight().width(width).background(palette.surface)) {
        Column(Modifier.weight(1f).fillMaxHeight().safeDrawingPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Dæmon.Local", color = palette.text, fontSize = 22.sp, letterSpacing = (-0.4).sp, fontWeight = FontWeight.SemiBold, lineHeight = 25.sp)
                    Text(
                        "Chats · ${vm.chats.size} on this phone", color = palette.muted,
                        fontSize = 11.5.sp, modifier = Modifier.padding(top = 1.dp),
                    )
                }
                GlassIconButton("×", "Close chats", palette, onClick = onClose)
            }

            Row(
                Modifier.fillMaxWidth().alpha(if (locked) .45f else 1f).clip(CardShape)
                    .background(palette.accent)
                    .clickable(enabled = !locked, role = Role.Button) { vm.newChat(); onClose() }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("＋", color = palette.onAccent, fontSize = 18.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
                Spacer(Modifier.width(10.dp))
                Text("New chat", color = palette.onAccent, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("→", color = palette.onAccent, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp).clip(CircleShape).background(palette.raised.copy(alpha = .65f))
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("⌕", color = palette.muted, fontSize = 15.sp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it.take(80) },
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 12.dp),
                    singleLine = true,
                    textStyle = TextStyle(color = palette.text, fontSize = 14.sp),
                    cursorBrush = SolidColor(palette.tint),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("Search chats", color = palette.muted, fontSize = 13.5.sp)
                        inner()
                    },
                )
                if (query.isNotEmpty()) {
                    Text(
                        "×", color = palette.muted, fontSize = 16.sp,
                        modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { query = "" }
                            .semantics { contentDescription = "Clear search" }.padding(horizontal = 9.dp, vertical = 6.dp),
                    )
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterPill("All  ${vm.chats.size}", !pinnedOnly, palette) { pinnedOnly = false }
                FilterPill("Pinned  $pinnedCount", pinnedOnly, palette) { pinnedOnly = true }
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                if (visible.isEmpty() && noteHits.isEmpty()) {
                    item {
                        Text(
                            when {
                                vm.chats.isEmpty() && filtered.isEmpty() -> "No chats yet. Start one and it will live here, on this phone only."
                                pinnedOnly -> "No pinned chats. Pin the ones you want to keep close."
                                else -> "No chats or notes match that search."
                            },
                            color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 18.dp, start = 4.dp, end = 4.dp),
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
                        onRename = { renaming = chat; renameText = chat.title },
                        onDelete = { pendingDelete = chat },
                    )
                }
                if (noteHits.isNotEmpty()) {
                    item(key = "notes-label") {
                        Text(
                            "Notes · ${noteHits.size} match${if (noteHits.size == 1) "" else "es"}", color = palette.muted,
                            fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, start = 4.dp),
                        )
                    }
                    items(noteHits, key = { "note-" + it.id }) { note ->
                        NoteHitRow(note, palette) { onNotes() }
                    }
                }
            }

            val lastDeleted = undone
            if (lastDeleted != null) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(SmallCardShape).background(palette.raised)
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Chat deleted", color = palette.muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(
                        "Undo", color = palette.tint, fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) {
                            vm.restoreChat(lastDeleted); undone = null
                        }.padding(horizontal = 10.dp, vertical = 6.dp).semantics { contentDescription = "Undo delete chat" },
                    )
                }
            }

            HorizontalDivider(color = palette.border.copy(alpha = .5f))
            Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SidebarTile("Models", "device & GGUF", palette, Modifier.weight(1f), onClick = onModels)
                    SidebarTile("Personas", vm.persona.name, palette, Modifier.weight(1f), onClick = onPersonas)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SidebarTile(
                        "Vault", "${vm.documents.size} doc${if (vm.documents.size == 1) "" else "s"} · cited",
                        palette, Modifier.weight(1f), onClick = onVault,
                    )
                    SidebarTile("Notes", "${vm.notes.size} saved", palette, Modifier.weight(1f), onClick = onNotes)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SidebarTile("Settings", "privacy & data", palette, Modifier.weight(1f), onClick = onSettings)
                    SidebarTile("Theme", if (palette.light) "Light" else "Dark", palette, Modifier.weight(1f)) { vm.toggleTheme() }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    SidebarMiniChip("Export", palette, Modifier.weight(1f), enabled = vm.messages.isNotEmpty(), onClick = onExport)
                    SidebarMiniChip("Backup", palette, Modifier.weight(1f), enabled = vm.chats.any { it.messages.isNotEmpty() } || vm.notes.isNotEmpty(), onClick = onExportAll)
                    SidebarMiniChip("Intro", palette, Modifier.weight(1f), enabled = !locked, onClick = onReplay)
                    SidebarMiniChip("v$APP_VERSION", palette, Modifier.weight(1f), onClick = onAbout)
                    SidebarMiniChip("Clear", palette, Modifier.weight(1f), enabled = vm.messages.isNotEmpty() && !locked) { confirmClear = true }
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(palette.border.copy(alpha = .55f)))
    }

    val doomed = pendingDelete
    if (doomed != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            shape = DialogShape,
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = { Text("Delete this chat?") },
            text = { Text("\"${doomed.title}\" and its messages are removed from this phone. Imported models stay.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val removed = vm.deleteChat(doomed.id)
                        pendingDelete = null
                        if (removed != null) undone = removed
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.warn),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }, colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)) { Text("Keep it") }
            },
        )
    }
    val renameTarget = renaming
    if (renameTarget != null) {
        AlertDialog(
            onDismissRequest = { renaming = null },
            shape = DialogShape,
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = { Text("Rename chat") },
            text = {
                OutlinedTextField(
                    value = renameText, onValueChange = { renameText = it.take(80) }, singleLine = true,
                    placeholder = { Text("Chat title", color = palette.muted, fontSize = 13.sp) },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(color = palette.text, fontSize = 13.5.sp, lineHeight = 19.sp),
                    shape = SmallCardShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.tint.copy(alpha = .65f), unfocusedBorderColor = palette.border.copy(alpha = .5f),
                        cursorColor = palette.tint, focusedContainerColor = palette.raised.copy(alpha = .5f),
                        unfocusedContainerColor = palette.raised.copy(alpha = .4f),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.renameChat(renameTarget.id, renameText); renaming = null },
                    enabled = renameText.isNotBlank(),
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }, colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)) { Text("Cancel") }
            },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            shape = DialogShape,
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
        label, color = if (selected) palette.onAccent else palette.muted, fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        modifier = Modifier.clip(CircleShape)
            .background(if (selected) palette.tint else palette.raised.copy(alpha = .6f))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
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
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = SmallCardShape
    val snippet = remember(chat.messages) { ChatRules.snippet(chat.messages) }
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (active) palette.raised else Color.Transparent),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f).clickable(enabled = !locked || active, role = Role.Button, onClick = onOpen)
                .padding(start = 14.dp, top = 11.dp, bottom = 11.dp, end = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (chat.pinned) Text("◆", color = palette.tint, fontSize = 8.sp, modifier = Modifier.padding(end = 5.dp))
                Text(
                    chat.title, color = palette.text, fontSize = 14.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (snippet.isNotEmpty()) {
                Text(
                    snippet, color = palette.muted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(timeAgo(chat.updatedAt), color = palette.muted, fontSize = 11.sp)
                if (chat.messages.isNotEmpty()) {
                    Text(" · ${chat.messages.size} message${if (chat.messages.size == 1) "" else "s"}", color = palette.muted, fontSize = 11.sp)
                }
                if (streaming) Text(" · Streaming", color = palette.tint, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }
        Text(
            "✎", color = palette.muted, fontSize = 13.sp,
            modifier = Modifier.alpha(if (locked) .35f else 1f).clip(CircleShape)
                .clickable(enabled = !locked, role = Role.Button, onClick = onRename)
                .semantics { contentDescription = "Rename chat" }
                .padding(horizontal = 7.dp, vertical = 9.dp),
        )
        Text(
            if (chat.pinned) "◆" else "◇", color = if (chat.pinned) palette.tint else palette.muted, fontSize = 12.sp,
            modifier = Modifier.alpha(if (locked) .35f else 1f).clip(CircleShape)
                .clickable(enabled = !locked, role = Role.Button, onClick = onPin)
                .semantics { contentDescription = if (chat.pinned) "Unpin chat" else "Pin chat" }
                .padding(horizontal = 7.dp, vertical = 10.dp),
        )
        Text(
            "×", color = palette.muted, fontSize = 16.sp,
            modifier = Modifier.alpha(if (locked) .35f else 1f).clip(CircleShape)
                .clickable(enabled = !locked, role = Role.Button, onClick = onDelete)
                .semantics { contentDescription = "Delete chat" }
                .padding(start = 6.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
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
    val shape = SmallCardShape
    Column(
        modifier.alpha(if (enabled) 1f else .4f).clip(shape).background(palette.raised.copy(alpha = .62f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text(
            title, color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            subtitle, color = palette.muted, fontSize = 10.5.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp),
        )
    }
}

@Composable
private fun SidebarMiniChip(
    label: String,
    palette: Palette,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier.alpha(if (enabled) 1f else .38f).clip(SmallCardShape)
            .background(palette.raised.copy(alpha = .68f))
            .border(1.dp, palette.border.copy(alpha = .32f), SmallCardShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = palette.text, fontSize = 10.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NoteHitRow(note: Note, palette: Palette, onClick: () -> Unit) {
    val shape = SmallCardShape
    Row(
        Modifier.fillMaxWidth().clip(shape).background(palette.raised.copy(alpha = .5f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("✎", color = palette.tint, fontSize = 13.sp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                note.text.replace(Regex("\\s+"), " ").take(84), color = palette.text, fontSize = 13.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text("Note · ${timeAgo(note.updatedAt)}", color = palette.muted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun AdviceBadge(text: String, tone: Color, palette: Palette) {
    Text(
        sentenceLabel(text), color = tone, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .1.sp, maxLines = 1,
        modifier = Modifier.clip(CircleShape).background(tone.copy(alpha = .12f)).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun InfoLine(label: String, value: String, palette: Palette, valueTone: Color? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.5.dp), verticalAlignment = Alignment.Top) {
        Text(
            label, color = palette.muted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.width(66.dp).padding(top = 1.dp),
        )
        Text(value, color = valueTone ?: palette.text, fontSize = 12.5.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun DeviceCard(device: DeviceProfile, plan: SetupPlan, palette: Palette) {
    val shape = CardShape
    Column(
        Modifier.fillMaxWidth().clip(shape).background(palette.raised.copy(alpha = .55f))
            .border(1.dp, palette.border.copy(alpha = .32f), shape).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    device.deviceLabel.ifBlank { "This device" }, color = palette.text, fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    device.osLabel.ifBlank { "platform ${device.platform}" }, color = palette.muted,
                    fontSize = 11.5.sp, modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            AdviceBadge(
                if (plan.engine.usable) "ENGINE READY" else "NO ENGINE",
                if (plan.engine.usable) palette.success else palette.warn, palette,
            )
        }
        Spacer(Modifier.height(8.dp))
        val keyFlags = device.cpuFeatures.filter { it in setOf("asimddp", "asimdhp", "fp16", "i8mm", "bf16", "sve") }.sorted()
        val shortCpu = "${device.primaryAbi.ifBlank { device.platform }} · ${device.cores} cores" +
            if (keyFlags.isNotEmpty()) " · ${keyFlags.joinToString(", ")}" else ""
        InfoLine("CPU", shortCpu, palette)
        InfoLine("RAM", Advisor.memorySummary(device).removePrefix("RAM "), palette, if (device.lowMemory) palette.warn else null)
        InfoLine("Power", Advisor.powerSummary(device), palette, if (Advisor.powerWarnings(device).isNotEmpty()) palette.warn else null)
        InfoLine("GPU", (device.gpuApi ?: "not reported") + " (CPU engine)", palette)
        InfoLine(
            "Engine",
            plan.engine.engine?.let { "${it.id} · ${if (plan.engine.installed) "ready" else "missing"}" }
                ?: "none for this platform",
            palette, if (plan.engine.usable) palette.success else palette.warn,
        )
        Text(
            "Recommendations are based on measured CPU features, free RAM, and storage, never the phone name.",
            color = palette.muted.copy(alpha = .85f), fontSize = 11.sp, lineHeight = 16.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecommendationCard(
    vm: ChatStore,
    plan: SetupPlan,
    palette: Palette,
    locked: Boolean,
    copied: String?,
    onCopy: (String) -> Unit,
    onOpen: (String) -> Unit,
    onPick: () -> Unit,
    onClose: () -> Unit,
) {
    val shape = CardShape
    val rec = plan.recommended
    if (rec == null) {
        Column(
            Modifier.fillMaxWidth().clip(shape).background(palette.warn.copy(alpha = .10f)).padding(16.dp),
        ) {
            Text(
                if (!plan.engine.usable) "No model can run in this build" else "No model fits right now",
                color = palette.text, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(
                plan.warnings.firstOrNull() ?: plan.summary, color = palette.muted, fontSize = 12.5.sp,
                lineHeight = 18.sp, modifier = Modifier.padding(top = 5.dp),
            )
            Text(
                "Chat history, notes, search, and Markdown export keep working without a model. Dæmon.Local never falls back to a cloud service.",
                color = palette.muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp),
            )
        }
        return
    }
    val c = rec.candidate
    val weight = rec.weight
    val v = rec.verification
    val fit = rec.fit
    val verified = rec.verdict == Verdict.PASS
    val tone = if (verified) palette.success else palette.tint
    Column(
        Modifier.fillMaxWidth().clip(shape).background(palette.raised.copy(alpha = .65f))
            .border(1.dp, palette.border.copy(alpha = .32f), shape).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(c.name, color = palette.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "${c.quant} · ${c.paramsLabel} params · ~${formatMb(c.fileMb)}", color = palette.tint,
                    fontSize = 11.5.sp, modifier = Modifier.padding(top = 3.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            AdviceBadge(if (verified) "VERIFIED" else "SUGGESTED", tone, palette)
        }
        Spacer(Modifier.height(8.dp))
        if (fit is Fit.Fits) {
            Text(
                "${shortContext(rec.context)} context suggested · estimated peak ~${formatMb(fit.peakMb)} RAM" +
                    if (fit.tight) " · tight fit" else "",
                color = if (fit.tight) palette.warn else palette.text, fontSize = 12.5.sp, lineHeight = 18.sp,
            )
        }
        Text(rec.reason, color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
        if (v != null) {
            TestFacts(v, palette, Modifier.padding(top = 6.dp))
        }
        FlowRow(
            Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when {
                weight == null -> SheetPill("Import GGUF", palette, enabled = !locked, accent = true, onClick = onPick)
                vm.current == weight -> SheetPill("Open chat", palette, enabled = !locked, accent = true, onClick = onClose)
                else -> SheetPill("Load", palette, enabled = !locked, accent = true) { vm.load(weight) }
            }
            if (weight != null) {
                SheetPill(if (v != null) "Test again" else "Run test", palette, enabled = !locked) { vm.verify(weight) }
            }
            SheetPill(if (copied == c.url) "Copied" else "Copy link", palette, accent = copied == c.url) { onCopy(c.url) }
            OpenPageLink(c.url, palette, onOpen)
        }
        if (weight == null) {
            Text(
                "Download pinned weights over HTTPS with SHA-256 verification, or import a local GGUF to run the speed test.",
                color = palette.muted, fontSize = 10.5.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 7.dp),
            )
        }
    }
}

@Composable
private fun TestFacts(v: VerificationResult, palette: Palette, modifier: Modifier = Modifier) {
    Text(
        "Test at ${shortContext(v.context)}: load ${formatSeconds(v.loadMs)} · first token ${v.firstTokenMs} ms · " +
            "${formatTps(v.decodeTps)} tok/s · ${v.tokens} pieces · prompt ${v.promptTokens} tokens · RAM ${formatMb(v.availBeforeMb)} → ${formatMb(v.availAfterMb)}",
        color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = modifier,
    )
}

@Composable
private fun OpenPageLink(url: String, palette: Palette, onOpen: (String) -> Unit) {
    Text(
        "Open page ↗", color = palette.tint, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { onOpen(url) }
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogCard(
    advice: CandidateAdvice,
    vm: ChatStore,
    palette: Palette,
    locked: Boolean,
    copied: String?,
    onCopy: (String) -> Unit,
    onOpen: (String) -> Unit,
    onPick: () -> Unit,
    onClose: () -> Unit,
) {
    val c = advice.candidate
    val fit = advice.fit
    val weight = advice.weight
    val v = advice.verification
    val verified = advice.status == "VERIFIED"
    val bad = advice.status == "BLOCKED" || advice.status == "SLOW" || advice.status == "UNSTABLE" || advice.status == "FAILED"
    val badge = when {
        advice.recommended -> if (verified) "VERIFIED" else "SUGGESTED"
        verified -> "VERIFIED"
        bad -> advice.status
        fit is Fit.Fits -> if (fit.tight) "FITS · TIGHT" else "FITS · ${shortContext(advice.context)}"
        else -> "UNTESTED"
    }
    val tone = when {
        verified -> palette.success
        advice.recommended -> palette.accent
        bad || (fit is Fit.Fits && fit.tight) -> palette.warn
        else -> palette.muted
    }
    val shape = SmallCardShape
    Column(
        Modifier.fillMaxWidth().clip(shape).background(if (advice.recommended) palette.tint.copy(alpha = .10f) else palette.raised.copy(alpha = .55f))
            .border(1.dp, palette.border.copy(alpha = .28f), shape).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(c.name, color = palette.text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "${c.quant} · ~${formatMb(c.fileMb)} · ${c.paramsLabel} params", color = palette.tint,
                    fontSize = 11.5.sp, modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            AdviceBadge(badge, tone, palette)
        }
        Text(c.note, color = palette.muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 7.dp))
        val fitLine = when (fit) {
            is Fit.Fits -> "On this phone: ~${formatMb(fit.peakMb)} peak RAM at ${shortContext(advice.context)} context." +
                if (fit.tight) " Tight fit, use 1K if it struggles." else ""
            is Fit.Blocked -> fit.explanation
        }
        Text(
            fitLine, color = if (bad || fit is Fit.Blocked || (fit is Fit.Fits && fit.tight)) palette.warn else palette.muted,
            fontSize = 11.5.sp, lineHeight = 16.5.sp, modifier = Modifier.padding(top = 5.dp),
        )
        val mem = advice.memory
        if (mem != null) {
            val safe = mem.safeBudgetBytes?.takeIf { it > 0 }?.let { " (${formatMb((it / 1_000_000L).toInt())} safe)" } ?: ""
            Text(
                "RAM estimate: ~${formatMb(mem.peakMb)} peak$safe · ${mem.verdict.label}" +
                    if (mem.usedHeaderMetadata) " · GGUF header" else "",
                color = if (mem.verdict == MemoryVerdict.TIGHT || mem.verdict == MemoryVerdict.RISKY || mem.verdict == MemoryVerdict.OVERFLOW) palette.warn else palette.muted,
                fontSize = 11.sp, lineHeight = 15.5.sp, modifier = Modifier.padding(top = 3.dp),
            )
        }
        if (v != null) {
            TestFacts(v, palette, Modifier.padding(top = 5.dp))
            if (v.verdict != Verdict.PASS) {
                Text(v.message, color = palette.warn, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp))
            }
        } else if (fit is Fit.Fits) {
            Text(advice.reason, color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp))
        }
        FlowRow(
            Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when {
                weight == null -> SheetPill("Import GGUF", palette, enabled = !locked, onClick = onPick)
                vm.current == weight -> SheetPill("Open chat", palette, enabled = !locked, accent = true, onClick = onClose)
                else -> SheetPill("Load", palette, enabled = !locked, accent = advice.recommended) { vm.load(weight) }
            }
            if (weight != null) {
                SheetPill(if (v != null) "Test again" else "Run test", palette, enabled = !locked) { vm.verify(weight) }
            }
            SheetPill(if (copied == c.url) "Copied" else "Copy link", palette, accent = copied == c.url) { onCopy(c.url) }
            OpenPageLink(c.url, palette, onOpen)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ModelsSheet(vm: ChatStore, onClose: () -> Unit, onPick: () -> Unit, palette: Palette) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var remove by remember { mutableStateOf<Weight?>(null) }
    var copied by remember { mutableStateOf<String?>(null) }
    var showAllPinned by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied != null) {
            delay(1600)
            copied = null
        }
    }
    LaunchedEffect(Unit) { vm.refreshDevice() }
    val locked = vm.busy != null || vm.isGenerating
    val plan = vm.plan
    val device = vm.device
    val copy: (String) -> Unit = { url ->
        clipboard.setText(AnnotatedString(url))
        copied = url
        Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
    }
    val open: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    ModalBottomSheet(
        onDismissRequest = onClose,
        shape = ModalSheetShape,
        containerColor = palette.surface,
        contentColor = palette.text,
        scrimColor = palette.scrim,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { BottomSheetDefaults.DragHandle(color = palette.border) },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
        ) {
            KickerFlag("Adaptive setup", palette, accent = true)
            Spacer(Modifier.height(10.dp))
            Text("Models", color = palette.text, fontFamily = Serif, fontSize = 34.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.4).sp)
            Text(
                "Choose a local GGUF model, verify speed on this phone, or download pinned weights directly over HTTPS.",
                color = palette.muted, fontSize = 13.5.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 5.dp),
            )
            Spacer(Modifier.height(14.dp))

            Row(
                Modifier.fillMaxWidth().alpha(if (locked) .45f else 1f).clip(CardShape).background(palette.accent)
                    .clickable(enabled = !locked, role = Role.Button, onClick = onPick)
                    .padding(horizontal = 18.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(palette.onAccent.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                    Text("＋", color = palette.onAccent, fontSize = 18.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Import GGUF", color = palette.onAccent, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("Choose a model from this phone", color = palette.onAccent.copy(alpha = .72f), fontSize = 11.5.sp, modifier = Modifier.padding(top = 1.dp))
                }
                Text("→", color = palette.onAccent, fontSize = 18.sp, fontWeight = FontWeight.Medium)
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

            Row(
                Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 9.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    "On this phone", color = palette.muted, fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = .1.sp,
                )
                if (vm.models.isNotEmpty()) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${vm.models.size} model${if (vm.models.size == 1) "" else "s"} · ${humanSize(vm.models.sumOf { it.bytes })}",
                        color = palette.muted.copy(alpha = .8f), fontSize = 11.sp,
                    )
                }
            }
            if (vm.models.isEmpty()) {
                Text(
                    "No models imported yet. Download one from the catalog below or import a local GGUF.",
                    color = palette.muted, fontSize = 13.sp, lineHeight = 19.sp,
                    modifier = Modifier.fillMaxWidth().clip(SmallCardShape).background(palette.raised.copy(alpha = .55f)).padding(16.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    vm.models.forEach { w ->
                        LibraryRow(w, libraryMemory(w, device, plan.engine), vm, palette, locked, copied, copy, open, onClose) { remove = w }
                    }
                }
            }

            SectionLabel("SUGGESTED FOR THIS PHONE", palette)
            RecommendationCard(vm, plan, palette, locked, copied, copy, open, onPick, onClose)
            if (plan.recommended != null && plan.warnings.isNotEmpty()) {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    plan.warnings.forEach { line ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text("•", color = palette.warn, fontSize = 11.sp, modifier = Modifier.padding(end = 6.dp, top = 1.dp))
                            Text(line, color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            SectionLabel("THIS DEVICE", palette)
            DeviceCard(device, plan, palette)

            SectionLabel("PINNED STARTER CATALOG", palette)
            Text(
                "Curated GGUF links with pinned sizes, SHA-256 hashes, and licenses. Download directly over HTTPS with SHA-256 verification, or open a source page in your browser. Vision projector links are listed, but image input is not supported in this build.",
                color = palette.muted, fontSize = 11.5.sp, lineHeight = 17.sp, modifier = Modifier.padding(bottom = 9.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val shownPinned = if (showAllPinned) PinnedCatalog.ordered else PinnedCatalog.ordered.take(5)
                shownPinned.forEach { model ->
                    val imported = vm.models.firstOrNull { it.pinned?.id == model.id || it.name.equals(model.filename, ignoreCase = true) }
                    StarterRow(
                        model, imported, palette, copied, copy, open, onPick,
                        downloading = vm.downloadingId == model.id,
                        locked = locked,
                        onDownload = { vm.downloadPinnedModel(model) },
                        onCancelDownload = { vm.cancelDownload() },
                    )
                }
                if (PinnedCatalog.all.size > 5) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        SheetPill(
                            if (showAllPinned) "Show fewer" else "Show all ${PinnedCatalog.all.size} pinned models",
                            palette,
                        ) { showAllPinned = !showAllPinned }
                    }
                }
            }

            SectionLabel("MODEL CATALOG", palette)
            Text(
                "Download pinned models directly over HTTPS with SHA-256 verification, or import a text Instruct GGUF (Q4 or smaller, not an mmproj file). Sizing is estimated; the on-device test is the proof.",
                color = palette.muted, fontSize = 11.5.sp, lineHeight = 17.sp, modifier = Modifier.padding(bottom = 9.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                plan.candidates.forEach { advice ->
                    CatalogCard(advice, vm, palette, locked, copied, copy, open, onPick, onClose)
                }
                Column(
                    Modifier.fillMaxWidth().clip(SmallCardShape).background(palette.raised.copy(alpha = .55f)).padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("More GGUF instruct models", color = palette.text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("Browse Hugging Face", color = palette.tint, fontSize = 11.5.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        SheetPill(if (copied == ModelCatalog.BROWSE_URL) "Copied" else "Copy link", palette, accent = copied == ModelCatalog.BROWSE_URL) { copy(ModelCatalog.BROWSE_URL) }
                    }
                    Text(
                        "Pick a text Instruct GGUF, not an mmproj file, and prefer Q4 or smaller. Any GGUF can be imported and tested, including ones not listed here.",
                        color = palette.muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 7.dp),
                    )
                    OpenPageLink(ModelCatalog.BROWSE_URL, palette, open)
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
                        shortContext(n) + if (n > 4096) " ✦" else "", fontSize = 12.5.sp,
                        color = if (on) palette.onAccent else palette.text, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        modifier = Modifier.alpha(if (vm.isGenerating) .45f else 1f).clip(CircleShape)
                            .background(if (on) palette.accent else palette.raised.copy(alpha = .7f))
                            .clickable(enabled = !vm.isGenerating, role = Role.Button) { vm.updateContext(n) }
                            .padding(horizontal = 15.dp, vertical = 9.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val current = vm.current
            val currentCandidate = current?.let { ModelCatalog.match(it) }
            if (current != null && currentCandidate != null) {
                Text(
                    "Suggested context for ${currentCandidate.name} on this phone: ${shortContext(Advisor.suggestContext(device, plan.engine, currentCandidate, current))}.",
                    color = palette.text, fontSize = 11.5.sp, lineHeight = 16.5.sp,
                )
            }
            val stats = vm.contextSnapshot
            if (current != null && vm.effectiveContext < vm.context) {
                Text(
                    "This model declares a limit of ${shortContext(vm.effectiveContext)} tokens; the larger window will be clipped.",
                    color = palette.warn, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (stats != null) {
                Text(
                    "Last run: ${stats.tokens} / ${stats.limit} prompt tokens, ${stats.reserve} reserved for the reply" +
                        if (stats.dropped > 0) ", ${stats.dropped} older messages skipped." else ".",
                    color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp),
                )
            }
            Text(
                if (vm.context > 4096) "Experimental. A larger window costs RAM and takes longer to process. Drop back to 2K if the phone struggles."
                else "2K is a safe starting point. Longer contexts use more memory and take longer to process. Changing context applies to the next reply.",
                color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    val target = remove
    if (target != null) {
        AlertDialog(
            onDismissRequest = { remove = null },
            shape = DialogShape,
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = { Text("Remove model?") },
            text = { Text("This deletes the app's private copy of ${target.label} and its test result, not the original file.") },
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

private fun libraryMemory(w: Weight, device: DeviceProfile, engine: EngineSelection): MemoryEstimate? {
    if (w.header == null) return null
    val candidate = ModelCatalog.match(w) ?: ModelCatalog.balanced
    val context = Advisor.suggestContext(device, engine, candidate, w)
    return Advisor.estimateMemory(device, candidate, context, w)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StarterRow(
    model: PinnedModel,
    imported: Weight?,
    palette: Palette,
    copied: String?,
    onCopy: (String) -> Unit,
    onOpen: (String) -> Unit,
    onPick: () -> Unit,
    downloading: Boolean = false,
    locked: Boolean = false,
    onDownload: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
) {
    val shape = SmallCardShape
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (imported != null) palette.tint.copy(alpha = .10f) else palette.raised.copy(alpha = .55f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(model.name, color = palette.text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "${model.quant ?: "GGUF"} · ${humanSize(model.sizeBytes)}" +
                        (model.companion?.let { " + ${humanSize(it.sizeBytes)} projector" } ?: ""),
                    color = palette.tint, fontSize = 11.5.sp, modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (imported != null) {
                Spacer(Modifier.width(8.dp))
                AdviceBadge("IN LIBRARY", palette.success, palette)
            }
        }
        Text(model.description, color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 7.dp))
        if (model.isVision) {
            Text(
                "Vision projector: image input is not supported in this build. Copy the projector link if you use another runtime.",
                color = palette.warn, fontSize = 10.5.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 4.dp),
            )
        }
        Text(
            "${model.license} · ${model.repo}",
            color = palette.muted.copy(alpha = .88f), fontSize = 11.sp, lineHeight = 15.5.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            "SHA-256 ${model.sha256.take(16)}…",
            color = palette.muted.copy(alpha = .78f), fontSize = 11.sp, lineHeight = 15.5.sp,
            modifier = Modifier.padding(top = 2.dp),
        )
        if (imported != null) {
            val tone = when (imported.hashStatus) {
                HashStatus.VERIFIED -> palette.success
                HashStatus.MISMATCH -> palette.warn
                else -> palette.muted
            }
            Text(
                "Imported copy: ${imported.hashStatus.label}",
                color = tone, fontSize = 10.5.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 4.dp),
            )
        }
        FlowRow(
            Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (imported == null) {
                if (downloading) {
                    SheetPill("Cancel", palette, accent = true, onClick = onCancelDownload)
                } else {
                    SheetPill("Download", palette, accent = model.featured, enabled = !locked, onClick = onDownload)
                }
                SheetPill("Import GGUF", palette, onClick = onPick)
            }
            SheetPill(if (copied == model.downloadUrl) "Copied" else "Copy link", palette, accent = copied == model.downloadUrl) {
                onCopy(model.downloadUrl)
            }
            OpenPageLink(model.downloadUrl, palette, onOpen)
            val companionUrl = model.companionUrl
            if (model.companion != null && companionUrl != null) {
                SheetPill(if (copied == companionUrl) "Copied" else "Copy projector link", palette, accent = copied == companionUrl) {
                    onCopy(companionUrl)
                }
                OpenPageLink(companionUrl, palette, onOpen)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryRow(
    w: Weight,
    memory: MemoryEstimate?,
    vm: ChatStore,
    palette: Palette,
    locked: Boolean,
    copied: String?,
    onCopy: (String) -> Unit,
    onOpen: (String) -> Unit,
    onClose: () -> Unit,
    onRemove: () -> Unit,
) {
    val ready = w == vm.current
    val v = vm.verifications[w.id]
    val c = ModelCatalog.match(w)
    val quant = ModelCatalog.quantOf(w.name) ?: c?.quant
    val pinned = w.pinned
    val hash = w.hashStatus
    val header = w.header
    var expanded by remember(w.id) { mutableStateOf(false) }
    val headerText = header?.let { h ->
        buildList<String> {
            h.architecture?.takeIf { it.isNotBlank() }?.let { add(it) }
            h.layerCount?.let { add("$it layers") }
            h.embeddingLength?.let { add("d$it") }
            h.effectiveKvHeads?.let { add("$it kv heads") }
            h.contextLength?.let { add("${shortContext(it)} ctx") }
            h.slidingWindow?.let { add("${shortContext(it)} sliding") }
        }.joinToString(" · ")
    }
    val shape = CardShape
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (ready) palette.tint.copy(alpha = .10f) else palette.raised.copy(alpha = .65f))
            .border(1.dp, if (ready) palette.tint.copy(alpha = .4f) else palette.border.copy(alpha = .32f), shape)
            .padding(start = 16.dp, top = 14.dp, bottom = 12.dp, end = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable(enabled = !locked && !ready, role = Role.Button) {
                    if (ready) onClose() else vm.load(w)
                },
            ) {
                Text(
                    w.label, color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildList {
                        if (ready) add("Loaded")
                        add(humanSize(w.bytes))
                        add(quant ?: "Custom GGUF")
                    }.joinToString(" · "),
                    color = if (ready) palette.tint else palette.muted, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            SheetPill(if (ready) "Open" else "Load", palette, enabled = !locked || ready, accent = !ready) {
                if (ready) onClose() else vm.load(w)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val (label, tone) = when (v?.verdict) {
                Verdict.PASS -> "Tested · ${formatTps(v.decodeTps)} tok/s" to palette.success
                Verdict.SLOW -> "Slow · ${formatTps(v.decodeTps)} tok/s" to palette.warn
                Verdict.UNSTABLE -> "Unstable" to palette.warn
                Verdict.FAILED -> "Failed" to palette.warn
                null -> "Untested" to palette.muted
            }
            AdviceBadge(label, tone, palette)
            val memBit = memory?.let { "~${formatMb(it.peakMb)} peak" }
            val statusSub = when {
                v == null -> memBit ?: "Run a quick speed check"
                v.verdict == Verdict.PASS -> listOfNotNull("${shortContext(v.context)} ctx", memBit).joinToString(" · ")
                else -> "${shortContext(v.context)} ctx · check failed"
            }
            Text(
                statusSub,
                color = palette.muted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SheetPill(if (v != null) "Test again" else "Run test", palette, enabled = !locked, accent = v == null) { vm.verify(w) }
            SheetPill(if (expanded) "Hide details" else "Details", palette) { expanded = !expanded }
            Spacer(Modifier.weight(1f))
            Text(
                "Remove", color = palette.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.alpha(if (locked) .35f else 1f).clip(CircleShape)
                    .clickable(enabled = !locked, role = Role.Button, onClick = onRemove)
                    .semantics { contentDescription = "Remove model" }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        if (expanded) {
            HorizontalDivider(color = palette.border.copy(alpha = .35f), modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))
            Text(
                pinned?.let { "Pinned model · ${it.license} · ${it.repo}" } ?: "Custom GGUF · not in the pinned starter catalog",
                color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp,
            )
            val hashTone = when (hash) {
                HashStatus.VERIFIED -> palette.success
                HashStatus.MISMATCH -> palette.warn
                else -> palette.muted
            }
            Text(
                when (hash) {
                    HashStatus.VERIFIED -> "SHA-256 verified · ${w.sha256.take(16)}…"
                    HashStatus.MISMATCH -> "SHA-256 mismatch · pinned ${pinned?.sha256?.take(12) ?: "hash"}…"
                    HashStatus.UNHASHED -> "SHA-256 not recorded · import again to verify"
                    HashStatus.UNPINNED -> if (w.sha256.isNotBlank()) "SHA-256 ${w.sha256.take(16)}…" else "SHA-256 not recorded"
                },
                color = hashTone, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp),
            )
            if (header != null && !headerText.isNullOrBlank()) {
                Text(
                    "GGUF v${header.version} · $headerText",
                    color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (memory != null) {
                val safe = memory.safeBudgetBytes?.takeIf { it > 0 }?.let { " (${formatMb((it / 1_000_000L).toInt())} safe)" } ?: ""
                Text(
                    "RAM estimate: ~${formatMb(memory.peakMb)} peak at ${shortContext(memory.contextSize)} · ${memory.verdict.label}$safe",
                    color = if (memory.verdict == MemoryVerdict.TIGHT || memory.verdict == MemoryVerdict.RISKY || memory.verdict == MemoryVerdict.OVERFLOW) palette.warn else palette.muted,
                    fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (v != null) {
                TestFacts(v, palette, Modifier.padding(top = 4.dp))
                if (v.verdict != Verdict.PASS) {
                    Text(v.message, color = palette.warn, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
                }
                if (v.reply.isNotBlank()) {
                    Text(
                        "Reply: ${v.reply.replace(Regex("\\s+"), " ").take(100)}",
                        color = palette.muted.copy(alpha = .85f), fontSize = 11.sp, lineHeight = 16.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            if (c != null) {
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    SheetPill(if (copied == c.url) "Copied" else "Copy link", palette, accent = copied == c.url) { onCopy(c.url) }
                    OpenPageLink(c.url, palette, onOpen)
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, palette: Palette) {
    Text(
        sentenceLabel(text), color = palette.muted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
        letterSpacing = .1.sp, modifier = Modifier.padding(top = 22.dp, bottom = 9.dp),
    )
}

@Composable
private fun SheetPill(label: String, palette: Palette, enabled: Boolean = true, accent: Boolean = false, onClick: () -> Unit) {
    Text(
        label, color = if (!enabled) palette.muted.copy(alpha = .5f) else if (accent) palette.onAccent else palette.text,
        fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(CircleShape)
            .background(if (accent && enabled) palette.accent else palette.raised.copy(alpha = .85f))
            .then(if (accent && enabled) Modifier else Modifier.border(1.dp, palette.border.copy(alpha = .35f), CircleShape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotesSheet(
    vm: ChatStore,
    onClose: () -> Unit,
    palette: Palette,
    initialQuery: String = "",
    onExportNotes: (String, String) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    var editing by remember { mutableStateOf<Note?>(null) }
    var editText by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<Note?>(null) }
    val search = query.trim()
    val visible = vm.notes
        .filter { search.isEmpty() || it.text.contains(search, true) }
        .sortedByDescending { it.updatedAt }
    val add: () -> Unit = { if (vm.addNote(draft)) draft = "" }

    ModalBottomSheet(
        onDismissRequest = onClose,
        shape = ModalSheetShape,
        containerColor = palette.surface,
        contentColor = palette.text,
        scrimColor = palette.scrim,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { BottomSheetDefaults.DragHandle(color = palette.border) },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    KickerFlag("Private notes", palette, accent = true)
                    Spacer(Modifier.height(10.dp))
                    Text("Notes", color = palette.text, fontFamily = Serif, fontSize = 34.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.4).sp)
                }
                Spacer(Modifier.width(10.dp))
                SheetPill("Export notes .md", palette, enabled = vm.notes.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    onExportNotes(ChatExport.notesMarkdown(vm.notes, now), ChatExport.notesFileName(now))
                }
            }
            Text(
                "Notes live in this app's private storage. They work with or without a model, show up in sidebar search, and are never uploaded.",
                color = palette.muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(4000) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Write a note…", color = palette.muted, fontSize = 14.sp) },
                textStyle = TextStyle(color = palette.text, fontSize = 14.5.sp, lineHeight = 21.sp),
                minLines = 2, maxLines = 6,
                shape = SmallCardShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.tint.copy(alpha = .65f),
                    unfocusedBorderColor = palette.border.copy(alpha = .5f),
                    cursorColor = palette.tint,
                    focusedContainerColor = palette.raised.copy(alpha = .5f),
                    unfocusedContainerColor = palette.raised.copy(alpha = .4f),
                ),
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${draft.length} / 4000", color = palette.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                SheetPill("Save note", palette, enabled = draft.isNotBlank(), accent = true, onClick = add)
            }
            if (vm.notes.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clip(CircleShape).background(palette.raised.copy(alpha = .55f)).padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("⌕", color = palette.muted, fontSize = 15.sp)
                    BasicTextField(
                        value = query, onValueChange = { query = it.take(80) },
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 12.dp), singleLine = true,
                        textStyle = TextStyle(color = palette.text, fontSize = 14.sp), cursorBrush = SolidColor(palette.tint),
                        decorationBox = { inner ->
                            if (query.isEmpty()) Text("Search notes", color = palette.muted, fontSize = 13.5.sp)
                            inner()
                        },
                    )
                    if (query.isNotEmpty()) {
                        Text(
                            "×", color = palette.muted, fontSize = 16.sp,
                            modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { query = "" }
                                .semantics { contentDescription = "Clear note search" }.padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                }
            }
            SectionLabel(if (search.isEmpty()) "SAVED  /  ${vm.notes.size}" else "MATCHES  /  ${visible.size} OF ${vm.notes.size}", palette)
            if (visible.isEmpty()) {
                Text(
                    when {
                        vm.notes.isEmpty() -> "No notes yet. Write one above; it stays on this phone."
                        else -> "No notes match that search."
                    },
                    color = palette.muted, fontSize = 13.sp, lineHeight = 19.sp,
                    modifier = Modifier.fillMaxWidth().clip(SmallCardShape).background(palette.raised.copy(alpha = .55f)).padding(16.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    visible.forEach { note ->
                        val shape = SmallCardShape
                        Column(
                            Modifier.fillMaxWidth().clip(shape).background(palette.raised.copy(alpha = .68f))
                                .border(1.dp, palette.border.copy(alpha = .3f), shape).padding(horizontal = 16.dp, vertical = 13.dp),
                        ) {
                            Text(note.text, color = palette.text, fontSize = 14.sp, lineHeight = 21.sp)
                            TextButton(onClick = { vm.toggleMemory(note.id) }) { Text(if(note.remembered) "● Remembered · forget" else "◯ Use as memory", color = palette.tint, fontSize = 12.sp) }
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(timeAgo(note.updatedAt), color = palette.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                Text(
                                    "Edit", color = palette.tint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { editing = note; editText = note.text }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                                Text(
                                    "Delete", color = palette.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                                    modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { pendingDelete = note }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val edit = editing
    if (edit != null) {
        AlertDialog(
            onDismissRequest = { editing = null },
            shape = DialogShape,
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = { Text("Edit note") },
            text = {
                OutlinedTextField(
                    value = editText, onValueChange = { editText = it.take(4000) }, modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(color = palette.text, fontSize = 14.5.sp, lineHeight = 21.sp), minLines = 3, maxLines = 8,
                    shape = SmallCardShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.tint.copy(alpha = .65f), unfocusedBorderColor = palette.border.copy(alpha = .5f),
                        cursorColor = palette.tint, focusedContainerColor = palette.raised.copy(alpha = .5f),
                        unfocusedContainerColor = palette.raised.copy(alpha = .4f),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.updateNote(edit.id, editText); editing = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }, colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)) { Text("Cancel") }
            },
        )
    }
    val doomed = pendingDelete
    if (doomed != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            shape = DialogShape,
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = { Text("Delete this note?") },
            text = { Text("\"${doomed.text.replace(Regex("\\s+"), " ").take(60)}\" is removed from this phone.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteNote(doomed.id); pendingDelete = null }, colors = ButtonDefaults.textButtonColors(contentColor = palette.warn)) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }, colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)) { Text("Keep it") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonasSheet(vm: ChatStore, onClose: () -> Unit, palette: Palette) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        shape = ModalSheetShape,
        containerColor = palette.surface,
        contentColor = palette.text,
        scrimColor = palette.scrim,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { BottomSheetDefaults.DragHandle(color = palette.border) },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
        ) {
            KickerFlag("Voice and temperature", palette, accent = true)
            Spacer(Modifier.height(10.dp))
            Text("Personas", color = palette.text, fontFamily = Serif, fontSize = 34.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.4).sp)
            Text(
                "A persona sets the system prompt and sampling temperature for every reply in all chats. Switching mid-chat changes the next answer, not the history.",
                color = palette.muted, fontSize = 13.5.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 5.dp),
            )
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Personas.all.forEach { p ->
                    val on = p.id == vm.persona.id
                    val shape = CardShape
                    Column(
                        Modifier.fillMaxWidth().clip(shape)
                            .background(if (on) palette.tint.copy(alpha = .12f) else palette.raised.copy(alpha = .7f))
                            .border(1.dp, if (on) palette.tint.copy(alpha = .45f) else palette.border.copy(alpha = .3f), shape)
                            .clickable(role = Role.Button) { vm.selectPersona(p.id); onClose() }
                            .padding(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p.name, color = palette.text, fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold)
                            if (on) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Selected", color = palette.onAccent, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clip(CircleShape).background(palette.tint).padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            Text(
                                String.format(Locale.US, "Temp %.2f", p.temperature), color = palette.muted,
                                fontSize = 11.5.sp,
                            )
                        }
                        Text(p.tagline, color = palette.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp))
                        Text(
                            p.systemPrompt, color = palette.muted.copy(alpha = .8f), fontSize = 12.sp, lineHeight = 18.sp,
                            fontStyle = FontStyle.Italic, modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
            Text(
                "Temperature is clamped between 0 and 1.5 on device. Lower is steadier; higher is more varied and more likely to drift.",
                color = palette.muted, fontSize = 11.5.sp, lineHeight = 16.5.sp, modifier = Modifier.padding(top = 14.dp),
            )
        }
    }
}

@Composable
internal fun AboutDialog(onClose: () -> Unit, palette: Palette) {
    AlertDialog(
        onDismissRequest = onClose,
        shape = DialogShape,
        containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(16.dp)).background(palette.tint.copy(alpha = .14f)),
                    contentAlignment = Alignment.Center,
                ) { Mark(Modifier.size(29.dp), palette.tint) }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Dæmon.Local", fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = (-0.3).sp)
                    Text(
                        "Version $APP_VERSION · on device", fontSize = 11.5.sp,
                        color = palette.muted, modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(
                    "A pocket-sized local model runner with a private vault. Your prompts, chats, vault documents, and imported GGUF files stay in this app's private storage.",
                    fontSize = 13.5.sp, lineHeight = 20.sp,
                )
                AboutLine("Offline by default, HTTPS only", "Chats and Vault stay on-device. Online mode and pinned model downloads use HTTPS only when you enable them.", palette)
                AboutLine("Runs on CPU", "Inference is powered by a pinned llama.cpp build.", palette)
                AboutLine("Bring your own model", "Import a text Instruct GGUF, or download a pinned starter over HTTPS. No weights are bundled.", palette)
                Text(
                    "llama.cpp is MIT licensed. See third_party/llama.cpp.LICENSE in the source tree.",
                    fontSize = 11.sp, lineHeight = 16.sp, color = palette.muted.copy(alpha = .85f),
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
        Box(Modifier.padding(top = 6.dp).size(5.dp).background(palette.tint, CircleShape))
        Spacer(Modifier.width(9.dp))
        Column {
            Text(title, color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(body, color = palette.muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SettingsSheet(vm: ChatStore, onClose: () -> Unit, palette: Palette) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var confirmWipe by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onClose,
        shape = ModalSheetShape,
        containerColor = palette.surface,
        contentColor = palette.text,
        scrimColor = palette.scrim,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { BottomSheetDefaults.DragHandle(color = palette.border) },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
        ) {
            KickerFlag("On-device controls", palette, accent = true)
            Spacer(Modifier.height(10.dp))
            Text("Settings", color = palette.text, fontFamily = Serif, fontSize = 34.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.4).sp)
            Text(
                "Offline is the default. Online mode and in-app downloads are opt-in and use HTTPS only.",
                color = palette.muted, fontSize = 13.5.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 5.dp),
            )

            SectionLabel("Online mode", palette)
            var apiUrl by remember(vm.cloudConfig.baseUrl) { mutableStateOf(vm.cloudConfig.baseUrl) }
            var apiModel by remember(vm.cloudConfig.model) { mutableStateOf(vm.cloudConfig.model) }
            var apiKey by remember(vm.cloudConfig.apiKey) { mutableStateOf(vm.cloudConfig.apiKey) }
            var includeVaultOnline by remember(vm.cloudConfig.includeVault) { mutableStateOf(vm.cloudConfig.includeVault) }
            var profileText by remember(vm.profileMd) { mutableStateOf(vm.profileMd) }
            val fieldShape = RoundedCornerShape(14.dp)
            val appSwitchColors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent, checkedTrackColor = palette.tint,
                uncheckedThumbColor = palette.muted, uncheckedTrackColor = palette.raised,
                uncheckedBorderColor = palette.border,
            )
            Column(
                Modifier.fillMaxWidth().clip(CardShape).background(palette.raised.copy(alpha = .55f))
                    .border(1.dp, palette.border.copy(alpha = .32f), CardShape).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CloudPresets.all.forEach { preset ->
                        SheetPill(preset.label, palette, accent = apiUrl == preset.baseUrl) {
                            apiUrl = preset.baseUrl; apiModel = preset.defaultModel
                        }
                    }
                }
                OutlinedTextField(value = apiUrl, onValueChange = { apiUrl = it }, label = { Text("HTTPS base URL") }, shape = fieldShape, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = apiModel, onValueChange = { apiModel = it }, label = { Text("Model ID") }, shape = fieldShape, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = apiKey, onValueChange = { apiKey = it }, label = { Text("API key (local only)") },
                    shape = fieldShape, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Share Vault excerpts online", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("Off by default so local PDFs stay private.", color = palette.muted, fontSize = 11.5.sp)
                    }
                    Switch(checked = includeVaultOnline, onCheckedChange = { includeVaultOnline = it }, colors = appSwitchColors)
                }
                SheetPill("Save online settings", palette, accent = true) {
                    vm.saveCloudConfig(CloudConfig(apiUrl, apiKey, apiModel, includeVaultOnline))
                    Toast.makeText(context, "Online settings saved", Toast.LENGTH_SHORT).show()
                }
            }

            SectionLabel("Profile & preferences", palette)
            Column(
                Modifier.fillMaxWidth().clip(CardShape).background(palette.raised.copy(alpha = .55f))
                    .border(1.dp, palette.border.copy(alpha = .32f), CardShape).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Personal context included in Chat and Online. Excluded in grounded Vault mode so citations stay strict.",
                    color = palette.muted, fontSize = 12.sp, lineHeight = 17.sp,
                )
                OutlinedTextField(
                    value = profileText, onValueChange = { profileText = it.take(4000) },
                    label = { Text("About me, tone, preferences") }, shape = fieldShape, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth(),
                )
                SheetPill("Save profile", palette, accent = true) {
                    vm.saveProfile(profileText)
                    Toast.makeText(context, "Profile saved", Toast.LENGTH_SHORT).show()
                }
            }

            SectionLabel("PRIVACY", palette)
            Row(
                Modifier.fillMaxWidth().clip(CardShape).background(palette.raised.copy(alpha = .55f))
                    .border(1.dp, palette.border.copy(alpha = .32f), CardShape).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Screen privacy", color = palette.text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Blocks screenshots and screen recording of Dæmon.Local with Android's secure-window flag. It does not change what the app stores.",
                        color = palette.muted, fontSize = 12.sp, lineHeight = 17.sp,
                        modifier = Modifier.padding(top = 3.dp, end = 8.dp),
                    )
                }
                Switch(
                    checked = vm.screenPrivacy, onCheckedChange = { vm.changeScreenPrivacy(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.onAccent, checkedTrackColor = palette.tint,
                        uncheckedThumbColor = palette.muted, uncheckedTrackColor = palette.raised,
                        uncheckedBorderColor = palette.border,
                    ),
                )
            }

            SectionLabel("DIAGNOSTICS", palette)
            Row(
                Modifier.fillMaxWidth().clip(CardShape).background(palette.raised.copy(alpha = .55f))
                    .border(1.dp, palette.border.copy(alpha = .32f), CardShape).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Copy diagnostics", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Device readings, engine choice, model test results, vault passage counts, and item counts. No chats, prompts, note text, or document text.",
                        color = palette.muted, fontSize = 12.sp, lineHeight = 17.sp,
                        modifier = Modifier.padding(top = 3.dp, end = 8.dp),
                    )
                }
                SheetPill("Copy", palette, accent = true) {
                    val report = Diagnostics.report(
                        APP_VERSION, vm.device, vm.plan, vm.chats.size, vm.notes.size,
                        vm.models, vm.verifications, vm.screenPrivacy,
                        vaultDocuments = vm.documents.size,
                        vaultChunks = vm.documents.sumOf { it.chunkCount },
                    )
                    clipboard.setText(AnnotatedString(report))
                    Toast.makeText(context, "Diagnostics copied", Toast.LENGTH_SHORT).show()
                }
            }

            SectionLabel("LOCAL DATA", palette)
            Column(
                Modifier.fillMaxWidth().clip(CardShape).background(palette.warn.copy(alpha = .09f))
                    .border(1.dp, palette.warn.copy(alpha = .28f), CardShape).padding(16.dp),
            ) {
                Text("Wipe all local data", color = palette.text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Removes chats, notes, vault documents and their search passages, drafts, imported models and their private copies, test results, and settings. This cannot be undone.",
                    color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 3.dp),
                )
                Spacer(Modifier.height(10.dp))
                SheetPill("Wipe everything", palette, enabled = vm.busy == null && !vm.isGenerating) { confirmWipe = true }
            }

            Text(
                "Dæmon.Local v$APP_VERSION · no account · offline by default · llama.cpp (MIT) is packaged as native code. Source and licenses: see the repository.",
                color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp,
                modifier = Modifier.padding(top = 18.dp),
            )
        }
    }
    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            shape = DialogShape,
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = { Text("Wipe everything?") },
            text = { Text("This removes every chat, note, vault document and its search passages, draft, imported model, test result, and setting from this phone. Original files in your Downloads are not touched. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = { confirmWipe = false; vm.wipeAll(); onClose() },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.warn),
                ) { Text("Wipe") }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipe = false }, colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)) { Text("Keep my data") }
            },
        )
    }
}
