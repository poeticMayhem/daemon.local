package app.offllm

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private fun charsLabel(n: Int): String =
    if (n >= 1_000) String.format(Locale.US, "%.1fk chars", n / 1000.0) else "$n chars"

@Composable
internal fun VaultPill(count: Int, palette: Palette, grounded: Boolean = false, scope: String = "", onClick: () -> Unit) {
    val label = when {
        grounded && scope.isNotBlank() -> "Grounded · $scope"
        grounded -> "Grounded · $count"
        scope.isNotBlank() -> "Vault · $scope"
        else -> "Vault $count"
    }
    Row(
        Modifier.clip(CircleShape)
            .background(if (grounded) palette.tint.copy(alpha = .14f) else palette.surface.copy(alpha = .86f))
            .border(1.dp, if (grounded) palette.tint.copy(alpha = .40f) else palette.border.copy(alpha = .28f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text("▤", color = palette.tint, fontSize = 10.sp)
        Text(label, color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun VaultSectionLabel(text: String, palette: Palette) {
    Text(
        sentenceLabel(text), color = palette.muted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
        letterSpacing = .1.sp, modifier = Modifier.padding(top = 22.dp, bottom = 9.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun VaultSheet(vm: ChatStore, onClose: () -> Unit, palette: Palette) {
    var pendingDelete by remember { mutableStateOf<VaultDocument?>(null) }
    var moveDoc by remember { mutableStateOf<VaultDocument?>(null) }
    var targetCollection by remember { mutableStateOf("") }
    var collection by remember { mutableStateOf(vm.vaultScope.ifBlank { "General" }) }
    var query by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf(false) }
    var openHit by remember { mutableStateOf<VaultHit?>(null) }
    var toolInput by remember { mutableStateOf("") }
    var toolOutput by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importDocument(uri, collection)
    }
    val semanticPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if(it.isNotEmpty()) vm.importSemantic(it) }
    val docs = vm.documents
    val locked = vm.busy != null || vm.isGenerating
    val totalChars = docs.sumOf { it.charCount }
    val totalChunks = docs.sumOf { it.chunkCount }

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
            KickerFlag("Private vault · cited answers", palette, accent = true)
            Spacer(Modifier.height(12.dp))
            Text("Your knowledge.", color = palette.text, fontFamily = Serif, fontSize = 34.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.4).sp)
            Text(
                "Search your files offline without a model, or let Dæmon.Local answer with numbered source excerpts.",
                color = palette.muted, fontSize = 13.5.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(value = collection, onValueChange = { collection = it.take(48) }, label = { Text("Import into collection") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !locked)
            VaultSectionLabel("SEARCH AND ANSWER SCOPE", palette)
            FlowRow(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                val allSelected = vm.vaultScope.isBlank()
                Text(
                    "All",
                    color = if (allSelected) palette.onAccent else palette.text,
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    modifier = Modifier.clip(CircleShape)
                        .background(if (allSelected) palette.accent else palette.raised)
                        .clickable(enabled = !locked, role = Role.Button) { vm.changeVaultScope("", vm.vaultGrounded); searched = false }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
                docs.map { it.collection }.distinct().sorted().forEach { name ->
                    val selected = vm.vaultScope == name
                    Text(
                        name,
                        color = if (selected) palette.onAccent else palette.text,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clip(CircleShape)
                            .background(if (selected) palette.accent else palette.raised)
                            .clickable(enabled = !locked, role = Role.Button) { vm.changeVaultScope(name, vm.vaultGrounded); searched = false }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Grounded answers", fontWeight = FontWeight.Medium, color = palette.text)
                    Text("No matching evidence = no generated answer.", fontSize = 12.sp, color = palette.muted)
                }
                Switch(
                    checked = vm.vaultGrounded,
                    onCheckedChange = { vm.changeVaultScope(vm.vaultScope, it) },
                    enabled = !locked,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.onAccent, checkedTrackColor = palette.tint,
                        uncheckedThumbColor = palette.muted, uncheckedTrackColor = palette.raised,
                        uncheckedBorderColor = palette.border,
                    ),
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = query, onValueChange = { query = it; searched = false }, label = { Text("Search passages") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !locked)
            TextButton(onClick = { searched = true; vm.searchVault(query) }, enabled = query.isNotBlank() && !locked, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)) { Text("Search offline →") }
            if (searched && !locked && vm.vaultSearchResults.isEmpty()) Text("No matching passages.", color = palette.muted, fontSize = 12.sp)
            vm.vaultSearchResults.forEach { hit ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(SmallCardShape).background(palette.raised).clickable(role = Role.Button) { openHit = hit }.padding(12.dp)) {
                    Text(hit.chunk.filename + (hit.chunk.section?.let { " · $it" } ?: ""), color = palette.text, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                    Text(hit.chunk.content.take(220), color = palette.muted, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().alpha(if (locked) .45f else 1f).clip(CardShape).background(palette.accent)
                    .clickable(enabled = !locked, role = Role.Button) {
                        picker.launch(arrayOf("text/*", "application/pdf", "application/json", "application/markdown", "application/octet-stream"))
                    }
                    .padding(horizontal = 18.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(palette.onAccent.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                    Text("＋", color = palette.onAccent, fontSize = 18.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Import document", color = palette.onAccent, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("PDF, text, code and data files", color = palette.onAccent.copy(alpha = .72f), fontSize = 11.5.sp, modifier = Modifier.padding(top = 1.dp))
                }
                Text("→", color = palette.onAccent, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }

            val busy = vm.busy
            if (busy != null) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    SignalDots(Modifier.height(14.dp).width(24.dp), palette)
                    Text(busy, color = palette.accent, fontSize = 12.sp)
                }
            }
            val problem = vm.error
            if (problem != null) ErrorCard(problem, palette) { vm.clearError() }

            VaultSectionLabel(
                if (docs.isEmpty()) "Stored · 0 documents"
                else "Stored · ${docs.size} doc${if (docs.size == 1) "" else "s"} · ${charsLabel(totalChars)} · $totalChunks passages",
                palette,
            )
            if (docs.isEmpty()) {
                Text(
                    "The vault is empty. Import a PDF, .txt, or .md file: study notes, contracts, manuals, or a journal. Documents stay in this app's private storage and are never uploaded.",
                    color = palette.muted, fontSize = 13.sp, lineHeight = 19.sp,
                    modifier = Modifier.fillMaxWidth().clip(SmallCardShape).background(palette.raised.copy(alpha = .6f)).padding(16.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    docs.filter { vm.vaultScope.isBlank() || it.collection == vm.vaultScope }.forEach { doc ->
                        VaultDocRow(doc, locked, palette, onMove = { moveDoc = doc; targetCollection = doc.collection }) { pendingDelete = doc }
                    }
                }
            }

            VaultSectionLabel("OPTIONAL SEMANTIC SEARCH", palette)
            Text(vm.semanticStatus, fontSize = 12.sp, color = palette.muted)
            TextButton(onClick = { semanticPicker.launch(arrayOf("application/octet-stream","text/plain","*/*")) }, enabled = !locked) { Text("Import MiniLM pack (ONNX + vocab)") }
            if (!vm.semanticCached) {
                TextButton(onClick = { vm.downloadMiniLmPack() }, enabled = !locked) { Text("Download MiniLM pack (23 MB, SHA-256 verified)") }
            }
            if (vm.downloadingId == "minilm") {
                TextButton(onClick = { vm.cancelDownload() }) { Text("Cancel download") }
            }
            if (vm.semanticCached && !vm.semanticReady) TextButton(onClick = { vm.enableSemantic() }, enabled = !locked) { Text("Enable semantic search") }
            if (vm.semanticReady) TextButton(onClick = { vm.disableSemantic() }, enabled = !locked) { Text("Use keyword search only") }
            if (vm.semanticCached) TextButton(onClick = { vm.disableSemantic(true) }, enabled = !locked) { Text("Remove embedding pack") }
            Text("Use model_quantized.onnx and vocab.txt from Xenova/all-MiniLM-L6-v2 revision 751bff3. Size and SHA-256 are checked.", color = palette.muted, fontSize = 11.sp)
            VaultSectionLabel("UTILITIES · NO MODEL", palette)
            OutlinedTextField(value = toolInput, onValueChange = { toolInput = it.take(16000) }, label = { Text("Arithmetic, JSON or text") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { toolOutput = runCatching { OfflineUtilities.calculate(toolInput) }.getOrElse { "Error: " + it.message } }) { Text("Calculate") }
                TextButton(onClick = { toolOutput = runCatching { val v = toolInput.trim(); if(v.startsWith("[")) org.json.JSONArray(v).toString(2) else org.json.JSONObject(v).toString(2) }.getOrElse { "Error: " + it.message } }) { Text("JSON") }
                TextButton(onClick = { toolOutput = OfflineUtilities.stats(toolInput) }) { Text("Stats") }
            }
            if (toolOutput.isNotBlank()) Text(toolOutput, modifier = Modifier.fillMaxWidth().clip(SmallCardShape).background(palette.raised).padding(12.dp), color = palette.text, fontSize = 12.sp)
            VaultSectionLabel("HOW RETRIEVAL WORKS", palette)
            Column(
                Modifier.fillMaxWidth().clip(SmallCardShape).background(palette.raised.copy(alpha = .55f))
                    .border(1.dp, palette.border.copy(alpha = .3f), SmallCardShape).padding(16.dp),
            ) {
                VaultFact("RANKING", "BM25+ keyword search with Unicode tokens and CJK bigrams. Exact names, phrases, and technical terms rank highest.", palette)
                VaultFact("DIVERSITY", "MMR (λ = 0.7) keeps the top passages from repeating the same chunk or near-duplicate text.", palette)
                VaultFact("CONTEXT BUDGET", "Up to 4 passages, capped at about 20% of your context window, are added to the system prompt. Earlier chat history still applies.", palette)
                VaultFact("CITATIONS", "The reply stores [Source N] labels, filename, section, and the exact excerpt used. Tap any source under an answer to inspect it, even after a restart or export.", palette)
                VaultFact("NO EMBEDDINGS", "Local indexed keyword search works with or without a chat model. The optional MiniLM model provides hybrid search; keyword fallback stays available.", palette)
                Text(
                    "Text-only PDF extraction is supported; scanned PDFs, Office files and OCR are not. Limits: 2 MB extracted text, 20 MB PDFs, ${VaultLimits.MAX_DOCUMENTS} documents, and 4 million characters total. Deleting a document removes its index and future retrieval; old replies keep their quoted excerpts.",
                    color = palette.muted.copy(alpha = .85f), fontSize = 10.5.sp, lineHeight = 15.5.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }

    openHit?.let { hit ->
        AlertDialog(onDismissRequest = { openHit = null }, title = { Text(hit.chunk.filename + (hit.chunk.section?.let { " · $it" } ?: "")) },
            text = { Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) { Text(hit.chunk.content) } },
            confirmButton = { TextButton(onClick = { openHit = null }) { Text("Close") } })
    }
    moveDoc?.let { doc ->
        AlertDialog(onDismissRequest = { moveDoc = null }, title = { Text("Move document") },
            text = { OutlinedTextField(value = targetCollection, onValueChange = { targetCollection = it.take(48) }, label = { Text("Collection") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.moveVaultDocument(doc.id, targetCollection); moveDoc = null }) { Text("Move") } },
            dismissButton = { TextButton(onClick = { moveDoc = null }) { Text("Cancel") } })
    }
    val doomed = pendingDelete
    if (doomed != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            shape = DialogShape,
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = { Text("Delete this document?") },
            text = { Text("\"${doomed.filename}\" and its search passages are removed from the vault. Old replies keep their quoted sources. The original file in your Downloads is not touched.") },
            confirmButton = {
                TextButton(
                    onClick = { vm.removeDocument(doomed.id); pendingDelete = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.warn),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }, colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)) { Text("Keep it") }
            },
        )
    }
}

@Composable
private fun VaultDocRow(doc: VaultDocument, locked: Boolean, palette: Palette, onMove: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(SmallCardShape).background(palette.raised.copy(alpha = .65f))
            .border(1.dp, palette.border.copy(alpha = .3f), SmallCardShape)
            .padding(start = 16.dp, end = 10.dp, top = 13.dp, bottom = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                doc.title, color = palette.text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${doc.filename} · ${charsLabel(doc.charCount)} · ${doc.chunkCount} passage${if (doc.chunkCount == 1) "" else "s"}",
                color = palette.tint, fontSize = 11.5.sp, lineHeight = 16.sp,
                modifier = Modifier.padding(top = 3.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${doc.collection} · Added ${timeAgo(doc.updatedAt)}",
                color = palette.muted, fontSize = 11.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = onMove, enabled = !locked) { Text("Move", fontSize = 11.sp) }
        Text(
            "Delete", color = palette.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.alpha(if (locked) .4f else 1f).clip(CircleShape)
                .clickable(enabled = !locked, role = Role.Button, onClick = onDelete)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun VaultFact(label: String, text: String, palette: Palette) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Text(
            sentenceLabel(label), color = palette.text, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(104.dp).padding(top = 1.dp, end = 8.dp),
        )
        Text(text, color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun CitationSources(entry: Entry, palette: Palette) {
    if (entry.citations.isEmpty()) return
    var selected by remember(entry.citations) { mutableStateOf<MessageCitation?>(null) }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        HorizontalDivider(color = palette.border.copy(alpha = .45f))
        Text(
            "Sources · ${entry.citations.size} from your vault", color = palette.muted,
            fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
        )
        entry.citations.forEach { c ->
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp).clip(SmallCardShape).background(palette.raised.copy(alpha = .72f))
                    .clickable(role = Role.Button) { selected = c }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "[${c.sourceIndex}]", color = palette.tint, fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.width(30.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        c.filename + (c.section?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                        color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        c.excerpt.replace(Regex("\\s+"), " ").take(110), color = palette.muted,
                        fontSize = 11.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
                Text("›", color = palette.muted, fontSize = 16.sp, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
    val open = selected
    if (open != null) {
        AlertDialog(
            onDismissRequest = { selected = null },
            shape = DialogShape,
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = {
                Column {
                    Text("Source [${open.sourceIndex}]", color = palette.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        open.filename + (open.section?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                        color = palette.tint, fontSize = 11.5.sp, lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(open.excerpt.trim(), color = palette.text, fontSize = 12.5.sp, lineHeight = 18.sp)
                    Text(
                        "Excerpt stored with this reply. Retrieved from your private vault" +
                            (open.title.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "") +
                            " · keyword score ${String.format(Locale.US, "%.2f", open.score)}.",
                        color = palette.muted, fontSize = 10.sp, lineHeight = 14.5.sp,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { selected = null }, colors = ButtonDefaults.textButtonColors(contentColor = palette.accent)) { Text("Close") }
            },
        )
    }
}
