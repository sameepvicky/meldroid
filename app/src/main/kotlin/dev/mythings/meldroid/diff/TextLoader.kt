package dev.mythings.meldroid.diff

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/**
 * Decodes a text file for comparison. Binary detection is deliberately
 * conservative: a NUL byte in the first 8 KiB is the only automatic rejection.
 */
object TextLoader {
    private const val BINARY_PROBE_BYTES = 8 * 1024

    fun fromBytes(bytes: ByteArray): LoadedText {
        val probeLength = minOf(bytes.size, BINARY_PROBE_BYTES)
        val binary = (0 until probeLength).any { bytes[it] == 0.toByte() }
        if (binary) {
            return LoadedText(
                lines = emptyList(),
                encoding = "binary",
                hadTrailingNewline = false,
                binary = true,
            )
        }

        val (decoded, encoding) = decode(bytes)
        val withoutBom = decoded.removePrefix("\uFEFF")
        val normalized = withoutBom.replace("\r\n", "\n").replace('\r', '\n')
        val hadTrailingNewline = normalized.endsWith("\n")
        val lines = when {
            normalized.isEmpty() -> emptyList()
            hadTrailingNewline -> normalized.dropLast(1).split('\n')
            else -> normalized.split('\n')
        }

        return LoadedText(
            lines = lines,
            encoding = encoding,
            hadTrailingNewline = hadTrailingNewline,
            binary = false,
        )
    }

    private fun decode(bytes: ByteArray): Pair<String, String> {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString() to "UTF-8"
        } catch (_: Exception) {
            String(bytes, Charsets.ISO_8859_1) to "ISO-8859-1"
        }
    }
}
