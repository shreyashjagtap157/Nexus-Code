package com.example.core.tools

import com.example.enterprise.AstSymbolIndexer

enum class CompletionKind(val badge: String) {
    SYMBOL("SYM"),
    METHOD("FN"),
    KEYWORD("KW"),
    SNIPPET("SNP")
}

data class CodeCompletionItem(
    val id: String,
    val label: String,
    val insertText: String,
    val detail: String,
    val kind: CompletionKind,
    val cursorOffsetInside: Int = insertText.length
)

data class CodeCompletionSuggestions(
    val replaceStart: Int,
    val prefix: String,
    val items: List<CodeCompletionItem>
)

data class CompletionSnippetSource(
    val id: String,
    val title: String,
    val language: String,
    val content: String
)

/**
 * Pure-Kotlin context-aware code completion engine for offline-instant suggestions
 * combining file AST symbols, local identifiers, language idioms, and saved snippets.
 */
object CodeCompletionEngine {

    private val localValRegex = Regex("""\b(?:val|var|let|const|fun|def|fn|class|object|interface|struct|enum|type)\s+([A-Za-z_][A-Za-z0-9_]*)""")
    private val paramRegex = Regex("""\b([a-z_][A-Za-z0-9_]{1,28})\s*:\s*[A-Z][A-Za-z0-9_<>?]*""")

    private val kotlinItems = listOf(
        CodeCompletionItem("kt_fun", "fun", "fun () {\n    \n}", "Function declaration", CompletionKind.KEYWORD, 4),
        CodeCompletionItem("kt_suspend", "suspend fun", "suspend fun () {\n    \n}", "Coroutines suspend fn", CompletionKind.KEYWORD, 12),
        CodeCompletionItem("kt_val", "val", "val  = ", "Immutable value", CompletionKind.KEYWORD, 4),
        CodeCompletionItem("kt_var", "var", "var  = ", "Mutable variable", CompletionKind.KEYWORD, 4),
        CodeCompletionItem("kt_data", "data class", "data class (\n    val \n)", "Data model class", CompletionKind.KEYWORD, 11),
        CodeCompletionItem("kt_sealed", "sealed interface", "sealed interface ", "Sealed hierarchy", CompletionKind.KEYWORD, 17),
        CodeCompletionItem("kt_when", "when", "when () {\n    else -> Unit\n}", "Pattern branch", CompletionKind.KEYWORD, 6),
        CodeCompletionItem("kt_launch", "launch", "launch {\n    \n}", "Coroutine launch", CompletionKind.METHOD, 13),
        CodeCompletionItem("kt_withContext", "withContext", "withContext(Dispatchers.IO) {\n    \n}", "Switch dispatcher", CompletionKind.METHOD, 34),
        CodeCompletionItem("kt_stateFlow", "MutableStateFlow", "MutableStateFlow()", "Reactive state holder", CompletionKind.SYMBOL, 17),
        CodeCompletionItem("kt_remember", "remember", "remember { mutableStateOf() }", "Compose remembered state", CompletionKind.METHOD, 26),
        CodeCompletionItem("kt_launchedEffect", "LaunchedEffect", "LaunchedEffect(Unit) {\n    \n}", "Compose side effect", CompletionKind.METHOD, 27),
        CodeCompletionItem("kt_let", "let", "let {  }", "Scope transform", CompletionKind.METHOD, 6),
        CodeCompletionItem("kt_also", "also", "also {  }", "Side-effect scope", CompletionKind.METHOD, 7),
        CodeCompletionItem("kt_apply", "apply", "apply {  }", "Configure receiver", CompletionKind.METHOD, 8),
        CodeCompletionItem("kt_map", "map", "map {  }", "Transform collection", CompletionKind.METHOD, 6),
        CodeCompletionItem("kt_filter", "filter", "filter {  }", "Filter collection", CompletionKind.METHOD, 9),
        CodeCompletionItem("kt_forEach", "forEach", "forEach {  }", "Iterate items", CompletionKind.METHOD, 10),
        CodeCompletionItem("kt_firstOrNull", "firstOrNull", "firstOrNull {  }", "Safe first match", CompletionKind.METHOD, 14),
        CodeCompletionItem("kt_runCatching", "runCatching", "runCatching {\n    \n}.onFailure {  }", "Result wrapper", CompletionKind.METHOD, 18),
        CodeCompletionItem("kt_tryCatch", "try", "try {\n    \n} catch (e: Exception) {\n    \n}", "Exception guard", CompletionKind.KEYWORD, 10)
    )

    private val pythonItems = listOf(
        CodeCompletionItem("py_def", "def", "def ():", "Function definition", CompletionKind.KEYWORD, 4),
        CodeCompletionItem("py_async", "async def", "async def ():", "Async coroutine", CompletionKind.KEYWORD, 10),
        CodeCompletionItem("py_class", "class", "class :\n    def __init__(self):\n        pass", "Python class", CompletionKind.KEYWORD, 6),
        CodeCompletionItem("py_ifmain", "if __name__", "if __name__ == \"__main__\":\n    ", "Entrypoint guard", CompletionKind.KEYWORD, 32),
        CodeCompletionItem("py_with", "with open", "with open(\"\", \"r\", encoding=\"utf-8\") as f:\n    ", "Context file read", CompletionKind.KEYWORD, 11),
        CodeCompletionItem("py_try", "try", "try:\n    \nexcept Exception as exc:\n    ", "Try / except", CompletionKind.KEYWORD, 9)
    )

    private val jsTsItems = listOf(
        CodeCompletionItem("js_const", "const", "const  = ", "Immutable binding", CompletionKind.KEYWORD, 6),
        CodeCompletionItem("js_async", "async function", "async function () {\n  \n}", "Async function", CompletionKind.KEYWORD, 15),
        CodeCompletionItem("js_arrow", "const fn", "const  = () => {\n  \n};", "Arrow function", CompletionKind.KEYWORD, 6),
        CodeCompletionItem("js_interface", "interface", "interface  {\n  \n}", "TypeScript interface", CompletionKind.KEYWORD, 10),
        CodeCompletionItem("js_try", "try", "try {\n  \n} catch (err) {\n  \n}", "Try / catch", CompletionKind.KEYWORD, 8),
        CodeCompletionItem("js_map", "map", "map((item) => item)", "Array map", CompletionKind.METHOD, 17),
        CodeCompletionItem("js_filter", "filter", "filter((item) => Boolean(item))", "Array filter", CompletionKind.METHOD, 29),
        CodeCompletionItem("js_promise", "Promise.all", "Promise.all([])", "Await parallel", CompletionKind.METHOD, 13)
    )

    private val genericItems = listOf(
        CodeCompletionItem("gen_return", "return", "return ", "Return statement", CompletionKind.KEYWORD, 7),
        CodeCompletionItem("gen_import", "import", "import ", "Import module", CompletionKind.KEYWORD, 7),
        CodeCompletionItem("gen_true", "true", "true", "Boolean literal", CompletionKind.KEYWORD, 4),
        CodeCompletionItem("gen_false", "false", "false", "Boolean literal", CompletionKind.KEYWORD, 5)
    )

    fun extractPrefixAtCursor(content: String, cursorOffset: Int): Pair<Int, String> {
        val safeCursor = cursorOffset.coerceIn(0, content.length)
        var start = safeCursor
        while (start > 0) {
            val ch = content[start - 1]
            if (ch.isLetterOrDigit() || ch == '_') start--
            else break
        }
        return start to content.substring(start, safeCursor)
    }

    fun suggestCompletions(
        content: String,
        cursorOffset: Int,
        filePath: String,
        snippets: List<CompletionSnippetSource> = emptyList(),
        maxResults: Int = 10
    ): CodeCompletionSuggestions {
        val safeCursor = cursorOffset.coerceIn(0, content.length)
        val (replaceStart, prefix) = extractPrefixAtCursor(content, safeCursor)
        val afterDot = replaceStart > 0 && content[replaceStart - 1] == '.'
        val ext = filePath.substringAfterLast('.', "").lowercase()

        val astSymbols = AstSymbolIndexer.parseSymbols(content, filePath).map { sym ->
            val isFn = sym.kind.name == "FUNCTION"
            CodeCompletionItem(
                id = "ast_${sym.kind.name}_${sym.name}_${sym.startLine}",
                label = sym.name,
                insertText = if (isFn) "${sym.name}()" else sym.name,
                detail = "${sym.kind.name.lowercase()} L${sym.startLine}",
                kind = if (isFn) CompletionKind.METHOD else CompletionKind.SYMBOL,
                cursorOffsetInside = if (isFn) sym.name.length + 1 else sym.name.length
            )
        }

        val localDecls = buildList {
            localValRegex.findAll(content).forEach { m ->
                val name = m.groupValues[1]
                if (name.length >= 2) {
                    add(
                        CodeCompletionItem(
                            id = "loc_$name",
                            label = name,
                            insertText = name,
                            detail = "Local identifier",
                            kind = CompletionKind.SYMBOL
                        )
                    )
                }
            }
            paramRegex.findAll(content).forEach { m ->
                val name = m.groupValues[1]
                add(
                    CodeCompletionItem(
                        id = "param_$name",
                        label = name,
                        insertText = name,
                        detail = "Parameter / field",
                        kind = CompletionKind.SYMBOL
                    )
                )
            }
        }

        val languageBuiltins = when (ext) {
            "kt", "kts", "java" -> kotlinItems
            "py" -> pythonItems
            "js", "jsx", "ts", "tsx" -> jsTsItems
            else -> kotlinItems.take(6) + genericItems
        }

        val snippetCandidates = snippets.map { snip ->
            CodeCompletionItem(
                id = "snip_${snip.id}",
                label = snip.title,
                insertText = snip.content,
                detail = "Snippet (${snip.language})",
                kind = CompletionKind.SNIPPET
            )
        }

        val pool = (astSymbols + localDecls + languageBuiltins + snippetCandidates + genericItems)
            .distinctBy { it.label.lowercase() to (it.kind == CompletionKind.SNIPPET) }

        val lowPrefix = prefix.lowercase()
        val filtered = if (lowPrefix.isEmpty()) {
            if (afterDot) {
                pool.filter { it.kind == CompletionKind.METHOD }
            } else {
                pool.filter { it.kind == CompletionKind.SYMBOL || it.kind == CompletionKind.KEYWORD }
            }
        } else {
            pool.filter { item ->
                val lowLabel = item.label.lowercase()
                val matches = lowLabel.startsWith(lowPrefix) ||
                    (lowPrefix.length >= 2 && lowLabel.contains(lowPrefix))
                val avoidsIdentityOnly = item.insertText != prefix
                matches && avoidsIdentityOnly
            }.sortedWith(
                compareByDescending<CodeCompletionItem> { it.label.lowercase().startsWith(lowPrefix) }
                    .thenBy {
                        when (it.kind) {
                            CompletionKind.SYMBOL -> 0
                            CompletionKind.METHOD -> 1
                            CompletionKind.KEYWORD -> 2
                            CompletionKind.SNIPPET -> 3
                        }
                    }
                    .thenBy { it.label.length }
            )
        }

        return CodeCompletionSuggestions(
            replaceStart = replaceStart,
            prefix = prefix,
            items = filtered.take(maxResults)
        )
    }

    fun applyCompletion(
        content: String,
        cursorOffset: Int,
        item: CodeCompletionItem
    ): Pair<String, Int> {
        val safeCursor = cursorOffset.coerceIn(0, content.length)
        val (replaceStart, _) = extractPrefixAtCursor(content, safeCursor)
        val updated = content.substring(0, replaceStart) + item.insertText + content.substring(safeCursor)
        val nextCursor = (replaceStart + item.cursorOffsetInside).coerceIn(0, updated.length)
        return updated to nextCursor
    }
}
