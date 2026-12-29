package com.example.core.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.example.core.model.Workspace
import com.example.core.model.WorkspaceKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Manages workspaces stored in app-private storage, imported safely from ZIP archives,
 * or linked from Storage Access Framework (ACTION_OPEN_DOCUMENT_TREE).
 */
class WorkspaceRepository(
    private val context: Context,
    private val workspaceDao: WorkspaceDao
) {
    private val workspacesBaseDir = File(context.filesDir, "workspaces").apply { mkdirs() }
    private val maxZipBytes = 100L * 1024L * 1024L // 100 MB safety cap
    private val maxZipEntries = 5_000

    suspend fun ensureStarterWorkspace(): Workspace = withContext(Dispatchers.IO) {
        val existing = workspaceDao.getAll()
        if (existing.isNotEmpty()) return@withContext with(EntityMappers) { existing.first().toModel() }

        val dir = File(workspacesBaseDir, "starter-kotlin-app").apply { mkdirs() }
        File(dir, "src/main/kotlin").mkdirs()
        File(dir, "src/test/kotlin").mkdirs()

        File(dir, "README.md").writeText(
            """
            # Starter Kotlin Project

            This is a local starter workspace created by **Nexus Code** so you can explore the file tree,
            syntax-highlighted editor, diff reviewer, search tools, and agent workflow right away.

            ## Next Steps
            - Configure an LLM provider in **Providers** (OpenAI, Anthropic, Gemini, Ollama, etc.).
            - Open your own folder with **Open Folder (SAF)** or import a **ZIP archive**.
            - Start a coding task and review every proposed diff before applying.
            """.trimIndent() + "\n"
        )
        File(dir, ".gitignore").writeText("build/\n.gradle/\n*.log\n")
        File(dir, "config.json").writeText(
            """
            {
              "appName": "StarterService",
              "version": "1.0.0",
              "retryLimit": 3,
              "features": {
                "metrics": true,
                "debugLogging": false
              }
            }
            """.trimIndent() + "\n"
        )
        File(dir, "src/main/kotlin/Greeter.kt").writeText(
            """
            package demo

            /**
             * Formats greetings and basic summary statistics.
             */
            class Greeter(private val prefix: String = "Hello") {
                fun greet(name: String): String {
                    val cleaned = name.trim().ifEmpty { "developer" }
                    return "${'$'}prefix, ${'$'}cleaned!"
                }

                fun summarize(names: List<String>): String {
                    return names.joinToString("\n") { greet(it) }
                }
            }
            """.trimIndent() + "\n"
        )
        File(dir, "src/main/kotlin/Main.kt").writeText(
            """
            package demo

            fun main() {
                val greeter = Greeter("Welcome")
                println(greeter.greet("Nexus Code"))
            }
            """.trimIndent() + "\n"
        )
        File(dir, "src/test/kotlin/GreeterTest.kt").writeText(
            """
            package demo

            fun testBlankNameFallsBack() {
                val result = Greeter().greet("   ")
                check(result == "Hello, developer!") { "Unexpected: ${'$'}result" }
            }
            """.trimIndent() + "\n"
        )

        val ws = Workspace(
            id = "starter-workspace",
            name = "Starter Kotlin App",
            kind = WorkspaceKind.LOCAL_PRIVATE,
            rootPath = dir.canonicalPath,
            isGitRepo = File(dir, ".git").exists()
        )
        with(EntityMappers) { workspaceDao.upsert(ws.toEntity()) }
        ws
    }

    suspend fun importZip(uri: Uri, displayName: String? = null): Result<Workspace> = withContext(Dispatchers.IO) {
        runCatching {
            val id = UUID.randomUUID().toString()
            val safeName = (displayName ?: "Imported Project")
                .removeSuffix(".zip")
                .replace(Regex("[^A-Za-z0-9._ -]"), "_")
                .ifBlank { "project" }
            val destDir = File(workspacesBaseDir, "${safeName.lowercase().replace(' ', '-')}-${id.take(6)}").apply { mkdirs() }
            val canonicalBase = destDir.canonicalFile
            val basePrefix = canonicalBase.path.trimEnd(File.separatorChar) + File.separator

            var totalBytes = 0L
            var entryCount = 0

            context.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        entryCount++
                        if (entryCount > maxZipEntries) {
                            throw SecurityException("ZIP exceeds maximum file count ($maxZipEntries).")
                        }
                        val name = entry.name.replace('\\', '/')
                        if (name.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(name) || name.contains("..")) {
                            throw SecurityException("Blocked unsafe ZIP entry path: $name")
                        }
                        val outFile = File(canonicalBase, name).canonicalFile
                        if (outFile.path != canonicalBase.path && !outFile.path.startsWith(basePrefix)) {
                            throw SecurityException("Blocked zip-slip entry: $name")
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                val buf = ByteArray(8192)
                                var read = zis.read(buf)
                                while (read != -1) {
                                    totalBytes += read
                                    if (totalBytes > maxZipBytes) {
                                        throw SecurityException("ZIP exceeds maximum extracted size (100 MB).")
                                    }
                                    fos.write(buf, 0, read)
                                    read = zis.read(buf)
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: throw IllegalStateException("Could not open selected ZIP stream.")

            // Unwrap single top-level directory if present
            val topChildren = destDir.listFiles()?.toList().orEmpty()
            val effectiveRoot = if (topChildren.size == 1 && topChildren.first().isDirectory) {
                topChildren.first()
            } else {
                destDir
            }

            val ws = Workspace(
                id = id,
                name = safeName,
                kind = WorkspaceKind.LOCAL_PRIVATE,
                rootPath = effectiveRoot.canonicalPath,
                isGitRepo = File(effectiveRoot, ".git").exists()
            )
            with(EntityMappers) { workspaceDao.upsert(ws.toEntity()) }
            ws
        }
    }

    suspend fun openSafTree(treeUri: Uri): Result<Workspace> = withContext(Dispatchers.IO) {
        runCatching {
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, takeFlags)
            }
            val doc = DocumentFile.fromTreeUri(context, treeUri)
            val name = doc?.name?.ifBlank { "Linked Folder" } ?: "Linked Folder"
            val id = UUID.randomUUID().toString()
            // Sync a mirrored working cache inside app-private storage so PathGuard, JGit, and atomic writes work safely
            val mirrorDir = File(workspacesBaseDir, "saf-${id.take(8)}").apply { mkdirs() }
            if (doc != null) {
                copySafToMirror(doc, mirrorDir, depth = 0, maxDepth = 4)
            }
            val ws = Workspace(
                id = id,
                name = name,
                kind = WorkspaceKind.SAF_TREE,
                rootPath = mirrorDir.canonicalPath,
                treeUri = treeUri.toString(),
                isGitRepo = File(mirrorDir, ".git").exists()
            )
            with(EntityMappers) { workspaceDao.upsert(ws.toEntity()) }
            ws
        }
    }

    private fun copySafToMirror(dir: DocumentFile, dest: File, depth: Int, maxDepth: Int) {
        if (depth > maxDepth) return
        val maxFiles = 300
        var copied = 0
        for (child in dir.listFiles()) {
            if (copied >= maxFiles) break
            val childName = child.name ?: continue
            if (childName == "build" || childName == "node_modules" || childName == ".gradle") continue
            if (childName.contains("..") || childName.contains("/")) continue
            val out = File(dest, childName)
            if (child.isDirectory) {
                out.mkdirs()
                copySafToMirror(child, out, depth + 1, maxDepth)
            } else if (child.isFile && child.length() <= 2_000_000L) {
                runCatching {
                    context.contentResolver.openInputStream(child.uri)?.use { input ->
                        FileOutputStream(out).use { output -> input.copyTo(output) }
                    }
                    copied++
                }
            }
        }
    }

    fun getTrashDir(workspace: Workspace): File =
        File(context.filesDir, "trash/${workspace.id}").apply { mkdirs() }

    fun moveToTrash(guard: PathGuard, workspace: Workspace, relativePath: String): Boolean {
        val target = guard.resolve(relativePath, allowRoot = false)
        if (!target.exists()) return false
        val trashDir = getTrashDir(workspace)
        val encodedRel = relativePath.replace('/', '|')
        val dest = File(trashDir, "${System.currentTimeMillis()}__$encodedRel")
        return target.renameTo(dest) || (target.copyRecursively(dest, overwrite = true) && target.deleteRecursively())
    }

    fun listTrash(workspace: Workspace): List<Pair<File, String>> {
        val trashDir = getTrashDir(workspace)
        return trashDir.listFiles()
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                val rel = file.name.substringAfter("__", file.name).replace('|', '/')
                file to rel
            } ?: emptyList()
    }

    fun restoreFromTrash(guard: PathGuard, trashFile: File, originalRelativePath: String): Boolean {
        val dest = guard.resolve(originalRelativePath, allowRoot = false)
        dest.parentFile?.mkdirs()
        return trashFile.renameTo(dest) || (trashFile.copyRecursively(dest, overwrite = true) && trashFile.deleteRecursively())
    }

    suspend fun refreshGitFlag(workspace: Workspace): Workspace {
        val hasGit = File(workspace.rootPath, ".git").exists()
        return if (hasGit != workspace.isGitRepo) {
            val updated = workspace.copy(isGitRepo = hasGit)
            with(EntityMappers) { workspaceDao.upsert(updated.toEntity()) }
            updated
        } else workspace
    }

    suspend fun setRemoteGitEnabled(workspace: Workspace, enabled: Boolean): Workspace {
        val updated = workspace.copy(remoteGitEnabled = enabled)
        with(EntityMappers) { workspaceDao.upsert(updated.toEntity()) }
        return updated
    }

    suspend fun touchWorkspace(workspace: Workspace) {
        with(EntityMappers) { workspaceDao.upsert(workspace.copy(lastOpenedAtMs = System.currentTimeMillis()).toEntity()) }
    }

    suspend fun createFromTemplate(name: String, template: WorkspaceTemplate, initGit: Boolean = true): Result<Workspace> =
        withContext(Dispatchers.IO) {
            runCatching {
                val id = UUID.randomUUID().toString()
                val safeName = name.trim().ifBlank { template.label }
                val slug = safeName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "project" }
                val dir = File(workspacesBaseDir, "$slug-${id.take(6)}")
                WorkspaceTemplates.populate(dir, template, safeName)
                if (initGit) {
                    runCatching {
                        org.eclipse.jgit.api.Git.init().setDirectory(dir).call().use { git ->
                            git.add().addFilepattern(".").call()
                            git.commit()
                                .setMessage("Initial commit from ${template.label} template")
                                .setAuthor("Nexus Code", "local@nexus.dev")
                                .setCommitter("Nexus Code", "local@nexus.dev")
                                .call()
                        }
                    }
                }
                val ws = Workspace(
                    id = id,
                    name = safeName,
                    kind = WorkspaceKind.LOCAL_PRIVATE,
                    rootPath = dir.canonicalPath,
                    isGitRepo = File(dir, ".git").exists()
                )
                with(EntityMappers) { workspaceDao.upsert(ws.toEntity()) }
                ws
            }
        }

    suspend fun cloneGitWorkspace(remoteUrl: String, displayName: String? = null): Result<Workspace> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanUrl = remoteUrl.trim()
                require(cleanUrl.startsWith("https://")) { "Only HTTPS Git URLs are allowed for cloning." }
                val inferred = cleanUrl.substringAfterLast('/').removeSuffix(".git").ifBlank { "cloned-repo" }
                val safeName = (displayName?.takeIf { it.isNotBlank() } ?: inferred).replace(Regex("[^A-Za-z0-9._ -]"), "_")
                val id = UUID.randomUUID().toString()
                val dest = File(workspacesBaseDir, "${safeName.lowercase().replace(' ', '-')}-${id.take(6)}")
                com.example.core.tools.JGitManager().cloneRepository(cleanUrl, dest).getOrThrow()
                val ws = Workspace(
                    id = id,
                    name = safeName,
                    kind = WorkspaceKind.LOCAL_PRIVATE,
                    rootPath = dest.canonicalPath,
                    isGitRepo = File(dest, ".git").exists()
                )
                with(EntityMappers) { workspaceDao.upsert(ws.toEntity()) }
                ws
            }
        }

    fun loadProjectInstructions(workspace: Workspace): String {
        val root = File(workspace.rootPath)
        val candidates = listOf("ANVIL.md", "AGENTS.md", "CLAUDE.md", ".anvilrules")
        return buildString {
            candidates.forEach { name ->
                val f = File(root, name)
                if (f.exists() && f.isFile && f.length() <= 32_000L) {
                    val content = runCatching { f.readText(Charsets.UTF_8).trim() }.getOrDefault("")
                    if (content.isNotEmpty()) {
                        appendLine("## $name")
                        appendLine(content)
                        appendLine()
                    }
                }
            }
        }.trim()
    }

    suspend fun deleteWorkspace(workspace: Workspace) {
        workspaceDao.deleteById(workspace.id)
    }
}
