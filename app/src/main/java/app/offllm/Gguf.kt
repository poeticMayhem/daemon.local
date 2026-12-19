package app.offllm

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Architecture metadata read directly from the leading GGUF v2/v3 header,
 * without touching tensor weights. Ported from Blorple's
 * `gguf_header_parser.dart` (MIT, Copyright (c) 2026 Prashant C); see
 * THIRD_PARTY_NOTICES.md.
 */
data class GgufHeader(
    val version: Int,
    val tensorCount: Long,
    val kvCount: Long,
    val architecture: String? = null,
    val modelName: String? = null,
    val layerCount: Int? = null,
    val embeddingLength: Int? = null,
    val attentionHeadCount: Int? = null,
    val attentionHeadCountKv: Int? = null,
    val contextLength: Int? = null,
    val slidingWindow: Int? = null,
    val vocabSize: Int? = null,
    val headDimOverride: Int? = null,
) {
    val headDim: Int?
        get() {
            val override = headDimOverride
            if (override != null && override > 0) return override
            val embd = embeddingLength
            val heads = attentionHeadCount
            if (embd != null && heads != null && heads > 0) return embd / heads
            return null
        }

    val effectiveKvHeads: Int? get() = attentionHeadCountKv ?: attentionHeadCount

    val hasKvGeometry: Boolean
        get() = (layerCount ?: 0) > 0 && (headDim ?: 0) > 0 && (effectiveKvHeads ?: 0) > 0

    val summary: String
        get() = listOfNotNull(
            architecture?.takeIf { it.isNotBlank() },
            layerCount?.let { "$it layers" },
            contextLength?.let { "$it ctx" },
        ).joinToString(" · ").ifBlank { "GGUF v$version" }
}

object GgufHeaderParser {
    const val MAX_HEADER_BYTES = 2 * 1024 * 1024
    private const val MAX_STRING_BYTES = 256 * 1024
    private const val MAX_KV_ENTRIES = 4096

    private const val TYPE_UINT8 = 0
    private const val TYPE_INT8 = 1
    private const val TYPE_UINT16 = 2
    private const val TYPE_INT16 = 3
    private const val TYPE_UINT32 = 4
    private const val TYPE_INT32 = 5
    private const val TYPE_FLOAT32 = 6
    private const val TYPE_BOOL = 7
    private const val TYPE_STRING = 8
    private const val TYPE_ARRAY = 9
    private const val TYPE_UINT64 = 10
    private const val TYPE_INT64 = 11
    private const val TYPE_FLOAT64 = 12

    private val EOF = Any()

    fun parse(file: File, maxHeaderBytes: Int = MAX_HEADER_BYTES): GgufHeader? {
        if (!file.isFile) return null
        return runCatching {
            val length = file.length()
            if (length < 24) return null
            val readLen = min(length, maxHeaderBytes.toLong()).toInt()
            val bytes = ByteArray(readLen)
            RandomAccessFile(file, "r").use { raf -> raf.readFully(bytes) }
            parse(bytes)
        }.getOrNull()
    }

    fun parse(bytes: ByteArray): GgufHeader? {
        if (bytes.size < 24) return null
        if (bytes[0] != 0x47.toByte() || bytes[1] != 0x47.toByte() || bytes[2] != 0x55.toByte() || bytes[3] != 0x46.toByte()) return null
        val cursor = Cursor(bytes)
        if (!cursor.skip(4)) return null
        val version = cursor.u32()?.toInt() ?: return null
        if (version !in 2..3) return null
        val tensorCount = cursor.u64() ?: return null
        val kvCount = cursor.u64() ?: return null

        val kv = HashMap<String, Any>()
        val limit = min(kvCount, MAX_KV_ENTRIES.toLong()).toInt()
        for (i in 0 until limit) {
            val key = cursor.str(512) ?: break
            val type = cursor.u32()?.toInt() ?: break
            if (isInterestingKey(key)) {
                val value = readValue(cursor, type, captureArrayLength = true)
                if (value === EOF) break
                if (value != null) kv[key] = value
            } else if (!skipValue(cursor, type)) {
                break
            }
        }

        val arch = kv["general.architecture"] as? String

        fun findInt(suffix: String): Int? {
            if (arch != null) (kv["$arch.$suffix"] as? Number)?.let { return it.toInt() }
            for ((key, value) in kv) {
                if (key.endsWith(".$suffix") && value is Number) return value.toInt()
            }
            return null
        }

        val vocab = (kv["tokenizer.ggml.tokens_count"] as? Number)?.toInt()
            ?: (kv["tokenizer.ggml.tokens"] as? Number)?.toInt()
            ?: findInt("vocab_size")

        return GgufHeader(
            version = version,
            tensorCount = tensorCount,
            kvCount = kvCount,
            architecture = arch,
            modelName = kv["general.name"] as? String,
            layerCount = findInt("block_count"),
            embeddingLength = findInt("embedding_length"),
            attentionHeadCount = findInt("attention.head_count"),
            attentionHeadCountKv = findInt("attention.head_count_kv"),
            contextLength = findInt("context_length"),
            slidingWindow = findInt("attention.sliding_window"),
            vocabSize = vocab,
            headDimOverride = findInt("attention.key_length") ?: findInt("attention.value_length"),
        )
    }

    private fun isInterestingKey(key: String): Boolean =
        key == "general.architecture" || key == "general.name" ||
            key == "tokenizer.ggml.tokens" || key == "tokenizer.ggml.tokens_count" ||
            key.endsWith(".block_count") || key.endsWith(".embedding_length") ||
            key.endsWith(".attention.head_count") || key.endsWith(".attention.head_count_kv") ||
            key.endsWith(".attention.key_length") || key.endsWith(".attention.value_length") ||
            key.endsWith(".attention.sliding_window") || key.endsWith(".context_length") ||
            key.endsWith(".vocab_size")

    private fun readValue(c: Cursor, type: Int, captureArrayLength: Boolean): Any? = when (type) {
        TYPE_UINT8 -> c.u8() ?: EOF
        TYPE_INT8 -> c.i8() ?: EOF
        TYPE_UINT16 -> c.u16() ?: EOF
        TYPE_INT16 -> c.i16() ?: EOF
        TYPE_UINT32 -> c.u32() ?: EOF
        TYPE_INT32 -> c.i32() ?: EOF
        TYPE_FLOAT32 -> c.f32() ?: EOF
        TYPE_BOOL -> c.u8()?.let { it != 0 } ?: EOF
        TYPE_STRING -> c.str(MAX_STRING_BYTES) ?: EOF
        TYPE_UINT64 -> c.u64() ?: EOF
        TYPE_INT64 -> c.i64() ?: EOF
        TYPE_FLOAT64 -> c.f64() ?: EOF
        TYPE_ARRAY -> {
            val elemType = c.u32()?.toInt()
            val count = c.u64()
            if (elemType == null || count == null) EOF
            else if (!skipArray(c, elemType, count)) (if (captureArrayLength) count else EOF)
            else (if (captureArrayLength) count else null)
        }
        else -> EOF
    }

    private fun skipValue(c: Cursor, type: Int): Boolean {
        fixedSize(type)?.let { return c.skip(it) }
        if (type == TYPE_STRING) {
            val len = c.u64() ?: return false
            if (len < 0 || len > Int.MAX_VALUE) return false
            return c.skip(len.toInt())
        }
        if (type == TYPE_ARRAY) {
            val elemType = c.u32()?.toInt() ?: return false
            val count = c.u64() ?: return false
            return skipArray(c, elemType, count)
        }
        return false
    }

    private fun skipArray(c: Cursor, elemType: Int, count: Long): Boolean {
        if (count < 0) return false
        val fixed = fixedSize(elemType)
        if (fixed != null) {
            if (count > Int.MAX_VALUE / fixed) return false
            return c.skip((fixed * count).toInt())
        }
        var i = 0L
        while (i < count) {
            if (!skipValue(c, elemType)) return false
            i++
        }
        return true
    }

    private fun fixedSize(type: Int): Int? = when (type) {
        TYPE_UINT8, TYPE_INT8, TYPE_BOOL -> 1
        TYPE_UINT16, TYPE_INT16 -> 2
        TYPE_UINT32, TYPE_INT32, TYPE_FLOAT32 -> 4
        TYPE_UINT64, TYPE_INT64, TYPE_FLOAT64 -> 8
        else -> null
    }

    private class Cursor(private val bytes: ByteArray) {
        private var pos = 0
        private fun has(n: Int): Boolean = n >= 0 && pos <= bytes.size - n
        fun skip(n: Int): Boolean { if (!has(n)) return false; pos += n; return true }
        fun u8(): Int? { if (!has(1)) return null; return bytes[pos++].toInt() and 0xFF }
        fun i8(): Int? = u8()?.let { if (it >= 128) it - 256 else it }
        fun u16(): Int? { if (!has(2)) return null; val v = (bytes[pos].toInt() and 0xFF) or ((bytes[pos + 1].toInt() and 0xFF) shl 8); pos += 2; return v }
        fun i16(): Int? = u16()?.let { if (it >= 0x8000) it - 0x10000 else it }
        fun u32(): Long? {
            if (!has(4)) return null
            val v = (bytes[pos].toLong() and 0xFF) or
                ((bytes[pos + 1].toLong() and 0xFF) shl 8) or
                ((bytes[pos + 2].toLong() and 0xFF) shl 16) or
                ((bytes[pos + 3].toLong() and 0xFF) shl 24)
            pos += 4
            return v
        }
        fun i32(): Int? = u32()?.toInt()
        fun u64(): Long? {
            val lo = u32() ?: return null
            val hi = u32() ?: return null
            if (hi > 0x1FFFFF) return null
            return (hi shl 32) or lo
        }
        fun i64(): Long? {
            if (!has(8)) return null
            var v = 0L
            for (i in 0 until 8) v = v or ((bytes[pos + i].toLong() and 0xFF) shl (8 * i))
            pos += 8
            return v
        }
        fun f32(): Double? = i32()?.let { Float.fromBits(it).toDouble() }
        fun f64(): Double? = i64()?.let { Double.fromBits(it) }
        fun str(maxBytes: Int): String? {
            val len = u64() ?: return null
            if (len < 0 || len > Int.MAX_VALUE) return null
            val n = len.toInt()
            if (!has(n)) return null
            if (n > maxBytes) { pos += n; return "" }
            val text = String(bytes, pos, n, Charsets.UTF_8)
            pos += n
            return text
        }
    }
}

/** Bytes per KV element; quantized values include block overhead. */
enum class KvCacheType(val bytesPerElement: Double) {
    F16(2.0),
    Q8_0(1.0625),
    Q4_0(0.5625),
}

enum class MemoryTier(
    val label: String,
    val maxTotalShare: Double,
    val maxAvailableShare: Double,
    val recommendedMaxContext: Int,
) {
    CONSTRAINED("Constrained (<4 GB)", 0.45, 0.70, 2048),
    ENTRY("Entry (4–6 GB)", 0.55, 0.78, 4096),
    MIDRANGE("Mid-range (6–8 GB)", 0.62, 0.82, 4096),
    FLAGSHIP("Flagship (8–12 GB)", 0.68, 0.85, 8192),
    HIGH_MEMORY("High-memory (12+ GB)", 0.75, 0.88, 16384);

    companion object {
        fun fromTotalRamGb(totalRamGb: Double?): MemoryTier = when {
            totalRamGb == null || totalRamGb < 4.0 -> CONSTRAINED
            totalRamGb < 6.0 -> ENTRY
            totalRamGb < 8.0 -> MIDRANGE
            totalRamGb < 12.0 -> FLAGSHIP
            else -> HIGH_MEMORY
        }
    }
}

enum class MemoryVerdict(val label: String) {
    SAFE("Fits comfortably"),
    TIGHT("Tight fit"),
    RISKY("High memory risk"),
    OVERFLOW("Exceeds safe RAM"),
    UNKNOWN("Unmeasured RAM"),
}

data class MemoryEstimate(
    val weightsBytes: Long,
    val kvCacheBytes: Long,
    val computeBufferBytes: Long,
    val contextSize: Int,
    val effectiveKvContext: Int,
    val cacheTypeK: KvCacheType,
    val cacheTypeV: KvCacheType,
    val usedHeaderMetadata: Boolean,
    val deviceTier: MemoryTier,
    val safeBudgetBytes: Long?,
    val availableRamMb: Int,
    val totalRamMb: Int,
    val verdict: MemoryVerdict,
) {
    val totalBytes: Long get() = weightsBytes + kvCacheBytes + computeBufferBytes
    val peakMb: Int get() = (totalBytes / 1_000_000L).toInt()
    val budgetUsageRatio: Double?
        get() = safeBudgetBytes?.takeIf { it > 0 }?.let { totalBytes.toDouble() / it }
}

/**
 * Conservative pre-load estimate following llama.cpp allocation math:
 * weights + KV cache + compute buffer. Ported from Blorple's
 * `memory_estimator.dart` (MIT, Copyright (c) 2026 Prashant C).
 */
object RuntimeMemoryEstimator {
    private const val GIB = 1024.0 * 1024.0 * 1024.0

    fun estimate(
        modelBytes: Long,
        contextSize: Int,
        totalRamMb: Int = 0,
        availRamMb: Int = 0,
        header: GgufHeader? = null,
        projectorBytes: Long = 0,
        microBatchSize: Int = 512,
        cacheTypeK: KvCacheType = KvCacheType.F16,
        cacheTypeV: KvCacheType = KvCacheType.F16,
    ): MemoryEstimate {
        val safeCtx = max(256, contextSize)
        val weightsBytes = max(0L, modelBytes) + max(0L, projectorBytes)
        val safeMicroBatch = max(64, microBatchSize)
        val sliding = header?.slidingWindow
        val effectiveKvCtx = if (sliding != null && sliding > 0) min(safeCtx, sliding) else safeCtx
        val bytesPerTokenElem = cacheTypeK.bytesPerElement + cacheTypeV.bytesPerElement

        val headerKv = header != null && header.hasKvGeometry
        val kvCacheBytes: Long
        val computeBufferBytes: Long
        if (headerKv) {
            val layers = header!!.layerCount!!
            val headDim = header.headDim!!
            val kvHeads = header.effectiveKvHeads!!
            kvCacheBytes = (layers.toDouble() * effectiveKvCtx * headDim * kvHeads * bytesPerTokenElem).roundToLong()
            val vocab = header.vocabSize ?: 64000
            val embd = header.embeddingLength ?: 2048
            computeBufferBytes = (vocab + embd).toLong() * safeMicroBatch * 4L
        } else {
            val approxBillions = (modelBytes / (0.65 * GIB)).coerceIn(0.5, 14.0)
            val approxLayers = (16 + approxBillions * 4).roundToInt().coerceIn(16, 48)
            val approxKvHeads = if (approxBillions >= 6) 8 else 4
            val approxHeadDim = 128
            kvCacheBytes = (approxLayers.toDouble() * effectiveKvCtx * approxHeadDim * approxKvHeads * bytesPerTokenElem).roundToLong()
            val approxEmbd = (1024 * sqrt(approxBillions)).roundToInt()
            computeBufferBytes = (64000 + approxEmbd).toLong() * safeMicroBatch * 4L
        }

        val totalGb = if (totalRamMb > 0) totalRamMb / 1024.0 else null
        val availGb = if (availRamMb > 0) availRamMb / 1024.0 else null
        val tier = MemoryTier.fromTotalRamGb(totalGb)
        val safeBudgetGb: Double? = when {
            totalGb != null && availGb != null -> min(totalGb * tier.maxTotalShare, availGb * tier.maxAvailableShare)
            availGb != null -> availGb * tier.maxAvailableShare
            totalGb != null -> totalGb * tier.maxTotalShare
            else -> null
        }
        val totalBytes = weightsBytes + kvCacheBytes + computeBufferBytes
        val verdict = if (safeBudgetGb == null || safeBudgetGb <= 0) MemoryVerdict.UNKNOWN else {
            val ratio = (totalBytes / GIB) / safeBudgetGb
            when {
                ratio <= 0.72 -> MemoryVerdict.SAFE
                ratio <= 0.92 -> MemoryVerdict.TIGHT
                ratio <= 1.08 -> MemoryVerdict.RISKY
                else -> MemoryVerdict.OVERFLOW
            }
        }
        return MemoryEstimate(
            weightsBytes = weightsBytes,
            kvCacheBytes = kvCacheBytes,
            computeBufferBytes = computeBufferBytes,
            contextSize = safeCtx,
            effectiveKvContext = effectiveKvCtx,
            cacheTypeK = cacheTypeK,
            cacheTypeV = cacheTypeV,
            usedHeaderMetadata = headerKv,
            deviceTier = tier,
            safeBudgetBytes = safeBudgetGb?.let { (it * GIB).toLong() },
            availableRamMb = availRamMb,
            totalRamMb = totalRamMb,
            verdict = verdict,
        )
    }
}
