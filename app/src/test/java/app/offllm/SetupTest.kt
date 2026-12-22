package app.offllm

import org.junit.Assert.*
import org.junit.Test

class SetupTest {
    private val id2b = "11111111-1111-1111-1111-111111111111"
    private val id4b = "22222222-2222-2222-2222-222222222222"
    private val idTiny = "33333333-3333-3333-3333-333333333333"
    private val w2b = Weight(id2b, "Qwen3.5-2B-Q4_K_M.gguf", 1_360_000_000L)
    private val w4b = Weight(id4b, "Qwen3.5-4B-Q4_K_M.gguf", 2_600_000_000L)
    private val wTiny = Weight(idTiny, "SmolLM2-135M-Instruct-Q4_K_M.gguf", 107_000_000L)

    private fun neo(
        availRamMb: Int = 4100,
        freeStorageMb: Int = 58_000,
        features: Set<String> = setOf("asimd", "asimddp", "asimdhp", "i8mm", "bf16"),
        packaged: List<String> = listOf(Engines.ANDROID_ARM64_V82),
    ) = DeviceProfile(
        platform = "android", abis = listOf("arm64-v8a", "armeabi-v7a", "armeabi"), cores = 8,
        cpuFeatures = features, totalRamMb = 7680, availRamMb = availRamMb, totalStorageMb = 61_000,
        freeStorageMb = freeStorageMb, gpuApi = "GLES 3.2 / Vulkan", deviceLabel = "Vivo I2202",
        osLabel = "Android 14 (API 34)", packagedEngines = packaged,
    )

    private fun pass(weightId: String, context: Int, tps: Float = 7.2f, availAfter: Int = 2300, tokens: Int = 40) = VerificationResult(
        weightId = weightId, context = context, loadMs = 1200, firstTokenMs = 600, decodeTps = tps, tokens = tokens,
        promptTokens = 36, availBeforeMb = 4100, availAfterMb = availAfter, success = true, correct = true,
        message = Advisor.messageFor(true, false, tokens, tps, 600, 1200, 4100, availAfter, false, true, null),
        testedAt = 1000, weightBytes = 1_000L,
    )

    private fun slow(weightId: String, context: Int, tps: Float = 0.8f) = VerificationResult(
        weightId = weightId, context = context, loadMs = 3000, firstTokenMs = 2500, decodeTps = tps, tokens = 20,
        promptTokens = 36, availBeforeMb = 4100, availAfterMb = 2300, success = true, correct = true,
        message = Advisor.messageFor(true, false, 20, tps, 2500, 3000, 4100, 2300, false, true, null),
        testedAt = 2000, weightBytes = 1_000L,
    )

    @Test fun armv82WithDotprodSelectsPackagedEngine() {
        val sel = Engines.resolve(neo())
        assertTrue(sel.usable)
        assertTrue(sel.installed)
        assertEquals(Engines.ANDROID_ARM64_V82, sel.engine?.id)
        assertTrue(sel.reason.contains("supported"))
    }

    @Test fun oldArm64WithoutDotprodNeedsBaselineBuild() {
        val sel = Engines.resolve(neo(features = setOf("asimd", "fp16", "asimdhp")))
        assertFalse(sel.usable)
        assertEquals(Engines.ANDROID_ARM64_BASE, sel.engine?.id)
        assertFalse(sel.installed)
        assertTrue(sel.reason.contains("asimddp"))
        assertTrue(sel.reason.contains(Engines.ANDROID_ARM64_BASE))
    }

    @Test fun unreadableCpuFeaturesNeverAssumeSupport() {
        val withLib = Engines.resolve(neo(features = emptySet()))
        assertFalse(withLib.usable)
        assertTrue(withLib.installed)
        assertEquals(Engines.ANDROID_ARM64_V82, withLib.engine?.id)
        assertTrue(withLib.reason.contains("could not be confirmed"))

        val withoutLib = Engines.resolve(neo(features = emptySet(), packaged = emptyList()))
        assertFalse(withoutLib.usable)
        assertFalse(withoutLib.installed)
        assertTrue(withoutLib.reason.contains("could not be confirmed") || withoutLib.reason.contains("baseline"))
    }

    @Test fun x86EmulatorIsNotServedByArmOnlyApk() {
        val profile = neo().copy(abis = listOf("x86_64", "x86"))
        val sel = Engines.resolve(profile)
        assertFalse(sel.usable)
        assertFalse(sel.installed)
        assertEquals(Engines.ANDROID_X86_64, sel.engine?.id)
        assertTrue(sel.reason.contains(Engines.ANDROID_X86_64))
        val plan = Advisor.recommend(profile)
        assertFalse(plan.canRunModels)
        assertNull(plan.recommended)
        assertTrue(plan.candidates.all { it.fit is Fit.Blocked })
        assertTrue(plan.summary.startsWith("No compatible engine"))
    }

    @Test fun otherPlatformsUseTheSameCatalogAndPolicy() {
        val web = DeviceProfile(
            platform = "web", cores = 8, totalRamMb = 8000, availRamMb = 4000, freeStorageMb = 20_000,
            webGpu = true, packagedEngines = listOf(Engines.WEB_GPU),
        )
        val webSel = Engines.resolve(web)
        assertTrue(webSel.usable)
        assertEquals(Engines.WEB_GPU, webSel.engine?.id)
        assertTrue(Advisor.recommend(web).canRunModels)

        val webNoGpu = web.copy(webGpu = false, packagedEngines = listOf(Engines.WEB_WASM))
        assertEquals(Engines.WEB_WASM, Engines.resolve(webNoGpu).engine?.id)
        assertTrue(Engines.resolve(webNoGpu).usable)

        val webMissing = web.copy(webGpu = true, packagedEngines = emptyList())
        assertFalse(Engines.resolve(webMissing).usable)

        val ios = DeviceProfile(
            platform = "ios", abis = listOf("arm64"), cores = 6, totalRamMb = 6000, availRamMb = 3200,
            freeStorageMb = 30_000, packagedEngines = listOf(Engines.IOS_METAL),
        )
        assertEquals(Engines.IOS_METAL, Engines.resolve(ios).engine?.id)
        assertTrue(Engines.resolve(ios).usable)
        assertFalse(Engines.resolve(ios.copy(packagedEngines = emptyList())).usable)
    }

    @Test fun parsesParameterCountsFromFileNames() {
        assertEquals(2.0f, ModelCatalog.parseParamsB("Qwen3.5-2B-Q4_K_M.gguf")!!, 0.0001f)
        assertEquals(0.135f, ModelCatalog.parseParamsB("SmolLM2-135M-Instruct-Q4_K_M.gguf")!!, 0.0001f)
        assertEquals(4.0f, ModelCatalog.parseParamsB("Qwen3.5-4B-Q4_K_M.gguf")!!, 0.0001f)
        assertEquals(1.0f, ModelCatalog.parseParamsB("Llama-3.2-1B-Instruct-Q8_0.gguf")!!, 0.0001f)
        assertEquals(2.0f, ModelCatalog.parseParamsB("gemma-2-2b-it-Q4_K_M.gguf")!!, 0.0001f)
        assertEquals(1.5f, ModelCatalog.parseParamsB("Qwen2.5-Coder-1.5B-Instruct-Q4_K_M.gguf")!!, 0.0001f)
        assertNull(ModelCatalog.parseParamsB("Q4_K_M.gguf"))
        assertNull(ModelCatalog.parseParamsB("model.gguf"))
    }

    @Test fun matchesCatalogByParamsThenByFileSize() {
        assertEquals("qwen3.5-2b", ModelCatalog.match(w2b)?.id)
        assertEquals("smollm2-135m", ModelCatalog.match(wTiny)?.id)
        assertEquals("qwen3.5-4b", ModelCatalog.match(w4b)?.id)
        assertEquals("qwen3.5-4b", ModelCatalog.match(Weight("x", "mystery.gguf", 2_520_000_000L))?.id)
        assertNull(ModelCatalog.match(Weight("x", "mystery.gguf", 500_000_000L)))
        assertEquals("2B", ModelCatalog.balanced.paramsLabel)
        assertEquals("135M", ModelCatalog.tiny.paramsLabel)
        assertEquals("4B", ModelCatalog.heavy.paramsLabel)
    }

    @Test fun suggestsContextFromAvailableRam() {
        val sel = Engines.resolve(neo())
        assertEquals(4096, Advisor.suggestContext(neo(availRamMb = 4100), sel, ModelCatalog.balanced))
        assertEquals(4096, Advisor.suggestContext(neo(availRamMb = 4100), sel, ModelCatalog.tiny))
        assertEquals(2048, Advisor.suggestContext(neo(availRamMb = 4100), sel, ModelCatalog.heavy))
        assertEquals(2048, Advisor.suggestContext(neo(availRamMb = 2500), sel, ModelCatalog.balanced))
        assertEquals(1024, Advisor.suggestContext(neo(availRamMb = 2500), sel, ModelCatalog.heavy))
        assertEquals(2048, Advisor.suggestContext(neo(availRamMb = 1500), sel, ModelCatalog.tiny))
        assertEquals(1024, Advisor.suggestContext(neo(availRamMb = 1500), sel, ModelCatalog.balanced))
        assertEquals(2048, Advisor.suggestContext(neo(availRamMb = 0), sel, ModelCatalog.balanced))
    }

    @Test fun fitBlocksOnEngineMemoryOrStorage() {
        val sel = Engines.resolve(neo())
        val ok = Advisor.fit(neo(availRamMb = 4100), sel, ModelCatalog.balanced, 4096)
        assertTrue(ok is Fit.Fits)
        assertEquals(1826, (ok as Fit.Fits).peakMb)
        assertFalse(ok.tight)

        val tight = Advisor.fit(neo(availRamMb = 2100), sel, ModelCatalog.balanced, 2048)
        assertTrue(tight is Fit.Fits)
        assertTrue((tight as Fit.Fits).tight)

        val lowRam = Advisor.fit(neo(availRamMb = 1600), sel, ModelCatalog.balanced, 1024)
        assertTrue(lowRam is Fit.Blocked)
        assertEquals("Memory", (lowRam as Fit.Blocked).reason)

        val lowStorage = Advisor.fit(neo(freeStorageMb = 1200), sel, ModelCatalog.balanced, 2048)
        assertTrue(lowStorage is Fit.Blocked)
        assertEquals("Storage", (lowStorage as Fit.Blocked).reason)

        val noEngine = Engines.resolve(neo(features = setOf("asimd")))
        val no = Advisor.fit(neo(features = setOf("asimd")), noEngine, ModelCatalog.balanced, 2048)
        assertTrue(no is Fit.Blocked)
        assertEquals("No engine", (no as Fit.Blocked).reason)

        val heavyEdge = Advisor.fit(neo(availRamMb = 3000), sel, ModelCatalog.heavy, 1024)
        assertTrue(heavyEdge is Fit.Blocked)
        val heavyOk = Advisor.fit(neo(availRamMb = 3200), sel, ModelCatalog.heavy, 1024)
        assertTrue(heavyOk is Fit.Fits)
        assertTrue((heavyOk as Fit.Fits).tight)
    }

    @Test fun verdictClassifiesOutcomesAndMessages() {
        assertEquals(Verdict.PASS, pass(id2b, 4096).verdict)
        assertEquals(Verdict.SLOW, pass(id2b, 4096, tps = 1.4f).verdict)
        val lateFirst = pass(id2b, 4096).copy(firstTokenMs = 20_000)
        assertEquals(Verdict.SLOW, lateFirst.verdict)
        assertEquals(Verdict.SLOW, pass(id2b, 4096).copy(timedOut = true).verdict)

        val tight = pass(id2b, 4096, availAfter = 150, tokens = 20)
        assertEquals(Verdict.UNSTABLE, tight.verdict)
        val flagged = pass(id2b, 4096).copy(lowMemory = true)
        assertEquals(Verdict.UNSTABLE, flagged.verdict)
        val oomText = pass(id2b, 4096).copy(success = false, tokens = 0, message = "Not enough memory for this context. Try 1024 tokens or a smaller model.")
        assertEquals(Verdict.UNSTABLE, oomText.verdict)

        val noTemplate = pass(id2b, 4096).copy(success = false, tokens = 0, message = "This GGUF has no chat template.")
        assertEquals(Verdict.FAILED, noTemplate.verdict)
        val empty = pass(id2b, 4096).copy(tokens = 0)
        assertEquals(Verdict.FAILED, empty.verdict)

        val passText = Advisor.messageFor(true, false, 40, 7.2f, 600, 1200, 4100, 2300, false, true, null)
        assertTrue(passText.contains("7.2 tok/s"))
        assertTrue(passText.contains("sanity check ok"))
        val slowText = Advisor.messageFor(true, false, 20, 0.8f, 600, 1200, 4100, 2300, false, true, null)
        assertTrue(slowText.contains("slowly"))
        val timeoutText = Advisor.messageFor(false, true, 3, 0f, 0, 1200, 4100, 2300, false, false, null)
        assertTrue(timeoutText.contains("Stopped after"))
        val tightText = Advisor.messageFor(false, false, 0, 0f, 0, 0, 4100, 120, false, false, "Not enough memory for this context.")
        assertTrue(tightText.startsWith("Memory was too tight"))
        val failedText = Advisor.messageFor(false, false, 0, 0f, 0, 0, 4100, 2300, false, false, "This GGUF has no chat template.")
        assertEquals("This GGUF has no chat template.", failedText)
    }

    @Test fun recommendsTwoBByDefaultAndFourBOnlyWhenVerified() {
        val plan = Advisor.recommend(neo())
        assertTrue(plan.canRunModels)
        assertEquals("qwen3.5-2b", plan.recommended?.candidate?.id)
        assertNull(plan.recommended?.verdict)
        assertEquals("UNTESTED", plan.recommended?.status)
        assertEquals(4096, plan.recommended?.context)
        assertTrue(plan.summary.startsWith("Suggested: Qwen3.5 2B"))
        assertTrue(plan.summary.contains("not yet verified"))
        val heavy = plan.candidates.first { it.candidate.id == "qwen3.5-4b" }
        assertFalse(heavy.recommended)
        assertTrue(heavy.fit is Fit.Fits)
        assertEquals(2048, heavy.context)

        val unverified = Advisor.recommend(neo(), listOf(w2b, w4b), emptyMap())
        assertEquals("qwen3.5-2b", unverified.recommended?.candidate?.id)
        assertEquals(w2b, unverified.recommended?.weight)
        val heavyAdvice = unverified.candidates.first { it.candidate.id == "qwen3.5-4b" }
        assertEquals("UNTESTED", heavyAdvice.status)
        assertEquals(w4b, heavyAdvice.weight)
        assertEquals("qwen3.5-2b", ModelCatalog.match(unverified.recommended!!.weight!!)?.id)

        val heavyPass = Advisor.recommend(neo(), listOf(w2b, w4b), mapOf(id4b to pass(id4b, 2048)))
        assertEquals("qwen3.5-4b", heavyPass.recommended?.candidate?.id)
        assertTrue(heavyPass.recommended!!.recommended)
        assertEquals("VERIFIED", heavyPass.recommended?.status)
        assertTrue(heavyPass.summary.startsWith("Verified on this phone: Qwen3.5 4B"))
        assertEquals(2048, heavyPass.recommended?.context)

        val heavySlow = Advisor.recommend(neo(), listOf(w2b, w4b), mapOf(id4b to slow(id4b, 2048)))
        assertEquals("qwen3.5-2b", heavySlow.recommended?.candidate?.id)
        assertEquals("SLOW", heavySlow.candidates.first { it.candidate.id == "qwen3.5-4b" }.status)
        assertTrue(heavySlow.warnings.any { it.startsWith("Qwen3.5 4B:") })
    }

    @Test fun demotesToTinyWhenTwoBFailsOrRunsSlowly() {
        val twoSlow = Advisor.recommend(neo(), listOf(w2b, wTiny), mapOf(id2b to slow(id2b, 4096)))
        assertEquals("smollm2-135m", twoSlow.recommended?.candidate?.id)
        assertTrue(twoSlow.canRunModels)
        assertTrue(twoSlow.summary.startsWith("Suggested: SmolLM2 135M Instruct"))
        assertTrue(twoSlow.warnings.any { it.startsWith("Qwen3.5 2B:") })

        val twoFailed = Advisor.recommend(
            neo(), listOf(w2b, wTiny),
            mapOf(id2b to pass(id2b, 4096).copy(success = false, tokens = 0, message = "This GGUF has no chat template.")),
        )
        assertEquals("smollm2-135m", twoFailed.recommended?.candidate?.id)
        assertEquals("FAILED", twoFailed.candidates.first { it.candidate.id == "qwen3.5-2b" }.status)

        val allSlow = Advisor.recommend(neo(), listOf(w2b, wTiny), mapOf(id2b to slow(id2b, 4096), idTiny to slow(idTiny, 1024)))
        assertNull(allSlow.recommended)
        assertFalse(allSlow.canRunModels)
        assertTrue(allSlow.summary.startsWith("No model fits"))
        assertTrue(allSlow.warnings.any { it.contains("No catalog model fits") })
    }

    @Test fun machineWithNoFeaturesGetsNoModelRecommendation() {
        val profile = neo(features = setOf("asimd"))
        val plan = Advisor.recommend(profile)
        assertFalse(plan.engine.usable)
        assertFalse(plan.canRunModels)
        assertNull(plan.recommended)
        assertTrue(plan.candidates.all { it.fit is Fit.Blocked && it.status == "BLOCKED" })
        assertTrue(plan.summary.contains("chats, notes, search, and export still work"))
        assertTrue(plan.warnings.isNotEmpty())
    }

    @Test fun exportWritesMarkdownAndStripsHiddenReasoning() {
        val chat = Chat(
            "44444444-4444-4444-4444-444444444444", "What is 2 + 2?", listOf(
                Entry("user", "What is 2 + 2?"),
                Entry("assistant", "\u003cthink\u003esecret chain of thought\u003c/think\u003e 4"),
                Entry("user", "And times 3?"),
                Entry("assistant", "12"),
            ), pinned = true, updatedAt = 5000L,
        )
        val md = ChatExport.chatMarkdown(chat, Personas.byId("daemon"), 1_700_000_000_000L)
        assertTrue(md.startsWith("# What is 2 + 2?"))
        assertTrue(md.contains("## You"))
        assertTrue(md.contains("What is 2 + 2?"))
        assertTrue(md.contains("## Dæmon"))
        assertTrue(md.contains("\n4\n"))
        assertTrue(md.contains("12"))
        assertFalse(md.contains("secret chain of thought"))
        assertFalse(md.contains("think"))

        val notes = listOf(
            Note("55555555-5555-5555-5555-555555555555", "Buy milk\nand eggs", 2000L),
            Note("66666666-6666-6666-6666-666666666666", "Call the bank", 3000L),
        )
        val notesMd = ChatExport.notesMarkdown(notes, 1_700_000_000_000L)
        assertTrue(notesMd.startsWith("# Dæmon.Local notes"))
        assertTrue(notesMd.contains("Call the bank"))
        assertTrue(notesMd.contains("Buy milk\nand eggs"))
        assertTrue(notesMd.indexOf("Call the bank") < notesMd.indexOf("Buy milk"))
        assertTrue(ChatExport.notesMarkdown(emptyList()).contains("No notes yet."))

        val backup = ChatExport.allMarkdown(listOf(chat), notes, Personas.byId("forge"), 1_700_000_000_000L)
        assertTrue(backup.contains("## Chats (1)"))
        assertTrue(backup.contains("## Notes (2)"))
        assertTrue(backup.contains("What is 2 + 2?"))
        assertTrue(backup.contains("Call the bank"))
        assertFalse(backup.contains("secret chain of thought"))

        val name = ChatExport.fileName("What is 2 + 2?", 1_700_000_000_000L)
        assertTrue(name, Regex("daemon-local-what-is-2-2-\\d{8}-\\d{4}\\.md").matches(name))
        assertEquals("chat", ChatExport.slug("???"))
        assertTrue(ChatExport.notesFileName(1_700_000_000_000L).matches(Regex("daemon-local-notes-\\d{8}-\\d{4}\\.md")))
        assertTrue(ChatExport.backupFileName(1_700_000_000_000L).matches(Regex("daemon-local-backup-\\d{8}-\\d{4}\\.md")))
    }

    @Test fun summaryLinesDescribeTheReadingsNotThePhoneName() {
        val profile = neo()
        val cpu = Advisor.cpuSummary(profile)
        assertTrue(cpu.contains("arm64-v8a"))
        assertTrue(cpu.contains("8 cores"))
        assertTrue(cpu.contains("asimddp"))
        assertFalse(cpu.contains("iQOO"))
        assertFalse(cpu.contains("Vivo"))
        val mem = Advisor.memorySummary(profile)
        assertTrue(mem.contains("4.1 GB free of 7.7 GB"))
        assertTrue(mem.contains("58.0 GB free"))
        assertTrue(Advisor.memorySummary(profile.copy(availRamMb = 0, totalRamMb = 0)).contains("unknown"))
    }

    @Test fun readsQuantizationAndRejectsSplitFiles() {
        assertEquals("Q4_K_M", ModelCatalog.quantOf("Qwen3.5-2B-Q4_K_M.gguf"))
        assertEquals("Q8_0", ModelCatalog.quantOf("SmolLM2-135M-Instruct-Q8_0.gguf"))
        assertEquals("IQ3_XS", ModelCatalog.quantOf("Llama-3.2-1B-Instruct-IQ3_XS.gguf"))
        assertEquals("BF16", ModelCatalog.quantOf("model-BF16.gguf"))
        assertEquals("F16", ModelCatalog.quantOf("model-f16.gguf"))
        assertEquals("Q4_0", ModelCatalog.quantOf("model-Q4_0.gguf"))
        assertEquals("Q4", ModelCatalog.quantOf("Qwen3.5-4B-Q4.gguf"))
        assertNull(ModelCatalog.quantOf("mystery.gguf"))

        assertTrue(ModelCatalog.isSplitGguf("Qwen3.5-4B-Q4_K_M-00001-of-00002.gguf"))
        assertTrue(ModelCatalog.isSplitGguf("model-00003-of-00012.gguf"))
        assertTrue(ModelCatalog.isSplitGguf("model_00001-of-00002.gguf"))
        assertFalse(ModelCatalog.isSplitGguf("Qwen3.5-2B-Q4_K_M.gguf"))
        assertFalse(ModelCatalog.isSplitGguf("model.gguf"))
    }

    @Test fun thermalAndBatteryReadingsWarnWithoutBlockingModels() {
        val hot = neo().copy(thermalStatus = "severe", batteryPercent = 9, charging = false)
        val hotPlan = Advisor.recommend(hot)
        assertTrue(hotPlan.warnings.any { it.contains("thermally throttled") })
        assertTrue(hotPlan.warnings.any { it.contains("Battery is low") })
        assertNotNull(hotPlan.recommended)
        assertEquals("thermal severe · battery 9%", Advisor.powerSummary(hot))

        val charging = hot.copy(charging = true)
        assertFalse(Advisor.recommend(charging).warnings.any { it.contains("Battery is low") })
        assertTrue(Advisor.powerSummary(charging).endsWith("· charging"))

        val cool = neo().copy(thermalStatus = "nominal", batteryPercent = 80, charging = false)
        val coolPlan = Advisor.recommend(cool)
        assertFalse(coolPlan.warnings.any { it.contains("thermally throttled") || it.contains("Battery is low") })
        assertEquals("thermal nominal · battery 80%", Advisor.powerSummary(cool))

        val warm = hot.copy(thermalStatus = "moderate", batteryPercent = 40)
        assertFalse(Advisor.recommend(warm).warnings.any { it.contains("thermally throttled") })
        assertEquals("thermal unknown · battery unknown", Advisor.powerSummary(neo()))
    }

    @Test fun diagnosticsCoverDevicePlanModelsAndPrivacy() {
        val plan = Advisor.recommend(neo(), listOf(w2b, wTiny), emptyMap())
        val report = Diagnostics.report(
            "0.4.0", neo(), plan, 2, 3, listOf(w2b, wTiny),
            mapOf(id2b to pass(id2b, 4096)), true, 1_700_000_000_000L,
        )
        assertTrue(report.startsWith("Dæmon.Local 0.4.0 diagnostics"))
        assertTrue(report.contains("generated 2023-11-"))
        assertTrue(report.contains("device: Vivo I2202"))
        assertTrue(report.contains("engine: android-arm64-v8.2 · usable · packaged"))
        assertTrue(report.contains("plan: Suggested: Qwen3.5 2B"))
        assertTrue(report.contains("models: 2 · 1.5 GB"))
        assertTrue(report.contains("Qwen3.5-2B-Q4_K_M.gguf (1.4 GB) · verified 7.2 tok/s at 4096 tokens"))
        assertTrue(report.contains("SmolLM2-135M-Instruct-Q4_K_M.gguf (107 MB) · untested"))
        assertTrue(report.contains("chats: 2 · notes: 3 · screen privacy: on"))
        assertTrue(report.contains("offline by default, HTTPS only"))

        val empty = Diagnostics.report(
            "0.4.0", neo().copy(deviceLabel = "", thermalStatus = "", batteryPercent = -1, charging = false),
            Advisor.recommend(neo().copy(abis = listOf("x86_64"))), 0, 0, emptyList(), emptyMap(), false,
            1_700_000_000_000L,
        )
        assertTrue(empty.contains("device: unknown"))
        assertTrue(empty.contains("engine: android-x86_64 · not usable · not packaged"))
        assertTrue(empty.contains("models: 0 · 0 MB"))
        assertTrue(empty.contains("chats: 0 · notes: 0 · screen privacy: off"))
    }

    @Test fun baselineIsUsableOnCapableAndUnknownFeatureArmPhones() {
        val installed = listOf(Engines.ANDROID_ARM64_BASE)
        assertEquals(Engines.ANDROID_ARM64_BASE, Engines.resolve(neo(packaged = installed)).engine?.id)
        assertTrue(Engines.resolve(neo(packaged = installed)).usable)
        assertTrue(Engines.resolve(neo(packaged = installed, features = emptySet())).usable)
        assertTrue(Engines.resolve(neo(packaged = installed).copy(abis = listOf("x86_64"), packagedEngines = listOf(Engines.ANDROID_X86_64))).usable)
    }

    @Test fun verifierNeedsExactSanityAnswer() {
        assertTrue(Advisor.countingAnswerCorrect((1..15).joinToString(", ")))
        assertFalse(Advisor.countingAnswerCorrect("42"))
        assertFalse(Advisor.countingAnswerCorrect((1..14).joinToString(",")))
        assertEquals(Verdict.FAILED, pass(id2b, 2048).copy(correct = false).verdict)
    }

    @Test fun executionGateChecksActualMemoryAndResidentContext() {
        val low = neo(availRamMb = 250)
        assertNotNull(Advisor.executionBlock(low, Engines.resolve(low), wTiny, 1024))
        val ample = neo()
        assertNull(Advisor.executionBlock(ample, Engines.resolve(ample), wTiny, 1024))
        assertNotNull(Advisor.executionBlock(ample, Engines.resolve(ample), w4b.copy(bytes = 12_000_000_000L), 2048))
        assertNotNull(Advisor.executionBlock(low, Engines.resolve(low), wTiny, 1024, resident = true))
    }
}
