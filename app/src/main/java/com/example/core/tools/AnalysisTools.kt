package com.example.core.tools

import com.example.core.model.JsonUtils
import com.example.ui.syntax.SyntaxHighlighter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

object SyntaxValidator {
    data class ValidationResult(val valid: Boolean, val message: String)

    fun validateByExtension(path: String, content: String): ValidationResult? {
        return when (SyntaxHighlighter.detectLanguage(path)) {
            SyntaxHighlighter.Language.JSON -> validateJson(content)
            SyntaxHighlighter.Language.XML -> validateXml(content)
            SyntaxHighlighter.Language.YAML -> validateYaml(content)
            else -> null
        }
    }

    fun validateJson(content: String): ValidationResult = runCatching {
        JsonUtils.json.parseToJsonElement(content)
        ValidationResult(true, "Valid JSON.")
    }.getOrElse { e ->
        ValidationResult(false, "Invalid JSON: ${e.message?.take(240)}")
    }

    fun validateXml(content: String): ValidationResult = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") }
            isXIncludeAware = false
            isExpandEntityReferences = false
        }
        factory.newDocumentBuilder().parse(InputSource(StringReader(content)))
        ValidationResult(true, "Valid XML.")
    }.getOrElse { e ->
        ValidationResult(false, "Invalid XML: ${e.message?.take(240)}")
    }

    fun validateYaml(content: String): ValidationResult {
        val lines = content.replace("\r\n", "\n").split("\n")
        val issues = mutableListOf<String>()
        lines.forEachIndexed { idx, line ->
            if (line.contains("\t") && line.trimStart().isNotEmpty() && line.startsWith("\t")) {
                issues.add("Line ${idx + 1}: tab indentation is invalid in YAML.")
            }
            val trimmed = line.trim()
            if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && !trimmed.startsWith("-") &&
                trimmed != "---" && trimmed != "..." && !trimmed.contains(":") &&
                !trimmed.startsWith("|") && !trimmed.startsWith(">") &&
                idx > 0 && lines[idx - 1].trimStart().length >= line.length - line.trimStart().length
            ) {
                // Likely missing colon on a top-level mapping key
                if (trimmed.split(" ").size == 1 && !trimmed.startsWith("\"") && !trimmed.startsWith("'")) {
                    issues.add("Line ${idx + 1}: unexpected bare token '$trimmed'.")
                }
            }
        }
        return if (issues.isEmpty()) ValidationResult(true, "YAML passed basic structure checks (heuristic).")
        else ValidationResult(false, issues.take(5).joinToString("\n"))
    }
}

object CodeFormatter {
    data class FormatResult(
        val formatted: Boolean,
        val content: String,
        val message: String
    )

    private val prettyJson = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun format(path: String, content: String): FormatResult {
        return when (val lang = SyntaxHighlighter.detectLanguage(path)) {
            SyntaxHighlighter.Language.JSON -> runCatching {
                val el: JsonElement = JsonUtils.json.parseToJsonElement(content)
                FormatResult(true, prettyJson.encodeToString(JsonElement.serializer(), el) + "\n", "Formatted JSON.")
            }.getOrElse { FormatResult(false, content, "Cannot format invalid JSON: ${it.message}") }

            SyntaxHighlighter.Language.XML -> runCatching {
                FormatResult(true, formatXmlSimple(content), "Formatted XML.")
            }.getOrElse { FormatResult(false, content, "Cannot format invalid XML: ${it.message}") }

            SyntaxHighlighter.Language.MARKDOWN -> {
                val formatted = content
                    .replace("\r\n", "\n")
                    .lines()
                    .joinToString("\n") { it.trimEnd() }
                    .replace(Regex("\n{3,}"), "\n\n")
                    .trimEnd() + "\n"
                FormatResult(true, formatted, "Normalized Markdown spacing and trailing whitespace.")
            }

            else -> {
                val cmd = recommendedFormatter(lang, path)
                FormatResult(false, content, "Built-in formatting is only available for JSON, XML, and Markdown. Suggested command: $cmd")
            }
        }
    }

    private fun recommendedFormatter(lang: SyntaxHighlighter.Language, path: String): String = when (lang) {
        SyntaxHighlighter.Language.KOTLIN -> "ktfmt $path"
        SyntaxHighlighter.Language.JAVA -> "google-java-format -i $path"
        SyntaxHighlighter.Language.JAVASCRIPT, SyntaxHighlighter.Language.TYPESCRIPT, SyntaxHighlighter.Language.YAML -> "prettier --write $path"
        SyntaxHighlighter.Language.PYTHON -> "ruff format $path"
        SyntaxHighlighter.Language.GO -> "gofmt -w $path"
        SyntaxHighlighter.Language.RUST -> "rustfmt $path"
        SyntaxHighlighter.Language.C, SyntaxHighlighter.Language.CPP -> "clang-format -i $path"
        else -> "No standard formatter registered for ${lang.displayName}"
    }

    private fun formatXmlSimple(xml: String): String {
        val compact = xml.trim().replace(Regex(">\\s+<"), "><")
        val tokens = Regex("(<[^>]+>|[^<]+)").findAll(compact).map { it.value }.toList()
        var indent = 0
        return buildString {
            tokens.forEach { token ->
                when {
                    token.startsWith("</") -> {
                        indent = (indent - 1).coerceAtLeast(0)
                        append("  ".repeat(indent)).appendLine(token)
                    }
                    token.startsWith("<?") || token.startsWith("<!") || token.endsWith("/>") -> {
                        append("  ".repeat(indent)).appendLine(token)
                    }
                    token.startsWith("<") -> {
                        append("  ".repeat(indent)).appendLine(token)
                        indent++
                    }
                    else -> {
                        val t = token.trim()
                        if (t.isNotEmpty()) append("  ".repeat(indent)).appendLine(t)
                    }
                }
            }
        }.trimEnd() + "\n"
    }
}

object SymbolSearchEngine {
    data class SymbolMatch(
        val path: String,
        val line: Int,
        val kind: String,
        val name: String,
        val snippet: String
    )

    private val patterns = listOf(
        "function" to Regex("^\\s*(?:(?:public|private|protected|internal|suspend|inline|export|async|static|pub)\\s+)*(?:fun|func|def|fn|function)\\s+([A-Za-z_][A-Za-z0-9_]*)"),
        "class" to Regex("^\\s*(?:(?:public|private|protected|internal|data|sealed|abstract|open|export|pub)\\s+)*(?:class|interface|object|struct|trait|enum)\\s+([A-Za-z_][A-Za-z0-9_]*)"),
        "type" to Regex("^\\s*(?:export\\s+)?type\\s+([A-Za-z_][A-Za-z0-9_]*)"),
        "method" to Regex("^\\s*(?:public|private|protected|static|final|virtual)\\s+[A-Za-z0-9_<>\\[\\],?]+\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*\\(")
    )

    fun extract(relativePath: String, content: String, nameFilter: String, kindFilter: String): List<SymbolMatch> {
        val out = mutableListOf<SymbolMatch>()
        val nf = nameFilter.trim().lowercase()
        val kf = kindFilter.trim().lowercase()
        content.lineSequence().forEachIndexed { idx, line ->
            for ((kind, regex) in patterns) {
                if (kf.isNotEmpty() && kf != "all" && kind != kf) continue
                val m = regex.find(line) ?: continue
                val name = m.groupValues[1]
                if (nf.isEmpty() || name.lowercase().contains(nf)) {
                    out.add(SymbolMatch(relativePath, idx + 1, kind, name, line.trim().take(120)))
                    break
                }
            }
        }
        return out
    }
}
