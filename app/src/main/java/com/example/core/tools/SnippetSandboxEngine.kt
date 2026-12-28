package com.example.core.tools

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.Locale

enum class ReplLanguage(
    val id: String,
    val label: String,
    val snippetLang: String,
    val runtimeBinary: String? = null,
    val fileExt: String,
    val isBuiltIn: Boolean = true
) {
    EXPR("expr", "Expr / Kotlin", "kotlin", null, "kt", true),
    JSON("json", "JSON Query", "json", null, "json", true),
    REGEX("regex", "Regex Lab", "regex", null, "txt", true),
    MARKDOWN("markdown", "Markdown", "markdown", null, "md", true),
    PYTHON("python", "Python 3", "python", "python3", "py", false),
    JAVASCRIPT("javascript", "Node JS", "javascript", "node", "js", false),
    SHELL("shell", "Shell (sh)", "sh", "sh", "sh", false);

    companion object {
        fun fromFilePath(path: String?): ReplLanguage {
            val ext = path?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
            return when (ext) {
                "json", "geojson" -> JSON
                "md", "markdown" -> MARKDOWN
                "py" -> PYTHON
                "js", "mjs", "cjs" -> JAVASCRIPT
                "sh", "bash" -> SHELL
                else -> EXPR
            }
        }
    }
}

data class ReplTemplate(
    val label: String,
    val language: ReplLanguage,
    val code: String
)

data class ReplExecutionResult(
    val language: ReplLanguage,
    val input: String,
    val output: String,
    val stdout: List<String> = emptyList(),
    val error: String? = null,
    val durationMs: Long = 0L,
    val engineBadge: String = "Sandbox",
    val markdownPreview: String? = null,
    val truncated: Boolean = false
)

/**
 * Multi-language sandboxed snippet REPL & evaluation engine.
 * - Built-in pure-Kotlin engines (Expr, JSON Query, Regex Lab, Markdown) always work offline with zero DCL.
 * - Device runtime engines (Python, Node JS, Shell) run strictly through CommandRunner's whitelist
 *   inside an ephemeral auto-cleaned sandbox folder.
 */
object SnippetSandboxEngine {

    private val prettyJson = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val compactJson = Json { prettyPrint = false; ignoreUnknownKeys = true }

    val templates: List<ReplTemplate> = listOf(
        ReplTemplate(
            "Math & Stats",
            ReplLanguage.EXPR,
            "val scores = [88, 94, 76, 99, 85]\nprintln(\"Count:\", len(scores))\nprintln(\"Avg:\", avg(scores))\nmax(scores) - min(scores)"
        ),
        ReplTemplate(
            "Strings & Logic",
            ReplLanguage.EXPR,
            "val name = \"anvil code\"\nif (name.contains(\"anvil\")) name.uppercase().replace(\" \", \"_\") else \"other\""
        ),
        ReplTemplate(
            "JSON Path",
            ReplLanguage.JSON,
            "$.items[*].name"
        ),
        ReplTemplate(
            "JSON Stats",
            ReplLanguage.JSON,
            "stats"
        ),
        ReplTemplate(
            "Email Regex",
            ReplLanguage.REGEX,
            "pattern: [a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}\nflags: i\ntext: Contact dev@anvil.local or ops@example.org for builds."
        ),
        ReplTemplate(
            "Markdown Card",
            ReplLanguage.MARKDOWN,
            "# Prototype Notes\n- Fast **offline** sandbox\n- `zero` dynamic loading\n> Try switching languages above!"
        ),
        ReplTemplate(
            "Hello Python",
            ReplLanguage.PYTHON,
            "nums = [1, 2, 3, 4, 5]\nprint('squares:', [n*n for n in nums])"
        ),
        ReplTemplate(
            "Hello Node",
            ReplLanguage.JAVASCRIPT,
            "const items = ['a', 'b', 'c'];\nconsole.log(items.map(s => s.toUpperCase()).join('-'));"
        ),
        ReplTemplate(
            "Shell Echo",
            ReplLanguage.SHELL,
            "echo \"Anvil sandbox on $(uname -s)\""
        )
    )

    fun defaultCodeFor(language: ReplLanguage): String =
        templates.firstOrNull { it.language == language }?.code.orEmpty()

    fun evaluateBuiltIn(
        language: ReplLanguage,
        input: String,
        exprInterpreter: ExprInterpreter,
        openFileContent: String? = null,
        openFileName: String? = null
    ): ReplExecutionResult {
        val startNs = System.nanoTime()
        return when (language) {
            ReplLanguage.EXPR -> {
                val ctx = mutableMapOf<String, Any?>()
                if (openFileContent != null) {
                    val trimmedLines = openFileContent.lines()
                    ctx["\$lineCount"] = trimmedLines.size
                    ctx["\$charCount"] = openFileContent.length
                    ctx["\$fileName"] = openFileName.orEmpty()
                }
                val res = exprInterpreter.evaluate(input, ctx)
                val ms = (System.nanoTime() - startNs) / 1_000_000L
                ReplExecutionResult(
                    language = language,
                    input = input,
                    output = res.formattedValue,
                    stdout = res.stdout,
                    error = res.error,
                    durationMs = ms,
                    engineBadge = "Built-in • ${res.stepsUsed} steps"
                )
            }
            ReplLanguage.JSON -> evaluateJsonQuery(input, openFileContent, startNs)
            ReplLanguage.REGEX -> evaluateRegexLab(input, openFileContent, startNs)
            ReplLanguage.MARKDOWN -> evaluateMarkdown(input, startNs)
            else -> ReplExecutionResult(
                language = language,
                input = input,
                output = "",
                error = "${language.label} requires an allowed device runtime binary.",
                durationMs = 0L,
                engineBadge = "Device Runtime"
            )
        }
    }

    suspend fun evaluateDeviceRuntime(
        language: ReplLanguage,
        code: String,
        sandboxBaseDir: File,
        allowedCommands: Set<String>,
        timeoutSeconds: Int = 10
    ): ReplExecutionResult {
        val startNs = System.nanoTime()
        val bin = language.runtimeBinary
            ?: return ReplExecutionResult(language, code, "", error = "No runtime binary mapped.", engineBadge = "Error")
        if (bin !in allowedCommands) {
            return ReplExecutionResult(
                language = language,
                input = code,
                output = "",
                error = "'$bin' is not enabled in Settings → Allowed Commands.",
                engineBadge = "Locked"
            )
        }
        if (CommandRunner.resolveBinary(bin) == null) {
            return ReplExecutionResult(
                language = language,
                input = code,
                output = "",
                error = "'$bin' is not installed on this Android device.",
                engineBadge = "Unavailable"
            )
        }

        val runDir = File(sandboxBaseDir, "anvil_repl_sandbox_${System.nanoTime()}")
        return try {
            runDir.mkdirs()
            val script = File(runDir, "snippet.${language.fileExt}")
            script.writeText(code, Charsets.UTF_8)
            val result = CommandRunner.run(
                args = listOf(bin, script.absolutePath),
                cwd = runDir,
                allowedCommands = allowedCommands,
                timeoutSeconds = timeoutSeconds.coerceIn(1, 20),
                maxOutputChars = 8_000
            )
            val ms = (System.nanoTime() - startNs) / 1_000_000L
            result.fold(
                onSuccess = { cmd ->
                    ReplExecutionResult(
                        language = language,
                        input = code,
                        output = cmd.output.ifBlank { "(exit ${cmd.exitCode}, no output)" },
                        error = when {
                            cmd.timedOut -> "Timed out after ${timeoutSeconds}s."
                            cmd.exitCode != 0 -> "Process exited with code ${cmd.exitCode}."
                            else -> null
                        },
                        durationMs = ms,
                        engineBadge = "$bin • exit ${cmd.exitCode}",
                        truncated = cmd.truncated
                    )
                },
                onFailure = { ex ->
                    ReplExecutionResult(
                        language = language,
                        input = code,
                        output = "",
                        error = ex.message ?: "Execution failed.",
                        durationMs = ms,
                        engineBadge = "$bin • error"
                    )
                }
            )
        } finally {
            runCatching { runDir.deleteRecursively() }
        }
    }

    internal fun evaluateJsonQuery(
        rawQuery: String,
        openFileContent: String?,
        startNs: Long
    ): ReplExecutionResult {
        val trimmed = rawQuery.trim()
        val lines = trimmed.lines()
        // Allow either "query" against open JSON / sample JSON, OR inline JSON blob + optional "---" query
        val splitIdx = lines.indexOfFirst { it.trim() == "---" }
        val (jsonText, query) = when {
            splitIdx >= 0 -> lines.take(splitIdx).joinToString("\n") to lines.drop(splitIdx + 1).joinToString("\n").trim()
            trimmed.startsWith("{") || trimmed.startsWith("[") -> trimmed to "pretty"
            !openFileContent.isNullOrBlank() && (openFileContent.trimStart().startsWith("{") || openFileContent.trimStart().startsWith("[")) ->
                openFileContent to trimmed
            else -> DEFAULT_SAMPLE_JSON to trimmed
        }

        val ms: () -> Long = { (System.nanoTime() - startNs) / 1_000_000L }
        val element = runCatching { compactJson.parseToJsonElement(jsonText) }.getOrElse { e ->
            return ReplExecutionResult(
                language = ReplLanguage.JSON,
                input = rawQuery,
                output = "",
                error = "Invalid JSON: ${e.message}",
                durationMs = ms(),
                engineBadge = "JSON Parser"
            )
        }

        val resultStr = when (query.lowercase(Locale.ROOT)) {
            "", "pretty" -> prettyJson.encodeToString(JsonElement.serializer(), element)
            "minify", "compact" -> compactJson.encodeToString(JsonElement.serializer(), element)
            "keys" -> if (element is JsonObject) element.keys.joinToString("\n") else "(not a JSON object)"
            "length", "size", "count" -> when (element) {
                is JsonArray -> "${element.size}"
                is JsonObject -> "${element.size}"
                else -> "1"
            }
            "stats" -> jsonStats(element)
            else -> {
                val matched = queryJsonPath(element, query)
                if (matched.isEmpty()) "(no match for '$query')"
                else if (matched.size == 1) prettyJson.encodeToString(JsonElement.serializer(), matched.first())
                else prettyJson.encodeToString(JsonElement.serializer(), JsonArray(matched))
            }
        }
        val capped = if (resultStr.length > 8_000) resultStr.take(8_000) + "\n... [TRUNCATED]" else resultStr
        return ReplExecutionResult(
            language = ReplLanguage.JSON,
            input = rawQuery,
            output = capped,
            durationMs = ms(),
            engineBadge = "Built-in JSON",
            truncated = resultStr.length > 8_000
        )
    }

    private fun jsonStats(el: JsonElement): String {
        var objects = 0
        var arrays = 0
        var primitives = 0
        fun walk(node: JsonElement) {
            when (node) {
                is JsonObject -> { objects++; node.values.forEach(::walk) }
                is JsonArray -> { arrays++; node.forEach(::walk) }
                is JsonPrimitive -> primitives++
            }
        }
        walk(el)
        val rootType = when (el) {
            is JsonObject -> "Object (${el.size} keys)"
            is JsonArray -> "Array (${el.size} items)"
            is JsonPrimitive -> "Primitive"
        }
        return "Root: $rootType\nObjects: $objects • Arrays: $arrays • Primitives: $primitives"
    }

    private fun queryJsonPath(root: JsonElement, rawPath: String): List<JsonElement> {
        val path = rawPath.removePrefix("$").removePrefix(".")
        if (path.isBlank()) return listOf(root)
        val segments = path.split(".").filter { it.isNotBlank() }
        var current = listOf(root)
        for (seg in segments) {
            val bracketIdx = seg.indexOf('[')
            val key = if (bracketIdx >= 0) seg.substring(0, bracketIdx) else seg
            val next = mutableListOf<JsonElement>()
            for (node in current) {
                val base = if (key.isNotEmpty() && node is JsonObject) node.jsonObject[key] else node
                if (base == null) continue
                if (bracketIdx >= 0 && seg.endsWith("]")) {
                    val inside = seg.substring(bracketIdx + 1, seg.length - 1).trim()
                    if (base is JsonArray) {
                        if (inside == "*") next.addAll(base)
                        else inside.toIntOrNull()?.let { idx -> base.getOrNull(idx)?.let(next::add) }
                    }
                } else {
                    next += base
                }
            }
            current = next
            if (current.isEmpty()) break
        }
        return current
    }

    internal fun evaluateRegexLab(
        rawInput: String,
        openFileContent: String?,
        startNs: Long
    ): ReplExecutionResult {
        val ms: () -> Long = { (System.nanoTime() - startNs) / 1_000_000L }
        var patternStr = ""
        var flagsStr = ""
        var replaceStr: String? = null
        val textLines = mutableListOf<String>()
        var inText = false
        rawInput.lines().forEach { line ->
            when {
                !inText && line.startsWith("pattern:", ignoreCase = true) ->
                    patternStr = line.substringAfter(':').trim()
                !inText && line.startsWith("flags:", ignoreCase = true) ->
                    flagsStr = line.substringAfter(':').trim().lowercase(Locale.ROOT)
                !inText && line.startsWith("replace:", ignoreCase = true) ->
                    replaceStr = line.substringAfter(':').trimStart()
                !inText && line.startsWith("text:", ignoreCase = true) -> {
                    inText = true
                    val rest = line.substringAfter(':').trimStart()
                    if (rest.isNotEmpty()) textLines += rest
                }
                inText -> textLines += line
                patternStr.isEmpty() -> patternStr = line
                else -> textLines += line
            }
        }
        val sampleText = if (textLines.isNotEmpty()) textLines.joinToString("\n")
        else openFileContent?.take(8_000) ?: ""

        if (patternStr.isBlank()) {
            return ReplExecutionResult(
                language = ReplLanguage.REGEX,
                input = rawInput,
                output = "",
                error = "Provide a regex pattern (e.g. `pattern: \\w+`).",
                durationMs = ms(),
                engineBadge = "Regex Lab"
            )
        }
        val options = buildSet {
            if ('i' in flagsStr) add(RegexOption.IGNORE_CASE)
            if ('m' in flagsStr) add(RegexOption.MULTILINE)
            if ('s' in flagsStr) add(RegexOption.DOT_MATCHES_ALL)
        }
        val regex = runCatching { Regex(patternStr, options) }.getOrElse { e ->
            return ReplExecutionResult(
                language = ReplLanguage.REGEX,
                input = rawInput,
                output = "",
                error = "Invalid regex: ${e.message}",
                durationMs = ms(),
                engineBadge = "Regex Lab"
            )
        }
        val matches = regex.findAll(sampleText.take(16_000)).take(50).toList()
        val sb = StringBuilder()
        sb.appendLine("Matches: ${matches.size}${if (matches.size == 50) " (capped at 50)" else ""}")
        matches.forEachIndexed { idx, m ->
            sb.appendLine("${idx + 1}. [${m.range.first}..${m.range.last}] \"${m.value}\"")
            if (m.groupValues.size > 1) {
                sb.appendLine("   groups: ${m.groupValues.drop(1).mapIndexed { g, v -> "$${g + 1}=\"$v\"" }.joinToString(", ")}")
            }
        }
        if (replaceStr != null) {
            sb.appendLine("--- replace preview ---")
            sb.appendLine(regex.replace(sampleText.take(4_000), replaceStr.orEmpty()))
        }
        return ReplExecutionResult(
            language = ReplLanguage.REGEX,
            input = rawInput,
            output = sb.toString().trimEnd(),
            durationMs = ms(),
            engineBadge = "Built-in Regex"
        )
    }

    private fun evaluateMarkdown(input: String, startNs: Long): ReplExecutionResult {
        val lines = input.lines()
        val headings = lines.count { it.trimStart().startsWith("#") }
        val words = input.split(Regex("\\s+")).count { it.isNotBlank() }
        val codeFences = lines.count { it.trimStart().startsWith("```") } / 2
        val ms = (System.nanoTime() - startNs) / 1_000_000L
        return ReplExecutionResult(
            language = ReplLanguage.MARKDOWN,
            input = input,
            output = "$words words • $headings heading(s) • $codeFences code block(s)",
            durationMs = ms,
            engineBadge = "Markdown Preview",
            markdownPreview = input
        )
    }

    private const val DEFAULT_SAMPLE_JSON = """{"app":"Anvil Code","version":1,"items":[{"name":"Parser","ok":true},{"name":"Sandbox","ok":true}]}"""
}
