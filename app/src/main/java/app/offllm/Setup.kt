package app.offllm

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class RamSnapshot(val totalMb: Int, val availMb: Int, val lowMemory: Boolean)

fun formatMb(mb: Int): String = when {
    mb <= 0 -> "0 MB"
    mb >= 1000 -> String.format(Locale.US, "%.1f GB", mb / 1000.0)
    else -> "$mb MB"
}

fun formatSeconds(ms: Long): String = when {
    ms <= 0 -> "0.0 s"
    ms >= 60_000 -> String.format(Locale.US, "%.0f s", ms / 1000.0)
    else -> String.format(Locale.US, "%.1f s", ms / 1000.0)
}

fun formatTps(tps: Float): String = String.format(Locale.US, "%.1f", tps)

data class DeviceProfile(
    val platform: String = "android",
    val abis: List<String> = emptyList(),
    val cores: Int = 0,
    val cpuFeatures: Set<String> = emptySet(),
    val cpuLabel: String = "",
    val totalRamMb: Int = 0,
    val availRamMb: Int = 0,
    val lowMemory: Boolean = false,
    val totalStorageMb: Int = 0,
    val freeStorageMb: Int = 0,
    val gpuApi: String? = null,
    val webGpu: Boolean? = null,
    val thermalStatus: String = "unknown",
    val batteryPercent: Int = -1,
    val charging: Boolean = false,
    val deviceLabel: String = "",
    val osLabel: String = "",
    val packagedEngines: List<String> = emptyList(),
) {
    val primaryAbi: String get() = abis.firstOrNull().orEmpty()
    val abiSummary: String get() = abis.joinToString(", ").ifBlank { platform }

    fun hasFeatures(vararg names: String): Boolean = names.all { it in cpuFeatures }
}

data class EngineBuild(
    val id: String,
    val label: String,
    val platform: String,
    val abi: String,
    val backend: String,
    val requiredFeatures: Set<String> = emptySet(),
    val note: String = "",
)

data class EngineSelection(
    val engine: EngineBuild?,
    val installed: Boolean,
    val usable: Boolean,
    val reason: String,
)

object Engines {
    const val ANDROID_ARM64_V82 = "android-arm64-v8.2"
    const val ANDROID_ARM64_BASE = "android-arm64-baseline"
    const val ANDROID_X86_64 = "android-x86_64"
    const val IOS_METAL = "ios-metal"
    const val WEB_GPU = "web-webgpu"
    const val WEB_WASM = "web-wasm-cpu"

    val all = listOf(
        EngineBuild(
            ANDROID_ARM64_V82, "Android arm64 · dotprod + fp16", "android", "arm64-v8a", "cpu",
            setOf("asimd", "asimddp", "asimdhp"), "llama.cpp built for armv8.2-a with dot-product and FP16 vector math.",
        ),
        EngineBuild(
            ANDROID_ARM64_BASE, "Android arm64 · baseline", "android", "arm64-v8a", "cpu",
            emptySet(), "Portable armv8-a build for phones without dot-product or FP16.",
        ),
        EngineBuild(
            ANDROID_X86_64, "Android x86_64 · baseline", "android", "x86_64", "cpu",
            emptySet(), "Emulator and x86_64 tablet build.",
        ),
        EngineBuild(
            IOS_METAL, "iOS · Metal GPU", "ios", "arm64", "metal",
            emptySet(), "A separate iOS app build that can offload layers to Metal.",
        ),
        EngineBuild(
            WEB_GPU, "Web · WebGPU", "web", "wasm32", "webgpu",
            emptySet(), "A browser build that uses WebGPU when the browser exposes it.",
        ),
        EngineBuild(
            WEB_WASM, "Web · WebAssembly CPU", "web", "wasm32", "wasm",
            emptySet(), "A browser build that runs on the CPU through WebAssembly.",
        ),
    )

    fun byId(id: String): EngineBuild? = all.firstOrNull { it.id == id }

    fun resolve(profile: DeviceProfile): EngineSelection {
        val installed = profile.packagedEngines.toSet()
        val preference: List<String> = when (profile.platform) {
            "web" -> if (profile.webGpu == true) listOf(WEB_GPU, WEB_WASM) else listOf(WEB_WASM)
            "ios" -> listOf(IOS_METAL)
            else -> androidPreference(profile)
        }
        if (preference.isEmpty()) {
            return EngineSelection(null, false, false, "No engine build matches ABI ${profile.abiSummary}.")
        }
        val candidates = preference.mapNotNull(::byId)
        val picked = candidates.firstOrNull { it.id in installed && profile.hasFeatures(*it.requiredFeatures.toTypedArray()) }
            ?: candidates.firstOrNull { it.id in installed } ?: candidates.first()
        val isInstalled = picked.id in installed
        val missing = picked.requiredFeatures.filterNot { it in profile.cpuFeatures }.sorted()

        if (isInstalled && missing.isEmpty()) {
            return EngineSelection(picked, true, true, "${picked.label} is packaged and supported by this CPU.")
        }
        if (isInstalled && missing.isNotEmpty()) {
            return EngineSelection(
                picked, true, false,
                "CPU features could not be confirmed (${missing.joinToString(", ")} not reported). " +
                    "The packaged ${picked.id} engine needs them; if this phone lacks them an $ANDROID_ARM64_BASE build is required.",
            )
        }
        if (picked.id == ANDROID_ARM64_BASE && installed.contains(ANDROID_ARM64_V82)) {
            val needed = byId(ANDROID_ARM64_V82)!!.requiredFeatures.filterNot { it in profile.cpuFeatures }.sorted()
            return EngineSelection(
                picked, false, false,
                "This CPU does not report ${needed.joinToString(" and ")}. The packaged $ANDROID_ARM64_V82 engine needs " +
                    (if (needed.size == 1) "it" else "them") + "; an $ANDROID_ARM64_BASE build is required for this phone.",
            )
        }
        val suffix = if (missing.isEmpty()) "" else " Its CPU features (${missing.joinToString(", ")}) could not be confirmed either."
        return EngineSelection(
            picked, false, false,
            "No ${picked.id} engine is packaged in this build (packaged: ${installed.joinToString(", ").ifBlank { "none" }}). " +
                "A ${picked.id} build is required for ${picked.platform}.$suffix",
        )
    }

    private fun androidPreference(profile: DeviceProfile): List<String> {
        val abi = profile.primaryAbi.lowercase(Locale.US)
        val arm64 = abi.startsWith("arm64") || abi == "aarch64"
        val x64 = abi.startsWith("x86_64") || abi == "x86-64"
        if (arm64) {
            val v82 = byId(ANDROID_ARM64_V82)!!
            return when {
                profile.hasFeatures(*v82.requiredFeatures.toTypedArray()) -> listOf(ANDROID_ARM64_V82, ANDROID_ARM64_BASE)
                profile.cpuFeatures.isEmpty() -> listOf(ANDROID_ARM64_V82, ANDROID_ARM64_BASE)
                else -> listOf(ANDROID_ARM64_BASE)
            }
        }
        return if (x64) listOf(ANDROID_X86_64) else emptyList()
    }
}

data class ModelCandidate(
    val id: String,
    val name: String,
    val quant: String,
    val paramsB: Float,
    val fileMb: Int,
    val overheadMb: Int,
    val kvKbPerToken: Int,
    val minAvailRamMb: Int,
    val comfortableRamMb: Int,
    val maxContext: Int,
    val url: String,
    val note: String,
) {
    val approxBytes: Long get() = fileMb * 1_000_000L
    val paramsLabel: String
        get() = when {
            paramsB < 1f -> "${(paramsB * 1000f).roundToInt()}M"
            paramsB == paramsB.toInt().toFloat() -> "${paramsB.toInt()}B"
            else -> String.format(Locale.US, "%.1fB", paramsB)
        }
}

object ModelCatalog {
    val tiny = ModelCandidate(
        "smollm2-135m", "SmolLM2 135M Instruct", "Q4_K_M", 0.135f, 105, 96, 23, 256, 512, 4096,
        "https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF/tree/main",
        "Tiny and quick. Best for checking that import, testing, and streaming work on a weak phone.",
    )
    val balanced = ModelCandidate(
        "qwen3.5-2b", "Qwen3.5 2B", "Q4_K_M", 2.0f, 1300, 160, 72, 1700, 2200, 4096,
        "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/tree/main",
        "The usual sweet spot for an 8 GB phone. The baseline suggestion until a test shows this phone struggles.",
    )
    val heavy = ModelCandidate(
        "qwen3.5-4b", "Qwen3.5 4B", "Q4", 4.0f, 2500, 200, 110, 3000, 3600, 4096,
        "https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/tree/main",
        "Heavier reasoning model. Suggested only after it loads and passes the test on this phone.",
    )
    val all = listOf(tiny, balanced, heavy)

    const val BROWSE_URL = "https://huggingface.co/models?search=gguf%20instruct"

    fun byId(id: String): ModelCandidate? = all.firstOrNull { it.id == id }

    private val PARAM = Regex("(?<![0-9.])(\\d+(?:\\.\\d+)?)\\s*([bBmM])(?![a-zA-Z])")

    fun parseParamsB(name: String): Float? {
        var best: Float? = null
        for (m in PARAM.findAll(name)) {
            val value = m.groupValues[1].toFloatOrNull() ?: continue
            val billions = if (m.groupValues[2].lowercase(Locale.US) == "m") value / 1000f else value
            if (billions < 0.05f || billions > 2000f) continue
            best = billions
        }
        return best
    }

    fun match(weight: Weight): ModelCandidate? {
        val parsed = parseParamsB(weight.name) ?: parseParamsB(weight.label)
        if (parsed != null) {
            return all.filter { abs(it.paramsB - parsed) <= it.paramsB * 0.25f }
                .minByOrNull { abs(it.paramsB - parsed) / it.paramsB }
        }
        if (weight.bytes <= 0L) return null
        return all.filter { abs(weight.bytes - it.approxBytes) <= it.approxBytes * 0.2 }
            .minByOrNull { abs(weight.bytes - it.approxBytes) }
    }

    private val QUANT = Regex(
        "(?i)(?<![A-Z0-9])((?:I?Q[2-9](?:_[A-Z0-9]{1,5})*)|BF16|F16|F32)(?![A-Z0-9])",
    )

    fun quantOf(name: String): String? =
        QUANT.find(name)?.value?.uppercase(Locale.US)

    private val SPLIT = Regex("(?i)(?:-|_)\\d{5}-of-\\d{5}\\.gguf$")

    fun isSplitGguf(name: String): Boolean = SPLIT.containsMatchIn(name)
}

sealed class Fit {
    data class Fits(val context: Int, val peakMb: Int, val tight: Boolean) : Fit()
    data class Blocked(val reason: String, val explanation: String) : Fit()
}

enum class Verdict { PASS, SLOW, UNSTABLE, FAILED }

data class VerificationResult(
    val weightId: String,
    val candidateId: String? = null,
    val engineId: String = "",
    val context: Int = 0,
    val loadMs: Long = 0,
    val firstTokenMs: Long = 0,
    val decodeTps: Float = 0f,
    val tokens: Int = 0,
    val promptTokens: Int = 0,
    val availBeforeMb: Int = 0,
    val availAfterMb: Int = 0,
    val lowMemory: Boolean = false,
    val success: Boolean = false,
    val correct: Boolean = false,
    val timedOut: Boolean = false,
    val message: String = "",
    val testedAt: Long = 0,
    val weightBytes: Long = 0,
    val reply: String = "",
) {
    val verdict: Verdict get() = Advisor.verdict(this)
}

data class CandidateAdvice(
    val candidate: ModelCandidate,
    val fit: Fit,
    val context: Int,
    val verdict: Verdict?,
    val verification: VerificationResult?,
    val weight: Weight?,
    val recommended: Boolean,
    val status: String,
    val reason: String,
    val memory: MemoryEstimate? = null,
)

data class SetupPlan(
    val engine: EngineSelection,
    val canRunModels: Boolean,
    val recommended: CandidateAdvice?,
    val candidates: List<CandidateAdvice>,
    val summary: String,
    val warnings: List<String>,
)

object Advisor {
    const val TEST_PROMPT = "List the numbers from 1 to 15, separated by commas. Output only the list."
    const val TEST_SYSTEM = "You are a concise assistant. Follow the user's format exactly."
    const val TEST_MAX_OUTPUT = 48
    const val TEST_TIMEOUT_MS = 90_000L
    const val MIN_DECODE_TPS = 2.0f
    const val MAX_FIRST_MS = 15_000L
    const val MEMORY_FLOOR_MB = 256
    const val STORAGE_RESERVE_MB = 256
    const val HEAVY_PARAMS_B = 2.5f
    private val MEMORY_WORDS = Regex("(?i)\\b(out of memory|oom|not enough memory|not enough free memory|cannot allocate|failed to allocate|alloc\\w* failed|mmap|memory was too tight)\\b")

    fun estimatedPeakMb(candidate: ModelCandidate, context: Int): Int =
        (candidate.fileMb * 1.06 + candidate.overheadMb + candidate.kvKbPerToken * context / 1024.0).roundToInt()

    fun suggestContext(
        profile: DeviceProfile,
        engine: EngineSelection,
        candidate: ModelCandidate,
        weight: Weight? = null,
    ): Int {
        val headerLimit = weight?.header?.contextLength?.takeIf { it > 0 }
        val maxCtx = if (headerLimit != null) minOf(candidate.maxContext, headerLimit) else candidate.maxContext
        if (!engine.usable) return minOf(2048, maxCtx)
        val avail = profile.availRamMb
        if (avail <= 0) return minOf(2048, maxCtx)
        if (maxCtx >= 4096 && avail >= maxOf(candidate.minAvailRamMb, estimatedPeakMb(candidate, 4096) + 1400)) return 4096
        if (maxCtx >= 2048 && avail >= maxOf(candidate.minAvailRamMb, estimatedPeakMb(candidate, 2048) + 384)) return 2048
        return if (maxCtx >= 1024) 1024 else maxCtx
    }

    fun suggestContext(profile: DeviceProfile, engine: EngineSelection, weight: Weight): Int {
        ModelCatalog.match(weight)?.let { return suggestContext(profile, engine, it, weight) }
        val limit = weight.header?.contextLength?.takeIf { it > 0 }
        val avail = profile.availRamMb
        if (avail <= 0) return minOf(2048, limit ?: 2048)
        val working = (weight.bytes / 1_000_000L * 1.12f).toInt()
        val picked = when {
            avail >= working + 1736 -> 4096
            avail >= working + 672 -> 2048
            else -> 1024
        }
        return if (limit != null) minOf(picked, limit) else picked
    }

    fun estimateMemory(
        profile: DeviceProfile,
        candidate: ModelCandidate,
        context: Int,
        weight: Weight? = null,
    ): MemoryEstimate = RuntimeMemoryEstimator.estimate(
        modelBytes = weight?.bytes?.takeIf { it > 0L } ?: candidate.approxBytes,
        contextSize = context,
        totalRamMb = profile.totalRamMb,
        availRamMb = profile.availRamMb,
        header = weight?.header,
    )

    fun fit(
        profile: DeviceProfile,
        engine: EngineSelection,
        candidate: ModelCandidate,
        context: Int = suggestContext(profile, engine, candidate),
        weight: Weight? = null,
    ): Fit {
        if (!engine.usable) return Fit.Blocked("No engine", engine.reason)
        val needStorage = candidate.fileMb + STORAGE_RESERVE_MB
        if (weight == null && profile.freeStorageMb in 1 until needStorage) {
            return Fit.Blocked(
                "Storage",
                "Needs about ${formatMb(needStorage)} free storage for the GGUF and its private copy; ${formatMb(profile.freeStorageMb)} is free.",
            )
        }
        val estimate = if (weight?.header != null) estimateMemory(profile, candidate, context, weight) else null
        val peak = estimate?.peakMb ?: estimatedPeakMb(candidate, context)
        val avail = profile.availRamMb
        if (avail > 0) {
            if (avail < candidate.minAvailRamMb) {
                return Fit.Blocked(
                    "Memory",
                    "Needs at least ${formatMb(candidate.minAvailRamMb)} free RAM; ${formatMb(avail)} is free right now. Close other apps or choose a smaller model.",
                )
            }
            if (estimate != null && estimate.verdict == MemoryVerdict.OVERFLOW) {
                val budget = formatMb(((estimate.safeBudgetBytes ?: 0L) / 1_000_000L).toInt())
                return Fit.Blocked(
                    "Memory",
                    "Needs about ${formatMb(peak)} of RAM at ${shortContext(context)} context including KV cache and compute buffers; " +
                        "the safe budget for this phone is about $budget. Choose a smaller model or a smaller context.",
                )
            }
            if (peak > avail - 64) {
                return Fit.Blocked(
                    "Memory",
                    "Needs about ${formatMb(peak)} of RAM at ${shortContext(context)} context; ${formatMb(avail)} is free right now. Choose a smaller model or a smaller context.",
                )
            }
        } else if (profile.totalRamMb in 1 until candidate.minAvailRamMb) {
            return Fit.Blocked(
                "Memory",
                "This device has ${formatMb(profile.totalRamMb)} of RAM; the model needs at least ${formatMb(candidate.minAvailRamMb)} available.",
            )
        }
        val tight = if (estimate != null && estimate.verdict != MemoryVerdict.UNKNOWN) {
            estimate.verdict != MemoryVerdict.SAFE
        } else {
            avail > 0 && avail < maxOf(candidate.comfortableRamMb, peak + 384)
        }
        return Fit.Fits(context, peak, tight)
    }

    // Safety gate at the actual model load and context allocation boundaries.
    fun executionBlock(profile: DeviceProfile, engine: EngineSelection, weight: Weight,
                       context: Int, resident: Boolean = false): String? {
        if (!engine.usable) return engine.reason
        if (profile.lowMemory || profile.availRamMb <= 0) return "Available memory is too low or unknown. Refresh device readings."
        val bounded = minOf(context, weight.header?.contextLength?.takeIf { it > 0 } ?: context)
        val estimate = RuntimeMemoryEstimator.estimate(
            weight.bytes, bounded, profile.totalRamMb, profile.availRamMb, weight.header?.copy(slidingWindow = null), microBatchSize = 128)
        val required = (if (resident) 0.0 else estimate.weightsBytes.toDouble()) +
            estimate.kvCacheBytes.toDouble() + estimate.computeBufferBytes.toDouble()
        val available = profile.availRamMb.toLong() * 1024L * 1024L
        val margin = MEMORY_FLOOR_MB.toLong() * 1024L * 1024L
        if ((!resident && estimate.verdict == MemoryVerdict.OVERFLOW) || required > available - margin)
            return "Not enough free memory for this model at $bounded tokens. Choose a smaller model or context."
        return null
    }

    fun countingAnswerCorrect(raw: String): Boolean =
        ChatRules.display(raw).answer.trim().split(',').map { it.trim() } ==
            (1..15).map { it.toString() }

    fun memoryStrained(r: VerificationResult): Boolean =
        r.lowMemory || r.availAfterMb in 1 until MEMORY_FLOOR_MB || (r.message.isNotBlank() && MEMORY_WORDS.containsMatchIn(r.message))

    fun verdict(r: VerificationResult): Verdict = when {
        memoryStrained(r) -> Verdict.UNSTABLE
        r.timedOut -> Verdict.SLOW
        !r.success -> Verdict.FAILED
        r.tokens <= 0 || !r.correct -> Verdict.FAILED
        r.firstTokenMs <= 0 || r.firstTokenMs > MAX_FIRST_MS || r.decodeTps < MIN_DECODE_TPS -> Verdict.SLOW
        else -> Verdict.PASS
    }

    fun messageFor(
        success: Boolean,
        timedOut: Boolean,
        tokens: Int,
        decodeTps: Float,
        firstTokenMs: Long,
        loadMs: Long,
        availBeforeMb: Int,
        availAfterMb: Int,
        lowMemory: Boolean,
        correct: Boolean,
        error: String?,
    ): String {
        val probe = VerificationResult(
            weightId = "", tokens = tokens, decodeTps = decodeTps, firstTokenMs = firstTokenMs, loadMs = loadMs,
            availBeforeMb = availBeforeMb, availAfterMb = availAfterMb, lowMemory = lowMemory, success = success,
            timedOut = timedOut, message = error.orEmpty(),
        )
        if (memoryStrained(probe)) {
            val detail = error?.takeIf { it.isNotBlank() && MEMORY_WORDS.containsMatchIn(it) }
            return if (detail != null) "Memory was too tight: $detail"
            else "Memory was tight during the test (${formatMb(availAfterMb)} left of ${formatMb(availBeforeMb)}). Close other apps or pick a smaller model."
        }
        if (!success && !timedOut) return error?.takeIf { it.isNotBlank() } ?: "The model could not run on this phone."
        if (timedOut) return "Stopped after ${TEST_TIMEOUT_MS / 1000} s; too slow to recommend on this phone."
        if (tokens <= 0) return "The model returned no text. Try a different chat GGUF."
        if (!correct) return "The model did not pass the counting sanity check. It is not verified."
        val rate = "${formatTps(decodeTps)} tok/s"
        val sanity = if (correct) "sanity check ok" else "it did not follow the counting prompt"
        return when {
            firstTokenMs <= 0 || firstTokenMs > MAX_FIRST_MS || decodeTps < MIN_DECODE_TPS ->
                "Runs, but slowly: $rate after a ${firstTokenMs} ms first token. Try a smaller model or a smaller context."
            else -> if (loadMs > 0) "Runs on this phone at $rate after ${formatSeconds(loadMs)} load (first token $firstTokenMs ms); $sanity."
            else "Runs on this phone at $rate (first token $firstTokenMs ms); $sanity."
        }
    }

    fun cpuSummary(profile: DeviceProfile): String {
        val cores = if (profile.cores > 0) " · ${profile.cores} cores" else ""
        val features = profile.cpuFeatures.sorted().joinToString(" ").ifBlank { "no CPU feature report" }
        return "${profile.primaryAbi.ifBlank { profile.platform }}$cores · $features"
    }

    fun memorySummary(profile: DeviceProfile): String {
        val ram = if (profile.totalRamMb > 0 && profile.availRamMb > 0) {
            "RAM ${formatMb(profile.availRamMb)} free of ${formatMb(profile.totalRamMb)}" + if (profile.lowMemory) " (low)" else ""
        } else "RAM unknown"
        val storage = if (profile.totalStorageMb > 0) "storage ${formatMb(profile.freeStorageMb)} free" else "storage unknown"
        return "$ram · $storage"
    }

    fun powerSummary(profile: DeviceProfile): String {
        val thermal = profile.thermalStatus.ifBlank { "unknown" }
        val battery = if (profile.batteryPercent in 0..100) "${profile.batteryPercent}%" else "unknown"
        return "thermal $thermal · battery $battery" + if (profile.charging) " · charging" else ""
    }

    fun powerWarnings(profile: DeviceProfile): List<String> = buildList {
        val thermal = profile.thermalStatus.lowercase(Locale.US)
        if (thermal in setOf("severe", "critical", "emergency", "shutdown")) {
            add("The phone is thermally throttled ($thermal). Generation may be slow; let it cool or use a smaller model and context.")
        }
        if (profile.batteryPercent in 1..14 && !profile.charging) {
            add("Battery is low (${profile.batteryPercent}%). Long generations may be interrupted by the system; consider charging.")
        }
    }

    fun recommend(
        profile: DeviceProfile,
        weights: List<Weight> = emptyList(),
        verifications: Map<String, VerificationResult> = emptyMap(),
    ): SetupPlan {
        val selection = Engines.resolve(profile)
        val advices = ModelCatalog.all.map { candidate ->
            val matching = weights.filter { ModelCatalog.match(it)?.id == candidate.id }
            val tested = matching.mapNotNull { w -> verifications[w.id]?.let { w to it } }.maxByOrNull { it.second.testedAt }
            val weight = tested?.first ?: matching.firstOrNull()
            val verification = tested?.second
            val context = verification?.context?.takeIf { it > 0 } ?: suggestContext(profile, selection, candidate, weight)
            val placement = fit(profile, selection, candidate, context, weight)
            val verdict = verification?.verdict
            val status = when {
                placement is Fit.Blocked -> "BLOCKED"
                verdict == Verdict.PASS -> "VERIFIED"
                verdict != null -> verdict.name
                else -> "UNTESTED"
            }
            val reason = when {
                placement is Fit.Blocked -> placement.explanation
                verification != null -> "${verification.message} Tested at ${shortContext(context)} context."
                candidate.paramsB > HEAVY_PARAMS_B -> "Large model. Only rely on it if it loads and passes the test on this phone."
                else -> "Not tested on this phone yet. Import it and run the test to confirm speed and memory."
            }
            CandidateAdvice(
                candidate, placement, context, verdict, verification, weight, false, status, reason,
                memory = estimateMemory(profile, candidate, context, weight),
            )
        }

        val fitting = advices.filter { it.fit is Fit.Fits }
        val passing = fitting.filter { it.verdict == Verdict.PASS }
        val heavyPass = passing.filter { it.candidate.paramsB > HEAVY_PARAMS_B }.maxByOrNull { it.candidate.paramsB }
        val lightGood = fitting.filter {
            it.candidate.paramsB <= HEAVY_PARAMS_B && (it.verdict == null || it.verdict == Verdict.PASS)
        }
        val chosen = when {
            !selection.usable -> null
            heavyPass != null -> heavyPass
            else -> lightGood.maxByOrNull { it.candidate.paramsB }
        }
        val recommended = chosen?.copy(recommended = true)

        val warnings = buildList {
            if (!selection.usable) add(selection.reason)
            advices.forEach { a ->
                val v = a.verification
                when {
                    v != null && v.verdict != Verdict.PASS -> add("${a.candidate.name}: ${v.message}")
                    a.fit is Fit.Blocked && selection.usable -> add("${a.candidate.name}: ${a.fit.explanation}")
                }
            }
            if (selection.usable && chosen == null) {
                add("No catalog model fits this phone right now. Free up memory or storage, or import a smaller GGUF — chats, notes, search, and export still work.")
            }
            addAll(powerWarnings(profile))
        }

        val summary = when {
            !selection.usable -> "No compatible engine in this build — chats, notes, search, and export still work."
            recommended == null -> "No model fits this phone right now — free memory or storage."
            recommended.verdict == Verdict.PASS -> {
                val tps = recommended.verification?.let { formatTps(it.decodeTps) } ?: "0.0"
                "Verified on this phone: ${recommended.candidate.name} · ${recommended.candidate.quant} · ${shortContext(recommended.context)} context · $tps tok/s"
            }
            else -> "Suggested: ${recommended.candidate.name} · ${recommended.candidate.quant} · ${shortContext(recommended.context)} context · not yet verified"
        }

        return SetupPlan(
            engine = selection,
            canRunModels = selection.usable && recommended != null,
            recommended = recommended,
            candidates = advices,
            summary = summary,
            warnings = warnings,
        )
    }
}

data class Note(val id: String, val text: String, val updatedAt: Long = 0L, val remembered: Boolean = false)

object ChatExport {
    private fun stamp(now: Long) = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now))
    private fun readable(now: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(now))
    private fun readable(ms: Long, fallback: Long) = readable(if (ms > 0) ms else fallback)

    fun slug(title: String): String {
        val cleaned = title.lowercase(Locale.US).replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(32).trim('-')
        return cleaned.ifBlank { "chat" }
    }

    fun fileName(title: String, now: Long = System.currentTimeMillis()): String =
        "daemon-local-${slug(title)}-${stamp(now)}.md"

    fun notesFileName(now: Long = System.currentTimeMillis()): String =
        "daemon-local-notes-${stamp(now)}.md"

    fun backupFileName(now: Long = System.currentTimeMillis()): String =
        "daemon-local-backup-${stamp(now)}.md"

    fun banner(now: Long = System.currentTimeMillis()): String =
        "_Exported from Dæmon.Local on ${readable(now)} · on-device copy_"

    fun replyFor(entry: Entry): String {
        val shown = ChatRules.display(entry.text)
        return shown.answer.ifBlank { shown.reasoning ?: "" }.trim()
    }

    fun answerWithSources(entry: Entry): String {
        val body = replyFor(entry)
        if (entry.citations.isEmpty()) return body
        val sb = StringBuilder(body)
        if (body.isNotEmpty()) sb.append("\n\n")
        sb.append("Sources:\n")
        entry.citations.forEach { c ->
            sb.append("\n[").append(c.sourceIndex).append("] ").append(c.filename)
            c.section?.takeIf { it.isNotBlank() }?.let { sb.append(" · ").append(it) }
            sb.append("\n").append(c.excerpt.trim()).append("\n")
        }
        return sb.toString().trimEnd()
    }

    private fun appendSources(sb: StringBuilder, entry: Entry, heading: String) {
        if (entry.citations.isEmpty()) return
        sb.append("\n").append(heading).append("\n\n")
        entry.citations.forEach { c ->
            sb.append("- **[").append(c.sourceIndex).append("] ").append(c.filename).append("**")
            c.section?.takeIf { it.isNotBlank() }?.let { sb.append(" · ").append(it) }
            sb.append("\n\n")
            c.excerpt.trim().lines().forEach { line -> sb.append("  > ").append(line).append("\n") }
            sb.append("\n")
        }
    }

    fun chatMarkdown(
        chat: Chat,
        persona: Persona? = null,
        now: Long = System.currentTimeMillis(),
    ): String {
        val sb = StringBuilder()
        sb.append("# ").append(chat.title.ifBlank { "Chat" }).append("\n\n")
        sb.append(banner(now))
        if (persona != null) sb.append(" · persona: ").append(persona.name)
        if (chat.pinned) sb.append(" · pinned")
        sb.append("\n")
        if (chat.messages.isEmpty()) {
            sb.append("\n_This chat has no messages yet._\n")
        }
        chat.messages.forEach { entry ->
            when (entry.role) {
                "user" -> sb.append("\n## You\n\n").append(entry.text.trim()).append("\n")
                "assistant" -> {
                    val body = replyFor(entry)
                    if (body.isNotEmpty()) {
                        sb.append("\n## ").append(persona?.name ?: "Assistant").append("\n\n").append(body).append("\n")
                    }
                    appendSources(sb, entry, "### Sources")
                }
                else -> sb.append("\n## ").append(entry.role).append("\n\n").append(entry.text.trim()).append("\n")
            }
        }
        return sb.toString().trimEnd() + "\n"
    }

    fun notesMarkdown(notes: List<Note>, now: Long = System.currentTimeMillis()): String {
        val sb = StringBuilder()
        sb.append("# Dæmon.Local notes\n\n").append(banner(now)).append("\n")
        if (notes.isEmpty()) sb.append("\n_No notes yet._\n")
        notes.sortedByDescending { it.updatedAt }.forEach { note ->
            sb.append("\n## Note · ").append(readable(note.updatedAt, now)).append("\n\n")
                .append(note.text.trim()).append("\n")
        }
        return sb.toString().trimEnd() + "\n"
    }

    fun allMarkdown(
        chats: List<Chat>,
        notes: List<Note>,
        persona: Persona? = null,
        now: Long = System.currentTimeMillis(),
    ): String {
        val sb = StringBuilder()
        sb.append("# Dæmon.Local backup\n\n").append(banner(now)).append("\n\n")
        sb.append("## Chats (").append(chats.size).append(")\n")
        if (chats.isEmpty()) sb.append("\n_No chats yet._\n")
        chats.sortedWith(compareByDescending<Chat> { it.pinned }.thenByDescending { it.updatedAt }).forEach { chat ->
            sb.append("\n### ").append(chat.title.ifBlank { "Chat" }).append("\n\n")
            chat.messages.forEach { entry ->
                if (entry.role == "user") sb.append("**You:** ").append(entry.text.trim()).append("\n\n")
                else if (entry.role == "assistant") {
                    val body = replyFor(entry)
                    if (body.isNotEmpty()) {
                        sb.append("**").append(persona?.name ?: "Assistant").append(":** ").append(body).append("\n\n")
                    }
                    appendSources(sb, entry, "**Sources**")
                }
            }
        }
        sb.append("\n## Notes (").append(notes.size).append(")\n")
        if (notes.isEmpty()) sb.append("\n_No notes yet._\n")
        notes.sortedByDescending { it.updatedAt }.forEach { note ->
            sb.append("\n- ").append(note.text.trim().replace("\n", "\n  ")).append("\n")
        }
        return sb.toString().trimEnd() + "\n"
    }
}

object Diagnostics {
    fun report(
        version: String,
        profile: DeviceProfile,
        plan: SetupPlan,
        chats: Int,
        notes: Int,
        models: List<Weight>,
        verifications: Map<String, VerificationResult>,
        screenPrivacy: Boolean,
        now: Long = System.currentTimeMillis(),
        vaultDocuments: Int = 0,
        vaultChunks: Int = 0,
    ): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(now))
        val sb = StringBuilder()
        sb.append("Dæmon.Local ").append(version).append(" diagnostics\n")
        sb.append("generated ").append(stamp).append("\n\n")
        sb.append("device: ").append(profile.deviceLabel.ifBlank { "unknown" })
            .append(" · ").append(profile.osLabel.ifBlank { profile.platform }).append("\n")
        sb.append("abi: ").append(profile.abiSummary).append(" · cores: ").append(profile.cores).append("\n")
        sb.append("cpu: ").append(profile.cpuFeatures.sorted().joinToString(" ").ifBlank { "unknown" }).append("\n")
        sb.append("memory: ").append(Advisor.memorySummary(profile)).append("\n")
        sb.append("gpu: ").append(profile.gpuApi ?: "unknown").append("\n")
        sb.append("power: ").append(Advisor.powerSummary(profile)).append("\n")
        val engine = plan.engine
        sb.append("engine: ").append(engine.engine?.id ?: "none")
            .append(" · ").append(if (engine.usable) "usable" else "not usable")
            .append(" · ").append(if (engine.installed) "packaged" else "not packaged").append("\n")
        sb.append("reason: ").append(engine.reason).append("\n")
        sb.append("plan: ").append(plan.summary).append("\n")
        val totalBytes = models.sumOf { it.bytes }
        sb.append("models: ").append(models.size).append(" · ")
            .append(formatMb((totalBytes / 1_000_000L).toInt())).append(" in private storage\n")
        models.sortedBy { it.name }.forEach { weight ->
            val v = verifications[weight.id]
            val status = when {
                v == null -> "untested"
                v.verdict == Verdict.PASS -> "verified ${formatTps(v.decodeTps)} tok/s at ${v.context} tokens"
                else -> v.verdict.name.lowercase(Locale.US)
            }
            sb.append("  - ").append(weight.name).append(" (")
                .append(formatMb((weight.bytes / 1_000_000L).toInt())).append(") · ").append(status).append("\n")
        }
        sb.append("chats: ").append(chats).append(" · notes: ").append(notes)
            .append(" · screen privacy: ").append(if (screenPrivacy) "on" else "off").append("\n")
        sb.append("vault: ").append(vaultDocuments).append(" docs · ").append(vaultChunks)
            .append(" passages · BM25+ lexical retrieval\n")
        sb.append("engine license: llama.cpp (MIT) · app has no internet permission\n")
        return sb.toString().trimEnd() + "\n"
    }
}
