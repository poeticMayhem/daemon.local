package app.offllm

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.LongBuffer
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import kotlin.math.sqrt

internal const val MINILM_MODEL_SHA = "afdb6f1a0e45b715d0bb9b11772f032c399babd23bfc31fed1c170afc848bdb1"
internal const val MINILM_VOCAB_SHA = "07eced375cec144d27c900241f3e339478dec958f92fddbc551f295c992038a3"
internal const val MAX_SEMANTIC_PASSAGES = 512
internal const val MINILM_DIM = 384
internal fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
internal fun sha256Bytes(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

internal object VectorCache {
    private val magic = byteArrayOf('D'.code.toByte(), 'M'.code.toByte(), 'L'.code.toByte(), 'V'.code.toByte())
    private const val VERSION = 1
    private const val HASH_LEN = 32

    fun keyHex(text: String): String = sha256(text.toByteArray(Charsets.UTF_8))

    fun load(file: File): MutableMap<String, FloatArray> {
        val out = mutableMapOf<String, FloatArray>()
        if (!file.isFile) return out
        return runCatching {
            DataInputStream(file.inputStream().buffered()).use { input ->
                val header = ByteArray(4)
                input.readFully(header)
                if (!header.contentEquals(magic)) return mutableMapOf()
                if (input.readInt() != VERSION) return mutableMapOf()
                val dim = input.readInt()
                if (dim != MINILM_DIM) return mutableMapOf()
                val count = input.readInt()
                if (count < 0 || count > MAX_SEMANTIC_PASSAGES * 2) return mutableMapOf()
                val hash = ByteArray(HASH_LEN)
                val raw = ByteArray(dim * 4)
                repeat(count) {
                    input.readFully(hash)
                    input.readFully(raw)
                    val floats = FloatArray(dim)
                    ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(floats)
                    if (floats.all { it.isFinite() }) {
                        out[hash.joinToString("") { "%02x".format(it.toInt() and 255) }] = floats
                    }
                }
            }
            out
        }.getOrElse { mutableMapOf() }
    }

    fun save(file: File, entries: Map<String, FloatArray>) {
        val valid = entries.entries.filter { (hex, vec) ->
            hex.length == HASH_LEN * 2 &&
                vec.size == MINILM_DIM &&
                hex.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' } &&
                vec.all { it.isFinite() }
        }
        if (valid.isEmpty()) {
            file.delete()
            return
        }
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        try {
            DataOutputStream(temp.outputStream().buffered()).use { output ->
                output.write(magic)
                output.writeInt(VERSION)
                output.writeInt(MINILM_DIM)
                output.writeInt(valid.size)
                val buf = ByteBuffer.allocate(MINILM_DIM * 4).order(ByteOrder.LITTLE_ENDIAN)
                for ((hex, vec) in valid) {
                    val hash = ByteArray(HASH_LEN) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
                    buf.clear()
                    buf.asFloatBuffer().put(vec)
                    output.write(hash)
                    output.write(buf.array())
                }
            }
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }
}

internal object WordPiece {
    fun vocab(text: String) = text.trimEnd().split(Regex("\\r?\\n")).withIndex().associate { it.value to it.index.toLong() }
    fun encode(text: String, vocab: Map<String, Long>, max: Int = 256): LongArray {
        val unk = vocab.getValue("[UNK]")
        val ids = mutableListOf(vocab.getValue("[CLS]"))
        val clean = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase(Locale.ROOT)
        for (m in Regex("[\\p{IsHan}]|[\\p{L}\\p{N}]+|[^\\s\\p{L}\\p{N}]").findAll(clean)) {
            val word=m.value
            val pieces=mutableListOf<Long>()
            if (word.length > 100) pieces.add(unk) else {
                var start=0
                while (start < word.length) {
                    var end=word.length
                    var id: Long?=null
                    while (end>start) {
                        id=vocab[(if (start>0) "##" else "")+word.substring(start,end)]
                        if (id!=null) break
                        end--
                    }
                    if (id==null) { pieces.clear(); pieces.add(unk); break }
                    pieces.add(id); start=end
                }
            }
            for (id in pieces) { if (ids.size>=max-1) break; ids.add(id) }
            if (ids.size>=max-1) break
        }
        ids.add(vocab.getValue("[SEP]"))
        return ids.toLongArray()
    }
    fun cosine(a: FloatArray, b: FloatArray): Double {
        if (a.size!=b.size) return -1.0
        var ab=0.0; var aa=0.0; var bb=0.0
        for (i in a.indices) { ab+=a[i].toDouble()*b[i]; aa+=a[i].toDouble()*a[i]; bb+=b[i].toDouble()*b[i] }
        return if (aa>0 && bb>0) ab/sqrt(aa*bb) else -1.0
    }
}

internal class SemanticRunner(model: File, vocabFile: File, private val cacheFile: File? = null): AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val vocab = WordPiece.vocab(vocabFile.readText())
    private val session = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(1)
        env.createSession(model.absolutePath, options)
    }
    private var sourceIndex: VaultRetrieval.Index? = null
    private var vectors: List<FloatArray> = emptyList()
    private val cachedByHash: MutableMap<String, FloatArray> = cacheFile?.let { VectorCache.load(it) } ?: mutableMapOf()
    fun embed(text: String): FloatArray {
        val ids=WordPiece.encode(text,vocab); val n=ids.size
        fun tensor(a: LongArray)=OnnxTensor.createTensor(env,LongBuffer.wrap(a),longArrayOf(1,n.toLong()))
        val inputs=linkedMapOf("input_ids" to tensor(ids),"attention_mask" to tensor(LongArray(n){1}),"token_type_ids" to tensor(LongArray(n)))
        try {
            return session.run(inputs).use { r ->
                val output = r[0] as OnnxTensor
                val raw = output.floatBuffer
                val out = FloatArray(MINILM_DIM)
                require(raw.remaining()==n*MINILM_DIM) { "Unsupported embedding output." }
                for (i in 0 until n) for (d in 0 until MINILM_DIM) out[d]+=raw.get()
                var norm=0.0
                for (d in out.indices) { out[d]/=n.toFloat(); norm+=out[d].toDouble()*out[d] }
                val scale=sqrt(norm).toFloat().coerceAtLeast(1e-12f)
                for (d in out.indices) out[d]/=scale
                require(out.all { it.isFinite() }) { "Invalid embedding." }
                out
            }
        } finally { inputs.values.forEach { it.close() } }
    }
    fun rank(index: VaultRetrieval.Index, query: String, scope: String, limit: Int): List<VaultHit> {
        require(index.size<=MAX_SEMANTIC_PASSAGES) { "Semantic mode supports at most $MAX_SEMANTIC_PASSAGES passages. Keyword search still works." }
        if (index !== sourceIndex) {
            var dirty = false
            val activeKeys = HashSet<String>(index.size)
            vectors = index.entries.map { entry ->
                val key = VectorCache.keyHex(entry.chunk.content)
                activeKeys.add(key)
                cachedByHash[key] ?: embed(entry.chunk.content).also { vec ->
                    cachedByHash[key] = vec
                    dirty = true
                }
            }
            val staleKeys = cachedByHash.keys.filterNot { it in activeKeys }
            if (staleKeys.isNotEmpty()) {
                staleKeys.forEach { cachedByHash.remove(it) }
                dirty = true
            }
            val target = cacheFile
            if (dirty && target != null) {
                runCatching { VectorCache.save(target, cachedByHash) }
            }
            sourceIndex = index
        }
        val q=embed(query)
        val lex=index.rank(query,scope,24).associateBy { it.chunk }
        val best=lex.values.maxOfOrNull { it.score } ?: 1.0
        return index.entries.mapIndexedNotNull { i,e ->
            if (scope.isNotBlank() && scope!=e.chunk.collection) return@mapIndexedNotNull null
            val lexical=lex[e.chunk]?.score ?: 0.0
            val semantic=WordPiece.cosine(q,vectors[i])
            if (lexical<=0 && semantic<.40) null else VaultHit(e.chunk,.65*lexical/best.coerceAtLeast(.0001)+.35*semantic.coerceAtLeast(0.0),lexical)
        }.sortedByDescending { it.score }.take(limit)
    }
    override fun close() { session.close() }
}
