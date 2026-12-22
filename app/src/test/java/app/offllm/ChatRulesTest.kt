package app.offllm

import org.junit.Assert.*
import org.junit.Test

class ChatRulesTest {
    @Test fun rejectsIncompleteOrWrongHeader() {
        assertTrue(ChatRules.supportedHeader("GGUF".encodeToByteArray()))
        assertFalse(ChatRules.supportedHeader("GGU".encodeToByteArray()))
        assertFalse(ChatRules.supportedHeader("GGML".encodeToByteArray()))
    }
    @Test fun invalidContextFallsBackTo2k() {
        assertEquals(2048, ChatRules.contextSize(0))
        assertEquals(4096, ChatRules.contextSize(4096))
        assertEquals(8192, ChatRules.contextSize(8192))
        assertEquals(16384, ChatRules.contextSize(16384))
        assertEquals(2048, ChatRules.contextSize(32768))
    }
    @Test fun separatesReasoningFromTheAnswer() {
        val visible = ChatRules.display("\u003cthink\u003eDo the addition.\u003c/think\u003e 4")
        assertEquals("4", visible.answer)
        assertEquals("Do the addition.", visible.reasoning)
        assertFalse(visible.reasoningOpen)
        assertTrue(ChatRules.display("\u003cthink\u003eWorking").reasoningOpen)
        assertEquals("normal answer", ChatRules.display("normal answer").answer)
    }
    @Test fun promptDropsUnansweredOldTurnsAndKeepsNewPrompt() {
        val input = listOf(Entry("user","old"),Entry("user","kept"),
            Entry("assistant","answer"),Entry("user","abandoned"))
        val result = ChatRules.promptFor(input,"next")
        assertEquals(listOf("system","user","assistant","user"),result.map{it.role})
        assertEquals(listOf("kept","answer","next"),result.drop(1).map{it.text})
    }
    @Test fun promptUsesTheSelectedPersonaSystemPrompt() {
        val input = listOf(Entry("user", "q1"), Entry("assistant", "a1"))
        val result = ChatRules.promptFor(input, "q2", "You are Forge.")
        assertEquals("system", result.first().role)
        assertEquals("You are Forge.", result.first().text)
        assertEquals(listOf("q1", "a1", "q2"), result.drop(1).map { it.text })
    }
    @Test fun blankSystemPromptFallsBackToDefault() {
        assertEquals(ChatRules.DEFAULT_SYSTEM, ChatRules.promptFor(emptyList(), "hi", "   ").first().text)
        assertEquals(ChatRules.DEFAULT_SYSTEM, ChatRules.promptFor(emptyList(), "hi").first().text)
    }
    @Test fun promptIgnoresDanglingAndBlankTurns() {
        val input = listOf(
            Entry("user", "q1"), Entry("assistant", "a1"),
            Entry("user", "dangling"), Entry("assistant", "   "), Entry("user", "q2"),
        )
        val result = ChatRules.promptFor(input, "next")
        assertEquals(listOf("system", "user", "assistant", "user"), result.map { it.role })
        assertEquals(listOf("q1", "a1", "next"), result.drop(1).map { it.text })
    }
    @Test fun titleShortensAndCollapsesWhitespace() {
        assertEquals("New chat", ChatRules.titleFor("   "))
        assertEquals("hello world", ChatRules.titleFor(" hello\n  world "))
        val title = ChatRules.titleFor("a".repeat(60))
        assertEquals(41, title.length)
        assertTrue(title.endsWith("…"))
    }
    @Test fun snippetPrefersTheAnswerThenReasoning() {
        assertEquals(
            "The final answer is 4.",
            ChatRules.snippet(listOf(Entry("assistant", "\u003cthink\u003eThinking step by step.\u003c/think\u003eThe final answer is 4."))),
        )
        assertEquals(
            "Still thinking",
            ChatRules.snippet(listOf(Entry("assistant", "\u003cthink\u003eStill thinking"))),
        )
        assertEquals("hello", ChatRules.snippet(listOf(Entry("user", "hello"))))
        assertEquals("", ChatRules.snippet(emptyList()))
    }
    @Test fun resolveFileNameFallsBackToLastPathSegmentAndDefault() {
        assertEquals("report.pdf", ChatRules.resolveFileName("report.pdf", "/tmp/ignored.txt", "document.txt"))
        assertEquals("vault-test.pdf", ChatRules.resolveFileName(null, "/data/user/0/app.offllm/files/vault-test.pdf", "document.txt"))
        assertEquals("SmolLM2-360M-Instruct-Q4_K_M.gguf", ChatRules.resolveFileName("   ", "primary:Download/SmolLM2-360M-Instruct-Q4_K_M.gguf", "Imported model.gguf"))
        assertEquals("document.txt", ChatRules.resolveFileName(null, null, "document.txt"))
        assertEquals("a b.pdf", ChatRules.resolveFileName("a\tb\n.pdf".replace("\n", ""), null, "document.txt"))
    }
    @Test fun fastModeAppendsNoThinkOnlyForQwen3() {
        assertEquals("Check page 1 /no_think", ChatRules.applyFastMode("Check page 1", true, "Qwen3-1.7B-Q4_K_M.gguf", "qwen3"))
        assertEquals("Check page 1 /no_think", ChatRules.applyFastMode("Check page 1", true, "custom.gguf", "qwen3"))
        assertEquals("Check page 1", ChatRules.applyFastMode("Check page 1", false, "Qwen3-1.7B-Q4_K_M.gguf", "qwen3"))
        assertEquals("Check page 1 /no_think", ChatRules.applyFastMode("Check page 1 /no_think", true, "Qwen3-1.7B-Q4_K_M.gguf", "qwen3"))
        assertEquals("Check page 1 /think", ChatRules.applyFastMode("Check page 1 /think", true, "Qwen3-1.7B-Q4_K_M.gguf", "qwen3"))
        assertEquals("Check page 1", ChatRules.applyFastMode("Check page 1", true, "SmolLM2-360M-Instruct-Q4_K_M.gguf", "llama"))
    }
    @Test fun skipVaultRefusalsPreventsChatPoisoning() {
        val history = listOf(
            Entry("user", "hi"),
            Entry("assistant", "No matching evidence in the selected vault collection. No model answer was generated."),
            Entry("user", "2+2?"),
            Entry("assistant", "4"),
        )
        val clean = ChatRules.promptFor(history, "hello", skipVaultRefusals = true)
        assertEquals(listOf("system", "user", "assistant", "user"), clean.map { it.role })
        assertEquals(listOf("2+2?", "4", "hello"), clean.drop(1).map { it.text })
    }
}
