package com.example.core.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Sandboxed command runner strictly limited to user-whitelisted commands
 * whose binaries (or workspace Gradle wrapper via /system/bin/sh) actually exist on this Android device.
 */
object CommandRunner {

    data class CommandResult(
        val exitCode: Int,
        val output: String,
        val truncated: Boolean,
        val timedOut: Boolean
    )

    val candidateCommands = listOf(
        "sh", "git", "gradle", "gradlew", "python3", "node", "ls", "cat", "pwd", "find", "grep", "echo", "mkdir"
    )

    fun resolveBinary(commandName: String, cwd: File? = null): File? {
        val trimmed = commandName.trim().substringBefore(' ')
        if (trimmed.isEmpty()) return null

        // Workspace-local Gradle wrapper (e.g. "./gradlew" or "gradlew")
        if ((trimmed == "./gradlew" || trimmed == "gradlew") && cwd != null) {
            val wrapper = File(cwd, "gradlew")
            if (wrapper.exists() && wrapper.isFile) return wrapper
        }

        if (trimmed.contains('/')) return null
        val pathDirs = (System.getenv("PATH") ?: "/system/bin:/system/xbin").split(':')
        for (dir in pathDirs) {
            val f = File(dir, trimmed)
            if (f.exists() && f.canExecute()) return f
        }
        return null
    }

    fun normalizeExecutableKey(commandName: String): String {
        val trimmed = commandName.trim().substringBefore(' ')
        return if (trimmed == "./gradlew") "gradlew" else trimmed
    }

    fun isExecutableAvailable(commandName: String, cwd: File? = null): Boolean {
        val key = normalizeExecutableKey(commandName)
        if (key == "gradlew") {
            val wrapper = cwd?.let { File(it, "gradlew") }
            return wrapper != null && wrapper.exists() && resolveBinary("sh", cwd) != null
        }
        return resolveBinary(key, cwd) != null
    }

    fun availableWhitelisted(allowedCommands: Set<String>, cwd: File? = null): List<String> =
        allowedCommands.filter { isExecutableAvailable(it, cwd) }.sorted()

    fun detectDeviceBinaries(): Map<String, String?> =
        candidateCommands.associateWith { cmd ->
            if (cmd == "gradlew") {
                resolveBinary("sh")?.let { "via ${it.absolutePath} (workspace ./gradlew)" }
            } else {
                resolveBinary(cmd)?.absolutePath
            }
        }

    suspend fun run(
        args: List<String>,
        cwd: File,
        allowedCommands: Set<String>,
        timeoutSeconds: Int = 15,
        maxOutputChars: Int = 12_000
    ): Result<CommandResult> = runStreaming(
        args = args,
        cwd = cwd,
        allowedCommands = allowedCommands,
        timeoutSeconds = timeoutSeconds,
        maxOutputChars = maxOutputChars
    )

    suspend fun runStreaming(
        args: List<String>,
        cwd: File,
        allowedCommands: Set<String>,
        timeoutSeconds: Int = 30,
        maxOutputChars: Int = 24_000,
        gradleUserHome: File? = null,
        processHolder: AtomicReference<Process?>? = null,
        onOutputChunk: ((String) -> Unit)? = null
    ): Result<CommandResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(args.isNotEmpty()) { "Command cannot be empty." }
            val rawExecutable = args.first()
            val executableKey = normalizeExecutableKey(rawExecutable)
            require(executableKey in allowedCommands || rawExecutable in allowedCommands) {
                "Command '$rawExecutable' is not whitelisted in Settings."
            }

            val cmd: List<String> = if (executableKey == "gradlew") {
                val wrapper = File(cwd, "gradlew")
                require(wrapper.exists() && wrapper.isFile) {
                    "No './gradlew' wrapper found in ${cwd.name}."
                }
                val shBinary = resolveBinary("sh", cwd)
                    ?: throw IllegalStateException("Shell '/system/bin/sh' is required to run './gradlew' on Android.")
                listOf(shBinary.absolutePath, wrapper.absolutePath) + args.drop(1)
            } else {
                val binary = resolveBinary(executableKey, cwd)
                    ?: throw IllegalStateException("Binary '$rawExecutable' is not available on this Android device.")
                listOf(binary.absolutePath) + args.drop(1)
            }

            val pb = ProcessBuilder(cmd)
                .directory(cwd)
                .redirectErrorStream(true)

            val env = pb.environment()
            env["PWD"] = cwd.absolutePath
            env["TERM"] = "xterm-256color"
            env["COLORTERM"] = "truecolor"
            if (gradleUserHome != null) {
                gradleUserHome.mkdirs()
                env["GRADLE_USER_HOME"] = gradleUserHome.absolutePath
            }

            val process = pb.start()
            processHolder?.set(process)
            val buf = StringBuilder()
            var truncated = false
            val readerThread = Thread {
                runCatching {
                    process.inputStream.bufferedReader().use { r ->
                        val chunk = CharArray(512)
                        var n = r.read(chunk)
                        while (n != -1) {
                            val str = String(chunk, 0, n)
                            if (buf.length < maxOutputChars) {
                                val take = minOf(n, maxOutputChars - buf.length)
                                buf.append(chunk, 0, take)
                                if (take < n) truncated = true
                            } else {
                                truncated = true
                            }
                            onOutputChunk?.invoke(str)
                            n = r.read(chunk)
                        }
                    }
                }
            }.apply { isDaemon = true; start() }

            val finished = process.waitFor(timeoutSeconds.coerceIn(1, 300).toLong(), TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
            }
            readerThread.join(1000)
            processHolder?.compareAndSet(process, null)
            val out = if (truncated) buf.toString() + "\n... [OUTPUT TRUNCATED]" else buf.toString()
            CommandResult(
                exitCode = if (finished) process.exitValue() else -1,
                output = out,
                truncated = truncated,
                timedOut = !finished
            )
        }
    }
}
