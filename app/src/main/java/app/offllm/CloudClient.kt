package app.offllm

import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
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
    private const val MAX_JSON_BYTES = 2 * 1024 * 1024
    private const val MAX_SSE_LINE_CHARS = 64 * 1024
    private const val MAX_ERROR_CHARS = 240

    private fun findObjectSlice(src: String, key: String): String? {
        val needle = "\"$key\""
        var idx = src.indexOf(needle)
        while (idx >= 0) {
            var p = idx + needle.length
            while (p < src.length && src[p].isWhitespace()) p++
            if (p < src.length && src[p] == ':') {
                p++
                while (p < src.length && src[p].isWhitespace()) p++
                if (p < src.length && src[p] == '{') {
                    val start = p
                    var depth = 0
                    var inStr = false
                    var escaped = false
                    while (p < src.length) {
                        val c = src[p++]
                        if (inStr) {
                            if (escaped) escaped = false
                            else if (c == '\\') escaped = true
                            else if (c == '"') inStr = false
                        } else {
                            when (c) {
                                '"' -> inStr = true
                                '{' -> depth++
                                '}' -> {
                                    depth--
                                    if (depth == 0) return src.substring(start, p)
                                }
                            }
                        }
                    }
                    return null
                }
            }
            idx = src.indexOf(needle, idx + needle.length)
        }
        return null
    }

    private fun extractJsonString(src: String, key: String): String? {
        val needle = "\"$key\""
        var search = 0
        var depth = 0
        var inStr = false
        var escaped = false
        var matchStart = -1
        while (search < src.length) {
            val c = src[search]
            if (inStr) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') inStr = false
                search++
                continue
            }
            if (c == '{') { depth++; search++; continue }
            if (c == '}') { depth--; search++; continue }
            if (c == '"') {
                if (depth == 1 && src.startsWith(needle, search)) {
                    var p = search + needle.length
                    while (p < src.length && src[p].isWhitespace()) p++
                    if (p < src.length && src[p] == ':') {
                        p++
                        while (p < src.length && src[p].isWhitespace()) p++
                        if (p < src.length && src[p] == '"') {
                            matchStart = p + 1
                            break
                        }
                        return null
                    }
                }
                inStr = true
            }
            search++
        }
        if (matchStart < 0) return null
        var idx = matchStart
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
                    'u' -> {
                        val hex = if (idx + 4 <= src.length) src.substring(idx, idx + 4) else null
                        val code = hex?.toIntOrNull(16)
                        if (code != null && hex.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) {
                            out.append(code.toChar()); idx += 4
                        } else {
                            out.append("\\u")
                        }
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
        findObjectSlice(payload, "delta")?.let { slice ->
            extractJsonString(slice, "content")?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        findObjectSlice(payload, "message")?.let { slice ->
            extractJsonString(slice, "content")?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return null
    }

    private fun readBounded(reader: BufferedReader, maxChars: Int): String {
        val sb = StringBuilder()
        val buf = CharArray(2048)
        while (sb.length < maxChars) {
            val n = reader.read(buf, 0, minOf(buf.size, maxChars - sb.length))
            if (n <= 0) break
            sb.append(buf, 0, n)
        }
        return sb.toString()
    }

    private fun readLineBounded(reader: BufferedReader, maxChars: Int): String? {
        val sb = StringBuilder()
        while (true) {
            val ch = reader.read()
            if (ch < 0) return if (sb.isEmpty()) null else sb.toString()
            if (ch == '\n'.code) return sb.toString()
            if (ch == '\r'.code) continue
            if (sb.length < maxChars) sb.append(ch.toChar())
            else throw IOException("Online stream line exceeded size limit.")
        }
    }

    fun streamChat(
        config: CloudConfig,
        messages: List<Entry>,
        temperature: Float,
        cancelled: AtomicBoolean,
        activeConn: AtomicReference<HttpURLConnection?>? = null,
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
            instanceFollowRedirects = false
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("Authorization", "Bearer ${config.apiKey.trim()}")
        }
        activeConn?.set(conn)
        try {
            if (cancelled.get()) throw IOException("Cancelled.")
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                throw IOException("Online API redirects are blocked for safety (HTTP $code).")
            }
            if (code !in 200..299) {
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { readBounded(it, MAX_ERROR_CHARS) }.orEmpty()
                }.getOrDefault("")
                throw IOException("Online API error HTTP $code" + if (errBody.isNotBlank()) ": $errBody" else ".")
            }
            val contentType = conn.contentType.orEmpty().lowercase()
            if (contentType.contains("application/json") && !contentType.contains("event-stream")) {
                val full = conn.inputStream.bufferedReader(Charsets.UTF_8).use { readBounded(it, MAX_JSON_BYTES) }
                val text = runCatching {
                    JSONObject(full).getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content")
                }.getOrElse { throw IOException("Unexpected response format from online provider.") }
                if (!cancelled.get() && text.isNotEmpty()) onChunk(text)
                return
            }
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                while (!cancelled.get()) {
                    val line = readLineBounded(reader, MAX_SSE_LINE_CHARS) ?: break
                    val piece = parseSseLine(line)
                    if (piece != null) onChunk(piece)
                }
            }
        } finally {
            activeConn?.compareAndSet(conn, null)
            conn.disconnect()
        }
    }
}

object VerifiedDownloader {
    private val SHA256_HEX = Regex("^[a-fA-F0-9]{64}$")

    fun download(
        url: String,
        target: File,
        expectedSha256: String,
        cancelled: AtomicBoolean,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): String {
        if (!url.startsWith("https://")) throw IOException("Only HTTPS downloads are allowed.")
        if (!SHA256_HEX.matches(expectedSha256.trim())) {
            throw IOException("Valid 64-character SHA-256 hash is required for downloads.")
        }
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
            if (!hex.equals(expectedSha256.trim(), ignoreCase = true)) {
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
