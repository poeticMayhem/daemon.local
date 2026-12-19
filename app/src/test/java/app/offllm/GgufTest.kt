package app.offllm

import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.*
import org.junit.Test

private fun ByteArrayOutputStream.le8(v: Int) { write(v and 0xFF) }

private fun ByteArrayOutputStream.le32(v: Long) {
    for (i in 0 until 4) le8(((v ushr (8 * i)) and 0xFF).toInt())
}

private fun ByteArrayOutputStream.le64(v: Long) {
    for (i in 0 until 8) le8(((v ushr (8 * i)) and 0xFF).toInt())
}

private fun ByteArrayOutputStream.ggufString(value: String) {
    val b = value.toByteArray(Charsets.UTF_8)
    le64(b.size.toLong())
    write(b)
}

private class GgufBuilder(private val version: Int = 3) {
    private val body = ByteArrayOutputStream()
    var entries = 0
        private set

    private fun start(key: String, type: Int) {
        body.ggufString(key)
        body.le32(type.toLong())
        entries++
    }

    fun str(key: String, value: String) = apply { start(key, 8); body.ggufString(value) }
    fun u32(key: String, value: Int) = apply { start(key, 4); body.le32(value.toLong()) }
    fun u64(key: String, value: Long) = apply { start(key, 10); body.le64(value) }
    fun i64(key: String, value: Long) = apply { start(key, 11); body.le64(value) }
    fun bool(key: String, value: Boolean) = apply { start(key, 7); body.le8(if (value) 1 else 0) }
    fun f32(key: String, value: Float) = apply {
        start(key, 6)
        body.le32(java.lang.Float.floatToRawIntBits(value).toLong())
    }
    fun f64(key: String, value: Double) = apply {
        start(key, 12)
        body.le64(java.lang.Double.doubleToRawLongBits(value))
    }
    fun strArray(key: String, values: List<String>) = apply {
        start(key, 9)
        body.le32(8L)
        body.le64(values.size.toLong())
        values.forEach { body.ggufString(it) }
    }
    fun u32Array(key: String, values: List<Int>) = apply {
        start(key, 9)
        body.le32(4L)
        body.le64(values.size.toLong())
        values.forEach { body.le32(it.toLong()) }
    }
    fun rawArrayHeader(key: String, elemType: Int, count: Long) = apply {
        start(key, 9)
        body.le32(elemType.toLong())
        body.le64(count)
    }

    fun bytes(tensorCount: Long = 0L, kvCountOverride: Long? = null): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x47, 0x47, 0x55, 0x46))
        out.le32(version.toLong())
        out.le64(tensorCount)
        out.le64(kvCountOverride ?: entries.toLong())
        out.write(body.toByteArray())
        return out.toByteArray()
    }
}

private fun sampleBuilder(version: Int = 3, sliding: Boolean = true): GgufBuilder {
    val b = GgufBuilder(version)
    b.str("general.architecture", "llama")
    b.str("general.name", "Test GGUF")
    b.u64("test.skipped.u64", 9L)
    b.i64("test.skipped.i64", -4L)
    b.f32("test.skipped.f32", 1.5f)
    b.f64("test.skipped.f64", -2.25)
    b.bool("test.skipped.bool", true)
    b.str("test.skipped.string", "ignored")
    b.u32Array("test.skipped.u32array", listOf(1, 2, 3))
    b.strArray("test.skipped.strarray", listOf("x", "y"))
    b.u32("llama.block_count", 16)
    b.u32("llama.embedding_length", 1024)
    b.u32("llama.attention.head_count", 16)
    b.u32("llama.attention.head_count_kv", 4)
    b.u32("llama.context_length", 4096)
    if (sliding) b.u32("llama.attention.sliding_window", 2048)
    b.u32("llama.attention.key_length", 128)
    b.strArray("tokenizer.ggml.tokens", listOf("a", "b", "c", "d"))
    return b
}

class GgufTest {
    @Test fun pinnedCatalogCarriesElevenEntriesWithValidPins() {
        assertEquals(11, PinnedCatalog.all.size)
        assertEquals(11, PinnedCatalog.all.map { it.id }.toSet().size)
        assertEquals(11, PinnedCatalog.all.map { it.filename.lowercase() }.toSet().size)
        PinnedCatalog.all.forEach { m ->
            assertEquals(64, m.sha256.length)
            assertTrue(m.sha256.matches(Regex("[0-9a-f]{64}")))
            assertTrue(m.id.isNotBlank() && m.name.isNotBlank() && m.repo.contains("/"))
            assertTrue(m.filename.endsWith(".gguf"))
            assertTrue(m.sizeBytes > 0L)
            assertTrue(m.license.isNotBlank())
            assertTrue(m.description.isNotBlank())
            assertTrue(m.downloadUrl.startsWith("https://huggingface.co/${m.repo}/resolve/main/"))
            assertEquals(m.sizeBytes + (m.companion?.sizeBytes ?: 0L), m.totalBytes)
            assertEquals(m.id, PinnedCatalog.byFilename(m.filename)?.id)
            assertEquals(m.id, PinnedCatalog.byId(m.id)?.id)
            m.companion?.let { c ->
                assertEquals(64, c.sha256.length)
                assertTrue(c.sha256.matches(Regex("[0-9a-f]{64}")))
                assertTrue(c.filename.endsWith(".gguf"))
                assertTrue(c.sizeBytes > 0L)
                assertTrue(m.companionUrl!!.endsWith(c.filename))
            }
        }
        assertEquals(2, PinnedCatalog.all.count { it.isVision })
        assertEquals(4, PinnedCatalog.all.count { it.featured })
        assertEquals(4, PinnedCatalog.all.count { it.liteEligible })
        assertEquals(1, PinnedCatalog.all.count { it.verifiedOnDevice })
        assertEquals("qwen3-0.6b-q4_k_m", PinnedCatalog.ordered.first().id)
    }

    @Test fun hashStatusesAndSha256Formatting() {
        val q = PinnedCatalog.byId("qwen3-0.6b-q4_k_m")!!
        assertEquals(HashStatus.VERIFIED, PinnedCatalog.hashStatus(q.filename, q.sha256))
        assertEquals(HashStatus.VERIFIED, PinnedCatalog.hashStatus(q.filename.uppercase(), q.sha256.uppercase()))
        assertEquals(HashStatus.MISMATCH, PinnedCatalog.hashStatus(q.filename, "0".repeat(64)))
        assertEquals(HashStatus.UNHASHED, PinnedCatalog.hashStatus(q.filename, ""))
        assertEquals(HashStatus.UNPINNED, PinnedCatalog.hashStatus("my-custom.gguf", "abc"))
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            PinnedCatalog.sha256Hex("abc".toByteArray(Charsets.UTF_8)),
        )
        val pinned = Weight("id", q.filename, q.sizeBytes, q.sha256)
        assertEquals(HashStatus.VERIFIED, pinned.hashStatus)
        assertEquals(q.id, pinned.pinned?.id)
        val custom = Weight("id", "custom.gguf", 1L)
        assertNull(custom.pinned)
        assertEquals(HashStatus.UNPINNED, custom.hashStatus)
    }

    @Test fun parsesHeaderAndSkipsOtherTypesAndArrays() {
        val b = sampleBuilder()
        val expectedKv = b.entries.toLong()
        val h = GgufHeaderParser.parse(b.bytes(tensorCount = 291L))!!
        assertEquals(3, h.version)
        assertEquals(291L, h.tensorCount)
        assertEquals(expectedKv, h.kvCount)
        assertEquals("llama", h.architecture)
        assertEquals("Test GGUF", h.modelName)
        assertEquals(16, h.layerCount)
        assertEquals(1024, h.embeddingLength)
        assertEquals(16, h.attentionHeadCount)
        assertEquals(4, h.attentionHeadCountKv)
        assertEquals(4, h.effectiveKvHeads)
        assertEquals(4096, h.contextLength)
        assertEquals(2048, h.slidingWindow)
        assertEquals(4, h.vocabSize)
        assertEquals(128, h.headDim)
        assertTrue(h.hasKvGeometry)
        assertEquals("llama · 16 layers · 4096 ctx", h.summary)

        val noSlide = GgufHeaderParser.parse(sampleBuilder(sliding = false).bytes())!!
        assertNull(noSlide.slidingWindow)
        assertEquals(16, noSlide.layerCount)
    }

    @Test fun rejectsBadMagicVersionAndShortInput() {
        assertNull(GgufHeaderParser.parse(ByteArray(23)))
        val badMagic = sampleBuilder().bytes()
        badMagic[0] = 0x58
        assertNull(GgufHeaderParser.parse(badMagic))
        assertNull(GgufHeaderParser.parse(sampleBuilder(version = 1).bytes()))
        assertNull(GgufHeaderParser.parse(sampleBuilder(version = 4).bytes()))
        val v2 = GgufHeaderParser.parse(sampleBuilder(version = 2).bytes())
        assertNotNull(v2)
        assertEquals(2, v2!!.version)
        assertEquals(16, v2.layerCount)
        assertEquals(2, GgufHeaderParser.parse(sampleBuilder(version = 2).bytes())!!.version)
    }

    @Test fun parsesHeaderFromFileAndSurvivesTruncationAndHugeArrays() {
        val tmp = File.createTempFile("gguf-test", ".gguf")
        try {
            val full = sampleBuilder().bytes()
            tmp.writeBytes(full)
            val h = GgufHeaderParser.parse(tmp)!!
            assertEquals(16, h.layerCount)
            assertEquals(4, h.vocabSize)
            assertNull(GgufHeaderParser.parse(File(tmp.parentFile, "missing-${System.nanoTime()}.gguf")))

            tmp.writeBytes(full.copyOf(40))
            val partial = GgufHeaderParser.parse(tmp)
            assertTrue(partial == null || partial.architecture == null)

            val huge = GgufBuilder().str("general.architecture", "llama")
                .rawArrayHeader("bad.unknown", 4, 1_000_000_000L).bytes()
            val afterHuge = GgufHeaderParser.parse(huge)
            assertNotNull(afterHuge)
            assertEquals("llama", afterHuge!!.architecture)
            assertNull(afterHuge.layerCount)
        } finally {
            tmp.delete()
        }
    }

    @Test fun estimatorUsesHeaderKvGeometrySlidingAndComputeBuffer() {
        val header = GgufHeaderParser.parse(sampleBuilder().bytes())!!
        val e = RuntimeMemoryEstimator.estimate(
            modelBytes = 600_000_000L, contextSize = 4096, totalRamMb = 8192, availRamMb = 4096, header = header,
        )
        assertEquals(600_000_000L, e.weightsBytes)
        assertEquals(67_108_864L, e.kvCacheBytes)
        assertEquals(2_105_344L, e.computeBufferBytes)
        assertEquals(669_214_208L, e.totalBytes)
        assertEquals(669, e.peakMb)
        assertEquals(4096, e.contextSize)
        assertEquals(2048, e.effectiveKvContext)
        assertEquals(KvCacheType.F16, e.cacheTypeK)
        assertEquals(KvCacheType.F16, e.cacheTypeV)
        assertTrue(e.usedHeaderMetadata)
        assertEquals(MemoryTier.FLAGSHIP, e.deviceTier)
        assertEquals(MemoryVerdict.SAFE, e.verdict)
        assertTrue(e.budgetUsageRatio!! < 0.2)
        val expectedBudget = (minOf(8192 * 0.68 / 1024.0, 4096 * 0.85 / 1024.0) * 1024.0 * 1024.0 * 1024.0).toLong()
        assertEquals(expectedBudget, e.safeBudgetBytes)
    }

    @Test fun estimatorAppliesSlidingWindowAndKvQuantization() {
        val header = GgufHeaderParser.parse(sampleBuilder(sliding = false).bytes())!!
        val f16 = RuntimeMemoryEstimator.estimate(600_000_000L, 4096, header = header)
        assertEquals(4096, f16.effectiveKvContext)
        assertEquals(134_217_728L, f16.kvCacheBytes)
        val mixed = RuntimeMemoryEstimator.estimate(
            600_000_000L, 4096, header = header, cacheTypeK = KvCacheType.Q8_0, cacheTypeV = KvCacheType.Q4_0,
        )
        assertEquals(54_525_952L, mixed.kvCacheBytes)
        assertEquals(KvCacheType.Q8_0, mixed.cacheTypeK)
        assertEquals(KvCacheType.Q4_0, mixed.cacheTypeV)
        assertEquals(0.0, KvCacheType.Q8_0.bytesPerElement - 1.0625, 0.0)
        assertEquals(0.0, KvCacheType.Q4_0.bytesPerElement - 0.5625, 0.0)
    }

    @Test fun estimatorFallsBackWithoutHeaderAndHandlesUnknownBudget() {
        val e = RuntimeMemoryEstimator.estimate(1_000_000_000L, 2048)
        assertEquals(1_000_000_000L, e.weightsBytes)
        assertEquals(92_274_688L, e.kvCacheBytes)
        assertEquals(133_582_848L, e.computeBufferBytes)
        assertEquals(1_225_857_536L, e.totalBytes)
        assertEquals(1225, e.peakMb)
        assertEquals(2048, e.effectiveKvContext)
        assertFalse(e.usedHeaderMetadata)
        assertEquals(MemoryTier.CONSTRAINED, e.deviceTier)
        assertEquals(MemoryVerdict.UNKNOWN, e.verdict)
        assertNull(e.safeBudgetBytes)
        assertNull(e.budgetUsageRatio)

        val clamped = RuntimeMemoryEstimator.estimate(-5L, 10, microBatchSize = 1)
        assertEquals(256, clamped.contextSize)
        assertTrue(clamped.kvCacheBytes > 0L)
        assertTrue(clamped.computeBufferBytes > 0L)
    }

    @Test fun estimatorTiersAndVerdicts() {
        assertEquals(MemoryTier.CONSTRAINED, MemoryTier.fromTotalRamGb(null))
        assertEquals(MemoryTier.CONSTRAINED, MemoryTier.fromTotalRamGb(3.99))
        assertEquals(MemoryTier.ENTRY, MemoryTier.fromTotalRamGb(4.0))
        assertEquals(MemoryTier.ENTRY, MemoryTier.fromTotalRamGb(5.99))
        assertEquals(MemoryTier.MIDRANGE, MemoryTier.fromTotalRamGb(6.0))
        assertEquals(MemoryTier.MIDRANGE, MemoryTier.fromTotalRamGb(7.99))
        assertEquals(MemoryTier.FLAGSHIP, MemoryTier.fromTotalRamGb(8.0))
        assertEquals(MemoryTier.FLAGSHIP, MemoryTier.fromTotalRamGb(11.99))
        assertEquals(MemoryTier.HIGH_MEMORY, MemoryTier.fromTotalRamGb(12.0))

        val safe = RuntimeMemoryEstimator.estimate(1_000_000_000L, 2048, totalRamMb = 8192, availRamMb = 4096)
        assertEquals(MemoryVerdict.SAFE, safe.verdict)
        val overflow = RuntimeMemoryEstimator.estimate(40_000_000_000L, 2048, totalRamMb = 8192, availRamMb = 4096)
        assertEquals(MemoryVerdict.OVERFLOW, overflow.verdict)
        val availOnly = RuntimeMemoryEstimator.estimate(1_000_000_000L, 2048, availRamMb = 4096)
        assertEquals(MemoryVerdict.SAFE, availOnly.verdict)
        assertTrue(availOnly.safeBudgetBytes!! > 0L)
        val totalOnly = RuntimeMemoryEstimator.estimate(1_000_000_000L, 2048, totalRamMb = 8192)
        assertEquals(MemoryVerdict.SAFE, totalOnly.verdict)
    }

    private val header = GgufHeader(
        version = 3, tensorCount = 100, kvCount = 10, architecture = "qwen3",
        layerCount = 40, embeddingLength = 2048, attentionHeadCount = 16, attentionHeadCountKv = 4,
        contextLength = 8192, slidingWindow = null, vocabSize = 32000,
    )

    private fun neo(availRamMb: Int = 4100) = DeviceProfile(
        platform = "android", abis = listOf("arm64-v8a"), cores = 8,
        cpuFeatures = setOf("asimd", "asimddp", "asimdhp", "i8mm", "bf16"),
        totalRamMb = 7680, availRamMb = availRamMb, totalStorageMb = 61_000, freeStorageMb = 58_000,
        deviceLabel = "Vivo I2202", osLabel = "Android 14 (API 34)",
        packagedEngines = listOf(Engines.ANDROID_ARM64_V82),
    )

    @Test fun advisorUsesHeaderBasedMemoryAndContextLimit() {
        val profile = neo()
        val engine = Engines.resolve(profile)
        val candidate = ModelCatalog.balanced
        val weight = Weight("11111111-1111-1111-1111-111111111111", "Qwen3.5-2B-Q4_K_M.gguf", 1_360_000_000L, "", header)
        assertEquals(candidate.id, ModelCatalog.match(weight)?.id)

        val legacy = Advisor.fit(profile, engine, candidate, 4096)
        assertEquals(1826, (legacy as Fit.Fits).peakMb)
        val fitted = Advisor.fit(profile, engine, candidate, 4096, weight) as Fit.Fits
        assertEquals(4096, fitted.context)
        assertEquals(1765, fitted.peakMb)
        assertFalse(fitted.tight)

        val estimate = Advisor.estimateMemory(profile, candidate, 4096, weight)
        assertEquals(1_765_274_624L, estimate.totalBytes)
        assertTrue(estimate.usedHeaderMetadata)
        assertEquals(MemoryVerdict.SAFE, estimate.verdict)

        val tightProfile = neo(availRamMb = 1840)
        val blocked = Advisor.fit(tightProfile, Engines.resolve(tightProfile), candidate, 4096, weight) as Fit.Blocked
        assertEquals("Memory", blocked.reason)
        assertTrue(blocked.explanation.contains("safe budget"))

        val smallHeader = header.copy(contextLength = 2048)
        assertEquals(2048, Advisor.suggestContext(profile, engine, candidate, weight.copy(header = smallHeader)))

        val plan = Advisor.recommend(profile, listOf(weight))
        val advice = plan.candidates.first { it.candidate.id == candidate.id }
        assertEquals(weight, advice.weight)
        assertEquals(4096, advice.context)
        assertEquals(1765, (advice.fit as Fit.Fits).peakMb)
        assertTrue(advice.memory!!.usedHeaderMetadata)
    }
}
