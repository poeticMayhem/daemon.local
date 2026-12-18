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
        val visible = ChatRules.display("<think>Do the addition.</think> 4")
        assertEquals("4", visible.answer)
        assertEquals("Do the addition.", visible.reasoning)
        assertFalse(visible.reasoningOpen)
        assertTrue(ChatRules.display("<think>Working").reasoningOpen)
        assertEquals("normal answer", ChatRules.display("normal answer").answer)
    }
    @Test fun promptDropsUnansweredOldTurnsAndKeepsNewPrompt() {
        val input = listOf(Entry("user","old"),Entry("user","kept"),
            Entry("assistant","answer"),Entry("user","abandoned"))
        val result = ChatRules.promptFor(input,"next")
        assertEquals(listOf("system","user","assistant","user"),result.map{it.role})
        assertEquals(listOf("kept","answer","next"),result.drop(1).map{it.text})
    }
}
