package com.example.core.tools

import com.example.core.storage.PathGuard
import com.example.enterprise.AstSymbolIndexer
import com.example.enterprise.RedTeamFuzzer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class TestStatus {
    IDLE, RUNNING, PASSED, FAILED, SKIPPED
}

enum class TestKind(val badge: String) {
    UNIT_JVM("JUnit"),
    UNIT_PYTHON("Pytest"),
    UNIT_JS("JS Test"),
    UNIT_GO("Go Test"),
    UNIT_RUST("Cargo"),
    CHECK_SYNTAX("AST"),
    CHECK_SCHEMA("Schema"),
    CHECK_SECURITY("OWASP"),
    CHECK_COVERAGE("Coverage")
}

data class StackFrameRef(
    val rawLine: String,
    val filePath: String? = null,
    val lineNumber: Int? = null
)

data class TestCaseItem(
    val id: String,
    val suiteName: String,
    val name: String,
    val filePath: String,
    val lineNumber: Int,
    val kind: TestKind,
    val status: TestStatus = TestStatus.IDLE,
    val durationMs: Long = 0L,
    val summary: String = "",
    val stackTrace: String = "",
    val stackFrames: List<StackFrameRef> = emptyList(),
    val hostCommand: String = ""
)

sealed class TestRunnerEvent {
    data class LogLine(val testId: String?, val line: String, val isError: Boolean = false) : TestRunnerEvent()
    data class TestStarted(val testId: String) : TestRunnerEvent()
    data class TestFinished(val item: TestCaseItem) : TestRunnerEvent()
    data class SuiteCompleted(val passed: Int, val failed: Int, val skipped: Int, val elapsedMs: Long) : TestRunnerEvent()
}

/**
 * Local test discovery, streaming log runner, stack trace parser, and workspace verification engine.
 * - Executes real offline verification checks (AST/syntax, JSON/XML/YAML schema, OWASP guardrails, coverage hints).
 * - Executes real Python/JS/Shell test suites strictly when the binary exists on device AND is whitelisted in Settings.
 * - Generates exact host CLI commands for JVM/Go/Rust tests that require a desktop toolchain.
 */
object TestRunnerEngine {

    private val skipDirs = setOf(".git", "build", ".gradle", "node_modules", "__pycache__", ".idea")

    private val junitAnnotRegex = Regex("""@Test\b""")
    private val kotlinFunRegex = Regex("""^\s*fun\s+(?:`([^`]+)`|([A-Za-z_][A-Za-z0-9_]*))\s*\(""")
    private val javaMethodRegex = Regex("""^\s*(?:public\s+|private\s+|protected\s+)?void\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(""")
    private val pyTestRegex = Regex("""^\s*def\s+(test_[A-Za-z0-9_]*)\s*\(""")
    private val jsTestRegex = Regex("""^\s*(?:test|it)\s*\(\s*["'`]([^"'`]+)["'`]""")
    private val goTestRegex = Regex("""^\s*func\s+(Test[A-Za-z0-9_]*)\s*\(""")
    private val rustTestAttrRegex = Regex("""#\[(?:tokio::)?test\]""")
    private val rustFnRegex = Regex("""^\s*(?:async\s+)?fn\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(""")

    // Stack frame matchers across JVM/Kotlin, Python, JS/TS, and lint locations
    private val jvmFrameRegex = Regex("""at\s+[\w.$<>]+\(([\w.-]+):(\d+)\)""")
    private val pyFrameRegex = Regex("""File\s+"([^"]+)",\s+line\s+(\d+)""")
    private val jsFrameRegex = Regex("""\(([^():]+\.[a-zA-Z]{1,4}):(\d+)(?::\d+)?\)""")
    private val genericLocRegex = Regex("""([\w./\\-]+\.(?:kt|java|py|js|ts|tsx|jsx|go|rs|json|xml|ya?ml)):(\d+)""")

    fun discoverWorkspaceTests(workspaceRoot: File?, guard: PathGuard? = null): List<TestCaseItem> {
        val checks = buildBuiltInChecks(workspaceRoot)
        if (workspaceRoot == null || !workspaceRoot.exists()) return checks

        val discovered = mutableListOf<TestCaseItem>()
        var filesScanned = 0

        fun walk(dir: File) {
            if (filesScanned >= 250 || discovered.size >= 150) return
            val children = dir.listFiles()?.sortedBy { it.name } ?: return
            for (f in children) {
                if (filesScanned >= 250 || discovered.size >= 150) return
                if (f.isDirectory) {
                    if (f.name !in skipDirs) walk(f)
                } else {
                    val rel = runCatching { f.relativeTo(workspaceRoot).path.replace('\\', '/') }.getOrNull() ?: continue
                    val safeFile = if (guard != null) runCatching<File> { guard.resolve(rel) }.getOrNull() else f
                    if (safeFile == null || !safeFile.isFile || safeFile.length() > 300_000L) continue
                    val ext = safeFile.extension.lowercase(Locale.ROOT)
                    if (ext in setOf("kt", "java", "py", "js", "ts", "mjs", "go", "rs")) {
                        filesScanned++
                        val text = runCatching { safeFile.readText(Charsets.UTF_8) }.getOrNull() ?: continue
                        discovered += discoverTestsInSource(rel, text)
                    }
                }
            }
        }
        walk(workspaceRoot)
        return checks + discovered
    }

    internal fun discoverTestsInSource(relPath: String, content: String): List<TestCaseItem> {
        val ext = relPath.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val suite = relPath.substringAfterLast('/').substringBeforeLast('.')
        val lines = content.lines()
        val found = mutableListOf<TestCaseItem>()

        when (ext) {
            "kt", "java" -> {
                var sawTestAnnot = false
                lines.forEachIndexed { idx, line ->
                    if (junitAnnotRegex.containsMatchIn(line)) {
                        sawTestAnnot = true
                    } else if (sawTestAnnot) {
                        val name = kotlinFunRegex.find(line)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
                            ?: javaMethodRegex.find(line)?.groupValues?.getOrNull(1)
                        if (!name.isNullOrBlank()) {
                            found += TestCaseItem(
                                id = "jvm::$relPath::$name",
                                suiteName = suite,
                                name = name,
                                filePath = relPath,
                                lineNumber = idx + 1,
                                kind = TestKind.UNIT_JVM,
                                hostCommand = buildHostCommand(TestKind.UNIT_JVM, suite, name, relPath)
                            )
                            sawTestAnnot = false
                        } else if (line.isNotBlank() && !line.trimStart().startsWith("@") && !line.trimStart().startsWith("//")) {
                            sawTestAnnot = false
                        }
                    }
                }
            }
            "py" -> {
                if (relPath.contains("test", ignoreCase = true) || lines.any { pyTestRegex.containsMatchIn(it) }) {
                    lines.forEachIndexed { idx, line ->
                        pyTestRegex.find(line)?.groupValues?.getOrNull(1)?.let { name ->
                            found += TestCaseItem(
                                id = "py::$relPath::$name",
                                suiteName = suite,
                                name = name,
                                filePath = relPath,
                                lineNumber = idx + 1,
                                kind = TestKind.UNIT_PYTHON,
                                hostCommand = buildHostCommand(TestKind.UNIT_PYTHON, suite, name, relPath)
                            )
                        }
                    }
                }
            }
            "js", "ts", "mjs" -> {
                if (relPath.contains("test", ignoreCase = true) || relPath.contains("spec", ignoreCase = true)) {
                    lines.forEachIndexed { idx, line ->
                        jsTestRegex.find(line)?.groupValues?.getOrNull(1)?.let { name ->
                            found += TestCaseItem(
                                id = "js::$relPath::$name",
                                suiteName = suite,
                                name = name,
                                filePath = relPath,
                                lineNumber = idx + 1,
                                kind = TestKind.UNIT_JS,
                                hostCommand = buildHostCommand(TestKind.UNIT_JS, suite, name, relPath)
                            )
                        }
                    }
                }
            }
            "go" -> {
                if (relPath.endsWith("_test.go")) {
                    lines.forEachIndexed { idx, line ->
                        goTestRegex.find(line)?.groupValues?.getOrNull(1)?.let { name ->
                            found += TestCaseItem(
                                id = "go::$relPath::$name",
                                suiteName = suite,
                                name = name,
                                filePath = relPath,
                                lineNumber = idx + 1,
                                kind = TestKind.UNIT_GO,
                                hostCommand = buildHostCommand(TestKind.UNIT_GO, suite, name, relPath)
                            )
                        }
                    }
                }
            }
            "rs" -> {
                var sawAttr = false
                lines.forEachIndexed { idx, line ->
                    if (rustTestAttrRegex.containsMatchIn(line)) {
                        sawAttr = true
                    } else if (sawAttr) {
                        val name = rustFnRegex.find(line)?.groupValues?.getOrNull(1)
                        if (!name.isNullOrBlank()) {
                            found += TestCaseItem(
                                id = "rs::$relPath::$name",
                                suiteName = suite,
                                name = name,
                                filePath = relPath,
                                lineNumber = idx + 1,
                                kind = TestKind.UNIT_RUST,
                                hostCommand = buildHostCommand(TestKind.UNIT_RUST, suite, name, relPath)
                            )
                            sawAttr = false
                        }
                    }
                }
            }
        }
        return found
    }

    fun buildHostCommand(kind: TestKind, suiteName: String, testName: String, relPath: String): String = when (kind) {
        TestKind.UNIT_JVM -> "./gradlew :app:testDebugUnitTest --tests \"*$suiteName.$testName\""
        TestKind.UNIT_PYTHON -> "python3 -m pytest \"$relPath\" -k \"$testName\""
        TestKind.UNIT_JS -> "node --test --test-name-pattern=\"$testName\" \"$relPath\""
        TestKind.UNIT_GO -> "go test -run \"^$testName$\" ./..."
        TestKind.UNIT_RUST -> "cargo test $testName -- --nocapture"
        else -> ""
    }

    private fun buildBuiltInChecks(workspaceRoot: File?): List<TestCaseItem> {
        val label = workspaceRoot?.name ?: "workspace"
        return listOf(
            TestCaseItem(
                id = "check::syntax",
                suiteName = "Workspace Checks",
                name = "syntax_and_ast_integrity",
                filePath = label,
                lineNumber = 1,
                kind = TestKind.CHECK_SYNTAX
            ),
            TestCaseItem(
                id = "check::schema",
                suiteName = "Workspace Checks",
                name = "json_xml_yaml_schema_validation",
                filePath = label,
                lineNumber = 1,
                kind = TestKind.CHECK_SCHEMA
            ),
            TestCaseItem(
                id = "check::security",
                suiteName = "Workspace Checks",
                name = "owasp_static_security_guardrails",
                filePath = label,
                lineNumber = 1,
                kind = TestKind.CHECK_SECURITY
            ),
            TestCaseItem(
                id = "check::coverage",
                suiteName = "Workspace Checks",
                name = "test_suite_pairing_audit",
                filePath = label,
                lineNumber = 1,
                kind = TestKind.CHECK_COVERAGE
            )
        )
    }

    fun parseStackFrames(trace: String): List<StackFrameRef> {
        if (trace.isBlank()) return emptyList()
        return trace.lines().take(80).map { raw ->
            val jvm = jvmFrameRegex.find(raw)
            val py = pyFrameRegex.find(raw)
            val js = jsFrameRegex.find(raw)
            val loc = genericLocRegex.find(raw)
            when {
                jvm != null -> StackFrameRef(raw, jvm.groupValues[1], jvm.groupValues[2].toIntOrNull())
                py != null -> StackFrameRef(raw, py.groupValues[1], py.groupValues[2].toIntOrNull())
                js != null -> StackFrameRef(raw, js.groupValues[1], js.groupValues[2].toIntOrNull())
                loc != null -> StackFrameRef(raw, loc.groupValues[1], loc.groupValues[2].toIntOrNull())
                else -> StackFrameRef(raw)
            }
        }
    }

    /**
     * Selects workspace verification checks and unit tests impacted by [modifiedPaths].
     * Matches tests directly in modified files as well as companion test suites sharing a stem.
     */
    fun selectImpactedTests(
        modifiedPaths: Set<String>,
        allTests: List<TestCaseItem>
    ): List<TestCaseItem> {
        if (modifiedPaths.isEmpty()) return allTests
        val normalizedMods = modifiedPaths.map { it.replace('\\', '/').trimStart('/') }.toSet()
        val modStems = normalizedMods.map { path ->
            path.substringAfterLast('/').substringBeforeLast('.')
                .removeSuffix("Test").removeSuffix("Tests").removeSuffix("_test").removePrefix("test_")
                .lowercase(Locale.ROOT)
        }.filter { it.length >= 2 }.toSet()

        val exts = normalizedMods.map { it.substringAfterLast('.', "").lowercase(Locale.ROOT) }.toSet()
        val hasCode = exts.any { it in setOf("kt", "java", "py", "js", "ts", "mjs", "go", "rs", "c", "cpp") }
        val hasSchema = exts.any { it in setOf("json", "xml", "yaml", "yml") }

        val unitTests = allTests.filter { it.kind.name.startsWith("UNIT_") }
        val impactedUnitTests = unitTests.filter { t ->
            val tPath = t.filePath.replace('\\', '/')
            val tStem = tPath.substringAfterLast('/').substringBeforeLast('.')
                .removeSuffix("Test").removeSuffix("Tests").removeSuffix("_test").removePrefix("test_")
                .lowercase(Locale.ROOT)
            tPath in normalizedMods || tStem in modStems
        }.ifEmpty {
            // If no filename stem paired, run unit tests whose extension matches the modified language
            unitTests.filter { t ->
                val tExt = t.filePath.substringAfterLast('.', "").lowercase(Locale.ROOT)
                tExt in exts
            }.ifEmpty { unitTests.take(20) }
        }

        val impactedChecks = allTests.filter { c ->
            when (c.kind) {
                TestKind.CHECK_SYNTAX -> hasCode || modifiedPaths.isEmpty()
                TestKind.CHECK_SCHEMA -> hasSchema || modifiedPaths.isEmpty()
                TestKind.CHECK_SECURITY -> hasCode
                TestKind.CHECK_COVERAGE -> true
                else -> false
            }
        }
        return (impactedChecks + impactedUnitTests).distinctBy { it.id }
    }

    /**
     * Runs the requested subset of tests (supports single-test rerun & rerun-failed) and
     * streams live logs and status updates over a cold Kotlin Flow.
     */
    fun runTestsStream(
        targets: List<TestCaseItem>,
        workspaceRoot: File?,
        allowedCommands: Set<String>,
        deviceBinaries: Map<String, String?>
    ): Flow<TestRunnerEvent> = flow {
        val suiteStart = System.nanoTime()
        var passed = 0
        var failed = 0
        var skipped = 0

        emit(TestRunnerEvent.LogLine(null, "[runner] Starting ${targets.size} test(s)…"))

        for (item in targets) {
            currentCoroutineContext().ensureActive()
            emit(TestRunnerEvent.TestStarted(item.id))
            val tStart = System.nanoTime()

            val result = when (item.kind) {
                TestKind.CHECK_SYNTAX -> runSyntaxCheck(item, workspaceRoot) { line, err ->
                    emit(TestRunnerEvent.LogLine(item.id, line, err))
                }
                TestKind.CHECK_SCHEMA -> runSchemaCheck(item, workspaceRoot) { line, err ->
                    emit(TestRunnerEvent.LogLine(item.id, line, err))
                }
                TestKind.CHECK_SECURITY -> runSecurityCheck(item, workspaceRoot) { line, err ->
                    emit(TestRunnerEvent.LogLine(item.id, line, err))
                }
                TestKind.CHECK_COVERAGE -> runCoverageCheck(item, workspaceRoot) { line, err ->
                    emit(TestRunnerEvent.LogLine(item.id, line, err))
                }
                TestKind.UNIT_PYTHON -> runDeviceUnitTest(
                    item = item,
                    binary = "python3",
                    args = listOf("-m", "pytest", item.filePath, "-k", item.name, "-v"),
                    workspaceRoot = workspaceRoot,
                    allowedCommands = allowedCommands,
                    deviceBinaries = deviceBinaries
                ) { line, err -> emit(TestRunnerEvent.LogLine(item.id, line, err)) }
                TestKind.UNIT_JS -> runDeviceUnitTest(
                    item = item,
                    binary = "node",
                    args = listOf("--test", "--test-name-pattern=${item.name}", item.filePath),
                    workspaceRoot = workspaceRoot,
                    allowedCommands = allowedCommands,
                    deviceBinaries = deviceBinaries
                ) { line, err -> emit(TestRunnerEvent.LogLine(item.id, line, err)) }
                TestKind.UNIT_JVM, TestKind.UNIT_GO, TestKind.UNIT_RUST -> {
                    val msg = "Requires host toolchain (${item.kind.badge}). Copy CLI command to run on desktop/CI: ${item.hostCommand}"
                    emit(TestRunnerEvent.LogLine(item.id, "[skip] ${item.name}: requires host ${item.kind.badge} toolchain"))
                    item.copy(
                        status = TestStatus.SKIPPED,
                        durationMs = 0L,
                        summary = msg
                    )
                }
            }

            val elapsed = (System.nanoTime() - tStart) / 1_000_000L
            val finalItem = result.copy(durationMs = elapsed)
            when (finalItem.status) {
                TestStatus.PASSED -> passed++
                TestStatus.FAILED -> failed++
                else -> skipped++
            }
            emit(TestRunnerEvent.TestFinished(finalItem))
        }

        val totalMs = (System.nanoTime() - suiteStart) / 1_000_000L
        emit(TestRunnerEvent.LogLine(null, "[runner] Done in ${totalMs}ms — $passed passed, $failed failed, $skipped skipped"))
        emit(TestRunnerEvent.SuiteCompleted(passed, failed, skipped, totalMs))
    }.flowOn(Dispatchers.IO)

    private suspend fun runSyntaxCheck(
        item: TestCaseItem,
        root: File?,
        log: suspend (String, Boolean) -> Unit
    ): TestCaseItem {
        if (root == null || !root.exists()) {
            log("[syntax] No active workspace open — skipped.", false)
            return item.copy(status = TestStatus.SKIPPED, summary = "Open a workspace to run AST/syntax checks.")
        }
        val files = collectWorkspaceFiles(root, setOf("kt", "java", "js", "ts", "py", "go", "rs", "c", "cpp"), 120)
        val errors = mutableListOf<String>()
        var warnings = 0
        for (f in files) {
            currentCoroutineContext().ensureActive()
            val rel = f.relativeTo(root).path.replace('\\', '/')
            val text = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            val diags = AstSymbolIndexer.lintSyntaxTree(text, rel)
            diags.forEach { d ->
                if (d.severity == "ERROR") {
                    val line = "$rel:${d.line}: [ERROR] ${d.message}"
                    errors += line
                    log(line, true)
                } else if (d.severity == "WARN") {
                    warnings++
                }
            }
        }
        return if (errors.isEmpty()) {
            log("[syntax] Checked ${files.size} file(s) — 0 errors, $warnings warning(s).", false)
            item.copy(status = TestStatus.PASSED, summary = "${files.size} files clean ($warnings warnings)")
        } else {
            val trace = buildString {
                appendLine("AssertionError: ${errors.size} syntax/AST error(s) found across ${files.size} file(s)")
                errors.take(25).forEach { appendLine("    at $it") }
            }.trimEnd()
            item.copy(
                status = TestStatus.FAILED,
                summary = "${errors.size} syntax error(s) in ${files.size} files",
                stackTrace = trace,
                stackFrames = parseStackFrames(trace)
            )
        }
    }

    private suspend fun runSchemaCheck(
        item: TestCaseItem,
        root: File?,
        log: suspend (String, Boolean) -> Unit
    ): TestCaseItem {
        if (root == null || !root.exists()) {
            log("[schema] No active workspace open — skipped.", false)
            return item.copy(status = TestStatus.SKIPPED, summary = "Open a workspace to validate config schemas.")
        }
        val files = collectWorkspaceFiles(root, setOf("json", "xml", "yaml", "yml"), 120)
        val errors = mutableListOf<String>()
        for (f in files) {
            currentCoroutineContext().ensureActive()
            val rel = f.relativeTo(root).path.replace('\\', '/')
            val text = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            val res = SyntaxValidator.validateByExtension(rel, text)
            if (res != null && !res.valid) {
                val msg = "$rel:1: [SCHEMA] ${res.message}"
                errors += msg
                log(msg, true)
            }
        }
        return if (errors.isEmpty()) {
            log("[schema] Validated ${files.size} config file(s) — all valid.", false)
            item.copy(status = TestStatus.PASSED, summary = "${files.size} config file(s) valid")
        } else {
            val trace = buildString {
                appendLine("SchemaValidationError: ${errors.size} invalid file(s)")
                errors.take(25).forEach { appendLine("    at $it") }
            }.trimEnd()
            item.copy(
                status = TestStatus.FAILED,
                summary = "${errors.size} invalid config file(s)",
                stackTrace = trace,
                stackFrames = parseStackFrames(trace)
            )
        }
    }

    private suspend fun runSecurityCheck(
        item: TestCaseItem,
        root: File?,
        log: suspend (String, Boolean) -> Unit
    ): TestCaseItem {
        if (root == null || !root.exists()) {
            log("[security] No active workspace open — skipped.", false)
            return item.copy(status = TestStatus.SKIPPED, summary = "Open a workspace to run static security checks.")
        }
        val findings = RedTeamFuzzer.auditWorkspace(root, maxFiles = 120)
        val critical = findings.filter { it.severity == "CRITICAL" }
        critical.take(20).forEach { f ->
            log("${f.filePath}:${f.line}: [${f.rule}] ${f.description}", true)
        }
        return if (critical.isEmpty()) {
            log("[security] Scanned workspace — 0 critical findings (${findings.size} advisory).", false)
            item.copy(status = TestStatus.PASSED, summary = "0 critical findings (${findings.size} advisory)")
        } else {
            val trace = buildString {
                appendLine("SecurityGuardrailError: ${critical.size} critical finding(s)")
                critical.take(20).forEach { f ->
                    appendLine("    at ${f.filePath}:${f.line} [${f.rule}] ${f.description}")
                }
            }.trimEnd()
            item.copy(
                status = TestStatus.FAILED,
                summary = "${critical.size} critical OWASP finding(s)",
                stackTrace = trace,
                stackFrames = parseStackFrames(trace)
            )
        }
    }

    private suspend fun runCoverageCheck(
        item: TestCaseItem,
        root: File?,
        log: suspend (String, Boolean) -> Unit
    ): TestCaseItem {
        if (root == null || !root.exists()) {
            log("[coverage] No active workspace open — skipped.", false)
            return item.copy(status = TestStatus.SKIPPED, summary = "Open a workspace to inspect test pairing.")
        }
        val allCode = collectWorkspaceFiles(root, setOf("kt", "java", "py", "js", "ts", "go", "rs"), 200)
        val testFiles = allCode.filter { f ->
            val n = f.name.lowercase(Locale.ROOT)
            n.contains("test") || n.contains("spec")
        }
        val sourceCount = (allCode.size - testFiles.size).coerceAtLeast(0)
        val summary = "${testFiles.size} test file(s) for $sourceCount source file(s)"
        log("[coverage] $summary", false)
        return item.copy(status = TestStatus.PASSED, summary = summary)
    }

    private suspend fun runDeviceUnitTest(
        item: TestCaseItem,
        binary: String,
        args: List<String>,
        workspaceRoot: File?,
        allowedCommands: Set<String>,
        deviceBinaries: Map<String, String?>,
        log: suspend (String, Boolean) -> Unit
    ): TestCaseItem {
        if (workspaceRoot == null || !workspaceRoot.exists()) {
            return item.copy(status = TestStatus.SKIPPED, summary = "No workspace directory open.")
        }
        val resolved = deviceBinaries[binary] ?: CommandRunner.resolveBinary(binary)?.absolutePath
        if (resolved == null) {
            log("[skip] '$binary' is not installed on this device. Host cmd: ${item.hostCommand}", false)
            return item.copy(
                status = TestStatus.SKIPPED,
                summary = "'$binary' not installed on device — copy CLI command to run on desktop."
            )
        }
        if (binary !in allowedCommands) {
            log("[skip] Enable '$binary' in Settings → Allowed Commands to execute locally.", false)
            return item.copy(
                status = TestStatus.SKIPPED,
                summary = "Enable '$binary' in Settings → Allowed Commands."
            )
        }
        val safeTarget = runCatching<File> { PathGuard(workspaceRoot).resolve(item.filePath) }.getOrNull()
        if (safeTarget == null || !safeTarget.isFile) {
            log("[error] Test path rejected by workspace path guard: ${item.filePath}", true)
            return item.copy(status = TestStatus.FAILED, summary = "Test file outside workspace root or missing.")
        }

        val cmd = listOf(resolved) + args
        log("$ $binary ${args.joinToString(" ")}", false)
        val outputBuf = StringBuilder()
        var exitCode = -1
        var timedOut = false

        val pb = ProcessBuilder(cmd)
            .directory(workspaceRoot)
            .redirectErrorStream(true)
        var process: Process? = null
        try {
            process = pb.start()
            val reader = process.inputStream.bufferedReader()
            var linesRead = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                val line = reader.readLine() ?: break
                linesRead++
                if (linesRead <= 400) {
                    outputBuf.appendLine(line)
                    val isErr = line.contains("FAIL", ignoreCase = true) ||
                        line.contains("Error", ignoreCase = true) ||
                        line.contains("Traceback")
                    log(line, isErr)
                } else if (linesRead == 401) {
                    outputBuf.appendLine("... [OUTPUT TRUNCATED]")
                    log("... [OUTPUT TRUNCATED]", false)
                }
            }
            val finished = process.waitFor(30L, TimeUnit.SECONDS)
            if (!finished) {
                timedOut = true
                process.destroyForcibly()
            } else {
                exitCode = process.exitValue()
            }
        } catch (e: Exception) {
            process?.destroyForcibly()
            val errMsg = e.message ?: "Process execution failed."
            log("[error] $errMsg", true)
            return item.copy(
                status = TestStatus.FAILED,
                summary = errMsg,
                stackTrace = errMsg,
                stackFrames = parseStackFrames(errMsg)
            )
        }

        val fullOut = outputBuf.toString().trimEnd()
        return when {
            timedOut -> item.copy(
                status = TestStatus.FAILED,
                summary = "Timed out after 30s.",
                stackTrace = fullOut,
                stackFrames = parseStackFrames(fullOut)
            )
            exitCode == 0 -> item.copy(
                status = TestStatus.PASSED,
                summary = "Passed (exit 0)"
            )
            else -> item.copy(
                status = TestStatus.FAILED,
                summary = "Failed (exit $exitCode)",
                stackTrace = fullOut,
                stackFrames = parseStackFrames(fullOut)
            )
        }
    }

    private fun collectWorkspaceFiles(root: File, exts: Set<String>, maxFiles: Int): List<File> {
        val out = mutableListOf<File>()
        fun walk(dir: File) {
            if (out.size >= maxFiles) return
            val children = dir.listFiles()?.sortedBy { it.name } ?: return
            for (f in children) {
                if (out.size >= maxFiles) return
                if (f.isDirectory) {
                    if (f.name !in skipDirs) walk(f)
                } else if (f.extension.lowercase(Locale.ROOT) in exts && f.length() <= 300_000L) {
                    out += f
                }
            }
        }
        walk(root)
        return out
    }
}
