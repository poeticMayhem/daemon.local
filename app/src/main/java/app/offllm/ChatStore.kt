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
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class Entry(val role: String, val text: String)
data class Weight(val id: String, val name: String, val bytes: Long) {
    val label get() = name.removeSuffix(".gguf").replace(Regex("(?i)[-_]q[2-9].*$"), "").take(65)
}
data class LiveFrame(val text: String = "", val pieces: Int = 0, val firstMs: Long = 0)
data class ContextSnapshot(val tokens: Int, val limit: Int, val dropped: Int, val reserve: Int)
data class Persona(val id: String, val name: String, val tagline: String, val systemPrompt: String, val temperature: Float)
data class Chat(val id: String, val title: String, val messages: List<Entry>, val pinned: Boolean = false, val updatedAt: Long = 0L)
enum class AppTheme { OCEAN, BITMAP }
data class StarterModel(val name: String, val detail: String, val note: String, val url: String)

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

object Starters {
    val all = listOf(
        StarterModel("SmolLM2 135M Instruct", "Q4_K_M · ~105 MB · smoke test", "Tiny and quick. Good for checking that import and streaming work.", "https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF/tree/main"),
        StarterModel("Qwen3.5 2B", "Q4_K_M · ~1.3 GB · recommended", "The sweet spot for an iQOO Neo 6. Start with a 2K context.", "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/tree/main"),
        StarterModel("Qwen3.5 4B", "Q4 · ~2.5 GB · advanced trial", "Heavier reasoning model. Try only after 2B works well on your phone.", "https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/tree/main"),
        StarterModel("More GGUF instruct models", "Browse Hugging Face", "Pick a text Instruct GGUF, not an mmproj file, and prefer Q4 or smaller.", "https://huggingface.co/models?search=gguf%20instruct"),
    )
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

    fun promptFor(history: List<Entry>, next: String, systemPrompt: String = DEFAULT_SYSTEM): List<Entry> {
        val result = mutableListOf(Entry("system", systemPrompt.ifBlank { DEFAULT_SYSTEM }))
        val prior = history.filter { it.text.isNotBlank() }.takeLast(80)
        var i = prior.indexOfFirst { it.role == "user" }.coerceAtLeast(0)
        while (i + 1 < prior.size) {
            if (prior[i].role == "user" && prior[i + 1].role == "assistant") {
                result += prior[i]; result += prior[i + 1]; i += 2
            } else i++
        }
        result += Entry("user", next)
        return result
    }
}

class ChatStore(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("offllm", 0)
    private val modelsDir = File(app.filesDir, "models").apply { mkdirs() }
    private val work = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var handle = 0L
    private var closed = false

    var models by mutableStateOf(readModels()); private set
    var current by mutableStateOf<Weight?>(null); private set
    var chats by mutableStateOf(readChats()); private set
    var activeId by mutableStateOf(prefs.getString("activeChat", null) ?: chats.firstOrNull()?.id ?: ""); private set
    var messages by mutableStateOf(activeChat()?.messages ?: emptyList()); private set
    var persona by mutableStateOf(Personas.byId(prefs.getString("persona", "daemon"))); private set
    var theme by mutableStateOf(runCatching { AppTheme.valueOf(prefs.getString("theme", AppTheme.OCEAN.name) ?: "OCEAN") }.getOrDefault(AppTheme.OCEAN)); private set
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

    val showOnboarding: Boolean get() = !onboarded || replayingOnboarding
    val effectiveContext: Int get() = if (trainedLimit > 0) minOf(trainedLimit, context) else context
    val live = MutableStateFlow(LiveFrame())

    private fun activeChat(): Chat? = chats.firstOrNull { it.id == activeId }
    private fun modelFile(weight: Weight) = File(modelsDir, weight.id + ".gguf")

    private fun readModels() = runCatching {
        val a = JSONArray(prefs.getString("models", "[]"))
        List(a.length()) { i ->
            val x = a.getJSONObject(i); Weight(x.getString("id"), x.getString("name"), x.getLong("bytes"))
        }.filter { it.id.matches(Regex("[a-f0-9-]{36}")) && modelFile(it).isFile }
    }.getOrDefault(emptyList())

    private fun readLegacyHistory() = runCatching {
        val a = JSONArray(prefs.getString("history", "[]"))
        List(a.length()) { i -> val x = a.getJSONObject(i); Entry(x.getString("role"), x.getString("text")) }
    }.getOrDefault(emptyList())

    private fun chatsJson(list: List<Chat>): String {
        val root = JSONArray()
        list.forEach { chat ->
            val msgs = JSONArray()
            chat.messages.forEach { e -> msgs.put(JSONObject().put("role", e.role).put("text", e.text)) }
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
                val msgs = List(m.length()) { j -> val e = m.getJSONObject(j); Entry(e.getString("role"), e.getString("text")) }
                Chat(x.getString("id"), x.getString("title"), msgs, x.optBoolean("pinned", false), x.optLong("updatedAt", 0L))
            }.filter { it.id.matches(Regex("[a-f0-9-]{36}")) }
        }.getOrDefault(emptyList())
    }

    private fun persistChats() {
        prefs.edit().putString("chats", chatsJson(chats)).apply()
    }

    private fun persistModels() {
        val a = JSONArray()
        models.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("bytes", it.bytes)) }
        prefs.edit().putString("models", a.toString()).apply()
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

    fun newChat() {
        if (isGenerating || busy != null) return
        val c = Chat(UUID.randomUUID().toString(), "New chat", emptyList(), false, System.currentTimeMillis())
        chats = chats + c
        activeId = c.id
        messages = emptyList()
        prefs.edit().putString("activeChat", c.id).apply()
        persistChats()
        resetRunStats()
        error = null
    }

    fun switchChat(id: String) {
        if (isGenerating || busy != null || id == activeId) return
        val target = chats.firstOrNull { it.id == id } ?: return
        activeId = target.id
        messages = target.messages
        prefs.edit().putString("activeChat", target.id).apply()
        resetRunStats()
        error = null
    }

    fun deleteChat(id: String) {
        if (isGenerating || busy != null) return
        chats = chats.filterNot { it.id == id }
        persistChats()
        if (id == activeId) {
            activeId = chats.firstOrNull()?.id ?: ""
            messages = activeChat()?.messages ?: emptyList()
            prefs.edit().putString("activeChat", activeId).apply()
            resetRunStats()
        }
    }

    fun togglePin(id: String) {
        chats = chats.map { if (it.id == id) it.copy(pinned = !it.pinned) else it }
        persistChats()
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
    }

    fun imported(uri: Uri) {
        if (busy != null || isGenerating) return
        viewModelScope.launch {
            busy = "Copying model to private storage…"; error = null
            try {
                val weight = withContext(work) { copyModel(uri) }
                models = models + weight; persistModels()
                busy = "Loading " + weight.label + "…"
                activate(weight)
            } catch (e: Exception) { error = e.message ?: "Could not import this file." }
            catch (e: LinkageError) { error = "The packaged native engine could not start." }
            finally { busy = null }
        }
    }

    private fun copyModel(uri: Uri): Weight {
        val resolver = getApplication<Application>().contentResolver
        var name = "Imported model.gguf"
        var predicted = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) { if (!c.isNull(0)) name = c.getString(0).take(160); if (!c.isNull(1)) predicted = c.getLong(1) }
        }
        val tmp = File(modelsDir, UUID.randomUUID().toString() + ".part")
        val id = UUID.randomUUID().toString()
        val target = File(modelsDir, id + ".gguf")
        if (predicted > 0 && predicted > modelsDir.usableSpace - 96L * 1024L * 1024L) throw IOException("Not enough free storage to copy this model. Free up space or choose a smaller GGUF.")
        try {
            val stream = resolver.openInputStream(uri) ?: throw IOException("This file could not be opened.")
            stream.buffered(256 * 1024).use { src ->
                val header = ByteArray(4); var at = 0
                while (at < 4) { val n = src.read(header, at, 4 - at); if (n <= 0) break; at += n }
                if (!ChatRules.supportedHeader(header)) throw IOException("Not a GGUF model. Choose a text Instruct GGUF file.")
                tmp.outputStream().buffered(256 * 1024).use { out -> out.write(header); src.copyTo(out, 256 * 1024) }
            }
            if (predicted > 0 && tmp.length() != predicted) throw IOException("The file copy was incomplete. Try importing it again.")
            if (!tmp.renameTo(target)) throw IOException("The model could not be moved into private storage.")
            return Weight(id, name, target.length())
        } finally { tmp.delete() }
    }

    private suspend fun activate(weight: Weight) {
        val old = handle
        handle = 0
        val new = try {
            withContext(work) {
                if (old != 0L) NativeEngine.close(old)
                val model = NativeEngine.open(modelFile(weight).absolutePath)
                model to NativeEngine.contextLimit(model)
            }
        } catch (e: Throwable) { current = null; trainedLimit = 0; contextSnapshot = null; throw e }
        handle = new.first; trainedLimit = new.second; current = weight; resetRunStats()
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
            } catch (e: Exception) { error = e.message ?: "Could not remove model." }
            finally { busy = null }
        }
    }

    fun stop() {
        if (!isGenerating || handle == 0L) return
        stopping = true; NativeEngine.cancel(handle)
    }

    private fun memoryAllows(): Boolean {
        if (effectiveContext <= 4096) return true
        val mi = ActivityManager.MemoryInfo()
        val manager = getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        manager.getMemoryInfo(mi)
        val floor = if (effectiveContext > 8192) 2048L else 1152L
        if (mi.lowMemory || mi.availMem < floor * 1024L * 1024L) {
            error = "Not enough free memory to try this extended context. Pick 4K or smaller in Models."
            return false
        }
        return true
    }

    fun send(raw: String): Boolean {
        val prompt = raw.trim()
        if (prompt.isBlank() || busy != null || isGenerating || handle == 0L || closed) return false
        if (!memoryAllows()) return false
        val base = messages
        val series = ChatRules.promptFor(base, prompt, persona.systemPrompt)
        val firstUser = base.none { it.role == "user" }
        val title = if (firstUser) ChatRules.titleFor(prompt) else null
        replaceActiveMessages((base + Entry("user", prompt)).takeLast(80), title)
        launchGeneration(series)
        return true
    }

    fun regenerate(): Boolean {
        if (busy != null || isGenerating || handle == 0L || closed) return false
        if (!memoryAllows()) return false
        val base = messages
        val lastUser = base.indexOfLast { it.role == "user" }
        if (lastUser < 0) return false
        val prompt = base[lastUser].text
        val before = base.take(lastUser)
        val series = ChatRules.promptFor(before, prompt, persona.systemPrompt)
        replaceActiveMessages(before + Entry("user", prompt), null)
        launchGeneration(series)
        return true
    }

    private fun launchGeneration(series: List<Entry>) {
        val engine = handle
        val size = effectiveContext
        val temp = persona.temperature
        NativeEngine.resetStop(engine)
        isGenerating = true; stopping = false; error = null; speed = null; firstMs = null; live.value = LiveFrame()
        viewModelScope.launch {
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
                if (reply.isNotEmpty()) replaceActiveMessages((messages + Entry("assistant", reply)).takeLast(80), null)
                else if (!stopped && result.error == null) error = "The model returned no text. Try a different chat GGUF."
                if (result.error != null && !stopped) error = result.error.message ?: "Generation failed."
                firstMs = result.frame.firstMs.takeIf { it > 0 }; speed = result.rate; contextSnapshot = result.context
            } finally { live.value = LiveFrame(); isGenerating = false; stopping = false }
        }
    }

    override fun onCleared() {
        closed = true
        val old = handle
        if (old != 0L) {
            NativeEngine.cancel(old)
            work.executor.execute { NativeEngine.close(old) }
        }
        work.close()
    }
}
