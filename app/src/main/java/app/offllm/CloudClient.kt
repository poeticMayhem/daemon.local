package app.offllm

import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject

data class CloudPreset(val id: String, val label: String, val baseUrl: String, val defaultModel: String)

object CloudPresets {
    val all = listOf(
        CloudPreset("openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
        CloudPreset("gemini", "Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash"),
        CloudPreset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini"),
        CloudPreset("groq", "Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
        CloudPreset("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
    )
}

data class CloudConfig(
    val baseUrl: String = "https://api.openai.com/v1",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
    val includeVault: Boolean = false,
) {
    val isReady: Boolean get() = normalizedEndpoint() != null && apiKey.isNotBlank() && model.isNotBlank()

    fun normalizedEndpoint(): String? {
        val clean = baseUrl.trim().trimEnd('/')
        if (!clean.startsWith("https://")) return null
        if (clean.length <= "https://".length) return null
        return if (clean.endsWith("/chat/completions")) clean else "$clean/chat/completions"
    }
}

sealed class SlashCommand {
    data class Calc(val expr: String) : SlashCommand()
    data class JsonFmt(val raw: String) : SlashCommand()
    data class Stats(val text: String) : SlashCommand()
    data class Search(val query: String) : SlashCommand()
    data class ForceOnline(val prompt: String) : SlashCommand()
    data class ForceLocal(val prompt: String) : SlashCommand()
}

object SlashCommands {
    fun parse(input: String): SlashCommand? {
        val trimmed = input.trim()
        if (!trimmed.startsWith("/")) return null
        val space = trimmed.indexOf(' ')
        if (space < 0) return null
        val cmd = trimmed.substring(0, space).lowercase()
        val arg = trimmed.substring(space + 1).trim()
        if (arg.isEmpty()) return null
        return when (cmd) {
            "/calc" -> SlashCommand.Calc(arg)
            "/json" -> SlashCommand.JsonFmt(arg)
            "/stats" -> SlashCommand.Stats(arg)
            "/search" -> SlashCommand.Search(arg)
            "/online" -> SlashCommand.ForceOnline(arg)
            "/local" -> SlashCommand.ForceLocal(arg)
            else -> null
        }
    }
}

object CloudClient {
    private fun extractJsonString(src: String, key: String, fromIndex: Int = 0): String? {
        val needle = "\"$key\""
        var idx = src.indexOf(needle, fromIndex)
        if (idx < 0) return null
        idx += needle.length
        while (idx < src.length && src[idx].isWhitespace()) idx++
        if (idx >= src.length || src[idx] != ':') return null
        idx++
        while (idx < src.length && src[idx].isWhitespace()) idx++
        if (idx >= src.length || src[idx] != '"') return null
        idx++
        val out = StringBuilder()
        while (idx < src.length) {
            val c = src[idx++]
            if (c == '\\' && idx < src.length) {
                when (val esc = src[idx++]) {
                    '"' -> out.append('"')
                    '\\' -> out.append('\\')
                    '/' -> out.append('/')
                    'b' -> out.append('\b')
                    'f' -> out.append('\u000C')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    'u' -> if (idx + 4 <= src.length) {
                        val code = src.substring(idx, idx + 4).toIntOrNull(16)
                        if (code != null) { out.append(code.toChar()); idx += 4 }
                    }
                    else -> out.append(esc)
                }
            } else if (c == '"') {
                return out.toString()
            } else {
                out.append(c)
            }
        }
        return null
    }

    internal fun parseSseLine(line: String): String? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null
        val deltaPos = payload.indexOf("\"delta\"")
        if (deltaPos >= 0) {
            extractJsonString(payload, "content", deltaPos)?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        val msgPos = payload.indexOf("\"message\"")
        if (msgPos >= 0) {
            extractJsonString(payload, "content", msgPos)?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return null
    }

    fun streamChat(
        config: CloudConfig,
        messages: List<Entry>,
        temperature: Float,
        cancelled: AtomicBoolean,
        onChunk: (String) -> Unit,
    ) {
        val endpoint = config.normalizedEndpoint()
            ?: throw IOException("Online provider URL must start with https://")
        if (config.apiKey.isBlank()) throw IOException("Add an API key in Settings -> Online mode.")
        if (config.model.isBlank()) throw IOException("Set a model name in Settings -> Online mode.")

        val body = JSONObject().apply {
            put("model", config.model.trim())
            put("stream", true)
            put("temperature", temperature.coerceIn(0f, 1.5f).toDouble())
            val arr = JSONArray()
            for (m in messages) {
                arr.put(JSONObject().put("role", m.role).put("content", m.text))
            }
            put("messages", arr)
        }.toString().toByteArray(Charsets.UTF_8)

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("Authorization", "Bearer ${config.apiKey.trim()}")
        }
        try {
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader()?.readText()?.take(240).orEmpty()
                }.getOrDefault("")
                throw IOException("Online API error HTTP $code" + if (errBody.isNotBlank()) ": $errBody" else ".")
            }
            val contentType = conn.contentType.orEmpty().lowercase()
            if (contentType.contains("application/json") && !contentType.contains("event-stream")) {
                val full = conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
                val text = runCatching {
                    JSONObject(full).getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content")
                }.getOrElse { throw IOException("Unexpected response format from online provider.") }
                if (!cancelled.get() && text.isNotEmpty()) onChunk(text)
                return
            }
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                while (!cancelled.get()) {
                    val line = reader.readLine() ?: break
                    val piece = parseSseLine(line)
                    if (piece != null) onChunk(piece)
                }
            }
        } finally {
            conn.disconnect()
        }
    }
}

object VerifiedDownloader {
    fun download(
        url: String,
        target: File,
        expectedSha256: String,
        cancelled: AtomicBoolean,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): String {
        if (!url.startsWith("https://")) throw IOException("Only HTTPS downloads are allowed.")
        target.parentFile?.mkdirs()
        val part = File(target.parentFile, target.name + ".dlpart")
        var currentUrl = url
        var redirects = 0
        var conn: HttpURLConnection? = null
        try {
            while (true) {
                val next = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20_000
                    readTimeout = 30_000
                }
                conn = next
                val code = next.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val loc = next.getHeaderField("Location") ?: throw IOException("Redirect missing location header.")
                    next.disconnect()
                    if (!loc.startsWith("https://")) throw IOException("Blocked non-HTTPS redirect.")
                    if (++redirects > 6) throw IOException("Too many redirects.")
                    currentUrl = loc
                    continue
                }
                if (code !in 200..299) throw IOException("Download failed: HTTP $code")
                break
            }
            val active = conn ?: throw IOException("Could not connect.")
            val total = active.contentLengthLong.coerceAtLeast(-1L)
            val digest = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            var lastEmit = 0L
            active.inputStream.buffered(256 * 1024).use { src ->
                part.outputStream().buffered(256 * 1024).use { dst ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        if (cancelled.get()) throw IOException("Download cancelled.")
                        val n = src.read(buf)
                        if (n <= 0) break
                        digest.update(buf, 0, n)
                        dst.write(buf, 0, n)
                        copied += n
                        if (copied - lastEmit >= 256 * 1024 || copied == total) {
                            onProgress(copied, total)
                            lastEmit = copied
                        }
                    }
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            if (expectedSha256.isNotBlank() && !hex.equals(expectedSha256, ignoreCase = true)) {
                part.delete()
                throw IOException("SHA-256 mismatch. Download discarded for safety.")
            }
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            return hex
        } catch (t: Throwable) {
            part.delete()
            throw t
        } finally {
            conn?.disconnect()
        }
    }
}
