package com.example.polyfile.data.document.parser

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/**
 * Reads text files of unknown encoding: BOM first, then strict UTF-8, then Windows-1252.
 */
internal object TextDecoder {
    private val WINDOWS_1252: Charset = Charset.forName("windows-1252")

    /** Returns the decoded text and whether it was cut off at [maxBytes]. */
    fun read(file: File, maxBytes: Int): Pair<String, Boolean> {
        val truncated = file.length() > maxBytes
        val bytes = file.inputStream().use { input ->
            val buffer = ByteArray(minOf(file.length(), maxBytes.toLong()).toInt())
            var size = 0
            while (size < buffer.size) {
                val count = input.read(buffer, size, buffer.size - size)
                if (count < 0) break
                size += count
            }
            buffer.copyOf(size)
        }
        return decode(if (truncated) dropPartialCharacter(bytes) else bytes) to truncated
    }

    fun decode(bytes: ByteArray): String = when {
        bytes.startsWith(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        bytes.startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        bytes.startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, WINDOWS_1252)
        }
    }

    /** Removes a UTF-8 sequence that was cut in half, so that strict decoding still succeeds. */
    private fun dropPartialCharacter(bytes: ByteArray): ByteArray {
        var start = bytes.size - 1
        while (start > 0 && bytes.size - start < 4 && bytes[start].toInt() and 0xC0 == 0x80) start--
        if (start < 0) return bytes
        val lead = bytes[start].toInt() and 0xFF
        val length = when {
            lead >= 0xF0 -> 4
            lead >= 0xE0 -> 3
            lead >= 0xC0 -> 2
            else -> 1
        }
        return if (start + length > bytes.size) bytes.copyOf(start) else bytes
    }

    private fun ByteArray.startsWith(vararg prefix: Int): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it].toByte() }
}
