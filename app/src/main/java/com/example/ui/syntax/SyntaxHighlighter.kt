package com.example.ui.syntax

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

object SyntaxHighlighter {

    enum class Language(val displayName: String) {
        KOTLIN("Kotlin"),
        JAVA("Java"),
        JAVASCRIPT("JavaScript"),
        TYPESCRIPT("TypeScript"),
        PYTHON("Python"),
        JSON("JSON"),
        XML("XML"),
        YAML("YAML"),
        MARKDOWN("Markdown"),
        GO("Go"),
        RUST("Rust"),
        C("C"),
        CPP("C++"),
        PLAIN("Plain Text")
    }

    fun detectLanguage(path: String): Language {
        val ext = path.substringAfterLast('.', "").lowercase()
        val name = path.substringAfterLast('/').lowercase()
        return when {
            ext == "kt" || ext == "kts" -> Language.KOTLIN
            ext == "java" -> Language.JAVA
            ext == "js" || ext == "mjs" || ext == "cjs" || ext == "jsx" -> Language.JAVASCRIPT
            ext == "ts" || ext == "tsx" -> Language.TYPESCRIPT
            ext == "py" -> Language.PYTHON
            ext == "json" || ext == "jsonc" -> Language.JSON
            ext == "xml" || ext == "svg" || ext == "html" || ext == "htm" || ext == "gradle" -> Language.XML
            ext == "yaml" || ext == "yml" -> Language.YAML
            ext == "md" || ext == "markdown" -> Language.MARKDOWN
            ext == "go" -> Language.GO
            ext == "rs" -> Language.RUST
            ext == "c" || ext == "h" -> Language.C
            ext == "cpp" || ext == "cc" || ext == "cxx" || ext == "hpp" -> Language.CPP
            name == "dockerfile" || name == "makefile" || name == ".gitignore" -> Language.PLAIN
            else -> Language.PLAIN
        }
    }

    private data class Palette(
        val keyword: Color,
        val string: Color,
        val comment: Color,
        val number: Color,
        val type: Color,
        val key: Color,
        val punctuation: Color
    )

    private val darkPalette = Palette(
        keyword = Color(0xFF38BDF8),
        string = Color(0xFF86EFAC),
        comment = Color(0xFF64748B),
        number = Color(0xFFFBBF24),
        type = Color(0xFFC084FC),
        key = Color(0xFF67E8F9),
        punctuation = Color(0xFF94A3B8)
    )

    private val lightPalette = Palette(
        keyword = Color(0xFF0369A1),
        string = Color(0xFF15803D),
        comment = Color(0xFF64748B),
        number = Color(0xFFB45309),
        type = Color(0xFF7E22CE),
        key = Color(0xFF0E7490),
        punctuation = Color(0xFF475569)
    )

    private val cStyleKeywords = setOf(
        "fun", "val", "var", "class", "interface", "object", "enum", "sealed", "data",
        "override", "private", "public", "protected", "internal", "suspend", "inline",
        "return", "if", "else", "when", "for", "while", "do", "break", "continue",
        "try", "catch", "finally", "throw", "import", "package", "new", "static",
        "final", "void", "extends", "implements", "throws", "const", "let", "function",
        "export", "async", "await", "from", "default", "switch", "case", "type",
        "struct", "impl", "trait", "fn", "pub", "mut", "match", "use", "mod",
        "func", "defer", "go", "chan", "select", "range", "sizeof", "typedef",
        "namespace", "template", "auto", "virtual", "nullptr", "true", "false", "null", "this", "super", "in", "is", "as"
    )

    private val pythonKeywords = setOf(
        "def", "class", "import", "from", "return", "if", "elif", "else", "for", "while",
        "try", "except", "finally", "with", "as", "pass", "break", "continue", "lambda",
        "yield", "async", "await", "True", "False", "None", "and", "or", "not", "in", "is"
    )

    fun highlight(code: String, language: Language, isDark: Boolean): AnnotatedString {
        if (code.length > 40_000 || language == Language.PLAIN) {
            return AnnotatedString(code)
        }
        val p = if (isDark) darkPalette else lightPalette
        return buildAnnotatedString {
            append(code)
            when (language) {
                Language.JSON -> highlightJson(code, p)
                Language.XML -> highlightXml(code, p)
                Language.YAML -> highlightYaml(code, p)
                Language.MARKDOWN -> highlightMarkdown(code, p)
                Language.PYTHON -> highlightGeneric(code, p, pythonKeywords, hashComments = true)
                else -> highlightGeneric(code, p, cStyleKeywords, hashComments = false)
            }
        }
    }

    private fun AnnotatedString.Builder.highlightGeneric(
        code: String,
        p: Palette,
        keywords: Set<String>,
        hashComments: Boolean
    ) {
        val commentPattern = if (hashComments) {
            Regex("#[^\\n]*")
        } else {
            Regex("//[^\\n]*|/\\*[\\s\\S]*?\\*/")
        }
        val stringRegex = Regex("\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*'")
        val numberRegex = Regex("\\b\\d+(\\.\\d+)?[fFLuU]?\\b")
        val wordRegex = Regex("\\b[A-Za-z_][A-Za-z0-9_]*\\b")
        val annotationRegex = Regex("@[A-Za-z_][A-Za-z0-9_]*")

        annotationRegex.findAll(code).forEach {
            addStyle(SpanStyle(color = p.number), it.range.first, it.range.last + 1)
        }
        numberRegex.findAll(code).forEach {
            addStyle(SpanStyle(color = p.number), it.range.first, it.range.last + 1)
        }
        wordRegex.findAll(code).forEach { m ->
            val w = m.value
            if (w in keywords) {
                addStyle(SpanStyle(color = p.keyword, fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
            } else if (w.first().isUpperCase() && w.length > 1) {
                addStyle(SpanStyle(color = p.type), m.range.first, m.range.last + 1)
            }
        }
        stringRegex.findAll(code).forEach {
            addStyle(SpanStyle(color = p.string), it.range.first, it.range.last + 1)
        }
        commentPattern.findAll(code).forEach {
            addStyle(SpanStyle(color = p.comment), it.range.first, it.range.last + 1)
        }
    }

    private fun AnnotatedString.Builder.highlightJson(code: String, p: Palette) {
        Regex("\\b(true|false|null)\\b").findAll(code).forEach {
            addStyle(SpanStyle(color = p.keyword), it.range.first, it.range.last + 1)
        }
        Regex("-?\\b\\d+(\\.\\d+)?([eE][+-]?\\d+)?\\b").findAll(code).forEach {
            addStyle(SpanStyle(color = p.number), it.range.first, it.range.last + 1)
        }
        Regex("\"([^\"\\\\]|\\\\.)*\"").findAll(code).forEach {
            addStyle(SpanStyle(color = p.string), it.range.first, it.range.last + 1)
        }
        Regex("\"([^\"\\\\]|\\\\.)*\"\\s*:").findAll(code).forEach {
            addStyle(SpanStyle(color = p.key, fontWeight = FontWeight.Medium), it.range.first, it.range.last)
        }
    }

    private fun AnnotatedString.Builder.highlightXml(code: String, p: Palette) {
        Regex("</?[A-Za-z_][A-Za-z0-9_:.-]*|/?>").findAll(code).forEach {
            addStyle(SpanStyle(color = p.keyword), it.range.first, it.range.last + 1)
        }
        Regex("\\b[A-Za-z_:][A-Za-z0-9_:.-]*(?=\\s*=)").findAll(code).forEach {
            addStyle(SpanStyle(color = p.key), it.range.first, it.range.last + 1)
        }
        Regex("\"[^\"]*\"").findAll(code).forEach {
            addStyle(SpanStyle(color = p.string), it.range.first, it.range.last + 1)
        }
        Regex("<!--[\\s\\S]*?-->").findAll(code).forEach {
            addStyle(SpanStyle(color = p.comment), it.range.first, it.range.last + 1)
        }
    }

    private fun AnnotatedString.Builder.highlightYaml(code: String, p: Palette) {
        Regex("(?m)^\\s*[A-Za-z0-9_.-]+(?=:)").findAll(code).forEach {
            addStyle(SpanStyle(color = p.key, fontWeight = FontWeight.Medium), it.range.first, it.range.last + 1)
        }
        Regex("\\b(true|false|null|yes|no)\\b", RegexOption.IGNORE_CASE).findAll(code).forEach {
            addStyle(SpanStyle(color = p.keyword), it.range.first, it.range.last + 1)
        }
        Regex("\"[^\"]*\"|'[^']*'").findAll(code).forEach {
            addStyle(SpanStyle(color = p.string), it.range.first, it.range.last + 1)
        }
        Regex("#[^\\n]*").findAll(code).forEach {
            addStyle(SpanStyle(color = p.comment), it.range.first, it.range.last + 1)
        }
    }

    private fun AnnotatedString.Builder.highlightMarkdown(code: String, p: Palette) {
        Regex("(?m)^#{1,6} .*$").findAll(code).forEach {
            addStyle(SpanStyle(color = p.keyword, fontWeight = FontWeight.Bold), it.range.first, it.range.last + 1)
        }
        Regex("`[^`\\n]+`").findAll(code).forEach {
            addStyle(SpanStyle(color = p.key), it.range.first, it.range.last + 1)
        }
        Regex("(?m)^\\s*[-*+] ").findAll(code).forEach {
            addStyle(SpanStyle(color = p.number, fontWeight = FontWeight.Bold), it.range.first, it.range.last + 1)
        }
        Regex("\\*\\*[^*]+\\*\\*").findAll(code).forEach {
            addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = p.type), it.range.first, it.range.last + 1)
        }
    }
}
