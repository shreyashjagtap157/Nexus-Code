package com.example

import com.example.core.storage.PathGuard
import com.example.core.storage.PathSecurityException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.text.Normalizer

class PathGuardTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun allowsRelativeFileInsideRoot() {
        val root = tempFolder.newFolder("ws")
        val guard = PathGuard(root)
        val resolved = guard.resolve("src/main/Main.kt")
        assertTrue(resolved.canonicalPath.startsWith(root.canonicalPath))
    }

    @Test(expected = PathSecurityException::class)
    fun blocksTraversalSegments() {
        val root = tempFolder.newFolder("ws")
        PathGuard(root).resolve("../outside.txt")
    }

    @Test(expected = PathSecurityException::class)
    fun blocksAbsolutePaths() {
        val root = tempFolder.newFolder("ws")
        PathGuard(root).resolve("/etc/passwd")
    }

    @Test(expected = PathSecurityException::class)
    fun blocksNullByte() {
        val root = tempFolder.newFolder("ws")
        PathGuard(root).resolve("foo\u0000.kt")
    }

    @Test
    fun blocksEscapingSymlink() {
        val root = tempFolder.newFolder("ws")
        val outside = tempFolder.newFile("secret.txt")
        val link = File(root, "escape_link.txt")
        runCatching { Files.createSymbolicLink(link.toPath(), outside.toPath()) }.onSuccess {
            var threw = false
            try {
                PathGuard(root).resolve("escape_link.txt")
            } catch (_: PathSecurityException) {
                threw = true
            }
            assertTrue("Expected symlink escape rejection", threw)
        }
    }

    @Test
    fun normalizesUnicodeAndChecksProtectedAndIgnoredPaths() {
        val root = tempFolder.newFolder("ws")
        File(root, ".gitignore").writeText("*.log\ndist/\n")
        val guard = PathGuard(root)

        val nfd = Normalizer.normalize("café.kt", Normalizer.Form.NFD)
        val resolved = guard.resolve(nfd)
        assertTrue(resolved.name.contains("caf"))

        assertTrue(guard.isProtected(".git/config"))
        assertTrue(guard.isProtected("keys/release.jks"))
        assertFalse(guard.isProtected("src/App.kt"))

        assertTrue(guard.isIgnored("debug.log"))
        assertTrue(guard.isIgnored("dist", isDir = true))
        assertTrue(guard.isIgnored("node_modules/pkg/index.js"))
    }

    @Test
    fun caseInsensitiveRootComparisonWorks() {
        val root = tempFolder.newFolder("Workspace")
        val guard = PathGuard(root, caseInsensitiveCheck = true)
        val f = guard.resolve("sub/file.kt")
        assertTrue(f.path.lowercase().startsWith(root.canonicalPath.lowercase()))
    }
}
