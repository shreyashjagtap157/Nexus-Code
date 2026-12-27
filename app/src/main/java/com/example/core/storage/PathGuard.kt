package com.example.core.storage

import com.example.core.model.AppSettings
import java.io.File
import java.nio.file.Files
import java.text.Normalizer

class PathSecurityException(message: String) : SecurityException(message)

/**
 * Single canonical path guard for all workspace file operations.
 * Blocks absolute paths, null bytes, traversal segments, Unicode NFC/NFD tricks,
 * and symlinks that escape the workspace root.
 */
class PathGuard(
    val workspaceRoot: File,
    private val protectedPatterns: List<String> = AppSettings.defaultProtectedPaths,
    private val userIgnorePatterns: List<String> = AppSettings.defaultIgnorePatterns,
    private val appPrivateDataDir: File? = null,
    private val caseInsensitiveCheck: Boolean = false
) {
    private val canonicalRoot: File = workspaceRoot.canonicalFile
    private val canonicalRootPath: String = canonicalRoot.path.trimEnd(File.separatorChar) + File.separator
    private val gitIgnoreRules: List<String> by lazy { loadGitIgnore() }

    fun resolve(relativePath: String, allowRoot: Boolean = true): File {
        val normalizedInput = Normalizer.normalize(relativePath, Normalizer.Form.NFC)
        if (normalizedInput.contains('\u0000')) {
            throw PathSecurityException("Null byte in path rejected: $relativePath")
        }
        val trimmed = normalizedInput.replace('\\', '/').trim()
        if (trimmed.isEmpty() || trimmed == ".") {
            if (allowRoot) return canonicalRoot
            throw PathSecurityException("Path cannot be empty or workspace root")
        }
        if (trimmed.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(trimmed)) {
            throw PathSecurityException("Absolute paths are not allowed: $relativePath")
        }
        val segments = trimmed.split("/").filter { it.isNotEmpty() && it != "." }
        if (segments.any { it == ".." }) {
            throw PathSecurityException("Path traversal ('..') is not allowed: $relativePath")
        }

        val candidate = File(canonicalRoot, segments.joinToString(File.separator))
        // Follow symlinks for the deepest existing ancestor to catch symlink escapes even for new files
        val canonicalCandidate = resolveCanonicalWithExistingAncestor(candidate)

        val candidatePath = if (caseInsensitiveCheck) {
            canonicalCandidate.path.lowercase()
        } else {
            canonicalCandidate.path
        }
        val rootPath = if (caseInsensitiveCheck) {
            canonicalRoot.path.lowercase()
        } else {
            canonicalRoot.path
        }
        val rootPrefix = if (caseInsensitiveCheck) {
            canonicalRootPath.lowercase()
        } else {
            canonicalRootPath
        }

        val insideRoot = candidatePath == rootPath || candidatePath.startsWith(rootPrefix)
        if (!insideRoot) {
            throw PathSecurityException("Path escapes workspace root: $relativePath")
        }

        if (candidate.exists() && isSymlinkEscaping(candidate)) {
            throw PathSecurityException("Symlink escapes workspace root: $relativePath")
        }

        appPrivateDataDir?.let { priv ->
            val privCanonical = priv.canonicalPath.trimEnd(File.separatorChar) + File.separator
            // Allow workspace inside private dir if workspaceRoot itself lives inside it,
            // but block escaping to sibling app-private directories (like shared_prefs / databases)
            val rootInPriv = canonicalRoot.path.startsWith(privCanonical)
            if (!rootInPriv && canonicalCandidate.path.startsWith(privCanonical)) {
                throw PathSecurityException("Access to app private data directory is blocked: $relativePath")
            }
        }

        return canonicalCandidate
    }

    fun relativeToRoot(file: File): String {
        val canonical = file.canonicalFile
        val path = canonical.path
        val root = canonicalRoot.path
        return when {
            path == root -> ""
            path.startsWith(canonicalRootPath) -> path.removePrefix(canonicalRootPath).replace(File.separatorChar, '/')
            else -> throw PathSecurityException("File is outside workspace root: $path")
        }
    }

    fun isProtected(relativePath: String): Boolean {
        val norm = relativePath.replace('\\', '/').trimStart('/')
        if (norm.isEmpty()) return false
        val name = norm.substringAfterLast('/')
        return protectedPatterns.any { pat -> matchesGlob(norm, pat) || matchesGlob(name, pat) }
    }

    fun isIgnored(relativePath: String, isDir: Boolean = false): Boolean {
        val norm = relativePath.replace('\\', '/').trimStart('/')
        if (norm.isEmpty()) return false
        val parts = norm.split('/')
        val allRules = userIgnorePatterns + gitIgnoreRules
        return allRules.any { rawRule ->
            val rule = rawRule.trim()
            if (rule.isEmpty() || rule.startsWith("#") || rule.startsWith("!")) return@any false
            val dirOnly = rule.endsWith("/")
            if (dirOnly && !isDir) {
                val stripped = rule.trimEnd('/')
                return@any parts.dropLast(1).any { matchesGlob(it, stripped) }
            }
            val cleaned = rule.trim('/').removePrefix("./")
            matchesGlob(norm, cleaned) || parts.any { matchesGlob(it, cleaned) }
        }
    }

    private fun resolveCanonicalWithExistingAncestor(target: File): File {
        var current: File? = target.absoluteFile
        val trailing = ArrayDeque<String>()
        while (current != null && !current.exists()) {
            trailing.addFirst(current.name)
            current = current.parentFile
        }
        val base = (current ?: canonicalRoot).canonicalFile
        return if (trailing.isEmpty()) base else File(base, trailing.joinToString(File.separator)).canonicalFile
    }

    private fun isSymlinkEscaping(file: File): Boolean {
        return runCatching {
            val path = file.toPath()
            if (Files.isSymbolicLink(path)) {
                val target = file.canonicalFile.path
                val lowerTarget = if (caseInsensitiveCheck) target.lowercase() else target
                val lowerRoot = if (caseInsensitiveCheck) canonicalRoot.path.lowercase() else canonicalRoot.path
                val lowerPrefix = if (caseInsensitiveCheck) canonicalRootPath.lowercase() else canonicalRootPath
                lowerTarget != lowerRoot && !lowerTarget.startsWith(lowerPrefix)
            } else {
                false
            }
        }.getOrDefault(false)
    }

    private fun loadGitIgnore(): List<String> {
        val gi = File(canonicalRoot, ".gitignore")
        if (!gi.exists() || !gi.isFile) return emptyList()
        return runCatching { gi.readLines() }.getOrDefault(emptyList())
    }

    companion object {
        fun matchesGlob(path: String, glob: String): Boolean {
            if (glob.isBlank()) return false
            val normalizedGlob = glob.replace('\\', '/')
            val regex = buildString {
                append('^')
                var i = 0
                while (i < normalizedGlob.length) {
                    val c = normalizedGlob[i]
                    when {
                        c == '*' && i + 1 < normalizedGlob.length && normalizedGlob[i + 1] == '*' -> {
                            append(".*")
                            i += 2
                            if (i < normalizedGlob.length && normalizedGlob[i] == '/') i++
                        }
                        c == '*' -> {
                            append("[^/]*")
                            i++
                        }
                        c == '?' -> {
                            append("[^/]")
                            i++
                        }
                        c in ".+^$()[]{}|\\" -> {
                            append('\\').append(c)
                            i++
                        }
                        else -> {
                            append(c)
                            i++
                        }
                    }
                }
                append('$')
            }
            return Regex(regex, RegexOption.IGNORE_CASE).matches(path)
        }
    }
}
