package com.example.core.agent

import com.example.core.model.AgentMessage
import com.example.core.model.JsonUtils
import com.example.core.model.MessageRole
import com.example.core.model.ProviderProfile
import com.example.core.model.TokenUsage
import com.example.core.provider.ProviderRouter
import com.example.core.provider.ProviderTurnRequest
import com.example.core.tools.EndpointOperationKind
import com.example.core.tools.withEndpointTelemetry
import com.example.enterprise.AstSymbolIndexer
import com.example.enterprise.SymbolKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

enum class TestFrameworkOption(val label: String, val description: String) {
    JUNIT4_FAKES(
        label = "JUnit 4 + Fakes",
        description = "Standard JUnit 4 (@Test, Assert.*) with in-memory fake implementations & factory fixtures."
    ),
    JUNIT4_MOCKK(
        label = "JUnit 4 + MockK",
        description = "JUnit 4 with MockK mocks, every/coEvery stubs, and verify blocks."
    ),
    JUNIT5_COROUTINES(
        label = "JUnit 5 + Coroutines",
        description = "JUnit Jupiter (@Test, Assertions.*) with runTest coroutine test dispatchers."
    )
}

data class KotlinClassCandidate(
    val name: String,
    val kind: String,
    val startLine: Int,
    val endLine: Int,
    val packageName: String,
    val sourceSlice: String,
    val methodNames: List<String>
)

data class GeneratedTestSuite(
    val testClassName: String,
    val targetTestPath: String,
    val packageName: String,
    val testCode: String,
    val mockDataCode: String,
    val coveredCases: List<String>,
    val summary: String,
    val usage: TokenUsage
)

object AiUnitTestGeneratorEngine {

    private val packageRegex = Regex("""^\s*package\s+([a-zA-Z_][\w.]*)""", RegexOption.MULTILINE)
    private val classDeclRegex = Regex(
        """^\s*(?:(?:private|internal|protected|public)\s+)?(?:(?:data|sealed|abstract|open|value|inner|annotation|enum)\s+)*(class|interface|object)\s+([A-Za-z_]\w*)""",
        RegexOption.MULTILINE
    )

    fun extractKotlinClasses(code: String, filePath: String = "Source.kt"): List<KotlinClassCandidate> {
        if (code.isBlank()) return emptyList()
        val pkg = packageRegex.find(code)?.groupValues?.getOrNull(1).orEmpty()
        val lines = code.lines()
        val symbols = AstSymbolIndexer.parseSymbols(code, filePath)
        val classSymbols = symbols.filter {
            it.kind in setOf(SymbolKind.CLASS, SymbolKind.INTERFACE, SymbolKind.OBJECT, SymbolKind.ENUM)
        }
        val funSymbols = symbols.filter { it.kind == SymbolKind.FUNCTION }

        if (classSymbols.isNotEmpty()) {
            return classSymbols.map { cls ->
                val startIdx = (cls.startLine - 1).coerceIn(0, lines.lastIndex)
                val endIdx = findBlockEndIndex(lines, startIdx).coerceAtLeast(cls.endLine - 1)
                    .coerceIn(startIdx, lines.lastIndex)
                val slice = lines.subList(startIdx, endIdx + 1).joinToString("\n")
                val methods = funSymbols
                    .filter { it.startLine in (startIdx + 1)..(endIdx + 1) }
                    .map { it.name }
                    .distinct()
                KotlinClassCandidate(
                    name = cls.name,
                    kind = cls.kind.name.lowercase(),
                    startLine = startIdx + 1,
                    endLine = endIdx + 1,
                    packageName = pkg,
                    sourceSlice = slice,
                    methodNames = methods
                )
            }
        }

        // Regex fallback if AST indexer did not match (e.g., compact single-line declarations)
        return classDeclRegex.findAll(code).map { m ->
            val kind = m.groupValues[1]
            val name = m.groupValues[2]
            val startLine = code.substring(0, m.range.first).count { it == '\n' } + 1
            val startIdx = (startLine - 1).coerceIn(0, lines.lastIndex)
            val endIdx = findBlockEndIndex(lines, startIdx).coerceIn(startIdx, lines.lastIndex)
            KotlinClassCandidate(
                name = name,
                kind = kind,
                startLine = startLine,
                endLine = endIdx + 1,
                packageName = pkg,
                sourceSlice = lines.subList(startIdx, endIdx + 1).joinToString("\n"),
                methodNames = emptyList()
            )
        }.toList()
    }

    fun suggestTestFilePath(sourceFilePath: String, testClassName: String): String {
        val cleanClass = testClassName
            .removeSuffix(".kt")
            .replace(Regex("[^A-Za-z0-9_]"), "")
            .ifBlank { "GeneratedUnitTest" }
        val normalized = sourceFilePath.replace('\\', '/').trimStart('/')
        val dir = normalized.substringBeforeLast('/', "")
        val replacedDir = when {
            normalized.contains("src/main/java/") -> dir.replace("src/main/java", "src/test/java")
            normalized.contains("src/main/kotlin/") -> dir.replace("src/main/kotlin", "src/test/kotlin")
            normalized.endsWith("/src/main/java") || dir == "src/main/java" -> "src/test/java"
            normalized.endsWith("/src/main/kotlin") || dir == "src/main/kotlin" -> "src/test/kotlin"
            normalized.contains("src/main/") -> dir.replace("src/main", "src/test")
            dir.isNotBlank() -> "$dir/test"
            else -> "src/test/java"
        }
        return if (replacedDir.isBlank()) "${cleanClass}.kt" else "${replacedDir.trimEnd('/')}/${cleanClass}.kt"
    }

    suspend fun generateUnitTests(
        router: ProviderRouter,
        provider: ProviderProfile,
        apiKey: String,
        sourceCode: String,
        filePath: String,
        selectedClass: KotlinClassCandidate?,
        framework: TestFrameworkOption,
        includeEdgeCases: Boolean = true,
        includeMockBuilders: Boolean = true,
        customInstructions: String = ""
    ): Result<GeneratedTestSuite> = runCatching {
        val codeToTest = selectedClass?.sourceSlice?.takeIf { it.isNotBlank() } ?: sourceCode
        require(codeToTest.isNotBlank()) { "Source code cannot be empty." }

        val targetClassName = selectedClass?.name
            ?: filePath.substringAfterLast('/').substringBeforeLast('.').ifBlank { "TargetClass" }
        val pkg = selectedClass?.packageName?.takeIf { it.isNotBlank() }
            ?: packageRegex.find(sourceCode)?.groupValues?.getOrNull(1).orEmpty()
        val defaultTestClassName = if (targetClassName.endsWith("Test")) targetClassName else "${targetClassName}Test"
        val suggestedPath = suggestTestFilePath(filePath, defaultTestClassName)

        val systemPrompt = buildSystemPrompt(
            filePath = filePath,
            targetClassName = targetClassName,
            packageName = pkg,
            suggestedTestPath = suggestedPath,
            framework = framework,
            includeEdgeCases = includeEdgeCases,
            includeMockBuilders = includeMockBuilders,
            customInstructions = customInstructions
        )

        val contextBlock = if (selectedClass != null && sourceCode.length <= 16_000) {
            "Target class `${selectedClass.name}` (lines ${selectedClass.startLine}-${selectedClass.endLine}) in `$filePath`:\n```kotlin\n${selectedClass.sourceSlice}\n```\n\nFull file context for imports/models:\n```kotlin\n$sourceCode\n```"
        } else {
            val truncated = if (codeToTest.length > 20_000) codeToTest.take(20_000) + "\n// ... [truncated]" else codeToTest
            "Target Kotlin source (`$filePath`):\n```kotlin\n$truncated\n```"
        }

        val turn = withEndpointTelemetry(EndpointOperationKind.AI_UNIT_TEST, "TestGen $targetClassName") {
            router.adapterFor(provider).completeTurn(
                ProviderTurnRequest(
                    profile = provider.copy(streamingEnabled = false),
                    apiKey = apiKey,
                    systemPrompt = systemPrompt,
                    messages = listOf(
                        AgentMessage(
                            id = UUID.randomUUID().toString(),
                            sessionId = "ai-unit-test-gen",
                            role = MessageRole.USER,
                            text = contextBlock
                        )
                    ),
                    tools = emptyList(),
                    maxOutputTokens = 3600
                )
            )
        }

        parseGeneratedSuiteResponse(
            rawText = turn.text,
            sourceFilePath = filePath,
            targetClassName = targetClassName,
            usage = turn.usage
        )
    }

    internal fun buildSystemPrompt(
        filePath: String,
        targetClassName: String,
        packageName: String,
        suggestedTestPath: String,
        framework: TestFrameworkOption,
        includeEdgeCases: Boolean,
        includeMockBuilders: Boolean,
        customInstructions: String
    ): String = buildString {
        appendLine("You are an expert Kotlin & Android QA/unit-testing engineer.")
        appendLine("Generate a complete, compilable JUnit test suite AND realistic mock data / fake fixtures for `$targetClassName` (from `$filePath`).")
        appendLine("Framework: ${framework.label} — ${framework.description}")
        if (packageName.isNotBlank()) {
            appendLine("Preserve package `$packageName`.")
        }
        if (includeEdgeCases) {
            appendLine("Include happy paths, boundary inputs, empty/null cases, and failure/error handling assertions.")
        }
        if (includeMockBuilders) {
            appendLine("Generate reusable mock data builders / fake collaborator implementations tailored to the exact model and constructor parameters in the class.")
        }
        if (customInstructions.isNotBlank()) {
            appendLine("User instructions: $customInstructions")
        }
        appendLine()
        appendLine("Respond ONLY with valid JSON matching this schema:")
        appendLine(
            """
            {
              "testClassName": "${targetClassName}Test",
              "targetTestPath": "$suggestedTestPath",
              "packageName": "$packageName",
              "summary": "Concise 1-sentence overview of generated tests and mocks.",
              "coveredCases": ["case 1 description", "case 2 description"],
              "mockDataCode": "Kotlin code for fake classes, mock builders, and sample fixture objects (without package header if placed inside test file).",
              "testCode": "Complete, ready-to-compile Kotlin test file starting with package + imports + mock fixtures + test class."
            }
            """.trimIndent()
        )
    }

    fun parseGeneratedSuiteResponse(
        rawText: String,
        sourceFilePath: String,
        targetClassName: String,
        usage: TokenUsage
    ): GeneratedTestSuite {
        val defaultClass = if (targetClassName.endsWith("Test")) targetClassName else "${targetClassName}Test"
        val jsonStr = extractJsonObject(rawText)
        val parsed = jsonStr?.let { JsonUtils.parseObjectOrNull(it) }
        if (parsed != null) {
            val testClassName = parsed["testClassName"]?.jsonPrimitive?.contentOrNull?.trim()
                .orEmpty().ifBlank { defaultClass }
            val targetPath = parsed["targetTestPath"]?.jsonPrimitive?.contentOrNull?.trim()
                .orEmpty().ifBlank { suggestTestFilePath(sourceFilePath, testClassName) }
            val pkg = parsed["packageName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val summary = parsed["summary"]?.jsonPrimitive?.contentOrNull?.trim()
                .orEmpty().ifBlank { "Generated JUnit suite and mock data for $targetClassName." }
            val coveredCases = (parsed["coveredCases"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotBlank) }
                .orEmpty()
            val mockDataCode = stripMarkdownFences(
                parsed["mockDataCode"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            )
            val testCode = stripMarkdownFences(
                parsed["testCode"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            )
            if (testCode.isNotBlank()) {
                return GeneratedTestSuite(
                    testClassName = testClassName,
                    targetTestPath = targetPath,
                    packageName = pkg,
                    testCode = testCode,
                    mockDataCode = mockDataCode,
                    coveredCases = coveredCases,
                    summary = summary,
                    usage = usage
                )
            }
        }

        val codeBlock = Regex("```kotlin\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE).find(rawText)
            ?: Regex("```\\s*([\\s\\S]*?)```").find(rawText)
        val fallbackCode = (codeBlock?.groupValues?.getOrNull(1) ?: rawText).trim()
        require(fallbackCode.isNotBlank()) { "Provider returned an empty test generation response." }

        val pkg = packageRegex.find(fallbackCode)?.groupValues?.getOrNull(1).orEmpty()
        return GeneratedTestSuite(
            testClassName = defaultClass,
            targetTestPath = suggestTestFilePath(sourceFilePath, defaultClass),
            packageName = pkg,
            testCode = fallbackCode,
            mockDataCode = "",
            coveredCases = emptyList(),
            summary = "Generated JUnit suite for $targetClassName.",
            usage = usage
        )
    }

    private fun findBlockEndIndex(lines: List<String>, startIdx: Int): Int {
        var depth = 0
        var sawOpenBrace = false
        for (i in startIdx..lines.lastIndex) {
            val line = lines[i]
            for (ch in line) {
                if (ch == '{') {
                    depth++
                    sawOpenBrace = true
                } else if (ch == '}') {
                    depth--
                    if (sawOpenBrace && depth <= 0) {
                        return i
                    }
                }
            }
            if (!sawOpenBrace && i > startIdx && line.trim().isEmpty()) {
                return i - 1
            }
        }
        return lines.lastIndex
    }

    private fun stripMarkdownFences(text: String): String {
        val fenced = Regex("^```(?:kotlin|kt)?\\s*([\\s\\S]*?)```$", RegexOption.IGNORE_CASE).find(text.trim())
        return (fenced?.groupValues?.getOrNull(1) ?: text).trim()
    }

    private fun extractJsonObject(raw: String): String? {
        val fenced = Regex("```(?:json)?\\s*(\\{[\\s\\S]*})\\s*```", RegexOption.IGNORE_CASE).find(raw)
        if (fenced != null) return fenced.groupValues[1]
        val first = raw.indexOf('{')
        val last = raw.lastIndexOf('}')
        return if (first >= 0 && last > first) raw.substring(first, last + 1) else null
    }
}
