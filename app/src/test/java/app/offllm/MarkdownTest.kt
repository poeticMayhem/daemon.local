package app.offllm

import org.junit.Assert.*
import org.junit.Test

class MarkdownTest {
    @Test fun parsesHeadingsCodeListsQuotesAndRules() {
        val source = """
            # Title

            Hello **world**.

            - one
            - two

            1. first
            2. second

            > quoted line

            ```kotlin
            val x = 1
            ```

            ---
        """.trimIndent()
        val blocks = Markdown.parse(source)
        assertEquals(7, blocks.size)
        assertEquals(MdBlock.Heading(1, "Title"), blocks[0])
        assertEquals(MdBlock.Paragraph("Hello **world**."), blocks[1])
        assertEquals(MdBlock.ListBlock(false, listOf("one", "two")), blocks[2])
        assertEquals(MdBlock.ListBlock(true, listOf("first", "second")), blocks[3])
        assertEquals(MdBlock.Quote("quoted line"), blocks[4])
        assertEquals(MdBlock.Code("kotlin", "val x = 1"), blocks[5])
        assertEquals(MdBlock.Rule, blocks[6])
    }
    @Test fun unclosedFenceBecomesCodeToTheEnd() {
        val blocks = Markdown.parse("Before\n```\ncode line")
        assertEquals(2, blocks.size)
        assertEquals(MdBlock.Paragraph("Before"), blocks[0])
        assertEquals(MdBlock.Code("", "code line"), blocks[1])
    }
    @Test fun joinsParagraphAndQuoteLines() {
        val blocks = Markdown.parse("line one\nline two\n\n> a\n> b")
        assertEquals(MdBlock.Paragraph("line one\nline two"), blocks[0])
        assertEquals(MdBlock.Quote("a\nb"), blocks[1])
    }
    @Test fun plainFlattensBlocks() {
        val text = Markdown.plain("# Hi\n\n- a\n- b\n\n> q\n\n```\ncode\n```")
        assertEquals("Hi\n• a\n• b\nq\ncode", text)
    }
    @Test fun inlineStylingIsLeftIntactForTheRenderer() {
        val blocks = Markdown.parse("Use `code` and **bold**.")
        assertEquals(MdBlock.Paragraph("Use `code` and **bold**."), blocks.single())
    }
    @Test fun emptySourceHasNoBlocks() {
        assertTrue(Markdown.parse("").isEmpty())
        assertTrue(Markdown.parse("   \n\n").isEmpty())
    }
}
