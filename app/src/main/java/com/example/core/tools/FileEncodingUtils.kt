package com.example.core.tools

import com.example.core.model.FileEncoding
import com.example.core.model.FileMetadata
import com.example.core.model.JsonUtils
import com.example.core.model.LineEnding
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object FileEncodingUtils {

    data class DecodedText(
        val text: String,
        val encoding: FileEncoding,
        val lineEnding: LineEnding
    )

    fun detectEncoding(bytes: ByteArray): FileEncoding {
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return FileEncoding.UTF_16_LE
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return FileEncoding.UTF_16_BE
        }
        return runCatching {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(java.nio.ByteBuffer.wrap(bytes))
            FileEncoding.UTF_8
        }.getOrDefault(FileEncoding.LATIN_1)
    }

    fun isBinary(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        if (bytes.size >= 2 &&
            ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))
        ) {
            return false // UTF-16 BOM text
        }
        val sample = bytes.take(8192)
        if (sample.any { it.toInt() == 0 }) return true
        val nonPrintable = sample.count { b ->
            val v = b.toInt() and 0xFF
            v < 9 || (v in 14..31)
        }
        return nonPrintable.toDouble() / sample.size > 0.25
    }

    fun decode(bytes: ByteArray): DecodedText {
        val encoding = detectEncoding(bytes)
        val charset: Charset = when (encoding) {
            FileEncoding.UTF_8 -> Charsets.UTF_8
            FileEncoding.UTF_16_LE -> Charsets.UTF_16LE
            FileEncoding.UTF_16_BE -> Charsets.UTF_16BE
            FileEncoding.LATIN_1 -> Charsets.ISO_8859_1
        }
        var text = String(bytes, charset)
        if (text.startsWith("\uFEFF")) text = text.removePrefix("\uFEFF")
        val eol = if (text.contains("\r\n")) LineEnding.CRLF else LineEnding.LF
        return DecodedText(text, encoding, eol)
    }

    fun readPage(file: File, startLine: Int, endLine: Int): Triple<String, Int, Boolean> {
        val safeStart = startLine.coerceAtLeast(1)
        val safeEnd = endLine.coerceAtLeast(safeStart)
        val out = StringBuilder()
        var currentLine = 0
        var truncated = false
        file.bufferedReader(Charsets.UTF_8).use { reader ->
            var line = reader.readLine()
            while (line != null) {
                currentLine++
                if (currentLine in safeStart..safeEnd) {
                    if (out.length < 48_000) {
                        out.append(currentLine).append(": ").append(line).append('\n')
                    } else {
                        truncated = true
                    }
                }
                line = reader.readLine()
            }
        }
        return Triple(out.toString().trimEnd('\n'), currentLine, truncated)
    }

    fun hexPreview(file: File, maxBytes: Int = 512): String {
        val buf = ByteArray(minOf(maxBytes.toLong(), file.length()).toInt())
        RandomAccessFile(file, "r").use { raf -> raf.readFully(buf) }
        return buildString {
            var offset = 0
            while (offset < buf.size) {
                val chunk = buf.sliceArray(offset until minOf(offset + 16, buf.size))
                append("%04X  ".format(offset))
                append(chunk.joinToString(" ") { "%02X".format(it) }.padEnd(47))
                append("  ")
                append(chunk.map { b ->
                    val c = b.toInt() and 0xFF
                    if (c in 32..126) c.toChar() else '.'
                }.joinToString(""))
                appendLine()
                offset += 16
            }
            if (file.length() > maxBytes) {
                appendLine("... [showing first $maxBytes of ${file.length()} bytes]")
            }
        }
    }

    fun metadataOf(file: File, relativePath: String, isProtected: Boolean): FileMetadata {
        val sample = ByteArray(minOf(8192L, file.length()).toInt())
        if (sample.isNotEmpty()) {
            file.inputStream().use { it.read(sample) }
        }
        val binary = isBinary(sample)
        val encoding = if (binary) FileEncoding.LATIN_1 else detectEncoding(sample)
        val sampleStr = if (!binary) String(sample, Charsets.UTF_8) else ""
        val eol = if (sampleStr.contains("\r\n")) LineEnding.CRLF else LineEnding.LF
        val lineCount = if (!binary && file.isFile && file.length() <= 5_000_000L) {
            runCatching { file.useLines { it.count() } }.getOrDefault(0)
        } else 0
        val sha = if (file.isFile && file.length() <= 5_000_000L) {
            runCatching { JsonUtils.sha256Bytes(file.readBytes()) }.getOrDefault("")
        } else ""
        return FileMetadata(
            relativePath = relativePath,
            name = file.name,
            sizeBytes = file.length(),
            lastModifiedMs = file.lastModified(),
            mimeType = guessMime(file.name, binary),
            lineCount = lineCount,
            encoding = encoding,
            lineEnding = eol,
            isBinary = binary,
            sha256 = sha,
            isProtected = isProtected
        )
    }

    private fun guessMime(name: String, binary: Boolean): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "kt", "kts" -> "text/x-kotlin"
            "java" -> "text/x-java-source"
            "js", "mjs" -> "text/javascript"
            "ts", "tsx" -> "text/typescript"
            "py" -> "text/x-python"
            "json" -> "application/json"
            "xml", "svg" -> "application/xml"
            "yaml", "yml" -> "application/yaml"
            "md" -> "text/markdown"
            "go" -> "text/x-go"
            "rs" -> "text/x-rust"
            "c", "h" -> "text/x-c"
            "cpp", "hpp" -> "text/x-c++"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            else -> if (binary) "application/octet-stream" else "text/plain"
        }
    }
}
