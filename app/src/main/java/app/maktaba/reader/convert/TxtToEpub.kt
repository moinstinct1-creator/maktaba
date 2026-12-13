package app.maktaba.reader.convert

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/**
 * A plain text file in, an EPUB out. A text file has no chapters, no pictures and no fonts, so the
 * book is the words themselves: every blank line starts a new paragraph, and the file is cut into
 * parts only so that one enormous chapter does not have to be laid out in one piece.
 */
object TxtToEpub {

    private const val PARAGRAPHS_PER_PART = 220

    fun convert(bytes: ByteArray, title: String): ByteArray? = runCatching {
        val text = decode(bytes)
        if (text.isBlank()) return null
        val paragraphs = text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split(Regex("\n[ \t]*\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (paragraphs.isEmpty()) return null

        val builder = EpubBuilder(title = title, author = "", language = "ar")
        paragraphs.chunked(PARAGRAPHS_PER_PART).forEachIndexed { index, chunk ->
            val html = buildString {
                chunk.forEach { paragraph ->
                    append("<p>")
                    append(escape(paragraph).replace("\n", "<br/>"))
                    append("</p>\n")
                }
            }
            builder.chapter("c${index + 1}.xhtml", html)
        }
        builder.build()
    }.getOrNull()

    /**
     * Arabic text files come in every encoding there is. A byte order mark is taken at its word;
     * otherwise the bytes are tried as UTF-8 and, when they are not valid UTF-8, read as the
     * Windows Arabic encoding that older files were written in.
     */
    private fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val strict = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        }.getOrNull()
        return strict ?: String(bytes, charset("windows-1256"))
    }

    private fun escape(text: String): String = xmlClean(text)
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
