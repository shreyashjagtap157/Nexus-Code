package com.example.core.tools

/**
 * Pure-Kotlin Markdown block parser for the zero-dependency native Compose preview pane.
 */
sealed class MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock()
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock()
    data class BulletItem(val text: String, val indent: Int = 0) : MarkdownBlock()
    data class NumberedItem(val number: String, val text: String) : MarkdownBlock()
    data class CheckboxItem(val checked: Boolean, val text: String) : MarkdownBlock()
    data class Blockquote(val text: String) : MarkdownBlock()
    data object HorizontalRule : MarkdownBlock()
    data class Paragraph(val text: String) : MarkdownBlock()
}

object MarkdownParser {
    private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")
    private val checkboxRegex = Regex("^\\s*[-*]\\s+\\[([ xX])]\\s+(.*)$")
    private val bulletRegex = Regex("^(\\s*)[-*+]\\s+(.*)$")
    private val numberedRegex = Regex("^\\s*(\\d+)[.)]\\s+(.*)$")
    private val hrRegex = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")

    fun parse(markdown: String): List<MarkdownBlock> {
        val lines = markdown.replace("\r\n", "\n").lines()
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0
        val paragraphBuf = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraphBuf.isNotEmpty()) {
                blocks.add(MarkdownBlock.Paragraph(paragraphBuf.joinToString(" ")))
                paragraphBuf.clear()
            }
        }

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.startsWith("```")) {
                flushParagraph()
                val lang = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                blocks.add(MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n")))
                i++
                continue
            }

            if (trimmed.isEmpty()) {
                flushParagraph()
                i++
                continue
            }

            if (hrRegex.matches(trimmed)) {
                flushParagraph()
                blocks.add(MarkdownBlock.HorizontalRule)
                i++
                continue
            }

            headingRegex.matchEntire(trimmed)?.let { m ->
                flushParagraph()
                blocks.add(MarkdownBlock.Heading(m.groupValues[1].length, m.groupValues[2].trim()))
                i++
                continue
            }

            if (trimmed.startsWith(">")) {
                flushParagraph()
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines.add(lines[i].trim().removePrefix(">").trimStart())
                    i++
                }
                blocks.add(MarkdownBlock.Blockquote(quoteLines.joinToString("\n")))
                continue
            }

            checkboxRegex.matchEntire(line)?.let { m ->
                flushParagraph()
                val checked = m.groupValues[1].equals("x", ignoreCase = true)
                blocks.add(MarkdownBlock.CheckboxItem(checked, m.groupValues[2].trim()))
                i++
                continue
            }

            bulletRegex.matchEntire(line)?.let { m ->
                flushParagraph()
                val indent = m.groupValues[1].length / 2
                blocks.add(MarkdownBlock.BulletItem(m.groupValues[2].trim(), indent))
                i++
                continue
            }

            numberedRegex.matchEntire(line)?.let { m ->
                flushParagraph()
                blocks.add(MarkdownBlock.NumberedItem(m.groupValues[1], m.groupValues[2].trim()))
                i++
                continue
            }

            paragraphBuf.add(trimmed)
            i++
        }
        flushParagraph()
        return blocks
    }
}
