package com.example.enterprise

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class CodeSnippet(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val language: String,
    val category: String,
    val content: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class ScratchpadTab(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Persistent app-private JSON store for Reusable Code Snippets and Multi-Tab Scratchpads.
 * Avoids destructive Room migrations while guaranteeing atomic write-ahead saves.
 */
class SnippetAndScratchpadStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val snippetsFile: File get() = File(context.filesDir, "anvil_snippets.json")
    private val scratchpadFile: File get() = File(context.filesDir, "anvil_scratchpads.json")

    fun loadSnippets(): List<CodeSnippet> {
        if (!snippetsFile.exists()) return defaultSnippets()
        return runCatching {
            json.decodeFromString<List<CodeSnippet>>(snippetsFile.readText())
        }.getOrElse { defaultSnippets() }
    }

    fun saveSnippets(snippets: List<CodeSnippet>) {
        val raw = json.encodeToString(snippets).toByteArray(Charsets.UTF_8)
        ReliabilityTelemetrySuite.atomicWriteBytes(snippetsFile, raw)
    }

    fun loadScratchpads(): List<ScratchpadTab> {
        if (!scratchpadFile.exists()) return defaultScratchpads()
        return runCatching {
            json.decodeFromString<List<ScratchpadTab>>(scratchpadFile.readText()).ifEmpty { defaultScratchpads() }
        }.getOrElse { defaultScratchpads() }
    }

    fun saveScratchpads(tabs: List<ScratchpadTab>) {
        val raw = json.encodeToString(tabs).toByteArray(Charsets.UTF_8)
        ReliabilityTelemetrySuite.atomicWriteBytes(scratchpadFile, raw)
    }

    private fun defaultSnippets(): List<CodeSnippet> = listOf(
        CodeSnippet(
            id = "snip_compose_vm",
            title = "Compose Screen + StateFlow",
            language = "kotlin",
            category = "UI",
            content = """
                @Composable
                fun FeatureScreen(viewModel: FeatureViewModel) {
                    val state by viewModel.uiState.collectAsStateWithLifecycle()
                    Scaffold { padding ->
                        Box(Modifier.padding(padding).fillMaxSize()) {
                            Text(state.title)
                        }
                    }
                }
            """.trimIndent()
        ),
        CodeSnippet(
            id = "snip_coroutine_result",
            title = "Safe Coroutine Repository Call",
            language = "kotlin",
            category = "Async",
            content = """
                suspend fun fetchSafely(): Result<String> = withContext(Dispatchers.IO) {
                    runCatching { "payload" }
                }
            """.trimIndent()
        ),
        CodeSnippet(
            id = "snip_junit_test",
            title = "JUnit 4 Test Template",
            language = "kotlin",
            category = "Testing",
            content = """
                @Test
                fun shouldHandleEdgeCase() {
                    val result = subject.compute("")
                    assertEquals(expected, result)
                }
            """.trimIndent()
        ),
        CodeSnippet(
            id = "snip_mermaid_flow",
            title = "Mermaid Architecture Flow",
            language = "markdown",
            category = "Docs",
            content = """
                ```mermaid
                flowchart LR
                    UI --> ViewModel
                    ViewModel --> AgentLoop
                    AgentLoop --> ToolRegistry
                ```
            """.trimIndent()
        ),
        CodeSnippet(
            id = "snip_py_pytest",
            title = "Python Pytest Fixture",
            language = "python",
            category = "Testing",
            content = """
                import pytest

                @pytest.fixture
                def sample_data():
                    return {"status": "ok"}

                def test_handler(sample_data):
                    assert sample_data["status"] == "ok"
            """.trimIndent()
        )
    )

    private fun defaultScratchpads(): List<ScratchpadTab> = listOf(
        ScratchpadTab(
            id = "pad_1",
            title = "Scratch 1",
            content = "# Quick Notes\n- Jot temporary code snippets, regexes, or task prompts here.\n"
        ),
        ScratchpadTab(
            id = "pad_2",
            title = "Prompts",
            content = "Draft complex multi-step coding prompts before sending them to the agent.\n"
        )
    )
}
