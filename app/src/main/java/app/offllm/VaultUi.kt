package app.offllm

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
internal fun VaultPill(count: Int, palette: Palette, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(palette.glass).border(1.dp, palette.border.copy(alpha = .6f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("▤", color = palette.accent, fontSize = 10.sp)
        Text("Vault $count", color = palette.text, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun VaultSectionLabel(text: String, palette: Palette) {
    Text(
        text, color = palette.muted, fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.2.sp,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VaultSheet(vm: ChatStore, onClose: () -> Unit, palette: Palette) {
    var pendingDelete by remember { mutableStateOf<VaultDocument?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importDocument(uri)
    }
    val docs = vm.documents
    val locked = vm.busy != null || vm.isGenerating
    val totalChars = docs.sumOf { it.charCount }
    val totalChunks = docs.sumOf { it.chunkCount }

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
            KickerFlag("PRIVATE VAULT / CITED ANSWERS", palette, accent = true)
            Spacer(Modifier.height(10.dp))
            Text("Vault", color = palette.text, fontSize = 29.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
            Text(
                "Add text and Markdown files to private storage. Dæmon.Local searches them on this phone and gives the model only the most relevant passages, with numbered sources you can tap open.",
                color = palette.muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(14.dp))

            Row(
                Modifier.fillMaxWidth().alpha(if (locked) .45f else 1f).clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(palette.accent, palette.accentAlt)))
                    .clickable(enabled = !locked, role = Role.Button) {
                        picker.launch(arrayOf("text/*", "application/markdown", "application/octet-stream"))
                    }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("＋", color = palette.onAccent, fontSize = 17.sp, fontWeight = FontWeight.Bold, lineHeight = 19.sp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Import document", color = palette.onAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("TXT or Markdown · max 2 MB", color = palette.onAccent.copy(alpha = .72f), fontSize = 10.5.sp)
                }
                Text("from this phone", color = palette.onAccent.copy(alpha = .7f), fontSize = 10.5.sp)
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
                if (docs.isEmpty()) "STORED  /  0 DOCUMENTS"
                else "STORED  /  ${docs.size} DOC${if (docs.size == 1) "" else "S"}  ·  ${charsLabel(totalChars)}  ·  $totalChunks PASSAGES",
                palette,
            )
            if (docs.isEmpty()) {
                Text(
                    "The vault is empty. Import a .txt or .md file — study notes, documentation, a manual, or a journal. Documents are copied into this app’s private storage and are never uploaded.",
                    color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(palette.bg.copy(alpha = .55f))
                        .border(1.dp, palette.border.copy(alpha = .5f), RoundedCornerShape(14.dp)).padding(13.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    docs.forEach { doc ->
                        VaultDocRow(doc, locked, palette) { pendingDelete = doc }
                    }
                }
            }

            VaultSectionLabel("HOW RETRIEVAL WORKS", palette)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.bg.copy(alpha = .5f))
                    .border(1.dp, palette.border.copy(alpha = .5f), RoundedCornerShape(16.dp)).padding(13.dp),
            ) {
                VaultFact("RANKING", "BM25+ keyword search with Unicode tokens and CJK bigrams. Exact names, phrases, and technical terms rank highest.", palette)
                VaultFact("DIVERSITY", "MMR (λ = 0.7) keeps the top passages from repeating the same chunk or near-duplicate text.", palette)
                VaultFact("CONTEXT BUDGET", "Up to 4 passages, capped at about 20% of your context window, are added to the system prompt. Earlier chat history still applies.", palette)
                VaultFact("CITATIONS", "The reply stores [Source N] labels, filename, section, and the exact excerpt used. Tap any source under an answer to inspect it — even after a restart or export.", palette)
                VaultFact("NO EMBEDDINGS", "No embedding model is downloaded or loaded in this build. Search is local, fast, and CPU-light, and works with or without a model loaded for notes and indexing.", palette)
                Text(
                    "Unsupported in this build: PDF, Office files, images, OCR, and vector search. Documents are limited to 2 MB each, ${VaultLimits.MAX_DOCUMENTS} documents, and 4 million characters total. Deleting a document removes its index and future retrieval; old replies keep their quoted excerpts.",
                    color = palette.muted.copy(alpha = .85f), fontSize = 10.5.sp, lineHeight = 15.5.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }

    val doomed = pendingDelete
    if (doomed != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = { Text("Delete this document?") },
            text = { Text("“${doomed.filename}” and its search passages are removed from the vault. Old replies keep their quoted sources. The original file in your Downloads is not touched.") },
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
private fun VaultDocRow(doc: VaultDocument, locked: Boolean, palette: Palette, onDelete: () -> Unit) {
    val shape = RoundedCornerShape(15.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(palette.raised.copy(alpha = .75f))
            .border(1.dp, palette.border.copy(alpha = .45f), shape).padding(start = 13.dp, end = 7.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                doc.title, color = palette.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${doc.filename} · ${charsLabel(doc.charCount)} · ${doc.chunkCount} passage${if (doc.chunkCount == 1) "" else "s"}",
                color = palette.accent, fontFamily = Mono, fontSize = 8.5.sp, lineHeight = 12.5.sp,
                modifier = Modifier.padding(top = 2.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                "Added ${timeAgo(doc.updatedAt)} · searchable offline",
                color = palette.muted, fontFamily = Mono, fontSize = 8.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            "Delete", color = palette.muted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.alpha(if (locked) .4f else 1f).clip(CircleShape)
                .clickable(enabled = !locked, role = Role.Button, onClick = onDelete)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun VaultFact(label: String, text: String, palette: Palette) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
        Text(
            label, color = palette.accent, fontFamily = Mono, fontSize = 8.sp, letterSpacing = .6.sp,
            modifier = Modifier.width(100.dp).padding(top = 1.dp),
        )
        Text(text, color = palette.muted, fontSize = 11.sp, lineHeight = 15.5.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun CitationSources(entry: Entry, palette: Palette) {
    if (entry.citations.isEmpty()) return
    var selected by remember(entry.citations) { mutableStateOf<MessageCitation?>(null) }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        HorizontalDivider(color = palette.border.copy(alpha = .45f))
        Text(
            "SOURCES  /  ${entry.citations.size} FROM YOUR VAULT", color = palette.muted, fontFamily = Mono,
            fontSize = 8.5.sp, letterSpacing = .8.sp, modifier = Modifier.padding(top = 8.dp, bottom = 3.dp),
        )
        entry.citations.forEach { c ->
            val shape = RoundedCornerShape(10.dp)
            Row(
                Modifier.fillMaxWidth().padding(top = 3.dp).clip(shape).background(palette.bg.copy(alpha = .45f))
                    .border(1.dp, palette.border.copy(alpha = .45f), shape)
                    .clickable(role = Role.Button) { selected = c }
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "[${c.sourceIndex}]", color = palette.accent, fontFamily = Mono, fontSize = 10.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        c.filename + (c.section?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                        color = palette.text, fontSize = 11.5.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        c.excerpt.replace(Regex("\\s+"), " ").take(110), color = palette.muted,
                        fontSize = 10.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
                Text("›", color = palette.muted, fontSize = 15.sp, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
    val open = selected
    if (open != null) {
        AlertDialog(
            onDismissRequest = { selected = null },
            containerColor = palette.surface, titleContentColor = palette.text, textContentColor = palette.muted,
            title = {
                Column {
                    Text("Source [${open.sourceIndex}]", color = palette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        open.filename + (open.section?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                        color = palette.accent, fontFamily = Mono, fontSize = 9.5.sp, lineHeight = 14.sp,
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
