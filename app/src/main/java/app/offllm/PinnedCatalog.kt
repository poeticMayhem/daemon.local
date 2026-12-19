package app.offllm

import java.security.MessageDigest

/**
 * Curated starter weights with pinned sizes, SHA-256 digests and licenses.
 * Entries and metadata are ported from Blorple's `gguf_starter_catalog.dart`
 * (MIT, Copyright (c) 2026 Prashant C), read from the Hugging Face Hub API on
 * 2026-11-26. See THIRD_PARTY_NOTICES.md. No weights are bundled in the APK.
 */
data class PinnedCompanion(
    val filename: String,
    val sizeBytes: Long,
    val sha256: String,
)

data class PinnedModel(
    val id: String,
    val name: String,
    val repo: String,
    val filename: String,
    val sizeBytes: Long,
    val sha256: String,
    val license: String,
    val description: String,
    val featured: Boolean = false,
    val verifiedOnDevice: Boolean = false,
    val liteEligible: Boolean = false,
    val companion: PinnedCompanion? = null,
) {
    val downloadUrl: String get() = "https://huggingface.co/$repo/resolve/main/$filename"
    val repoUrl: String get() = "https://huggingface.co/$repo"
    val totalBytes: Long get() = sizeBytes + (companion?.sizeBytes ?: 0L)
    val companionUrl: String? get() = companion?.let { "https://huggingface.co/$repo/resolve/main/${it.filename}" }
    val isVision: Boolean get() = companion != null
    val quant: String? get() = ModelCatalog.quantOf(filename)
}

enum class HashStatus(val label: String) {
    VERIFIED("SHA-256 verified"),
    MISMATCH("SHA-256 mismatch"),
    UNHASHED("SHA-256 not recorded"),
    UNPINNED("No pinned hash"),
}

object PinnedCatalog {
    val all: List<PinnedModel> = listOf(
        PinnedModel(
            id = "smolvlm-500m-instruct-q8_0",
            name = "SmolVLM 500M (images)",
            repo = "ggml-org/SmolVLM-500M-Instruct-GGUF",
            filename = "SmolVLM-500M-Instruct-Q8_0.gguf",
            sizeBytes = 436_806_912L,
            sha256 = "9d4612de6a42214499e301494a3ecc2be0abdd9de44e663bda63f1152fad1bf4",
            license = "Apache-2.0",
            description = "Reads photos and screenshots: describe, extract text, answer questions. Small.",
            companion = PinnedCompanion(
                filename = "mmproj-SmolVLM-500M-Instruct-Q8_0.gguf",
                sizeBytes = 108_783_360L,
                sha256 = "d1eb8b6b23979205fdf63703ed10f788131a3f812c7b1f72e0119d5d81295150",
            ),
        ),
        PinnedModel(
            id = "minicpm-v-4_7-1b-q4_k_m",
            name = "MiniCPM-V 4.7 1B (images)",
            repo = "openbmb/MiniCPM-V-4.7-1B-gguf",
            filename = "MiniCPM-V-4_7-1B-Q4_K_M.gguf",
            sizeBytes = 672_003_680L,
            sha256 = "f18f594747e5317ab490cff9c06339c9cfb89acbe2f02ebc48a4e167bc23576d",
            license = "Apache-2.0",
            description = "Reads photos, screenshots, and documents with stronger vision. Needs 4 GB or more.",
            companion = PinnedCompanion(
                filename = "mmproj-model-f16.gguf",
                sizeBytes = 1_110_117_984L,
                sha256 = "fb9cc047a3cdad5317fd8433a4aeda2d22f00f02ca4bd93b34ad84165b25a900",
            ),
        ),
        PinnedModel(
            id = "smollm2-360m-instruct-q4_k_m",
            name = "SmolLM2 360M Instruct",
            repo = "unsloth/SmolLM2-360M-Instruct-GGUF",
            filename = "SmolLM2-360M-Instruct-Q4_K_M.gguf",
            sizeBytes = 270_590_560L,
            sha256 = "16c7f1667fea34bacad196a57b548effcb37614db4ab5677a20c8c7b823b9e63",
            license = "Apache-2.0",
            description = "Tiny and quick. For phones with about 2 GB of RAM.",
            liteEligible = true,
        ),
        PinnedModel(
            id = "qwen3-0.6b-q4_k_m",
            name = "Qwen3 0.6B",
            repo = "unsloth/Qwen3-0.6B-GGUF",
            filename = "Qwen3-0.6B-Q4_K_M.gguf",
            sizeBytes = 396_705_472L,
            sha256 = "ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a",
            license = "Apache-2.0",
            description = "Small and fast with good multilingual chat. A good first model.",
            featured = true,
            verifiedOnDevice = true,
            liteEligible = true,
        ),
        PinnedModel(
            id = "gemma-3-1b-it-q4_k_m",
            name = "Gemma 3 1B",
            repo = "unsloth/gemma-3-1b-it-GGUF",
            filename = "gemma-3-1b-it-Q4_K_M.gguf",
            sizeBytes = 806_058_272L,
            sha256 = "8270790f3ab69fdfe860b7b64008d9a19986d8df7e407bb018184caa08798ebd",
            license = "Gemma Terms of Use",
            description = "Balanced writing and answers for phones with 4 GB or more.",
            featured = true,
            liteEligible = true,
        ),
        PinnedModel(
            id = "llama-3.2-1b-instruct-q4_k_m",
            name = "Llama 3.2 1B Instruct",
            repo = "unsloth/Llama-3.2-1B-Instruct-GGUF",
            filename = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            sizeBytes = 807_694_368L,
            sha256 = "3f5a22426976ab26cfe84dba63c1d08391717abb1af893e10f1b2968d862dcc1",
            license = "Llama 3.2 Community License",
            description = "Reliable general chat in a small size.",
            liteEligible = true,
        ),
        PinnedModel(
            id = "qwen3-1.7b-q4_k_m",
            name = "Qwen3 1.7B",
            repo = "unsloth/Qwen3-1.7B-GGUF",
            filename = "Qwen3-1.7B-Q4_K_M.gguf",
            sizeBytes = 1_107_409_472L,
            sha256 = "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897",
            license = "Apache-2.0",
            description = "A clear step up in reasoning. Best for 6 GB phones.",
            featured = true,
        ),
        PinnedModel(
            id = "llama-3.2-3b-instruct-q4_k_m",
            name = "Llama 3.2 3B Instruct",
            repo = "unsloth/Llama-3.2-3B-Instruct-GGUF",
            filename = "Llama-3.2-3B-Instruct-Q4_K_M.gguf",
            sizeBytes = 2_019_377_600L,
            sha256 = "6c99cc00ae910f6a532a80022cb4bc1939094527a089c29294b841c0bd87f74d",
            license = "Llama 3.2 Community License",
            description = "Stronger answers and summaries. Wants 6 GB of RAM or more.",
        ),
        PinnedModel(
            id = "qwen3-4b-q4_k_m",
            name = "Qwen3 4B",
            repo = "unsloth/Qwen3-4B-GGUF",
            filename = "Qwen3-4B-Q4_K_M.gguf",
            sizeBytes = 2_497_281_312L,
            sha256 = "f6f851777709861056efcdad3af01da38b31223a3ba26e61a4f8bf3a2195813a",
            license = "Apache-2.0",
            description = "The most capable pick here. Wants 8 GB of RAM or more.",
            featured = true,
        ),
        PinnedModel(
            id = "phi-4-mini-instruct-q4_k_m",
            name = "Phi-4 mini Instruct",
            repo = "unsloth/Phi-4-mini-instruct-GGUF",
            filename = "Phi-4-mini-instruct-Q4_K_M.gguf",
            sizeBytes = 2_491_874_272L,
            sha256 = "88c00229914083cd112853aab84ed51b87bdf6b9ce42f532d8c85c7c63b1730a",
            license = "MIT",
            description = "Strong at reasoning and maths. Wants 8 GB of RAM or more.",
        ),
        PinnedModel(
            id = "gemma-3-4b-it-q4_k_m",
            name = "Gemma 3 4B",
            repo = "unsloth/gemma-3-4b-it-GGUF",
            filename = "gemma-3-4b-it-Q4_K_M.gguf",
            sizeBytes = 2_489_894_016L,
            sha256 = "04a43a22e8d2003deda5acc262f68ec1005fa76c735a9962a8c77042a74a7d19",
            license = "Gemma Terms of Use",
            description = "High quality writing. Runs as text only here. 8 GB or more.",
        ),
    )

    val ordered: List<PinnedModel>
        get() = all.sortedWith(compareByDescending<PinnedModel> { it.featured }.thenBy { it.sizeBytes })

    fun byFilename(name: String): PinnedModel? = all.firstOrNull { it.filename.equals(name, ignoreCase = true) }

    fun byId(id: String): PinnedModel? = all.firstOrNull { it.id == id }

    fun hashStatus(filename: String, sha256: String): HashStatus {
        val pin = byFilename(filename) ?: return HashStatus.UNPINNED
        if (sha256.isBlank()) return HashStatus.UNHASHED
        return if (pin.sha256.equals(sha256, ignoreCase = true)) HashStatus.VERIFIED else HashStatus.MISMATCH
    }

    fun hashStatus(weight: Weight): HashStatus = hashStatus(weight.name, weight.sha256)

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
