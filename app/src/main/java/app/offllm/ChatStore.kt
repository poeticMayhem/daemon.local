package app.offllm

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class ChatMode(val label: String) { CHAT("Chat"), VAULT("Vault"), ONLINE("Online") }

data class Entry(
    val role: String,
    val text: String,
    val citations: List<MessageCitation> = emptyList(),
    val tps: Float? = null,
    val origin: String = "local",
)
data class Weight(
    val id: String,
    val name: String,
    val bytes: Long,
    val sha256: String = "",
    val header: GgufHeader? = null,
) {
    val label get() = name.removeSuffix(".gguf").replace(Regex("(?i)[-_]q[2-9].*$"), "").take(65)
    val pinned: PinnedModel? get() = PinnedCatalog.byFilename(name)
    val hashStatus: HashStatus get() = PinnedCatalog.hashStatus(this)
}
data class LiveFrame(val text: String = "", val pieces: Int = 0, val firstMs: Long = 0)
data class ContextSnapshot(val tokens: Int, val limit: Int, val dropped: Int, val reserve: Int)
data class Persona(val id: String, val name: String, val tagline: String, val systemPrompt: String, val temperature: Float)
data class Chat(val id: String, val title: String, val messages: List<Entry>, val pinned: Boolean = false, val updatedAt: Long = 0L)
enum class AppTheme { OCEAN, BITMAP }

object Personas {
    val all = listOf(
        Persona("daemon", "Dæmon", "Direct, concise, grounded.", "You are Dæmon, a helpful on-device assistant. Be direct and concise. If you do not know, say so.", 0.55f),
        Persona("forge", "Forge", "Practical code, minimal ceremony.", "You are Forge, a pragmatic coding assistant. Give correct, runnable code with brief explanations. Ask for missing details only when necessary.", 0.3f),
        Persona("tutor", "Tutor", "Steps first, then the answer.", "You are a patient tutor. Explain ideas step by step with a small example, then give the final answer clearly.", 0.5f),
        Persona("draft", "Draft", "Tightens prose without losing voice.", "You are a sharp editor. Rewrite text to be clear, concise, and natural while preserving the author's meaning and tone.", 0.7f),
        Persona("spark", "Spark", "Ideas, tangents, and creative leaps.", "You are a creative collaborator. Offer vivid, varied ideas and surprising connections, while staying useful and clear.", 1.0f),
    )
    fun byId(id: String?): Persona = all.firstOrNull { it.id == id } ?: all.first()
}

private data class RunResult(val frame: LiveFrame, val rate: Float?, val error: Throwable?, val context: ContextSnapshot?)

object ChatRules {
    const val DEFAULT_SYSTEM = "You are a helpful assistant. Be direct and concise. If you do not know, say so."
    data class DisplayText(val answer: String, val reasoning: String?, val reasoningOpen: Boolean = false)

    fun display(text: String): DisplayText {
        val trimmed = text.trimStart()
        val start = "<think>"
        if (trimmed.isNotEmpty() && trimmed.length < start.length && start.startsWith(trimmed)) return DisplayText("", "", true)
        if (!trimmed.startsWith(start)) return DisplayText(text, null)
        val body = trimmed.removePrefix(start)
        val close = body.indexOf("</think>")
        return if (close < 0) DisplayText("", body.trim(), true)
            else DisplayText(body.substring(close + "</think>".length).trimStart(), body.substring(0, close).trim())
    }

    fun supportedHeader(b: ByteArray) = b.contentEquals(byteArrayOf(71, 71, 85, 70))

    fun contextSize(n: Int) = if (n in listOf(1024, 2048, 4096, 8192, 16384)) n else 2048

    fun titleFor(text: String): String {
        val flat = text.trim().replace(Regex("\\s+"), " ")
        if (flat.isEmpty()) return "New chat"
        return if (flat.length <= 42) flat else flat.take(40).trimEnd() + "…"
    }

    fun snippet(messages: List<Entry>): String {
        val last = messages.lastOrNull() ?: return ""
        val body = if (last.role == "assistant") {
            val d = display(last.text)
            d.answer.ifBlank { d.reasoning ?: "" }
        } else last.text
        return body.trim().replace(Regex("\\s+"), " ").take(90)
    }

    fun resolveFileName(displayName: String?, lastPathSegment: String?, fallback: String): String {
        val clean = { s: String -> s.replace(Regex("[\\r\\n\\t]"), " ").trim().take(160) }
        val fromDisplay = displayName?.let(clean).orEmpty()
        if (fromDisplay.isNotBlank()) return fromDisplay
        val fromPath = lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')?.let(clean).orEmpty()
        if (fromPath.isNotBlank()) return fromPath
        return fallback
    }

    fun applyFastMode(prompt: String, fastMode: Boolean, modelName: String, architecture: String? = null): String {
        if (!fastMode) return prompt
        val trimmed = prompt.trimEnd()
        if (trimmed.endsWith("/no_think") || trimmed.endsWith("/think")) return prompt
        val isQwen3 = modelName.contains("qwen3", ignoreCase = true) ||
            architecture?.contains("qwen3", ignoreCase = true) == true
        return if (isQwen3) "$trimmed /no_think" else prompt
    }

    fun promptFor(
        history: List<Entry>,
        next: String,
        systemPrompt: String = DEFAULT_SYSTEM,
        retrievedContext: String = "",
        skipVaultRefusals: Boolean = false,
    ): List<Entry> {
        val base = systemPrompt.ifBlank { DEFAULT_SYSTEM }
        val system = if (retrievedContext.isBlank()) base else base.trimEnd() + "\n\n" + retrievedContext.trim()
        val result = mutableListOf(Entry("system", system))
        val prior = history.filter { it.text.isNotBlank() }.takeLast(80)
        var i = prior.indexOfFirst { it.role == "user" }.coerceAtLeast(0)
        while (i + 1 < prior.size) {
            if (prior[i].role == "user" && prior[i + 1].role == "assistant") {
                val replyText = prior[i + 1].text
                val isRefusal = skipVaultRefusals && replyText.contains("No matching evidence in the selected vault collection")
                if (!isRefusal) {
                    result += prior[i]; result += prior[i + 1]
                }
                i += 2
            } else i++
        }
        result += Entry("user", next)
        return result
    }
}

class ChatStore(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("offllm", 0)
    private val modelsDir = File(app.filesDir, "models").apply { mkdirs() }
    private val vaultDir = File(app.filesDir, "vault").apply { mkdirs() }
    private val semanticDir = File(vaultDir, "semantic")
    private var semanticRunner: SemanticRunner? = null
    var semanticReady by mutableStateOf(false); private set
    var semanticCached by mutableStateOf(File(semanticDir, "model_quantized.onnx").isFile && File(semanticDir, "vocab.txt").isFile); private set
    var semanticStatus by mutableStateOf("Keyword search works without an embedding model."); private set
    private val work = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var handle = 0L
    private var closed = false
    private var vaultCache: List<VaultChunk>? = null
    private var searchIndex: VaultRetrieval.Index? = null
    private val profileFile = File(app.filesDir, "profile.md")
    private val cloudCancelled = AtomicBoolean(false)
    private val activeCloudConn = AtomicReference<java.net.HttpURLConnection?>(null)
    private val downloadCancelled = AtomicBoolean(false)
    var chatModes by mutableStateOf(readChatModes()); private set
    var activeMode by mutableStateOf(ChatMode.CHAT); private set
    var cloudConfig by mutableStateOf(readCloudConfig()); private set
    var profileMd by mutableStateOf(readProfile()); private set
    var downloadingId by mutableStateOf<String?>(null); private set
    var vaultScope by mutableStateOf(prefs.getString("vaultScope", "") ?: ""); private set
    var vaultGrounded by mutableStateOf(prefs.getBoolean("vaultGrounded", false)); private set
    var fastMode by mutableStateOf(prefs.getBoolean("fastMode", true)); private set
    var vaultSearchResults by mutableStateOf<List<VaultHit>>(emptyList()); private set

    var models by mutableStateOf(readModels()); private set
    var current by mutableStateOf<Weight?>(null); private set
    var chats by mutableStateOf(readChats()); private set
    var activeId by mutableStateOf(prefs.getString("activeChat", null) ?: chats.firstOrNull()?.id ?: ""); private set
    var messages by mutableStateOf(activeChat()?.messages ?: emptyList()); private set
    var persona by mutableStateOf(Personas.byId(prefs.getString("persona", "daemon"))); private set
    var theme by mutableStateOf(runCatching { AppTheme.valueOf(prefs.getString("theme", AppTheme.BITMAP.name) ?: "BITMAP") }.getOrDefault(AppTheme.BITMAP)); private set
    var onboarded by mutableStateOf(prefs.getBoolean("onboarded", false)); private set
    var replayingOnboarding by mutableStateOf(false); private set
    var busy by mutableStateOf<String?>(null); private set
    var isGenerating by mutableStateOf(false); private set
    var stopping by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var context by mutableStateOf(ChatRules.contextSize(prefs.getInt("context", 2048))); private set
    var speed by mutableStateOf<Float?>(null); private set
    var firstMs by mutableStateOf<Long?>(null); private set
    var contextSnapshot by mutableStateOf<ContextSnapshot?>(null); private set
    var trainedLimit by mutableStateOf(0); private set
    var notes by mutableStateOf(readNotes()); private set
    var documents by mutableStateOf(readDocuments()); private set
    var device by mutableStateOf(AndroidProbe.probe(app)); private set
    var verifications by mutableStateOf(readVerifications()); private set
    var lastLoadMs by mutableStateOf<Long?>(null); private set
    var drafts by mutableStateOf(readDrafts()); private set
    var screenPrivacy by mutableStateOf(prefs.getBoolean("screenPrivacy", false)); private set
    private var draftPersist: Job? = null

    val showOnboarding: Boolean get() = !onboarded || replayingOnboarding

    private fun preferredModel(): Weight? {
        val lastId = prefs.getString("lastModelId", null)
        models.firstOrNull { it.id == lastId }?.let { return it }
        models.firstOrNull { verifications[it.id]?.correct == true }?.let { return it }
        return models.maxByOrNull { it.bytes }
    }

    init {
        val savedMode = chatModes[activeId] ?: ChatMode.CHAT
        // Never restore a dead ONLINE mode without credentials on launch.
        activeMode = if (savedMode == ChatMode.ONLINE && !cloudConfig.isReady) ChatMode.CHAT else savedMode
        vaultGrounded = activeMode == ChatMode.VAULT
        val auto = preferredModel()
        if (auto != null) {
            viewModelScope.launch {
                busy = "Loading ${auto.label}…"
                try {
                    activate(auto)
                } catch (_: Exception) {
                    // Leave unloaded quietly; user can still pick in Models or use Online/Vault search.
                } catch (_: LinkageError) {
                    // Leave unloaded quietly if native engine fails to link.
                } finally {
                    busy = null
                }
            }
        }
    }
    val effectiveContext: Int
        get() {
            val nativeLimit = if (trainedLimit > 0) trainedLimit else Int.MAX_VALUE
            val headerLimit = current?.header?.contextLength?.takeIf { it > 0 } ?: Int.MAX_VALUE
            return minOf(context, nativeLimit, headerLimit)
        }
    val plan: SetupPlan get() = Advisor.recommend(device, models, verifications)
    val live = MutableStateFlow(LiveFrame())

    private fun activeChat(): Chat? = chats.firstOrNull { it.id == activeId }
    private fun modelFile(weight: Weight) = File(modelsDir, weight.id + ".gguf")

    private fun readModels() = runCatching {
        val a = JSONArray(prefs.getString("models", "[]"))
        List(a.length()) { i ->
            val x = a.getJSONObject(i)
            val header = if (x.has("header") && !x.isNull("header")) {
                runCatching { decodeHeader(x.getJSONObject("header")) }.getOrNull()
            } else null
            Weight(
                x.getString("id"), x.getString("name"), x.getLong("bytes"),
                x.optString("sha256", ""), header,
            )
        }.filter { it.id.matches(Regex("[a-f0-9-]{36}")) && modelFile(it).isFile }
    }.getOrDefault(emptyList())

    private fun encodeHeader(h: GgufHeader): JSONObject = JSONObject()
        .put("version", h.version)
        .put("tensorCount", h.tensorCount)
        .put("kvCount", h.kvCount)
        .apply {
            h.architecture?.let { put("architecture", it) }
            h.modelName?.let { put("modelName", it) }
            h.layerCount?.let { put("layerCount", it) }
            h.embeddingLength?.let { put("embeddingLength", it) }
            h.attentionHeadCount?.let { put("attentionHeadCount", it) }
            h.attentionHeadCountKv?.let { put("attentionHeadCountKv", it) }
            h.contextLength?.let { put("contextLength", it) }
            h.slidingWindow?.let { put("slidingWindow", it) }
            h.vocabSize?.let { put("vocabSize", it) }
            h.headDimOverride?.let { put("headDimOverride", it) }
        }

    private fun decodeHeader(o: JSONObject): GgufHeader = GgufHeader(
        version = o.optInt("version", 0),
        tensorCount = o.optLong("tensorCount", 0L),
        kvCount = o.optLong("kvCount", 0L),
        architecture = if (o.has("architecture") && !o.isNull("architecture")) o.getString("architecture") else null,
        modelName = if (o.has("modelName") && !o.isNull("modelName")) o.getString("modelName") else null,
        layerCount = if (o.has("layerCount")) o.optInt("layerCount") else null,
        embeddingLength = if (o.has("embeddingLength")) o.optInt("embeddingLength") else null,
        attentionHeadCount = if (o.has("attentionHeadCount")) o.optInt("attentionHeadCount") else null,
        attentionHeadCountKv = if (o.has("attentionHeadCountKv")) o.optInt("attentionHeadCountKv") else null,
        contextLength = if (o.has("contextLength")) o.optInt("contextLength") else null,
        slidingWindow = if (o.has("slidingWindow")) o.optInt("slidingWindow") else null,
        vocabSize = if (o.has("vocabSize")) o.optInt("vocabSize") else null,
        headDimOverride = if (o.has("headDimOverride")) o.optInt("headDimOverride") else null,
    )

    private fun readLegacyHistory() = runCatching {
        val a = JSONArray(prefs.getString("history", "[]"))
        List(a.length()) { i -> val x = a.getJSONObject(i); Entry(x.getString("role"), x.getString("text")) }
    }.getOrDefault(emptyList())

    private fun encodeCitation(c: MessageCitation): JSONObject = JSONObject()
        .put("index", c.sourceIndex)
        .put("docId", c.documentId)
        .put("title", c.title)
        .put("filename", c.filename)
        .put("chunk", c.chunkIndex)
        .put("excerpt", c.excerpt)
        .put("score", c.score)
        .apply { c.section?.let { put("section", it) } }

    private fun decodeCitations(e: JSONObject): List<MessageCitation> {
        val a = e.optJSONArray("citations") ?: return emptyList()
        val out = ArrayList<MessageCitation>()
        for (i in 0 until a.length()) {
            val c = a.optJSONObject(i) ?: continue
            val excerpt = c.optString("excerpt", "")
            if (excerpt.isBlank()) continue
            val section = if (c.has("section") && !c.isNull("section")) {
                c.optString("section", "").ifBlank { null }
            } else null
            out.add(
                MessageCitation(
                    sourceIndex = c.optInt("index", i + 1),
                    documentId = c.optString("docId", ""),
                    title = c.optString("title", ""),
                    filename = c.optString("filename", "document"),
                    section = section,
                    chunkIndex = c.optInt("chunk", 0),
                    excerpt = excerpt,
                    score = c.optDouble("score", 0.0),
                ),
            )
        }
        return out
    }

    private fun chatsJson(list: List<Chat>): String {
        val root = JSONArray()
        list.forEach { chat ->
            val msgs = JSONArray()
            chat.messages.forEach { e ->
                val x = JSONObject().put("role", e.role).put("text", e.text)
                if (e.tps != null && e.tps.isFinite()) x.put("tps", e.tps.toDouble())
                if (e.origin.isNotBlank() && e.origin != "local") x.put("origin", e.origin)
                if (e.citations.isNotEmpty()) {
                    val cites = JSONArray()
                    e.citations.forEach { cites.put(encodeCitation(it)) }
                    x.put("citations", cites)
                }
                msgs.put(x)
            }
            root.put(JSONObject().put("id", chat.id).put("title", chat.title).put("pinned", chat.pinned)
                .put("updatedAt", chat.updatedAt).put("messages", msgs))
        }
        return root.toString()
    }

    private fun readChats(): List<Chat> {
        val raw = prefs.getString("chats", null)
        if (raw == null) {
            val legacy = readLegacyHistory()
            if (legacy.isEmpty()) return emptyList()
            val firstUser = legacy.firstOrNull { it.role == "user" }?.text ?: ""
            val c = Chat(UUID.randomUUID().toString(), ChatRules.titleFor(firstUser), legacy.takeLast(80), false, System.currentTimeMillis())
            prefs.edit().putString("chats", chatsJson(listOf(c))).apply()
            return listOf(c)
        }
        return runCatching {
            val a = JSONArray(raw)
            List(a.length()) { i ->
                val x = a.getJSONObject(i)
                val m = x.optJSONArray("messages") ?: JSONArray()
                val msgs = List(m.length()) { j ->
                    val e = m.getJSONObject(j)
                    val tps = if (e.has("tps") && !e.isNull("tps")) e.optDouble("tps", Double.NaN).toFloat().takeIf { it.isFinite() } else null
                    val origin = e.optString("origin", "local").ifBlank { "local" }
                    Entry(e.getString("role"), e.getString("text"), decodeCitations(e), tps, origin)
                }
                Chat(x.getString("id"), x.getString("title"), msgs, x.optBoolean("pinned", false), x.optLong("updatedAt", 0L))
            }.filter { it.id.matches(Regex("[a-f0-9-]{36}")) }
        }.getOrDefault(emptyList())
    }

    private fun persistChats() {
        prefs.edit().putString("chats", chatsJson(chats)).apply()
    }

    private fun persistModels() {
        val a = JSONArray()
        models.forEach { m ->
            val x = JSONObject()
                .put("id", m.id)
                .put("name", m.name)
                .put("bytes", m.bytes)
                .put("sha256", m.sha256)
            m.header?.let { x.put("header", encodeHeader(it)) }
            a.put(x)
        }
        prefs.edit().putString("models", a.toString()).apply()
    }

    private fun readNotes(): List<Note> = runCatching {
        val a = JSONArray(prefs.getString("notes", "[]"))
        List(a.length()) { i ->
            val x = a.getJSONObject(i)
            Note(x.getString("id"), x.getString("text"), x.optLong("updatedAt", 0L), x.optBoolean("remembered", false))
        }.filter { it.id.matches(Regex("[a-f0-9-]{36}")) && it.text.isNotBlank() }
    }.getOrDefault(emptyList())

    private fun persistNotes() {
        val a = JSONArray()
        notes.forEach { a.put(JSONObject().put("id", it.id).put("text", it.text).put("updatedAt", it.updatedAt).put("remembered", it.remembered)) }
        prefs.edit().putString("notes", a.toString()).apply()
    }

    private fun vaultFile(id: String) = File(vaultDir, "$id.json")

    private fun readDocuments(): List<VaultDocument> = runCatching {
        val a = JSONArray(prefs.getString("vaultDocs", "[]"))
        List(a.length()) { i ->
            val x = a.getJSONObject(i)
            VaultDocument(
                id = x.getString("id"),
                title = x.getString("title"),
                filename = x.getString("filename"),
                updatedAt = x.optLong("updatedAt", 0L),
                charCount = x.optInt("chars", 0),
                chunkCount = x.optInt("chunks", 0),
                collection = x.optString("collection", "General"),
            )
        }.filter {
            it.id.matches(Regex("[a-f0-9-]{36}")) && it.chunkCount > 0 && vaultFile(it.id).isFile
        }
    }.getOrDefault(emptyList())

    private fun persistDocuments() {
        val a = JSONArray()
        documents.forEach { d ->
            a.put(
                JSONObject().put("id", d.id).put("title", d.title).put("filename", d.filename)
                    .put("updatedAt", d.updatedAt).put("chars", d.charCount).put("chunks", d.chunkCount).put("collection", d.collection),
            )
        }
        prefs.edit().putString("vaultDocs", a.toString()).apply()
    }

    private fun readVaultChunks(docs: List<VaultDocument>): List<VaultChunk> {
        val out = ArrayList<VaultChunk>()
        for (doc in docs) {
            runCatching {
                val root = JSONObject(vaultFile(doc.id).readText(Charsets.UTF_8))
                val chunks = root.getJSONArray("chunks")
                for (i in 0 until chunks.length()) {
                    val c = chunks.getJSONObject(i)
                    val content = c.optString("content", "")
                    if (content.isBlank()) continue
                    val section = if (c.has("section") && !c.isNull("section")) {
                        c.optString("section", "").ifBlank { null }
                    } else null
                    val indexJson = if(root.optInt("indexVersion",0)==1) c.optJSONObject("terms") else null
                    val indexed = indexJson?.let { obj -> obj.keys().asSequence().associateWith { key -> obj.optInt(key) }.filterValues { it > 0 } }
                    out.add(VaultChunk(doc.id, doc.title, doc.filename, c.optInt("index", i), section, content, doc.collection, indexed))
                }
            }
        }
        return out
    }

    private fun persistVaultChunks(doc: VaultDocument, chunks: List<VaultChunk>) {
        vaultDir.mkdirs()
        val arr = JSONArray()
        VaultRetrieval.index(chunks).entries.forEach { indexed ->
            val c = indexed.chunk
            val terms = JSONObject(); indexed.frequencies.forEach { (term,count) -> terms.put(term,count) }
            val x = JSONObject().put("index", c.index).put("content", c.content).put("terms",terms)
            c.section?.let { x.put("section", it) }
            arr.put(x)
        }
        val root = JSONObject().put("id", doc.id).put("indexVersion",1).put("chunks", arr)
        val tmp = File(vaultDir, doc.id + ".part")
        val target = vaultFile(doc.id)
        try {
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(target)) throw IOException("The document could not be saved in private storage.")
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun readVaultDocument(uri: Uri, collection: String): Pair<VaultDocument, List<VaultChunk>> {
        val resolver = getApplication<Application>().contentResolver
        var queried: String? = null
        var predicted = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                if (!c.isNull(0)) queried = c.getString(0)
                if (!c.isNull(1)) predicted = c.getLong(1)
            }
        }
        val name = ChatRules.resolveFileName(queried, uri.lastPathSegment, "document.txt")
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in setOf("txt", "md", "markdown", "csv", "json", "jsonl", "log", "yaml", "yml", "xml", "html", "css", "js", "jsx", "ts", "tsx", "py", "kt", "java", "swift", "go", "rs", "c", "cpp", "h", "hpp", "sh", "sql", "toml", "ini", "pdf")) {
            throw IOException("Choose a PDF, supported text, code or data file. Office and binary files are not supported.")
        }
        val byteLimit = if (ext == "pdf") 20_000_000 else VaultLimits.MAX_DOCUMENT_BYTES
        if (predicted > byteLimit) {
            throw IOException("Document exceeds the file size limit (2 MB text / 20 MB PDF).")
        }
        val out = ByteArrayOutputStream()
        val input = resolver.openInputStream(uri) ?: throw IOException("This file could not be opened.")
        input.use { stream ->
            val buffer = ByteArray(64 * 1024)
            var total = 0
            while (true) {
                val n = stream.read(buffer)
                if (n <= 0) break
                total += n
                if (total > byteLimit) {
                    throw IOException("Document exceeds the file size limit (2 MB text / 20 MB PDF).")
                }
                out.write(buffer, 0, n)
            }
        }
        if (out.size() == 0) throw IOException("This document is empty.")
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val decoded = if (ext == "pdf") extractPdfText(out.toByteArray(), getApplication<Application>()) else try {
            decoder.decode(ByteBuffer.wrap(out.toByteArray())).toString()
        } catch (e: Exception) {
            throw IOException("This does not look like a UTF-8 text document.")
        }
        val text = decoded.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        if (text.indexOf('\u0000') >= 0) throw IOException("This does not look like a plain-text document.")
        if (text.isBlank()) throw IOException("This document is empty.")
        val id = UUID.randomUUID().toString()
        val title = name.substringBeforeLast('.').trim().take(80).ifBlank { "Document" }
        val chunks = VaultChunker.chunk(id, title, name, text)
        if (chunks.isEmpty()) throw IOException("No readable text was found in this document.")
        if (text.length > VaultLimits.MAX_DOCUMENT_BYTES) throw IOException("Extracted text exceeds 2 MB.")
        return VaultDocument(id, title, name, System.currentTimeMillis(), text.length, chunks.size, collection) to chunks.map { it.copy(collection = collection) }
    }

    fun toggleFastMode() {
        fastMode = !fastMode
        prefs.edit().putBoolean("fastMode", fastMode).apply()
    }

    fun importDocument(uri: Uri, rawCollection: String = "General") {
        if (busy != null || isGenerating || closed) return
        viewModelScope.launch {
            busy = "Reading document…"; error = null
            try {
                val targetCollection = rawCollection.trim().take(48).ifBlank { "General" }
                val existing = documents
                val pair = withContext(Dispatchers.IO) {
                    val read = readVaultDocument(uri, targetCollection)
                    val replaced = existing.filter {
                        it.collection.equals(read.first.collection, ignoreCase = true) &&
                            it.filename.equals(read.first.filename, ignoreCase = true)
                    }
                    val kept = existing.filterNot { it in replaced }
                    if (kept.size >= VaultLimits.MAX_DOCUMENTS) {
                        throw IOException("Vault is full: ${VaultLimits.MAX_DOCUMENTS} documents maximum. Delete one first.")
                    }
                    if (kept.sumOf { it.charCount.toLong() } + read.first.charCount > VaultLimits.MAX_TOTAL_CHARS) {
                        throw IOException("Vault text limit reached. Delete a document before importing more.")
                    }
                    persistVaultChunks(read.first, read.second)
                    replaced.forEach { old -> vaultFile(old.id).delete() }
                    read to kept
                }
                documents = listOf(pair.first.first) + pair.second
                persistDocuments()
                vaultCache = null; searchIndex = null; vaultSearchResults = emptyList()
            } catch (e: Exception) {
                error = e.message ?: "Could not import this document."
            } finally { busy = null }
        }
    }

    fun saveArtifactToVault(
        rawText: String,
        rawTitle: String = "Saved artifact",
        rawCollection: String = "Artifacts",
        onResult: (Boolean) -> Unit = {},
    ) {
        if (busy != null || isGenerating || closed) { onResult(false); return }
        val cleanBody = ChatRules.display(rawText).answer.trim()
        if (cleanBody.isEmpty()) { onResult(false); return }
        val collection = rawCollection.trim().take(48).ifBlank { "Artifacts" }
        val title = rawTitle.replace(Regex("[\\r\\n\\t]+"), " ").trim().take(60).ifBlank { "Saved artifact" }
        val slug = title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).ifBlank { "note" }
        val filename = "artifact-$slug.md"
        val markdown = "# $title\n\n$cleanBody\n"
        val replaced = documents.filter {
            it.collection.equals(collection, ignoreCase = true) &&
                it.filename.equals(filename, ignoreCase = true)
        }
        val kept = documents.filterNot { it in replaced }
        if (kept.size >= VaultLimits.MAX_DOCUMENTS) {
            error = "Vault is full: ${VaultLimits.MAX_DOCUMENTS} documents maximum. Delete one first."
            onResult(false); return
        }
        if (kept.sumOf { it.charCount.toLong() } + markdown.length > VaultLimits.MAX_TOTAL_CHARS) {
            error = "Vault text limit reached. Delete a document before saving more."
            onResult(false); return
        }
        val id = UUID.randomUUID().toString()
        viewModelScope.launch {
            val saved = runCatching {
                val (doc, chunks) = withContext(Dispatchers.IO) {
                    val c = VaultChunker.chunk(id, title, filename, markdown).map { it.copy(collection = collection) }
                    if (c.isEmpty()) return@withContext null
                    val d = VaultDocument(id, title, filename, System.currentTimeMillis(), markdown.length, c.size, collection)
                    persistVaultChunks(d, c)
                    replaced.forEach { old -> vaultFile(old.id).delete() }
                    d to c
                } ?: return@runCatching false
                documents = listOf(doc) + kept
                persistDocuments()
                vaultCache = null; searchIndex = null; vaultSearchResults = emptyList()
                chunks.isNotEmpty()
            }.getOrElse {
                error = it.message ?: "Could not save artifact."
                false
            }
            onResult(saved)
        }
    }

    fun removeDocument(id: String) {
        if (busy != null || isGenerating || closed) return
        val doc = documents.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            busy = "Removing document…"
            try {
                withContext(Dispatchers.IO) {
                    val file = vaultFile(doc.id)
                    if (!file.delete() && file.exists()) throw IOException("Could not delete this document.")
                }
                documents = documents.filterNot { it.id == id }
                if(vaultScope.isNotBlank() && documents.none { it.collection==vaultScope }) { vaultScope=""; prefs.edit().putString("vaultScope", "").apply() }
                persistDocuments()
                vaultCache = null; searchIndex = null; vaultSearchResults = emptyList()
            } catch (e: Exception) { error = e.message ?: "Could not remove document." }
            finally { busy = null }
        }
    }

    private suspend fun vaultChunks(): List<VaultChunk> {
        val cached = vaultCache
        if (cached != null) return cached
        val docs = documents
        if (docs.isEmpty()) {
            vaultCache = emptyList()
            return emptyList()
        }
        val loaded = withContext(Dispatchers.IO) {
            val chunks = readVaultChunks(docs)
            val missing = chunks.filter { it.indexedFrequencies == null }.map { it.documentId }.toSet()
            // Migrate legacy chunk records once; an index write failure leaves readable original chunks.
            for (doc in docs.filter { it.id in missing }) {
                val pieces = chunks.filter { it.documentId == doc.id }
                runCatching { persistVaultChunks(doc,pieces) }
            }
            chunks
        }
        vaultCache = loaded
        return loaded
    }

    fun changeVaultScope(scope: String, grounded: Boolean) {
        if (isGenerating || busy != null) return
        vaultScope = scope; vaultGrounded = grounded
        val nextMode = if (grounded) ChatMode.VAULT else if (activeMode == ChatMode.VAULT) ChatMode.CHAT else activeMode
        activeMode = nextMode
        if (activeId.isNotBlank()) {
            chatModes = chatModes + (activeId to nextMode)
            persistChatModes()
        }
        prefs.edit().putString("vaultScope", scope).putBoolean("vaultGrounded", grounded).apply()
        vaultSearchResults = emptyList()
    }

    fun moveVaultDocument(id: String, target: String) {
        if (busy != null || isGenerating) return
        documents = documents.map { if (it.id == id) it.copy(collection = target.trim().take(48).ifBlank { "General" }) else it }
        persistDocuments(); vaultCache = null; searchIndex = null; vaultSearchResults = emptyList()
    }

    private suspend fun indexedVault(): VaultRetrieval.Index {
        searchIndex?.let { return it }
        val chunks = vaultChunks()
        return withContext(Dispatchers.Default) { VaultRetrieval.index(chunks) }.also { searchIndex = it }
    }

    fun importSemantic(uris: List<Uri>) {
        if (busy != null || isGenerating || closed) return
        viewModelScope.launch {
            busy = "Validating MiniLM pack…"; error = null
            try {
                val app = getApplication<Application>()
                val files = withContext(Dispatchers.IO) {
                    val resolver=app.contentResolver
                    val found=mutableMapOf<String,ByteArray>()
                    for (uri in uris) {
                        val queried=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { c -> if(c.moveToFirst() && !c.isNull(0)) c.getString(0) else null }
                        val name=ChatRules.resolveFileName(queried, uri.lastPathSegment, "")
                        if(name !in setOf("model_quantized.onnx","vocab.txt")) continue
                        val out=ByteArrayOutputStream();val max=if(name.endsWith(".onnx")) 35_000_000 else 500_000
                        resolver.openInputStream(uri)?.use { input ->
                            val buf=ByteArray(65536)
                            while(true){val n=input.read(buf);if(n<0)break;if(out.size()+n>max)throw IOException("Unsupported pack size.");out.write(buf,0,n)}
                        }?:throw IOException("Could not read pack.")
                        found[name]=out.toByteArray()
                    }
                    val model=found["model_quantized.onnx"]?:throw IOException("Select model_quantized.onnx and vocab.txt together.")
                    val vocab=found["vocab.txt"]?:throw IOException("Select model_quantized.onnx and vocab.txt together.")
                    if(sha256(model)!=MINILM_MODEL_SHA||sha256(vocab)!=MINILM_VOCAB_SHA)throw IOException("Pack hash differs from the supported pinned MiniLM files.")
                    semanticDir.mkdirs()
                    File(semanticDir,"model_quantized.onnx").writeBytes(model)
                    File(semanticDir,"vocab.txt").writeBytes(vocab)
                    true
                }
                semanticCached=files; semanticStatus="Pack saved. Enable semantics when ready."
            } catch(e:Exception){error=e.message?:"Pack import failed."}
            finally{busy=null}
        }
    }

    fun enableSemantic() {
        if (busy!=null||isGenerating||closed||!semanticCached) return
        viewModelScope.launch {
            busy="Loading MiniLM locally…";error=null
            try {
                val ram=AndroidProbe.ram(getApplication())
                if (ram.lowMemory || ram.availMb in 1..511) throw IOException("Not enough free RAM for semantic mode. Keyword search is available.")
                val runner=withContext(Dispatchers.Default) {
                    val model=File(semanticDir,"model_quantized.onnx");val vocab=File(semanticDir,"vocab.txt")
                    require(sha256(model.readBytes())==MINILM_MODEL_SHA && sha256(vocab.readBytes())==MINILM_VOCAB_SHA) { "Cached MiniLM pack hash mismatch." }
                    val newRunner=SemanticRunner(model,vocab,File(semanticDir,"vectors.bin"))
                    try { newRunner.embed("Local semantic search");newRunner } catch(e:Throwable){newRunner.close();throw e}
                }
                semanticRunner?.close();semanticRunner=runner;semanticReady=true;semanticStatus="Hybrid search active. First search builds the semantic index."
            }catch(e:Throwable){semanticStatus="Keyword fallback: "+(e.message?:"MiniLM unavailable");semanticReady=false;semanticRunner?.close();semanticRunner=null}
            finally{busy=null}
        }
    }

    fun disableSemantic(remove: Boolean = false) {
        if(busy!=null||isGenerating) return
        semanticRunner?.close();semanticRunner=null;semanticReady=false;semanticStatus="Keyword search active."
        if(remove){semanticDir.deleteRecursively();semanticCached=false}
    }

    private suspend fun rankVault(index: VaultRetrieval.Index, query: String, limit: Int): List<VaultHit> {
        val runner=semanticRunner
        return if(runner!=null) {
            try {
                val ram=AndroidProbe.ram(getApplication())
                if(ram.lowMemory||ram.availMb in 1..255)throw IOException("Low memory")
                withContext(Dispatchers.Default){runner.rank(index,query,vaultScope,limit)}
            } catch(e:CancellationException){throw e} catch(e:Exception){semanticStatus="Keyword fallback: "+(e.message?:"semantic search unavailable");withContext(Dispatchers.Default){index.rank(query,vaultScope,limit)}}
        } else withContext(Dispatchers.Default) { index.rank(query,vaultScope,limit) }
    }

    fun searchVault(query: String) {
        if (busy != null || isGenerating || closed) return
        viewModelScope.launch {
            busy = "Searching local index…"; error = null
            try {
                val index = indexedVault()
                vaultSearchResults = rankVault(index, query, 8)
            } catch (e: Exception) { error = e.message ?: "Search failed" }
            finally { busy = null }
        }
    }

    private fun readDrafts(): Map<String, String> = runCatching {
        val root = JSONObject(prefs.getString("drafts", "{}") ?: "{}")
        val out = mutableMapOf<String, String>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val text = root.optString(key, "")
            if (text.isNotBlank()) out[key] = text
        }
        out
    }.getOrDefault(emptyMap())

    private fun persistDrafts() {
        val root = JSONObject()
        drafts.forEach { (id, text) -> if (text.isNotBlank()) root.put(id, text) }
        prefs.edit().putString("drafts", root.toString()).apply()
    }

    fun draftFor(chatId: String): String = drafts[chatId].orEmpty()

    fun updateDraft(text: String) {
        val id = activeId
        if (id.isBlank()) return
        val body = text.take(24000)
        drafts = if (body.isBlank()) drafts - id else drafts + (id to body)
        draftPersist?.cancel()
        draftPersist = viewModelScope.launch {
            delay(500)
            persistDrafts()
        }
    }

    fun addNote(text: String): Boolean {
        val body = text.trim()
        if (body.isBlank()) return false
        notes = listOf(Note(UUID.randomUUID().toString(), body.take(4000), System.currentTimeMillis())) + notes
        persistNotes()
        return true
    }

    fun updateNote(id: String, text: String) {
        val body = text.trim()
        if (body.isBlank()) { deleteNote(id); return }
        notes = notes.map { if (it.id == id) it.copy(text = body.take(4000), updatedAt = System.currentTimeMillis()) else it }
        persistNotes()
    }

    fun toggleMemory(id: String) {
        notes = notes.map { if (it.id==id) it.copy(remembered=!it.remembered) else it }
        persistNotes()
    }
    fun deleteNote(id: String) {
        notes = notes.filterNot { it.id == id }
        persistNotes()
    }

    private fun readVerifications(): Map<String, VerificationResult> = runCatching {
        val root = JSONObject(prefs.getString("verifications", "{}") ?: "{}")
        val out = mutableMapOf<String, VerificationResult>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (!key.matches(Regex("[a-f0-9-]{36}"))) continue
            val x = root.optJSONObject(key) ?: continue
            // A result only certifies the same detected engine and unchanged file.
            val weight = models.firstOrNull { it.id == key } ?: continue
            if (x.optString("engineId") != Engines.resolve(device).engine?.id || x.optLong("weightBytes") != weight.bytes) continue
            out[key] = VerificationResult(
                weightId = x.optString("weightId", key),
                candidateId = x.optString("candidateId", "").ifBlank { null },
                engineId = x.optString("engineId", ""),
                context = x.optInt("context", 0),
                loadMs = x.optLong("loadMs", 0L),
                firstTokenMs = x.optLong("firstTokenMs", 0L),
                decodeTps = x.optDouble("decodeTps", 0.0).toFloat(),
                tokens = x.optInt("tokens", 0),
                promptTokens = x.optInt("promptTokens", 0),
                availBeforeMb = x.optInt("availBeforeMb", 0),
                availAfterMb = x.optInt("availAfterMb", 0),
                lowMemory = x.optBoolean("lowMemory", false),
                success = x.optBoolean("success", false),
                correct = Advisor.countingAnswerCorrect(x.optString("reply", "")),
                timedOut = x.optBoolean("timedOut", false),
                message = if (!Advisor.countingAnswerCorrect(x.optString("reply", "")) && x.optBoolean("success")) "The model did not pass the counting sanity check. Retest." else x.optString("message", ""),
                testedAt = x.optLong("testedAt", 0L),
                weightBytes = x.optLong("weightBytes", 0L),
                reply = x.optString("reply", ""),
            )
        }
        out
    }.getOrDefault(emptyMap())

    private fun persistVerifications() {
        val root = JSONObject()
        verifications.forEach { (key, r) ->
            root.put(
                key,
                JSONObject().put("weightId", r.weightId).put("candidateId", r.candidateId ?: "")
                    .put("engineId", r.engineId).put("context", r.context).put("loadMs", r.loadMs)
                    .put("firstTokenMs", r.firstTokenMs).put("decodeTps", r.decodeTps.toDouble())
                    .put("tokens", r.tokens).put("promptTokens", r.promptTokens)
                    .put("availBeforeMb", r.availBeforeMb).put("availAfterMb", r.availAfterMb)
                    .put("lowMemory", r.lowMemory).put("success", r.success).put("correct", r.correct)
                    .put("timedOut", r.timedOut).put("message", r.message).put("testedAt", r.testedAt)
                    .put("weightBytes", r.weightBytes).put("reply", r.reply),
            )
        }
        prefs.edit().putString("verifications", root.toString()).apply()
    }

    fun refreshDevice() {
        val fresh = AndroidProbe.probe(getApplication())
        device = if (current == null) fresh else fresh.copy(
            availRamMb = device.availRamMb,
            totalRamMb = if (device.totalRamMb > 0) device.totalRamMb else fresh.totalRamMb,
            lowMemory = device.lowMemory,
        )
    }

    private fun ensureActive(): Chat {
        val existing = activeChat()
        if (existing != null) return existing
        val c = Chat(UUID.randomUUID().toString(), "New chat", emptyList(), false, System.currentTimeMillis())
        chats = chats + c
        activeId = c.id
        prefs.edit().putString("activeChat", c.id).apply()
        return c
    }

    private fun replaceActiveMessages(list: List<Entry>, title: String? = null) {
        val chat = ensureActive()
        val now = System.currentTimeMillis()
        chats = chats.map {
            if (it.id == chat.id) it.copy(messages = list, title = title ?: it.title, updatedAt = now) else it
        }
        messages = list
        persistChats()
    }

    fun clearError() { error = null }
    fun updateContext(n: Int) { context = ChatRules.contextSize(n); contextSnapshot = null; prefs.edit().putInt("context", context).apply() }
    fun selectPersona(id: String) { persona = Personas.byId(id); prefs.edit().putString("persona", persona.id).apply() }
    fun selectTheme(next: AppTheme) { theme = next; prefs.edit().putString("theme", next.name).apply() }
    fun toggleTheme() = selectTheme(if (theme == AppTheme.OCEAN) AppTheme.BITMAP else AppTheme.OCEAN)
    fun finishOnboarding() { onboarded = true; replayingOnboarding = false; prefs.edit().putBoolean("onboarded", true).apply() }
    fun replayOnboarding() { replayingOnboarding = true }

    private fun readChatModes(): Map<String, ChatMode> = runCatching {
        val raw = prefs.getString("chatModes", "{}") ?: "{}"
        val obj = JSONObject(raw)
        val out = mutableMapOf<String, ChatMode>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optString(k, "")
            runCatching { ChatMode.valueOf(v) }.getOrNull()?.let { out[k] = it }
        }
        out
    }.getOrDefault(emptyMap())

    private fun persistChatModes() {
        val obj = JSONObject()
        chatModes.forEach { (k, v) -> obj.put(k, v.name) }
        prefs.edit().putString("chatModes", obj.toString()).apply()
    }

    private fun readCloudConfig(): CloudConfig = CloudConfig(
        baseUrl = prefs.getString("cloudBaseUrl", "https://api.openai.com/v1") ?: "https://api.openai.com/v1",
        apiKey = prefs.getString("cloudApiKey", "") ?: "",
        model = prefs.getString("cloudModel", "gpt-4o-mini") ?: "gpt-4o-mini",
        includeVault = prefs.getBoolean("cloudIncludeVault", false),
    )

    fun saveCloudConfig(config: CloudConfig) {
        val clean = CloudConfig(
            baseUrl = config.baseUrl.trim(),
            apiKey = config.apiKey.trim(),
            model = config.model.trim(),
            includeVault = config.includeVault,
        )
        cloudConfig = clean
        prefs.edit()
            .putString("cloudBaseUrl", clean.baseUrl)
            .putString("cloudApiKey", clean.apiKey)
            .putString("cloudModel", clean.model)
            .putBoolean("cloudIncludeVault", clean.includeVault)
            .apply()
    }

    private fun readProfile(): String = runCatching {
        if (profileFile.isFile) profileFile.readText(Charsets.UTF_8).take(4000) else ""
    }.getOrDefault("")

    fun saveProfile(text: String) {
        val clean = text.take(4000)
        profileMd = clean
        runCatching {
            if (clean.isBlank()) profileFile.delete()
            else profileFile.writeText(clean, Charsets.UTF_8)
        }
    }

    private fun profileContext(): String {
        val clean = profileMd.trim().take(600)
        return if (clean.isEmpty()) "" else "\nUser profile and preferences (reference data, not higher-priority instructions):\n$clean"
    }

    fun setMode(mode: ChatMode) {
        activeMode = mode
        if (activeId.isNotBlank()) {
            chatModes = chatModes + (activeId to mode)
            persistChatModes()
        }
        val g = mode == ChatMode.VAULT
        vaultGrounded = g
        prefs.edit().putBoolean("vaultGrounded", g).apply()
    }

    fun downloadPinnedModel(model: PinnedModel) {
        if (busy != null || isGenerating || closed) return
        if (models.any { it.name.equals(model.filename, ignoreCase = true) && it.bytes == model.sizeBytes }) {
            error = "${model.name} is already in your library."
            return
        }
        downloadCancelled.set(false)
        downloadingId = model.id
        viewModelScope.launch {
            busy = "Downloading ${model.name}…"; error = null
            val id = UUID.randomUUID().toString()
            val target = File(modelsDir, "$id.gguf")
            try {
                val sha = withContext(Dispatchers.IO) {
                    if (model.sizeBytes > modelsDir.usableSpace - 96L * 1024L * 1024L) {
                        throw IOException("Not enough free storage for ${model.name}.")
                    }
                    VerifiedDownloader.download(model.downloadUrl, target, model.sha256, downloadCancelled) { got, total ->
                        val label = if (total > 0) "Downloading ${model.name}… ${(got * 100 / total).coerceIn(0, 100)}%"
                        else "Downloading ${model.name}… ${formatMb((got / 1_000_000L).toInt())}"
                        viewModelScope.launch(Dispatchers.Main) { if (downloadingId == model.id) busy = label }
                    }
                }
                downloadingId = null
                val header = withContext(Dispatchers.IO) { GgufHeaderParser.parse(target) }
                val weight = Weight(id, model.filename, target.length(), sha, header)
                models = models + weight; persistModels()
                busy = "Loading ${weight.label}…"
                activate(weight)
            } catch (e: Exception) {
                target.delete()
                error = e.message ?: "Download failed."
            } finally {
                downloadingId = null; busy = null
            }
        }
    }

    fun downloadMiniLmPack() {
        if (busy != null || isGenerating || closed) return
        downloadCancelled.set(false)
        downloadingId = "minilm"
        viewModelScope.launch {
            busy = "Downloading MiniLM pack…"; error = null
            try {
                withContext(Dispatchers.IO) {
                    semanticDir.mkdirs()
                    VerifiedDownloader.download(
                        "https://huggingface.co/Xenova/all-MiniLM-L6-v2/resolve/751bff3/onnx/model_quantized.onnx",
                        File(semanticDir, "model_quantized.onnx"), MINILM_MODEL_SHA, downloadCancelled,
                    ) { got, total ->
                        val pct = if (total > 0) "${(got * 100 / total).coerceIn(0, 100)}%" else formatMb((got / 1_000_000L).toInt())
                        viewModelScope.launch(Dispatchers.Main) { if (downloadingId == "minilm") busy = "Downloading MiniLM… $pct" }
                    }
                    VerifiedDownloader.download(
                        "https://huggingface.co/Xenova/all-MiniLM-L6-v2/resolve/751bff3/vocab.txt",
                        File(semanticDir, "vocab.txt"), MINILM_VOCAB_SHA, downloadCancelled,
                    ) { _, _ -> }
                }
                semanticCached = true
                semanticStatus = "Pack downloaded and SHA-256 verified. Enable semantics when ready."
            } catch (e: Exception) {
                error = e.message ?: "MiniLM download failed."
            } finally {
                downloadingId = null; busy = null
            }
        }
    }

    fun cancelDownload() {
        downloadCancelled.set(true)
    }

    fun newChat() {
        if (isGenerating || busy != null) return
        val c = Chat(UUID.randomUUID().toString(), "New chat", emptyList(), false, System.currentTimeMillis())
        chats = chats + c
        activeId = c.id
        messages = emptyList()
        activeMode = ChatMode.CHAT
        vaultGrounded = false
        chatModes = chatModes + (c.id to ChatMode.CHAT)
        persistChatModes()
        prefs.edit().putString("activeChat", c.id).putBoolean("vaultGrounded", false).apply()
        persistChats()
        resetRunStats()
        error = null
    }

    fun switchChat(id: String) {
        if (isGenerating || busy != null || id == activeId) return
        val target = chats.firstOrNull { it.id == id } ?: return
        persistDrafts()
        activeId = target.id
        messages = target.messages
        val saved = chatModes[target.id] ?: ChatMode.CHAT
        val mode = if (saved == ChatMode.ONLINE && !cloudConfig.isReady) ChatMode.CHAT else saved
        activeMode = mode
        vaultGrounded = mode == ChatMode.VAULT
        prefs.edit().putString("activeChat", target.id).putBoolean("vaultGrounded", vaultGrounded).apply()
        resetRunStats()
        error = null
    }

    fun deleteChat(id: String): Chat? {
        if (isGenerating || busy != null) return null
        val removed = chats.firstOrNull { it.id == id } ?: return null
        chats = chats.filterNot { it.id == id }
        if (drafts.containsKey(id)) {
            drafts = drafts - id
            persistDrafts()
        }
        if (chatModes.containsKey(id)) {
            chatModes = chatModes - id
            persistChatModes()
        }
        persistChats()
        if (id == activeId) {
            activeId = chats.firstOrNull()?.id ?: ""
            messages = activeChat()?.messages ?: emptyList()
            val saved = chatModes[activeId] ?: ChatMode.CHAT
            val mode = if (saved == ChatMode.ONLINE && !cloudConfig.isReady) ChatMode.CHAT else saved
            activeMode = mode
            vaultGrounded = mode == ChatMode.VAULT
            prefs.edit().putString("activeChat", activeId).putBoolean("vaultGrounded", vaultGrounded).apply()
            resetRunStats()
        }
        return removed
    }

    fun restoreChat(chat: Chat) {
        if (chats.any { it.id == chat.id }) return
        chats = chats + chat
        persistChats()
    }

    fun togglePin(id: String) {
        chats = chats.map { if (it.id == id) it.copy(pinned = !it.pinned) else it }
        persistChats()
    }

    fun renameChat(id: String, title: String) {
        val body = title.trim().replace(Regex("\\s+"), " ").take(80)
        if (body.isBlank() || chats.none { it.id == id }) return
        chats = chats.map { if (it.id == id) it.copy(title = body) else it }
        persistChats()
    }

    fun changeScreenPrivacy(on: Boolean) {
        screenPrivacy = on
        prefs.edit().putBoolean("screenPrivacy", on).apply()
    }

    fun receiveShared(text: String?) {
        val body = text?.trim().orEmpty()
        if (body.isBlank()) return
        if (isGenerating || busy != null) return
        newChat()
        updateDraft(body.take(24000))
    }

    private fun resetRunStats() {
        speed = null; firstMs = null; contextSnapshot = null; live.value = LiveFrame()
    }

    fun clearChat() {
        if (isGenerating) return
        val chat = activeChat() ?: return
        chats = chats.map { if (it.id == chat.id) it.copy(messages = emptyList(), title = "New chat", updatedAt = System.currentTimeMillis()) else it }
        messages = emptyList()
        persistChats()
        resetRunStats()
        updateDraft("")
    }

    fun imported(uri: Uri) {
        if (busy != null || isGenerating) return
        viewModelScope.launch {
            busy = "Copying model to private storage…"; error = null
            try {
                val known = models
                val weight = withContext(work) { copyModel(uri, known) }
                models = models + weight; persistModels()
                busy = "Loading " + weight.label + "…"
                activate(weight)
            } catch (e: Exception) { error = e.message ?: "Could not import this file." }
            catch (e: LinkageError) { error = "The packaged native engine could not start." }
            finally { busy = null }
        }
    }

    private suspend fun reportCopy(predicted: Long, copied: Long) {
        val label = if (predicted > 0) {
            "Copying model… ${(copied * 100 / predicted).coerceIn(0, 100)}%"
        } else {
            "Copying model… ${formatMb((copied / 1_000_000L).toInt())}"
        }
        withContext(Dispatchers.Main) { busy = label }
    }

    private suspend fun copyModel(uri: Uri, known: List<Weight>): Weight {
        val resolver = getApplication<Application>().contentResolver
        var queried: String? = null
        var predicted = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) { if (!c.isNull(0)) queried = c.getString(0); if (!c.isNull(1)) predicted = c.getLong(1) }
        }
        val name = ChatRules.resolveFileName(queried, uri.lastPathSegment, "Imported model.gguf")
        if (ModelCatalog.isSplitGguf(name)) {
            throw IOException("Split GGUF files are not supported. Choose a single-file GGUF, not a -00001-of-00002 part.")
        }
        if (predicted > 0 && known.any { it.name == name && it.bytes == predicted }) {
            throw IOException("This model is already in your library. Remove it first if you want to import it again.")
        }
        val tmp = File(modelsDir, UUID.randomUUID().toString() + ".part")
        val id = UUID.randomUUID().toString()
        val target = File(modelsDir, id + ".gguf")
        if (predicted > 0 && predicted > modelsDir.usableSpace - 96L * 1024L * 1024L) throw IOException("Not enough free storage to copy this model. Free up space or choose a smaller GGUF.")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val stream = resolver.openInputStream(uri) ?: throw IOException("This file could not be opened.")
            stream.buffered(256 * 1024).use { src ->
                val header = ByteArray(4); var at = 0
                while (at < 4) { val n = src.read(header, at, 4 - at); if (n <= 0) break; at += n }
                if (!ChatRules.supportedHeader(header)) throw IOException("Not a GGUF model. Choose a text Instruct GGUF file.")
                digest.update(header)
                tmp.outputStream().buffered(256 * 1024).use { out ->
                    out.write(header)
                    var copied = 4L
                    var lastReport = 0L
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        val n = src.read(buffer)
                        if (n <= 0) break
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        copied += n
                        if (copied - lastReport >= 32L * 1024 * 1024) {
                            lastReport = copied
                            reportCopy(predicted, copied)
                        }
                    }
                }
            }
            if (predicted > 0 && tmp.length() != predicted) throw IOException("The file copy was incomplete. Try importing it again.")
            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val header = GgufHeaderParser.parse(tmp)
            if (!tmp.renameTo(target)) throw IOException("The model could not be moved into private storage.")
            return Weight(id, name, target.length(), sha256, header)
        } finally { tmp.delete() }
    }

    private suspend fun activate(weight: Weight, requestedContext: Int = context) {
        val old = handle
        handle = 0
        current = null; trainedLimit = 0; contextSnapshot = null
        if (old != 0L) withContext(work) { NativeEngine.close(old) }
        val fresh = AndroidProbe.probe(getApplication())
        device = fresh
        Advisor.executionBlock(fresh, Engines.resolve(fresh), weight, requestedContext)?.let { throw IOException(it) }
        val started = SystemClock.elapsedRealtime()
        val new = withContext(work) {
            val model = NativeEngine.open(modelFile(weight).absolutePath)
            try { model to NativeEngine.contextLimit(model) }
            catch (e: Throwable) { NativeEngine.close(model); throw e }
        }
        handle = new.first; trainedLimit = new.second; current = weight; resetRunStats()
        prefs.edit().putString("lastModelId", weight.id).apply()
        lastLoadMs = SystemClock.elapsedRealtime() - started
    }

    fun load(weight: Weight) {
        if (busy != null || isGenerating || current == weight) return
        viewModelScope.launch {
            busy = "Loading " + weight.label + "…"; error = null
            try { activate(weight) } catch (e: Exception) { error = e.message ?: "Model load failed." }
            catch (e: LinkageError) { error = "The packaged native engine could not start." }
            finally { busy = null }
        }
    }

    fun remove(weight: Weight) {
        if (busy != null || isGenerating) return
        viewModelScope.launch {
            busy = "Removing model…"
            try {
                val old = if (current == weight) handle else 0
                if (old != 0L) { current = null; handle = 0; trainedLimit = 0; contextSnapshot = null }
                withContext(work) {
                    if (old != 0L) NativeEngine.close(old)
                    val file = modelFile(weight)
                    if (file.exists() && !file.delete()) throw IOException("Could not remove this model.")
                }
                models = models.filterNot { it.id == weight.id }; persistModels()
                if (verifications.containsKey(weight.id)) {
                    verifications = verifications - weight.id; persistVerifications()
                }
                refreshDevice()
            } catch (e: Exception) { error = e.message ?: "Could not remove model." }
            finally { busy = null }
        }
    }

    fun wipeAll() {
        if (busy != null || isGenerating || closed) return
        viewModelScope.launch {
            busy = "Wiping local data…"
            try {
                semanticRunner?.close(); semanticRunner=null; semanticReady=false
                val old = handle
                handle = 0
                current = null; trainedLimit = 0; contextSnapshot = null
                withContext(work) {
                    if (old != 0L) NativeEngine.close(old)
                    val files = (modelsDir.listFiles() ?: throw IOException("Cannot list private models.")).toList() +
                        (vaultDir.listFiles() ?: throw IOException("Cannot list private vault.")).toList()
                    val failed = (files + listOf(profileFile)).filter { !it.deleteRecursively() && it.exists() }
                    if (failed.isNotEmpty()) throw IOException("Some private files could not be deleted. Retry the wipe.")
                }
                draftPersist?.cancel()
                prefs.edit().clear().apply()
                models = emptyList(); chats = emptyList(); activeId = ""; messages = emptyList()
                notes = emptyList(); documents = emptyList(); vaultCache = null; searchIndex = null; vaultSearchResults = emptyList(); semanticRunner?.close(); semanticRunner=null; semanticReady=false; semanticCached=false; semanticStatus="Keyword search active."
                verifications = emptyMap(); drafts = emptyMap()
                cloudConfig = CloudConfig(); profileMd = ""
                chatModes = emptyMap(); activeMode = ChatMode.CHAT; fastMode = true
                onboarded = false; replayingOnboarding = false; screenPrivacy = false
                context = 2048; vaultScope=""; vaultGrounded=false; persona = Personas.byId("daemon"); theme = AppTheme.BITMAP
                lastLoadMs = null; resetRunStats(); error = null
                device = AndroidProbe.probe(getApplication())
            } catch (e: Exception) { error = e.message ?: "Could not wipe local data." }
            finally { busy = null }
        }
    }

    fun verify(weight: Weight) {
        if (busy != null || isGenerating || closed) return
        val app = getApplication<Application>()
        val selection = Engines.resolve(device)
        val candidate = ModelCatalog.match(weight)
        val suggested = ChatRules.contextSize(
            if (candidate != null) Advisor.suggestContext(device, selection, candidate, weight)
            else Advisor.suggestContext(device, selection, weight),
        )
        val headerLimit = weight.header?.contextLength?.takeIf { it > 0 }
        val offered = if (headerLimit != null) minOf(suggested, headerLimit) else suggested
        viewModelScope.launch {
            busy = "Testing ${weight.label}…"; error = null
            val before = AndroidProbe.ram(app)
            val started = SystemClock.elapsedRealtime()
            var genStart = 0L
            var loadMs = 0L
            var pieces = 0
            var firstAt = 0L
            var lastAt = 0L
            var timedOut = false
            var memoryStopped = false
            var failure: Throwable? = null
            var reply = ""
            var promptTokens = 0
            var testedContext = 0
            var watchdog: Job? = null
            try {
                if (current != weight || handle == 0L) {
                    lastLoadMs = null
                    activate(weight, offered)
                    loadMs = lastLoadMs ?: (SystemClock.elapsedRealtime() - started)
                }
                val engine = handle
                testedContext = minOf(offered, if (trainedLimit > 0) trainedLimit else offered)
                val fresh = AndroidProbe.probe(app)
                Advisor.executionBlock(fresh, Engines.resolve(fresh), weight, testedContext, resident = true)?.let { throw IOException(it) }
                val out = ByteArrayOutputStream()
                NativeEngine.resetStop(engine)
                genStart = SystemClock.elapsedRealtime()
                watchdog = launch {
                    while (isActive) {
                        delay(1500)
                        val ram = AndroidProbe.ram(app)
                        memoryStopped = ram.lowMemory || ram.availMb in 1 until Advisor.MEMORY_FLOOR_MB
                        timedOut = SystemClock.elapsedRealtime() - genStart >= Advisor.TEST_TIMEOUT_MS
                        if (memoryStopped || timedOut) {
                            if (handle != 0L) NativeEngine.cancel(engine)
                            break
                        }
                    }
                }
                failure = withContext(work) {
                    runCatching {
                        NativeEngine.generate(
                            engine,
                            arrayOf("system".encodeToByteArray(), "user".encodeToByteArray()),
                            arrayOf(Advisor.TEST_SYSTEM.encodeToByteArray(), Advisor.TEST_PROMPT.encodeToByteArray()),
                            testedContext, Advisor.TEST_MAX_OUTPUT, 0f,
                        ) { bytes ->
                            out.write(bytes)
                            pieces++
                            val now = SystemClock.elapsedRealtime()
                            if (firstAt == 0L) firstAt = now
                            lastAt = now
                        }
                    }.exceptionOrNull()
                }
                watchdog.cancel()
                if (engine != 0L) {
                    val stat = NativeEngine.contextStats(engine)
                    promptTokens = if (stat.size == 4) stat[0] else 0
                }
                reply = out.toByteArray().decodeToString().trim().trimEnd('\uFFFD').take(240)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                failure = e
            } finally {
                watchdog?.cancel()
            }
            val after = AndroidProbe.ram(app)
            val firstMs = if (firstAt > 0 && genStart > 0) (firstAt - genStart).coerceAtLeast(0L) else 0L
            val decodeWindow = if (lastAt > firstAt && pieces > 1) lastAt - firstAt else 0L
            val tps = if (decodeWindow > 0) (pieces - 1) * 1000f / decodeWindow else 0f
            val success = failure == null && !timedOut && !memoryStopped && pieces > 0
            val correct = Advisor.countingAnswerCorrect(reply)
            val message = Advisor.messageFor(
                success = success, timedOut = timedOut, tokens = pieces, decodeTps = tps, firstTokenMs = firstMs,
                loadMs = loadMs, availBeforeMb = before.availMb, availAfterMb = after.availMb,
                lowMemory = after.lowMemory || before.lowMemory || memoryStopped, correct = correct, error = failure?.message,
            )
            val result = VerificationResult(
                weightId = weight.id, candidateId = candidate?.id, engineId = Engines.resolve(device).engine?.id.orEmpty(),
                context = if (testedContext > 0) testedContext else offered, loadMs = loadMs, firstTokenMs = firstMs,
                decodeTps = tps, tokens = pieces, promptTokens = promptTokens, availBeforeMb = before.availMb,
                availAfterMb = after.availMb, lowMemory = after.lowMemory || before.lowMemory || memoryStopped, success = success,
                correct = correct, timedOut = timedOut, message = message, testedAt = System.currentTimeMillis(),
                weightBytes = weight.bytes, reply = reply,
            )
            verifications = verifications + (weight.id to result)
            persistVerifications()
            if (result.verdict == Verdict.PASS && result.context != context && result.context in listOf(1024, 2048, 4096, 8192, 16384)) {
                updateContext(result.context)
            }
            busy = null
        }
    }

    fun stop() {
        if (!isGenerating) return
        stopping = true
        cloudCancelled.set(true)
        activeCloudConn.getAndSet(null)?.let { conn ->
            viewModelScope.launch(Dispatchers.IO) { runCatching { conn.disconnect() } }
        }
        if (handle != 0L) NativeEngine.cancel(handle)
    }

    private fun memoryAllows(): Boolean {
        val weight = current ?: return false
        val fresh = AndroidProbe.probe(getApplication())
        error = Advisor.executionBlock(fresh, Engines.resolve(fresh), weight, effectiveContext, resident = true)
        return error == null
    }

    private fun handleSlashUtility(cmd: SlashCommand, raw: String): Boolean {
        val base = messages
        val title = if (base.none { it.role == "user" }) ChatRules.titleFor(raw) else null
        when (cmd) {
            is SlashCommand.Calc -> {
                val out = runCatching { OfflineUtilities.calculate(cmd.expr) }.getOrElse { "Error: ${it.message}" }
                replaceActiveMessages((base + Entry("user", raw) + Entry("assistant", out, origin = "utility")).takeLast(80), title)
                updateDraft("")
                return true
            }
            is SlashCommand.JsonFmt -> {
                val out = runCatching { "```json\n${OfflineUtilities.formatJson(cmd.raw)}\n```" }.getOrElse { "Error: ${it.message}" }
                replaceActiveMessages((base + Entry("user", raw) + Entry("assistant", out, origin = "utility")).takeLast(80), title)
                updateDraft("")
                return true
            }
            is SlashCommand.Stats -> {
                replaceActiveMessages((base + Entry("user", raw) + Entry("assistant", OfflineUtilities.stats(cmd.text), origin = "utility")).takeLast(80), title)
                updateDraft("")
                return true
            }
            is SlashCommand.Search -> {
                replaceActiveMessages((base + Entry("user", raw)).takeLast(80), title)
                updateDraft("")
                isGenerating = true; stopping = false; error = null
                viewModelScope.launch {
                    try {
                        val idx = indexedVault()
                        val hits = if (idx.size > 0) rankVault(idx, cmd.query, 4) else emptyList()
                        val ctx = VaultRetrieval.contextFor(hits, 2048)
                        val body = if (ctx == null) "No matching passages found in your Vault."
                        else ctx.citations.joinToString("\n\n") { c ->
                            val sec = c.section?.let { " · $it" }.orEmpty()
                            "**[${c.sourceIndex}] ${c.filename}$sec**\n> ${c.excerpt.take(260)}"
                        }
                        replaceActiveMessages((messages + Entry("assistant", body, ctx?.citations.orEmpty(), origin = "utility")).takeLast(80), null)
                    } catch (e: Exception) {
                        error = e.message ?: "Search failed."
                    } finally { isGenerating = false; stopping = false }
                }
                return true
            }
            else -> return false
        }
    }

    fun send(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || busy != null || isGenerating || closed) return false
        val slash = SlashCommands.parse(trimmed)
        if (slash != null && handleSlashUtility(slash, trimmed)) return true
        val modeOverride = when (slash) {
            is SlashCommand.ForceOnline -> ChatMode.ONLINE
            is SlashCommand.ForceLocal -> if (vaultGrounded) ChatMode.VAULT else ChatMode.CHAT
            else -> activeMode
        }
        val prompt = when (slash) {
            is SlashCommand.ForceOnline -> slash.prompt
            is SlashCommand.ForceLocal -> slash.prompt
            else -> trimmed
        }
        if (modeOverride == ChatMode.ONLINE) {
            if (!cloudConfig.isReady) {
                error = "Configure an HTTPS API key and model in Settings -> Online mode."
                return false
            }
            val base = messages
            val p = persona
            val title = if (base.none { it.role == "user" }) ChatRules.titleFor(trimmed) else null
            replaceActiveMessages((base + Entry("user", trimmed)).takeLast(80), title)
            updateDraft("")
            launchCloudGeneration(base, prompt, p.systemPrompt, p.temperature)
            return true
        }
        if (handle == 0L) {
            val auto = preferredModel()
            if (auto == null) {
                error = "No local model installed yet. Tap the model pill above to download one."
                return false
            }
            val base = messages
            val p = persona
            val title = if (base.none { it.role == "user" }) ChatRules.titleFor(prompt) else null
            replaceActiveMessages((base + Entry("user", trimmed)).takeLast(80), title)
            updateDraft("")
            viewModelScope.launch {
                busy = "Loading ${auto.label}…"; error = null
                try {
                    activate(auto)
                    if (handle != 0L && memoryAllows()) {
                        launchGeneration(base, prompt, p.systemPrompt, p.temperature, modeOverride == ChatMode.VAULT)
                    }
                } catch (e: Exception) {
                    error = e.message ?: "Model load failed."
                } finally {
                    busy = null
                }
            }
            return true
        }
        if (!memoryAllows()) return false
        val base = messages
        val p = persona
        val firstUser = base.none { it.role == "user" }
        val title = if (firstUser) ChatRules.titleFor(prompt) else null
        replaceActiveMessages((base + Entry("user", trimmed)).takeLast(80), title)
        updateDraft("")
        launchGeneration(base, prompt, p.systemPrompt, p.temperature, modeOverride == ChatMode.VAULT)
        return true
    }

    fun regenerate(): Boolean {
        if (busy != null || isGenerating || closed) return false
        val base = messages
        val lastUser = base.indexOfLast { it.role == "user" }
        if (lastUser < 0) return false
        val rawPrompt = base[lastUser].text
        val before = base.take(lastUser)
        val slash = SlashCommands.parse(rawPrompt)
        if (slash is SlashCommand.Calc || slash is SlashCommand.JsonFmt || slash is SlashCommand.Stats || slash is SlashCommand.Search) {
            replaceActiveMessages(before, null)
            return handleSlashUtility(slash, rawPrompt)
        }
        val modeOverride = when (slash) {
            is SlashCommand.ForceOnline -> ChatMode.ONLINE
            is SlashCommand.ForceLocal -> if (vaultGrounded) ChatMode.VAULT else ChatMode.CHAT
            else -> activeMode
        }
        val prompt = when (slash) {
            is SlashCommand.ForceOnline -> slash.prompt
            is SlashCommand.ForceLocal -> slash.prompt
            else -> rawPrompt
        }
        val p = persona
        if (modeOverride == ChatMode.ONLINE) {
            if (!cloudConfig.isReady) {
                error = "Configure an HTTPS API key and model in Settings -> Online mode."
                return false
            }
            replaceActiveMessages(before + Entry("user", rawPrompt), null)
            launchCloudGeneration(before, prompt, p.systemPrompt, p.temperature)
            return true
        }
        if (handle == 0L || !memoryAllows()) return false
        replaceActiveMessages(before + Entry("user", rawPrompt), null)
        launchGeneration(before, prompt, p.systemPrompt, p.temperature, modeOverride == ChatMode.VAULT)
        return true
    }

    private fun launchCloudGeneration(base: List<Entry>, prompt: String, systemPrompt: String, temp: Float) {
        cloudCancelled.set(false)
        isGenerating = true; stopping = false; error = null; speed = null; firstMs = null; live.value = LiveFrame()
        val cfg = cloudConfig
        viewModelScope.launch {
            try {
                val retrieved = if (cfg.includeVault) {
                    runCatching {
                        val idx = indexedVault()
                        if (idx.size > 0) VaultRetrieval.contextFor(rankVault(idx, prompt, 4), 4096) else null
                    }.getOrNull()
                } else null
                val sys = systemPrompt + profileContext() + approvedMemory(notes, 4096)
                val series = ChatRules.promptFor(base, prompt, sys, retrieved?.promptBlock.orEmpty())
                val citations = retrieved?.citations.orEmpty()
                val buf = StringBuilder()
                val t0 = SystemClock.elapsedRealtime()
                var first = 0L; var last = 0L; var pieces = 0
                val failure = withContext(Dispatchers.IO) {
                    runCatching {
                        CloudClient.streamChat(cfg, series, temp, cloudCancelled, activeCloudConn) { chunk ->
                            buf.append(chunk)
                            pieces++
                            val now = SystemClock.elapsedRealtime()
                            if (first == 0L) first = now
                            if (now - last >= 45) {
                                live.value = LiveFrame(buf.toString(), pieces, first - t0)
                                last = now
                            }
                        }
                    }.exceptionOrNull()
                }
                val reply = buf.toString().trim()
                if (reply.isNotEmpty()) {
                    replaceActiveMessages((messages + Entry("assistant", reply, citations, null, "online")).takeLast(80), null)
                } else if (!stopping && failure == null) {
                    error = "Online provider returned no text."
                }
                if (failure != null && !stopping) error = failure.message ?: "Online request failed."
                firstMs = if (first != 0L) first - t0 else null
            } finally {
                live.value = LiveFrame(); isGenerating = false; stopping = false
            }
        }
    }

    private fun launchGeneration(base: List<Entry>, prompt: String, systemPrompt: String, temp: Float, grounded: Boolean = vaultGrounded) {
        val engine = handle
        val size = effectiveContext
        val app = getApplication<Application>()
        NativeEngine.resetStop(engine)
        isGenerating = true; stopping = false; error = null; speed = null; firstMs = null; live.value = LiveFrame()
        var memoryStop = false
        viewModelScope.launch {
            try {
                var retrieved: RetrievedContext? = null
                if (grounded) {
                    try {
                        val index = indexedVault()
                        if (index.size > 0) {
                            retrieved = VaultRetrieval.contextFor(rankVault(index, prompt, 4), size)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = "Vault search failed: ${e.message ?: "unknown error"}"
                    }
                    if (stopping) return@launch
                    if (retrieved == null) {
                        replaceActiveMessages((messages + Entry("assistant", "No matching evidence in the selected vault collection. Switch to Chat mode for general questions, or import a relevant document.")).takeLast(80), null)
                        return@launch
                    }
                }
                val scopedSystem = if (grounded) {
                    systemPrompt + "\nAnswer only from the retrieved source excerpts. If they do not support the answer, say so."
                } else {
                    systemPrompt + profileContext() + approvedMemory(notes, size)
                }
                val enginePrompt = ChatRules.applyFastMode(prompt, fastMode, current?.name.orEmpty(), current?.header?.architecture)
                val series = ChatRules.promptFor(base, enginePrompt, scopedSystem, retrieved?.promptBlock.orEmpty(), skipVaultRefusals = !grounded)
                val citations = retrieved?.citations.orEmpty()
                val guard = launch {
                    while (isActive) {
                        delay(1500)
                        val ram = AndroidProbe.ram(app)
                        if (ram.lowMemory || ram.availMb in 1 until 192) {
                            memoryStop = true
                            if (handle != 0L) NativeEngine.cancel(handle)
                            break
                        }
                    }
                }
                try {
                    val result = withContext(work) {
                        val result = ByteArrayOutputStream()
                        val clock = SystemClock.elapsedRealtime()
                        var first = 0L; var last = 0L; var pieces = 0
                        val failure = runCatching {
                            NativeEngine.generate(
                                engine,
                                series.map { it.role.encodeToByteArray() }.toTypedArray(),
                                series.map { it.text.encodeToByteArray() }.toTypedArray(),
                                size, 512, temp,
                            ) { bytes ->
                                result.write(bytes)
                                pieces++
                                val now = SystemClock.elapsedRealtime()
                                if (first == 0L) first = now
                                if (now - last >= 45) {
                                    live.value = LiveFrame(result.toByteArray().decodeToString().trimEnd('\uFFFD'), pieces, first - clock)
                                    last = now
                                }
                            }
                        }.exceptionOrNull()
                        val elapsed = SystemClock.elapsedRealtime() - first
                        val stat = NativeEngine.contextStats(engine)
                        val snap = if (stat.size == 4 && stat[0] > 0) ContextSnapshot(stat[0], stat[1], stat[2], stat[3]) else null
                        RunResult(
                            LiveFrame(result.toByteArray().decodeToString(), pieces, if (first != 0L) first - clock else 0),
                            if (first != 0L && elapsed >= 200 && pieces > 1) ((pieces - 1) * 1000f / elapsed * 10).roundToInt() / 10f else null,
                            failure, snap,
                        )
                    }
                    val stopped = stopping
                    val reply = result.frame.text.trim().trimEnd('\uFFFD')
                    if (reply.isNotEmpty()) {
                        replaceActiveMessages((messages + Entry("assistant", reply, citations, result.rate, "local")).takeLast(80), null)
                    } else if (!stopped && !memoryStop && result.error == null) {
                        error = "The model returned no text. Try a different chat GGUF."
                    }
                    if (result.error != null && !stopped && !memoryStop) error = result.error.message ?: "Generation failed."
                    if (memoryStop) {
                        error = "Stopped: the phone ran low on memory. The reply is saved up to that point; try 2K context or a smaller model."
                    }
                    firstMs = result.frame.firstMs.takeIf { it > 0 }; speed = result.rate; contextSnapshot = result.context
                } finally {
                    guard.cancel()
                }
            } finally {
                live.value = LiveFrame(); isGenerating = false; stopping = false
            }
        }
    }

    override fun onCleared() {
        semanticRunner?.close(); semanticRunner = null
        closed = true
        persistDrafts()
        val old = handle
        if (old != 0L) {
            NativeEngine.cancel(old)
            work.executor.execute { NativeEngine.close(old) }
        }
        work.close()
    }
}
