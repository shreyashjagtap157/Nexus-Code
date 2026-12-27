package com.example.core.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Sandboxed command runner strictly limited to user-whitelisted commands
 * whose binaries actually exist on this Android device.
 */
object CommandRunner {

    data class CommandResult(
        val exitCode: Int,
        val output: String,
        val truncated: Boolean,
        val timedOut: Boolean
    )

    val candidateCommands = listOf("sh", "git", "python3", "node", "ls", "echo")

    fun resolveBinary(commandName: String): File? {
        val base = commandName.trim().substringBefore(' ')
        if (base.isEmpty() || base.contains('/')) return null
        val pathDirs = (System.getenv("PATH") ?: "/system/bin:/system/xbin").split(':')
        for (dir in pathDirs) {
            val f = File(dir, base)
            if (f.exists() && f.canExecute()) return f
        }
        return null
    }

    fun availableWhitelisted(allowedCommands: Set<String>): List<String> =
        allowedCommands.filter { resolveBinary(it) != null }.sorted()

    fun detectDeviceBinaries(): Map<String, String?> =
        candidateCommands.associateWith { resolveBinary(it)?.absolutePath }

    suspend fun run(
        args: List<String>,
        cwd: File,
        allowedCommands: Set<String>,
        timeoutSeconds: Int = 15,
        maxOutputChars: Int = 12_000
    ): Result<CommandResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(args.isNotEmpty()) { "Command cannot be empty." }
            val executable = args.first()
            require(executable in allowedCommands) {
                "Command '$executable' is not whitelisted in Settings."
            }
            val binary = resolveBinary(executable)
                ?: throw IllegalStateException("Binary '$executable' is not available on this Android device.")

            val cmd = listOf(binary.absolutePath) + args.drop(1)
            val pb = ProcessBuilder(cmd)
                .directory(cwd)
                .redirectErrorStream(true)
            val process = pb.start()
            val buf = StringBuilder()
            var truncated = false
            val readerThread = Thread {
                runCatching {
                    process.inputStream.bufferedReader().use { r ->
                        val chunk = CharArray(1024)
                        var n = r.read(chunk)
                        while (n != -1) {
                            if (buf.length < maxOutputChars) {
                                val take = minOf(n, maxOutputChars - buf.length)
                                buf.append(chunk, 0, take)
                                if (take < n) truncated = true
                            } else {
                                truncated = true
                            }
                            n = r.read(chunk)
                        }
                    }
                }
            }.apply { isDaemon = true; start() }

            val finished = process.waitFor(timeoutSeconds.coerceIn(1, 60).toLong(), TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
            }
            readerThread.join(1000)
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
