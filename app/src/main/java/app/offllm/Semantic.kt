package app.offllm

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.LongBuffer
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import kotlin.math.sqrt

internal const val MINILM_MODEL_SHA = "afdb6f1a0e45b715d0bb9b11772f032c399babd23bfc31fed1c170afc848bdb1"
internal const val MINILM_VOCAB_SHA = "07eced375cec144d27c900241f3e339478dec958f92fddbc551f295c992038a3"
internal fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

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

internal class SemanticRunner(model: File, vocabFile: File): AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val vocab = WordPiece.vocab(vocabFile.readText())
    private val session = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(1)
        env.createSession(model.absolutePath, options)
    }
    private var sourceIndex: VaultRetrieval.Index? = null
    private var vectors: List<FloatArray> = emptyList()
    fun embed(text: String): FloatArray {
        val ids=WordPiece.encode(text,vocab); val n=ids.size
        fun tensor(a: LongArray)=OnnxTensor.createTensor(env,LongBuffer.wrap(a),longArrayOf(1,n.toLong()))
        val inputs=linkedMapOf("input_ids" to tensor(ids),"attention_mask" to tensor(LongArray(n){1}),"token_type_ids" to tensor(LongArray(n)))
        try {
            return session.run(inputs).use { r ->
                val output = r[0] as OnnxTensor
                val raw = output.floatBuffer
                val out = FloatArray(384)
                require(raw.remaining()==n*384) { "Unsupported embedding output." }
                for (i in 0 until n) for (d in 0 until 384) out[d]+=raw.get()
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
        require(index.size<=128) { "Semantic mode supports at most 128 passages. Keyword search still works." }
        if (index !== sourceIndex) { vectors=index.entries.map { embed(it.chunk.content) }; sourceIndex=index }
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
