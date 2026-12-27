package com.example.core.tools

import com.example.core.model.AppSettings
import com.example.core.model.ChangeType
import com.example.core.model.JsonUtils
import com.example.core.model.JsonUtils.booleanOrNull
import com.example.core.model.JsonUtils.intOrNull
import com.example.core.model.JsonUtils.stringList
import com.example.core.model.JsonUtils.stringOrNull
import com.example.core.model.ProposedChange
import com.example.core.model.ToolDefinition
import com.example.core.model.Workspace
import com.example.core.storage.ChangeJournalService
import com.example.core.storage.PathGuard
import com.example.ui.syntax.SyntaxHighlighter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.util.UUID

sealed interface ToolExecutionOutcome {
    data class Immediate(val output: String, val isError: Boolean = false) : ToolExecutionOutcome
    data class Proposed(val change: ProposedChange, val summaryForModel: String) : ToolExecutionOutcome
    data class PlanUpdate(val steps: List<String>, val completedIndices: Set<Int>) : ToolExecutionOutcome
    data class AskUser(val question: String, val options: List<String>) : ToolExecutionOutcome
    data class FinishTask(val summary: String) : ToolExecutionOutcome
    data class CommandRequest(val args: List<String>, val cwd: File, val timeoutSeconds: Int) : ToolExecutionOutcome
}

data class ToolContext(
    val sessionId: String,
    val workspace: Workspace,
    val guard: PathGuard,
    val settings: AppSettings,
    val readFileHashes: MutableMap<String, String>,
    val recordNote: suspend (key: String, value: String) -> Unit,
    val readNotes: suspend () -> Map<String, String>,
    val readArtifact: suspend (artifactId: String) -> String?,
    val getOriginalForSession: suspend (relativePath: String) -> String?
)

class WorkspaceToolRegistry(
    private val gitManager: JGitManager = JGitManager(),
    private val webFetcher: WebFetcher = WebFetcher(),
    private val journalService: ChangeJournalService? = null
) {

    fun definitions(settings: AppSettings, workspace: Workspace): List<ToolDefinition> {
        val list = mutableListOf(
            def("list_dir", "List files and directories inside the workspace.", """{"type":"object","properties":{"path":{"type":"string"},"recursive":{"type":"boolean"},"max_depth":{"type":"integer"},"include_hidden":{"type":"boolean"}}}""", true, category = "File"),
            def("read_file", "Read a text file with optional 1-based line range.", """{"type":"object","properties":{"path":{"type":"string"},"start_line":{"type":"integer"},"end_line":{"type":"integer"}},"required":["path"]}""", true, category = "File"),
            def("read_many", "Read multiple small text files in one call.", """{"type":"object","properties":{"paths":{"type":"array","items":{"type":"string"}}},"required":["paths"]}""", true, category = "File"),
            def("write_file", "Propose creating or overwriting a file (always reviewed before applying).", """{"type":"object","properties":{"path":{"type":"string"},"content":{"type":"string"}},"required":["path","content"]}""", false, requiresApproval = true, category = "File"),
            def("apply_patch", "Propose applying a unified diff patch to an existing file with fuzzy context matching.", """{"type":"object","properties":{"path":{"type":"string"},"unified_diff":{"type":"string"}},"required":["path","unified_diff"]}""", false, requiresApproval = true, category = "File"),
            def("replace_in_file", "Propose replacing exact occurrences of old_text with new_text.", """{"type":"object","properties":{"path":{"type":"string"},"old_text":{"type":"string"},"new_text":{"type":"string"},"expected_count":{"type":"integer"}},"required":["path","old_text","new_text"]}""", false, requiresApproval = true, category = "File"),
            def("create_dir", "Propose creating a directory.", """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""", false, requiresApproval = true, category = "File"),
            def("move_path", "Propose moving or renaming a file/folder.", """{"type":"object","properties":{"from":{"type":"string"},"to":{"type":"string"}},"required":["from","to"]}""", false, requiresApproval = true, category = "File"),
            def("delete_path", "Propose deleting a file or folder (moves to restorable trash, always requires confirmation).", """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""", false, requiresApproval = true, alwaysConfirm = true, category = "File"),
            def("file_info", "Inspect metadata (size, MIME type, lines, encoding, line endings, hash).", """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""", true, category = "File"),
            def("read_artifact", "Read a previously truncated tool output artifact by ID.", """{"type":"object","properties":{"artifact_id":{"type":"string"}},"required":["artifact_id"]}""", true, category = "File"),

            def("grep", "Search workspace files for text or regex with context lines.", """{"type":"object","properties":{"pattern":{"type":"string"},"path":{"type":"string"},"regex":{"type":"boolean"},"case_sensitive":{"type":"boolean"},"include_glob":{"type":"string"},"exclude_glob":{"type":"string"},"max_results":{"type":"integer"}},"required":["pattern"]}""", true, category = "Search"),
            def("find_files", "Find files matching a glob pattern.", """{"type":"object","properties":{"glob":{"type":"string"},"path":{"type":"string"}},"required":["glob"]}""", true, category = "Search"),
            def("symbol_search", "Heuristic regex-based search for functions, classes, types, and methods.", """{"type":"object","properties":{"name":{"type":"string"},"kind":{"type":"string"}}}""", true, category = "Search"),

            def("diff_files", "Compute unified diff between two files.", """{"type":"object","properties":{"path_a":{"type":"string"},"path_b":{"type":"string"}},"required":["path_a","path_b"]}""", true, category = "Analysis"),
            def("diff_against_original", "Diff current file content against its pre-task state.", """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""", true, category = "Analysis"),
            def("count_lines_and_tokens", "Count lines, characters, and estimated tokens in a file.", """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""", true, category = "Analysis"),
            def("detect_language", "Detect programming language from file path.", """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""", true, category = "Analysis"),
            def("json_validate", "Validate a JSON file.", """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""", true, category = "Analysis"),
            def("yaml_validate", "Validate a YAML file (structure heuristics).", """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""", true, category = "Analysis"),
            def("xml_validate", "Validate an XML file safely (XXE disabled).", """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""", true, category = "Analysis"),
            def("format_code", "Format JSON/XML/Markdown or return the recommended formatter command.", """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""", false, requiresApproval = true, category = "Analysis"),

            def("update_plan", "Record or update the step-by-step task plan.", """{"type":"object","properties":{"steps":{"type":"array","items":{"type":"string"}},"completed_indices":{"type":"array","items":{"type":"integer"}}},"required":["steps"]}""", true, category = "Task"),
            def("ask_user", "Pause and ask the user a clarifying question with optional choices.", """{"type":"object","properties":{"question":{"type":"string"},"options":{"type":"array","items":{"type":"string"}}},"required":["question"]}""", true, category = "Task"),
            def("record_note", "Store a persistent note for this workspace.", """{"type":"object","properties":{"key":{"type":"string"},"value":{"type":"string"}},"required":["key","value"]}""", false, category = "Task"),
            def("read_notes", "Read all persistent notes for this workspace.", """{"type":"object","properties":{}}""", true, category = "Task"),
            def("finish_task", "Finish the task and present a concise summary.", """{"type":"object","properties":{"summary":{"type":"string"}},"required":["summary"]}""", true, category = "Task")
        )

        if (workspace.isGitRepo || gitManager.isRepository(File(workspace.rootPath))) {
            list.addAll(
                listOf(
                    def("git_status", "Show Git status for the open repository.", """{"type":"object","properties":{}}""", true, category = "Git"),
                    def("git_diff", "Show Git diff for unstaged or staged changes.", """{"type":"object","properties":{}}""", true, category = "Git"),
                    def("git_log", "Show recent Git commits.", """{"type":"object","properties":{"max":{"type":"integer"}}}""", true, category = "Git"),
                    def("git_add", "Stage files for commit.", """{"type":"object","properties":{"paths":{"type":"array","items":{"type":"string"}}},"required":["paths"]}""", false, category = "Git"),
                    def("git_commit", "Propose a Git commit (reviewed before executing).", """{"type":"object","properties":{"message":{"type":"string"}},"required":["message"]}""", false, requiresApproval = true, category = "Git"),
                    def("git_branch_list", "List local Git branches.", """{"type":"object","properties":{}}""", true, category = "Git"),
                    def("git_checkout_branch", "Switch to or create a local branch.", """{"type":"object","properties":{"name":{"type":"string"},"create":{"type":"boolean"}},"required":["name"]}""", false, category = "Git")
                )
            )
        }

        if (CommandRunner.availableWhitelisted(settings.allowedCommands).isNotEmpty()) {
            list.add(
                def("run_command", "Run a whitelisted local command (requires confirmation).", """{"type":"object","properties":{"command":{"type":"array","items":{"type":"string"}},"cwd":{"type":"string"},"timeout":{"type":"integer"}},"required":["command"]}""", false, requiresApproval = true, alwaysConfirm = true, category = "Process")
            )
        }

        if (settings.webToolsEnabled) {
            list.add(
                def("fetch_url", "GET-only HTTPS fetch from allowlisted domains.", """{"type":"object","properties":{"url":{"type":"string"}},"required":["url"]}""", true, category = "Web")
            )
        }

        return list
    }

    private fun def(
        name: String,
        desc: String,
        schema: String,
        readOnly: Boolean,
        requiresApproval: Boolean = false,
        alwaysConfirm: Boolean = false,
        category: String
    ) = ToolDefinition(name, desc, schema, readOnly, requiresApproval, alwaysConfirm, category)

    suspend fun execute(
        name: String,
        argumentsJson: String,
        toolCallId: String,
        ctx: ToolContext
    ): ToolExecutionOutcome = withContext(Dispatchers.IO) {
        val args = JsonUtils.parseObjectOrNull(argumentsJson)
            ?: return@withContext ToolExecutionOutcome.Immediate(
                "Malformed JSON arguments for tool '$name'. Please provide valid JSON matching the schema.",
                isError = true
            )

        runCatching {
            when (name) {
                "list_dir" -> execListDir(args, ctx)
                "read_file" -> execReadFile(args, ctx)
                "read_many" -> execReadMany(args, ctx)
                "write_file" -> execWriteFile(args, toolCallId, ctx)
                "apply_patch" -> execApplyPatch(args, toolCallId, ctx)
                "replace_in_file" -> execReplaceInFile(args, toolCallId, ctx)
                "create_dir" -> execCreateDir(args, toolCallId, ctx)
                "move_path" -> execMovePath(args, toolCallId, ctx)
                "delete_path" -> execDeletePath(args, toolCallId, ctx)
                "file_info" -> execFileInfo(args, ctx)
                "read_artifact" -> {
                    val id = args.stringOrNull("artifact_id") ?: return@runCatching err("Missing 'artifact_id'.")
                    val content = ctx.readArtifact(id) ?: return@runCatching err("Artifact '$id' not found.")
                    ToolExecutionOutcome.Immediate(content)
                }
                "grep" -> execGrep(args, ctx)
                "find_files" -> execFindFiles(args, ctx)
                "symbol_search" -> execSymbolSearch(args, ctx)
                "diff_files" -> execDiffFiles(args, ctx)
                "diff_against_original" -> execDiffOriginal(args, ctx)
                "count_lines_and_tokens" -> execCountLines(args, ctx)
                "detect_language" -> {
                    val p = args.stringOrNull("path") ?: return@runCatching err("Missing 'path'.")
                    ToolExecutionOutcome.Immediate(SyntaxHighlighter.detectLanguage(p).displayName)
                }
                "json_validate" -> execValidate(args, ctx, "json")
                "yaml_validate" -> execValidate(args, ctx, "yaml")
                "xml_validate" -> execValidate(args, ctx, "xml")
                "format_code" -> execFormatCode(args, toolCallId, ctx)
                "run_command" -> execRunCommand(args, ctx)
                "git_status" -> execGitStatus(ctx)
                "git_diff" -> execGitDiff(ctx)
                "git_log" -> execGitLog(args, ctx)
                "git_add" -> execGitAdd(args, ctx)
                "git_commit" -> execGitCommit(args, toolCallId, ctx)
                "git_branch_list" -> execGitBranches(ctx)
                "git_checkout_branch" -> execGitCheckout(args, ctx)
                "update_plan" -> {
                    val steps = args.stringList("steps")
                    if (steps.isEmpty()) return@runCatching err("'steps' must be a non-empty array.")
                    val done = (args["completed_indices"] as? kotlinx.serialization.json.JsonArray)
                        ?.mapNotNull { it.toString().toIntOrNull() }?.toSet() ?: emptySet()
                    ToolExecutionOutcome.PlanUpdate(steps, done)
                }
                "ask_user" -> {
                    val q = args.stringOrNull("question") ?: return@runCatching err("Missing 'question'.")
                    ToolExecutionOutcome.AskUser(q, args.stringList("options"))
                }
                "record_note" -> {
                    val k = args.stringOrNull("key") ?: return@runCatching err("Missing 'key'.")
                    val v = args.stringOrNull("value") ?: return@runCatching err("Missing 'value'.")
                    ctx.recordNote(k, v)
                    ToolExecutionOutcome.Immediate("Saved note '$k'.")
                }
                "read_notes" -> {
                    val notes = ctx.readNotes()
                    if (notes.isEmpty()) ToolExecutionOutcome.Immediate("(No workspace notes recorded)")
                    else ToolExecutionOutcome.Immediate(notes.entries.joinToString("\n") { "- ${it.key}: ${it.value}" })
                }
                "finish_task" -> {
                    val summary = args.stringOrNull("summary") ?: "Task finished."
                    ToolExecutionOutcome.FinishTask(summary)
                }
                "fetch_url" -> {
                    if (!ctx.settings.webToolsEnabled) return@runCatching err("Web tools are disabled in Settings.")
                    val url = args.stringOrNull("url") ?: return@runCatching err("Missing 'url'.")
                    webFetcher.fetchText(url, ctx.settings.webDomainAllowlist).fold(
                        onSuccess = { ToolExecutionOutcome.Immediate(it) },
                        onFailure = { err("fetch_url failed: ${it.message}") }
                    )
                }
                else -> err("Unknown tool: $name")
            }
        }.getOrElse { t ->
            ToolExecutionOutcome.Immediate("Tool '$name' error: ${t.message}", isError = true)
        }
    }

    private fun err(msg: String) = ToolExecutionOutcome.Immediate(msg, isError = true)

    private fun execListDir(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome {
        val rel = args.stringOrNull("path") ?: ""
        val recursive = args.booleanOrNull("recursive") ?: false
        val maxDepth = (args.intOrNull("max_depth") ?: 3).coerceIn(1, 8)
        val includeHidden = args.booleanOrNull("include_hidden") ?: false
        val target = ctx.guard.resolve(rel)
        if (!target.exists() || !target.isDirectory) return err("Directory not found: $rel")

        val lines = mutableListOf<String>()
        fun walk(dir: File, depth: Int) {
            if (lines.size >= 400) return
            val children = dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })).orEmpty()
            for (c in children) {
                if (!includeHidden && c.name.startsWith(".")) continue
                val cRel = ctx.guard.relativeToRoot(c)
                if (ctx.guard.isIgnored(cRel, c.isDirectory)) continue
                val suffix = if (c.isDirectory) "/" else " (${c.length()} B)"
                lines.add("${"  ".repeat(depth)}$cRel$suffix")
                if (recursive && c.isDirectory && depth + 1 < maxDepth) {
                    walk(c, depth + 1)
                }
                if (lines.size >= 400) break
            }
        }
        walk(target, 0)
        val out = if (lines.isEmpty()) "(empty directory)" else lines.joinToString("\n")
        return ToolExecutionOutcome.Immediate(JsonUtils.truncateWithMarker(out).first)
    }

    private fun execReadFile(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome {
        val rel = args.stringOrNull("path") ?: return err("Missing 'path'.")
        val file = ctx.guard.resolve(rel, allowRoot = false)
        if (!file.exists() || !file.isFile) return err("File not found: $rel")
        val sample = ByteArray(minOf(4096L, file.length()).toInt()).also {
            if (it.isNotEmpty()) file.inputStream().use { s -> s.read(it) }
        }
        if (FileEncodingUtils.isBinary(sample)) return err("Binary file refused: $rel (${file.length()} bytes). Use file_info instead.")
        if (file.length() <= 2_000_000L) {
            ctx.readFileHashes[rel] = JsonUtils.sha256Bytes(file.readBytes())
        }
        val start = args.intOrNull("start_line") ?: 1
        val end = args.intOrNull("end_line") ?: (start + 299)
        val (text, totalLines, truncated) = FileEncodingUtils.readPage(file, start, end)
        val note = if (truncated) "\n... [TRUNCATED output]" else ""
        return ToolExecutionOutcome.Immediate("File: $rel ($totalLines lines total, showing $start-$end)\n$text$note")
    }

    private fun execReadMany(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome {
        val paths = args.stringList("paths").take(12)
        if (paths.isEmpty()) return err("Provide at least one path in 'paths'.")
        val body = buildString {
            for (p in paths) {
                val res = execReadFile(JsonObject(mapOf("path" to kotlinx.serialization.json.JsonPrimitive(p))), ctx)
                appendLine("=== $p ===")
                appendLine((res as ToolExecutionOutcome.Immediate).output)
                appendLine()
            }
        }
        return ToolExecutionOutcome.Immediate(JsonUtils.truncateWithMarker(body, 16_000).first)
    }

    private fun execWriteFile(args: JsonObject, toolCallId: String, ctx: ToolContext): ToolExecutionOutcome {
        val rel = args.stringOrNull("path") ?: return err("Missing 'path'.")
        val content = args.stringOrNull("content") ?: return err("Missing 'content'.")
        if (ctx.guard.isProtected(rel)) {
            return err("Protected path rejected: '$rel'. Modify protected paths in Settings to override.")
        }
        val file = ctx.guard.resolve(rel, allowRoot = false)
        val exists = file.exists()
        val orig = if (exists && file.isFile) runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("") else ""
        val validation = SyntaxValidator.validateByExtension(rel, content)
        val warning = if (validation != null && !validation.valid) validation.message else null
        val stale = if (exists) journalService?.isStaleOnDisk(ctx.guard, rel, ctx.readFileHashes[rel]) == true else false
        val (diff, hunks) = DiffEngine.generateUnifiedDiff(rel, orig, content)
        val change = ProposedChange(
            id = UUID.randomUUID().toString(),
            sessionId = ctx.sessionId,
            workspaceId = ctx.workspace.id,
            toolCallId = toolCallId,
            changeType = if (exists) ChangeType.MODIFY_FILE else ChangeType.CREATE_FILE,
            relativePath = rel,
            originalContent = orig,
            proposedContent = content,
            originalHash = ctx.readFileHashes[rel],
            unifiedDiff = diff,
            hunks = hunks,
            validationWarning = warning,
            staleDiskWarning = stale,
            description = if (exists) "Modify $rel" else "Create $rel"
        )
        return ToolExecutionOutcome.Proposed(change, "Proposed ${change.description} (${hunks.size} hunk(s)). Waiting for review/approval.")
    }

    private fun execApplyPatch(args: JsonObject, toolCallId: String, ctx: ToolContext): ToolExecutionOutcome {
        val rel = args.stringOrNull("path") ?: return err("Missing 'path'.")
        val patch = args.stringOrNull("unified_diff") ?: return err("Missing 'unified_diff'.")
        if (ctx.guard.isProtected(rel)) return err("Protected path rejected: '$rel'.")
        val file = ctx.guard.resolve(rel, allowRoot = false)
        val orig = if (file.exists() && file.isFile) file.readText(Charsets.UTF_8) else ""
        val res = PatchEngine.applyUnifiedDiff(orig, patch)
        if (!res.success) {
            return err("Patch rejected for $rel: ${res.rejectedHunks.joinToString("; ")}")
        }
        val validation = SyntaxValidator.validateByExtension(rel, res.patchedContent)
        val stale = if (file.exists()) journalService?.isStaleOnDisk(ctx.guard, rel, ctx.readFileHashes[rel]) == true else false
        val (diff, hunks) = DiffEngine.generateUnifiedDiff(rel, orig, res.patchedContent)
        val change = ProposedChange(
            id = UUID.randomUUID().toString(),
            sessionId = ctx.sessionId,
            workspaceId = ctx.workspace.id,
            toolCallId = toolCallId,
            changeType = if (file.exists()) ChangeType.MODIFY_FILE else ChangeType.CREATE_FILE,
            relativePath = rel,
            originalContent = orig,
            proposedContent = res.patchedContent,
            originalHash = ctx.readFileHashes[rel],
            unifiedDiff = diff,
            hunks = hunks,
            validationWarning = validation?.takeIf { !it.valid }?.message,
            staleDiskWarning = stale,
            description = "Apply patch to $rel (${res.appliedHunks} hunk(s))"
        )
        return ToolExecutionOutcome.Proposed(change, "Proposed patch for $rel (${res.appliedHunks} hunk(s)).")
    }

    private fun execReplaceInFile(args: JsonObject, toolCallId: String, ctx: ToolContext): ToolExecutionOutcome {
        val rel = args.stringOrNull("path") ?: return err("Missing 'path'.")
        val oldText = args.stringOrNull("old_text") ?: return err("Missing 'old_text'.")
        val newText = args.stringOrNull("new_text") ?: return err("Missing 'new_text'.")
        val expected = args.intOrNull("expected_count") ?: 1
        if (ctx.guard.isProtected(rel)) return err("Protected path rejected: '$rel'.")
        val file = ctx.guard.resolve(rel, allowRoot = false)
        if (!file.exists()) return err("File not found: $rel")
        val orig = file.readText(Charsets.UTF_8)
        val count = orig.windowed(oldText.length, 1).count { it == oldText }
        if (count == 0) return err("old_text not found in $rel.")
        if (expected > 0 && count != expected) {
            return err("Expected $expected occurrence(s) of old_text in $rel, found $count.")
        }
        val updated = orig.replace(oldText, newText)
        val validation = SyntaxValidator.validateByExtension(rel, updated)
        val stale = journalService?.isStaleOnDisk(ctx.guard, rel, ctx.readFileHashes[rel]) == true
        val (diff, hunks) = DiffEngine.generateUnifiedDiff(rel, orig, updated)
        val change = ProposedChange(
            id = UUID.randomUUID().toString(),
            sessionId = ctx.sessionId,
            workspaceId = ctx.workspace.id,
            toolCallId = toolCallId,
            changeType = ChangeType.MODIFY_FILE,
            relativePath = rel,
            originalContent = orig,
            proposedContent = updated,
            originalHash = ctx.readFileHashes[rel],
            unifiedDiff = diff,
            hunks = hunks,
            validationWarning = validation?.takeIf { !it.valid }?.message,
            staleDiskWarning = stale,
            description = "Replace text in $rel ($count match(es))"
        )
        return ToolExecutionOutcome.Proposed(change, "Proposed replacement in $rel ($count match(es)).")
    }

    private fun execCreateDir(args: JsonObject, toolCallId: String, ctx: ToolContext): ToolExecutionOutcome {
        val rel = args.stringOrNull("path") ?: return err("Missing 'path'.")
        if (ctx.guard.isProtected(rel)) return err("Protected path rejected: '$rel'.")
        ctx.guard.resolve(rel, allowRoot = false)
        return ToolExecutionOutcome.Proposed(
            ProposedChange(
                id = UUID.randomUUID().toString(),
                sessionId = ctx.sessionId,
                workspaceId = ctx.workspace.id,
                toolCallId = toolCallId,
                changeType = ChangeType.CREATE_DIR,
                relativePath = rel,
                description = "Create directory $rel"
            ),
            "Proposed creating directory $rel."
        )
    }

    private fun execMovePath(args: JsonObject, toolCallId: String, ctx: ToolContext): ToolExecutionOutcome {
        val from = args.stringOrNull("from") ?: return err("Missing 'from'.")
        val to = args.stringOrNull("to") ?: return err("Missing 'to'.")
        if (ctx.guard.isProtected(from) || ctx.guard.isProtected(to)) return err("Protected path rejected.")
        val fromFile = ctx.guard.resolve(from, allowRoot = false)
        if (!fromFile.exists()) return err("Source not found: $from")
        ctx.guard.resolve(to, allowRoot = false)
        return ToolExecutionOutcome.Proposed(
            ProposedChange(
                id = UUID.randomUUID().toString(),
                sessionId = ctx.sessionId,
                workspaceId = ctx.workspace.id,
                toolCallId = toolCallId,
                changeType = ChangeType.MOVE_PATH,
                relativePath = from,
                targetPath = to,
                description = "Move $from -> $to"
            ),
            "Proposed moving $from to $to."
        )
    }

    private fun execDeletePath(args: JsonObject, toolCallId: String, ctx: ToolContext): ToolExecutionOutcome {
        val rel = args.stringOrNull("path") ?: return err("Missing 'path'.")
        if (ctx.guard.isProtected(rel)) return err("Protected path rejected: '$rel'.")
        val file = ctx.guard.resolve(rel, allowRoot = false)
        if (!file.exists()) return err("Path not found: $rel")
        val orig = if (file.isFile && file.length() <= 500_000L) runCatching { file.readText() }.getOrNull() else null
        return ToolExecutionOutcome.Proposed(
            ProposedChange(
                id = UUID.randomUUID().toString(),
                sessionId = ctx.sessionId,
                workspaceId = ctx.workspace.id,
                toolCallId = toolCallId,
                changeType = ChangeType.DELETE_FILE,
                relativePath = rel,
                originalContent = orig,
                description = "Delete $rel (move to trash)"
            ),
            "Proposed deleting $rel (always requires confirmation)."
        )
    }

    private fun execFileInfo(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome {
        val rel = args.stringOrNull("path") ?: return err("Missing 'path'.")
        val file = ctx.guard.resolve(rel)
        if (!file.exists()) return err("Not found: $rel")
        val m = FileEncodingUtils.metadataOf(file, rel, ctx.guard.isProtected(rel))
        return ToolExecutionOutcome.Immediate(
            buildString {
                appendLine("Path: ${m.relativePath}")
                appendLine("Size: ${m.sizeBytes} bytes")
                appendLine("MIME: ${m.mimeType}")
                appendLine("Lines: ${m.lineCount}")
                appendLine("Encoding: ${m.encoding.label}")
                appendLine("Line ending: ${m.lineEnding.label}")
                appendLine("Binary: ${m.isBinary}")
                appendLine("Protected: ${m.isProtected}")
                if (m.sha256.isNotBlank()) appendLine("SHA-256: ${m.sha256}")
            }.trimEnd()
        )
    }

    private fun execGrep(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome {
        val pattern = args.stringOrNull("pattern") ?: return err("Missing 'pattern'.")
        val baseRel = args.stringOrNull("path") ?: ""
        val isRegex = args.booleanOrNull("regex") ?: false
        val caseSens = args.booleanOrNull("case_sensitive") ?: false
        val includeGlob = args.stringOrNull("include_glob")
        val excludeGlob = args.stringOrNull("exclude_glob")
        val maxResults = (args.intOrNull("max_results") ?: 50).coerceIn(1, 200)

        val matcher = runCatching {
            val opts = if (caseSens) emptySet() else setOf(RegexOption.IGNORE_CASE)
            if (isRegex) Regex(pattern, opts) else Regex(Regex.escape(pattern), opts)
        }.getOrElse { return err("Invalid regex: ${it.message}") }

        val root = ctx.guard.resolve(baseRel)
        val hits = mutableListOf<String>()
        root.walkTopDown()
            .onEnter { dir ->
                val dRel = ctx.guard.relativeToRoot(dir)
                dRel.isEmpty() || !ctx.guard.isIgnored(dRel, true)
            }
            .filter { it.isFile && it.length() <= 1_000_000L }
            .forEach { file ->
                if (hits.size >= maxResults) return@forEach
                val rel = ctx.guard.relativeToRoot(file)
                if (ctx.guard.isIgnored(rel, false)) return@forEach
                if (!includeGlob.isNullOrBlank() && !PathGuard.matchesGlob(rel, includeGlob) && !PathGuard.matchesGlob(file.name, includeGlob)) return@forEach
                if (!excludeGlob.isNullOrBlank() && (PathGuard.matchesGlob(rel, excludeGlob) || PathGuard.matchesGlob(file.name, excludeGlob))) return@forEach
                val lines = runCatching { file.readLines() }.getOrNull() ?: return@forEach
                lines.forEachIndexed { idx, line ->
                    if (hits.size >= maxResults) return@forEachIndexed
                    if (matcher.containsMatchIn(line)) {
                        val before = lines.getOrNull(idx - 1)?.let { "  ${idx}: $it\n" }.orEmpty()
                        val after = lines.getOrNull(idx + 1)?.let { "\n  ${idx + 2}: $it" }.orEmpty()
                        hits.add("$rel:${idx + 1}\n$before> ${idx + 1}: ${line.take(200)}$after")
                    }
                }
            }
        val out = if (hits.isEmpty()) "No matches for '$pattern'." else hits.joinToString("\n---\n")
        return ToolExecutionOutcome.Immediate(JsonUtils.truncateWithMarker(out).first)
    }

    private fun execFindFiles(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome {
        val glob = args.stringOrNull("glob") ?: return err("Missing 'glob'.")
        val baseRel = args.stringOrNull("path") ?: ""
        val root = ctx.guard.resolve(baseRel)
        val found = mutableListOf<String>()
        root.walkTopDown()
            .onEnter { dir ->
                val dRel = ctx.guard.relativeToRoot(dir)
                dRel.isEmpty() || !ctx.guard.isIgnored(dRel, true)
            }
            .filter { it.isFile }
            .forEach { f ->
                val rel = ctx.guard.relativeToRoot(f)
                if (!ctx.guard.isIgnored(rel, false) &&
                    (PathGuard.matchesGlob(rel, glob) || PathGuard.matchesGlob(f.name, glob))
                ) {
                    found.add(rel)
                }
            }
        val out = if (found.isEmpty()) "No files matched '$glob'." else found.take(300).joinToString("\n")
        return ToolExecutionOutcome.Immediate(out)
    }

    private fun execSymbolSearch(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome {
        val name = args.stringOrNull("name").orEmpty()
        val kind = args.stringOrNull("kind").orEmpty()
        val matches = mutableListOf<SymbolSearchEngine.SymbolMatch>()
        ctx.guard.workspaceRoot.walkTopDown()
            .onEnter { dir ->
                val dRel = ctx.guard.relativeToRoot(dir)
                dRel.isEmpty() || !ctx.guard.isIgnored(dRel, true)
            }
            .filter { it.isFile && it.length() <= 500_000L }
            .forEach { file ->
                if (matches.size >= 100) return@forEach
                val rel = ctx.guard.relativeToRoot(file)
                if (ctx.guard.isIgnored(rel, false)) return@forEach
                val text = runCatching { file.readText() }.getOrNull() ?: return@forEach
                matches.addAll(SymbolSearchEngine.extract(rel, text, name, kind))
            }
        val header = "[Heuristic regex-based symbol search — may miss or misclassify symbols]\n"
        val body = if (matches.isEmpty()) "No symbols found."
        else matches.take(100).joinToString("\n") { "${it.path}:${it.line} [${it.kind}] ${it.name} — ${it.snippet}" }
        return ToolExecutionOutcome.Immediate(header + body)
    }

    private fun execDiffFiles(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome {
        val a = args.stringOrNull("path_a") ?: return err("Missing 'path_a'.")
        val b = args.stringOrNull("path_b") ?: return err("Missing 'path_b'.")
        val fa = ctx.guard.resolve(a, allowRoot = false)
        val fb = ctx.guard.resolve(b, allowRoot = false)
        if (!fa.exists() || !fb.exists()) return err("Both files must exist.")
        val (diff, _) = DiffEngine.generateUnifiedDiff("$a -> $b", fa.readText(), fb.readText())
        return ToolExecutionOutcome.Immediate(diff.ifBlank { "(Files are identical)" })
    }

    private suspend fun execDiffOriginal(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome {
        val p = args.stringOrNull("path") ?: return err("Missing 'path'.")
        val file = ctx.guard.resolve(p, allowRoot = false)
        val current = if (file.exists()) file.readText() else ""
        val orig = ctx.getOriginalForSession(p) ?: return ToolExecutionOutcome.Immediate("No pre-task snapshot recorded for $p.")
        val (diff, _) = DiffEngine.generateUnifiedDiff(p, orig, current)
        return ToolExecutionOutcome.Immediate(diff.ifBlank { "(No changes since original)" })
    }

    private fun execCountLines(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome {
        val p = args.stringOrNull("path") ?: return err("Missing 'path'.")
        val file = ctx.guard.resolve(p, allowRoot = false)
        if (!file.exists()) return err("File not found: $p")
        val text = file.readText()
        val lines = text.lines().size
        val tokens = JsonUtils.estimateTokens(text)
        return ToolExecutionOutcome.Immediate("$p: $lines lines, ${text.length} chars, ~$tokens estimated tokens.")
    }

    private fun execValidate(args: JsonObject, ctx: ToolContext, kind: String): ToolExecutionOutcome {
        val p = args.stringOrNull("path") ?: return err("Missing 'path'.")
        val file = ctx.guard.resolve(p, allowRoot = false)
        if (!file.exists()) return err("File not found: $p")
        val text = file.readText()
        val res = when (kind) {
            "json" -> SyntaxValidator.validateJson(text)
            "xml" -> SyntaxValidator.validateXml(text)
            else -> SyntaxValidator.validateYaml(text)
        }
        return ToolExecutionOutcome.Immediate(res.message, isError = !res.valid)
    }

    private fun execFormatCode(args: JsonObject, toolCallId: String, ctx: ToolContext): ToolExecutionOutcome {
        val p = args.stringOrNull("path") ?: return err("Missing 'path'.")
        val file = ctx.guard.resolve(p, allowRoot = false)
        if (!file.exists()) return err("File not found: $p")
        val orig = file.readText()
        val res = CodeFormatter.format(p, orig)
        if (!res.formatted) return ToolExecutionOutcome.Immediate(res.message)
        if (res.content == orig) return ToolExecutionOutcome.Immediate("$p is already formatted.")
        val (diff, hunks) = DiffEngine.generateUnifiedDiff(p, orig, res.content)
        return ToolExecutionOutcome.Proposed(
            ProposedChange(
                id = UUID.randomUUID().toString(),
                sessionId = ctx.sessionId,
                workspaceId = ctx.workspace.id,
                toolCallId = toolCallId,
                changeType = ChangeType.MODIFY_FILE,
                relativePath = p,
                originalContent = orig,
                proposedContent = res.content,
                unifiedDiff = diff,
                hunks = hunks,
                description = "Format $p"
            ),
            res.message + " Proposed as diff for review."
        )
    }

    private fun execRunCommand(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome {
        val cmd = args.stringList("command")
        if (cmd.isEmpty()) return err("Missing 'command' array.")
        val cwdRel = args.stringOrNull("cwd").orEmpty()
        val cwd = ctx.guard.resolve(cwdRel)
        val timeout = args.intOrNull("timeout") ?: 15
        return ToolExecutionOutcome.CommandRequest(cmd, cwd, timeout)
    }

    private fun execGitStatus(ctx: ToolContext): ToolExecutionOutcome =
        gitManager.status(ctx.guard.workspaceRoot).fold(
            onSuccess = { s ->
                ToolExecutionOutcome.Immediate(
                    "Branch: ${s.branch}\nClean: ${s.isClean}\nStaged: ${s.staged}\nModified: ${s.modified}\nUntracked: ${s.untracked}"
                )
            },
            onFailure = { err("git_status failed: ${it.message}") }
        )

    private fun execGitDiff(ctx: ToolContext): ToolExecutionOutcome =
        gitManager.diff(ctx.guard.workspaceRoot).fold(
            onSuccess = { ToolExecutionOutcome.Immediate(JsonUtils.truncateWithMarker(it).first) },
            onFailure = { err("git_diff failed: ${it.message}") }
        )

    private fun execGitLog(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome =
        gitManager.log(ctx.guard.workspaceRoot, args.intOrNull("max") ?: 15).fold(
            onSuccess = { commits ->
                val text = if (commits.isEmpty()) "(No commits yet)"
                else commits.joinToString("\n") { "${it.shortId} ${it.author}: ${it.message.lines().first()}" }
                ToolExecutionOutcome.Immediate(text)
            },
            onFailure = { err("git_log failed: ${it.message}") }
        )

    private fun execGitAdd(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome =
        gitManager.add(ctx.guard.workspaceRoot, args.stringList("paths")).fold(
            onSuccess = { ToolExecutionOutcome.Immediate(it) },
            onFailure = { err("git_add failed: ${it.message}") }
        )

    private fun execGitCommit(args: JsonObject, toolCallId: String, ctx: ToolContext): ToolExecutionOutcome {
        val msg = args.stringOrNull("message") ?: return err("Missing 'message'.")
        return ToolExecutionOutcome.Proposed(
            ProposedChange(
                id = UUID.randomUUID().toString(),
                sessionId = ctx.sessionId,
                workspaceId = ctx.workspace.id,
                toolCallId = toolCallId,
                changeType = ChangeType.GIT_COMMIT,
                relativePath = ".git",
                commitMessage = msg,
                description = "Git commit: ${msg.lines().first()}"
            ),
            "Proposed git commit: '${msg.lines().first()}'. Waiting for approval."
        )
    }

    private fun execGitBranches(ctx: ToolContext): ToolExecutionOutcome =
        gitManager.listBranches(ctx.guard.workspaceRoot).fold(
            onSuccess = { branches ->
                ToolExecutionOutcome.Immediate(
                    branches.joinToString("\n") { if (it.isCurrent) "* ${it.name}" else "  ${it.name}" }
                        .ifBlank { "(No branches yet)" }
                )
            },
            onFailure = { err("git_branch_list failed: ${it.message}") }
        )

    private fun execGitCheckout(args: JsonObject, ctx: ToolContext): ToolExecutionOutcome {
        val name = args.stringOrNull("name") ?: return err("Missing 'name'.")
        val create = args.booleanOrNull("create") ?: false
        return gitManager.checkoutBranch(ctx.guard.workspaceRoot, name, create).fold(
            onSuccess = { ToolExecutionOutcome.Immediate(it) },
            onFailure = { err("git_checkout_branch failed: ${it.message}") }
        )
    }
}
