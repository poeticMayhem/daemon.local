package app.offllm

import android.app.Application
import android.app.ActivityManager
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
private data class RunResult(val frame: LiveFrame, val rate: Float?, val error: Throwable?, val context: ContextSnapshot?)
object ChatRules {
    data class DisplayText(val answer: String, val reasoning: String?, val reasoningOpen: Boolean = false)
    fun display(text: String): DisplayText {
        val trimmed = text.trimStart()
        val start = "<think>"
        if (trimmed.isNotEmpty() && trimmed.length < start.length && start.startsWith(trimmed)) return DisplayText("", "", true)
        if (!trimmed.startsWith(start)) return DisplayText(text, null)
        val body = trimmed.removePrefix(start)
        val close = body.indexOf("</think>")
        return if (close < 0) DisplayText("", body.trim(), true)
            else DisplayText(body.substring(close + "</think>".length).trimStart(), body.substring(0,close).trim())
    }
    fun supportedHeader(b: ByteArray) = b.contentEquals(byteArrayOf(71, 71, 85, 70))
    fun contextSize(n: Int) = if (n in listOf(1024, 2048, 4096, 8192, 16384)) n else 2048
    fun promptFor(history: List<Entry>, next: String): List<Entry> {
        val result = mutableListOf(Entry("system", "You are a helpful assistant. Be direct and concise. If you do not know, say so."))
        val prior = history.filter { it.text.isNotBlank() }.takeLast(80)
        var i = prior.indexOfFirst { it.role == "user" }.coerceAtLeast(0)
        while (i + 1 < prior.size) {
            if (prior[i].role == "user" && prior[i+1].role == "assistant") {
                result += prior[i]; result += prior[i+1]; i += 2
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
    var messages by mutableStateOf(readHistory()); private set
    var busy by mutableStateOf<String?>(null); private set
    var isGenerating by mutableStateOf(false); private set
    var stopping by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var context by mutableStateOf(ChatRules.contextSize(prefs.getInt("context", 2048))); private set
    var speed by mutableStateOf<Float?>(null); private set
    var firstMs by mutableStateOf<Long?>(null); private set
    var contextSnapshot by mutableStateOf<ContextSnapshot?>(null); private set
    var trainedLimit by mutableStateOf(0); private set
    val effectiveContext: Int get() = if(trainedLimit>0) minOf(trainedLimit,context) else context
    val live = MutableStateFlow(LiveFrame())

    private fun modelFile(weight: Weight) = File(modelsDir, weight.id + ".gguf")
    private fun readModels() = runCatching {
        val a = JSONArray(prefs.getString("models", "[]"))
        List(a.length()) { i ->
            val x = a.getJSONObject(i); Weight(x.getString("id"), x.getString("name"), x.getLong("bytes"))
        }.filter { it.id.matches(Regex("[a-f0-9-]{36}")) && modelFile(it).isFile }
    }.getOrDefault(emptyList())
    private fun readHistory() = runCatching {
        val a = JSONArray(prefs.getString("history", "[]"))
        List(a.length()) { i -> val x = a.getJSONObject(i); Entry(x.getString("role"), x.getString("text")) }
    }.getOrDefault(emptyList())
    private fun persistModels() {
        val a = JSONArray()
        models.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("bytes", it.bytes)) }
        prefs.edit().putString("models", a.toString()).apply()
    }
    private fun persistHistory() {
        val a = JSONArray()
        messages.takeLast(80).forEach { a.put(JSONObject().put("role", it.role).put("text", it.text)) }
        prefs.edit().putString("history", a.toString()).apply()
    }
    fun clearError() { error = null }
    fun updateContext(n: Int) { context = ChatRules.contextSize(n); contextSnapshot=null; prefs.edit().putInt("context", context).apply() }
    fun clearChat() { if (!isGenerating) { messages = emptyList(); speed = null; firstMs = null; contextSnapshot=null; live.value = LiveFrame(); persistHistory() } }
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
                while (at < 4) { val n = src.read(header, at, 4-at); if (n <= 0) break; at += n }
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
        val new = try { withContext(work) {
            if (old != 0L) NativeEngine.close(old)
            val model=NativeEngine.open(modelFile(weight).absolutePath)
            model to NativeEngine.contextLimit(model)
        } } catch (e: Throwable) { current = null; trainedLimit=0; contextSnapshot=null; throw e }
        handle = new.first; trainedLimit=new.second; current = weight; speed = null; firstMs = null; contextSnapshot=null
    }
    fun load(weight: Weight) {
        if (busy != null || isGenerating || current == weight) return
        viewModelScope.launch {
            busy = "Loading " + weight.label + "…"; error = null
            try { activate(weight) } catch(e: Exception){ error = e.message ?: "Model load failed." }
            catch(e: LinkageError){ error = "The packaged native engine could not start." }
            finally { busy = null }
        }
    }
    fun remove(weight: Weight) {
        if (busy != null || isGenerating) return
        viewModelScope.launch {
            busy = "Removing model…"
            try {
                val old = if (current == weight) handle else 0
                if (old != 0L) { current = null; handle = 0; trainedLimit=0; contextSnapshot=null }
                withContext(work) {
                    if (old != 0L) NativeEngine.close(old)
                    val file = modelFile(weight)
                    if (file.exists() && !file.delete()) throw IOException("Could not remove this model.")
                }
                models = models.filterNot { it.id == weight.id }; persistModels()
            } catch(e: Exception){ error = e.message ?: "Could not remove model." }
            finally { busy = null }
        }
    }
    fun stop() {
        if (!isGenerating || handle == 0L) return
        stopping = true; NativeEngine.cancel(handle)
    }
    fun send(raw: String): Boolean {
        val prompt = raw.trim()
        if (prompt.isBlank() || busy != null || isGenerating || handle == 0L || closed) return false
        if(effectiveContext>4096) {
            val mi=ActivityManager.MemoryInfo()
            val manager=getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            manager.getMemoryInfo(mi)
            val floor=if(effectiveContext>8192) 2048L else 1152L
            if(mi.lowMemory || mi.availMem < floor*1024L*1024L){
                error="Not enough free memory to try this extended context. Pick 4K or smaller in Models."
                return false
            }
        }
        val series = ChatRules.promptFor(messages, prompt)
        messages = (messages + Entry("user", prompt)).takeLast(80); persistHistory()
        val engine = handle; val size = context
        NativeEngine.resetStop(engine)
        isGenerating = true; stopping = false; error = null; speed = null; firstMs = null; live.value = LiveFrame()
        viewModelScope.launch {
            try {
                val result = withContext(work) {
                    val result = ByteArrayOutputStream()
                    val clock = SystemClock.elapsedRealtime()
                    var first = 0L; var last = 0L; var pieces = 0
                    val failure = runCatching {
                        NativeEngine.generate(engine, series.map { it.role.encodeToByteArray() }.toTypedArray(),
                            series.map { it.text.encodeToByteArray() }.toTypedArray(), size, 512) { bytes ->
                            result.write(bytes)
                            pieces++
                            val now = SystemClock.elapsedRealtime()
                            if (first == 0L) first = now
                            if (now-last >= 45) { live.value = LiveFrame(result.toByteArray().decodeToString().trimEnd('\uFFFD'), pieces, first-clock); last=now }
                        }
                    }.exceptionOrNull()
                    val elapsed = SystemClock.elapsedRealtime()-first
                    val stat=NativeEngine.contextStats(engine)
                    val snap=if(stat.size==4 && stat[0]>0) ContextSnapshot(stat[0],stat[1],stat[2],stat[3]) else null
                    RunResult(LiveFrame(result.toByteArray().decodeToString(), pieces, if(first != 0L) first-clock else 0),
                        if (first != 0L && elapsed >= 200 && pieces > 1) ((pieces-1)*1000f/elapsed*10).roundToInt()/10f else null, failure,snap)
                }
                val stopped = stopping
                val reply=result.frame.text.trim().trimEnd('\uFFFD')
                if (reply.isNotEmpty()) { messages=(messages+Entry("assistant",reply)).takeLast(80); persistHistory() }
                else if (!stopped && result.error == null) error = "The model returned no text. Try a different chat GGUF."
                if (result.error != null && !stopped) error = result.error.message ?: "Generation failed."
                firstMs = result.frame.firstMs.takeIf { it > 0 }; speed = result.rate; contextSnapshot=result.context
            } finally { live.value = LiveFrame(); isGenerating=false; stopping=false }
        }
        return true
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
