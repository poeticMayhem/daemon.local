package app.offllm

import org.junit.Assert.*
import org.junit.Test

class CloudAndSlashTest {
    @Test fun cloudConfigEnforcesHttpsOnlyAndReadiness() {
        assertNull(CloudConfig("http://api.openai.com/v1", "k", "m").normalizedEndpoint())
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            CloudConfig("https://api.openai.com/v1/", "k", "m").normalizedEndpoint(),
        )
        assertEquals(
            "https://example.com/v1/chat/completions",
            CloudConfig("https://example.com/v1/chat/completions", "k", "m").normalizedEndpoint(),
        )
        assertFalse(CloudConfig("https://api.openai.com/v1", "", "m").isReady)
        assertFalse(CloudConfig("https://api.openai.com/v1", "k", "").isReady)
        assertTrue(CloudConfig("https://api.openai.com/v1", "k", "m").isReady)
    }

    @Test fun parseSseLineExtractsDeltaAndIgnoresDone() {
        assertNull(CloudClient.parseSseLine("data: [DONE]"))
        assertNull(CloudClient.parseSseLine(": keepalive"))
        assertEquals(
            "Hello ",
            CloudClient.parseSseLine("""data: {"choices":[{"delta":{"content":"Hello "}}]}"""),
        )
        assertEquals(
            "world",
            CloudClient.parseSseLine("""data: {"choices":[{"message":{"content":"world"}}]}"""),
        )
        assertEquals(
            "hi \"you\"\nnext",
            CloudClient.parseSseLine("""data: {"choices":[{"delta":{"content":"hi \"you\"\nnext"}}]}"""),
        )
        assertNull(
            CloudClient.parseSseLine("""data: {"choices":[{"delta":{"role":"assistant","tool_calls":[{"function":{"name":"f"}}]}}],"meta":{"content":"nope"}}"""),
        )
        assertEquals(
            "A\\uZZZ",
            CloudClient.parseSseLine("""data: {"choices":[{"delta":{"content":"\u0041\uZZZ"}}]}"""),
        )
    }

    @Test fun verifiedDownloaderRejectsBlankOrInvalidSha256() {
        val dummy = java.io.File("/tmp/daemon-unused-dl.bin")
        val cancel = java.util.concurrent.atomic.AtomicBoolean(false)
        assertThrows(java.io.IOException::class.java) {
            VerifiedDownloader.download("https://example.com/a.bin", dummy, "", cancel) { _, _ -> }
        }
        assertThrows(java.io.IOException::class.java) {
            VerifiedDownloader.download("https://example.com/a.bin", dummy, "abc123", cancel) { _, _ -> }
        }
        assertThrows(java.io.IOException::class.java) {
            VerifiedDownloader.download("http://example.com/a.bin", dummy, "0".repeat(64), cancel) { _, _ -> }
        }
    }

    @Test fun slashCommandsParseUtilitiesAndRouteOverrides() {
        assertEquals(SlashCommand.Calc("(40+2)*2"), SlashCommands.parse("/calc (40+2)*2"))
        assertEquals(SlashCommand.JsonFmt("""{"a":1}"""), SlashCommands.parse("""/json {"a":1}"""))
        assertEquals(SlashCommand.Stats("one two"), SlashCommands.parse("/stats one two"))
        assertEquals(SlashCommand.Search("lease notice"), SlashCommands.parse("/search lease notice"))
        assertEquals(SlashCommand.ForceOnline("latest news"), SlashCommands.parse("/online latest news"))
        assertEquals(SlashCommand.ForceLocal("hi"), SlashCommands.parse("/local hi"))
        assertNull(SlashCommands.parse("/unknown foo"))
        assertNull(SlashCommands.parse("/calc"))
        assertNull(SlashCommands.parse("normal message"))
    }
}
