package app.offllm

sealed interface MdBlock {
    data class Paragraph(val text: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Code(val language: String, val code: String) : MdBlock
    data class ListBlock(val ordered: Boolean, val items: List<String>) : MdBlock
    data class Quote(val text: String) : MdBlock
    data object Rule : MdBlock
}

object Markdown {
    private val heading = Regex("^(#{1,4})\\s+(.*)$")
    private val bullet = Regex("^[-*+]\\s+(.*)$")
    private val numbered = Regex("^\\d+[.)]\\s+(.*)$")

    fun parse(source: String): List<MdBlock> {
        val lines = source.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        val out = mutableListOf<MdBlock>()
        val para = StringBuilder()
        val quote = StringBuilder()

        fun flushPara() {
            if (para.isNotBlank()) {
                out.add(MdBlock.Paragraph(para.toString().trim()))
                para.clear()
            }
        }

        fun flushQuote() {
            if (quote.isNotBlank()) {
                out.add(MdBlock.Quote(quote.toString().trim()))
                quote.clear()
            }
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                flushPara(); flushQuote()
                val fence = trimmed.take(3)
                val lang = trimmed.removePrefix(fence).trim()
                val body = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith(fence)) {
                    if (body.isNotEmpty()) body.append('\n')
                    body.append(lines[i])
                    i++
                }
                out.add(MdBlock.Code(lang, body.toString()))
                i++
                continue
            }
            if (trimmed.isEmpty()) {
                flushPara(); flushQuote(); i++; continue
            }
            if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
                flushPara(); flushQuote(); out.add(MdBlock.Rule); i++; continue
            }
            val h = heading.find(trimmed)
            if (h != null) {
                flushPara(); flushQuote()
                out.add(MdBlock.Heading(h.groupValues[1].length, h.groupValues[2].trim()))
                i++
                continue
            }
            if (trimmed.startsWith(">")) {
                flushPara()
                val content = trimmed.removePrefix(">").trimStart()
                if (quote.isNotEmpty()) quote.append('\n')
                quote.append(content)
                i++
                continue
            }
            val b = bullet.find(trimmed)
            val n = numbered.find(trimmed)
            if (b != null || n != null) {
                flushPara(); flushQuote()
                val ordered = n != null
                val pattern = if (ordered) numbered else bullet
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val item = pattern.find(lines[i].trim()) ?: break
                    items.add(item.groupValues[1])
                    i++
                }
                out.add(MdBlock.ListBlock(ordered, items))
                continue
            }
            flushQuote()
            if (para.isNotEmpty()) para.append('\n')
            para.append(trimmed)
            i++
        }
        flushPara(); flushQuote()
        return out
    }

    fun plain(source: String): String = parse(source).joinToString("\n") { block ->
        when (block) {
            is MdBlock.Paragraph -> block.text
            is MdBlock.Heading -> block.text
            is MdBlock.Code -> block.code
            is MdBlock.ListBlock -> block.items.joinToString("\n") { "• $it" }
            is MdBlock.Quote -> block.text
            MdBlock.Rule -> ""
        }
    }
}
