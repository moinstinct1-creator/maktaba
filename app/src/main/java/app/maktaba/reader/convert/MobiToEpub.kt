package app.maktaba.reader.convert

import java.io.ByteArrayOutputStream

/**
 * A MOBI or an AZW3 in, an EPUB out.
 *
 * Both are the same old Palm database: a table of records, a header that says how the text is
 * packed, and the text itself as markup. The packing is undone here by hand, and what comes out is
 * laid into an EPUB, one part of the book per chapter.
 *
 * A file packed in a way that cannot be undone is refused with its reason, rather than opened as a
 * page of rubble.
 */
object MobiToEpub {

    /** What came of trying to read a file: a book, or the reason there is none. */
    sealed class Result {
        class Book(val epub: ByteArray) : Result()
        class Refused(val reason: String) : Result()
    }

    fun convert(bytes: ByteArray, title: String): Result = runCatching { read(bytes, title) }
        .getOrElse { Result.Refused("ملف MOBI تالف أو غير مكتمل، فلم يُضَف.") }

    private fun read(bytes: ByteArray, title: String): Result {
        if (bytes.size < 200) return Result.Refused("ملف MOBI تالف أو غير مكتمل، فلم يُضَف.")
        val recordCount = be16(bytes, 76)
        if (recordCount <= 0 || recordCount > 8192) {
            return Result.Refused("ملف MOBI تالف أو غير مكتمل، فلم يُضَف.")
        }
        val offsets = IntArray(recordCount + 1)
        for (i in 0..recordCount) {
            val at = 78 + i * 8
            if (at + 4 > bytes.size) return Result.Refused("ملف MOBI تالف أو غير مكتمل، فلم يُضَف.")
            offsets[i] = be32(bytes, at)
        }
        val first = offsets[0]
        if (first < 0 || first + 40 > bytes.size) {
            return Result.Refused("ملف MOBI تالف أو غير مكتمل، فلم يُضَف.")
        }
        val compression = be16(bytes, first)
        val textLength = be32(bytes, first + 4)
        val textRecords = be16(bytes, first + 8)
        val encryption = be16(bytes, first + 12)
        // 6 is the older layout, 8 the newer one. The two keep their text differently, and the
        // difference is only in where one part of the book ends and the next begins.
        val version = be32(bytes, first + 36)

        if (encryption != 0) return Result.Refused("الملف مقفل بحمايةٍ من النسخ، فلم يُضَف.")
        if (compression == 17480) {
            return Result.Refused("ضغط هذا الملف (HUFF/CDIC) لا يُقرأ في المكتبة بعد.")
        }
        if (compression != 1 && compression != 2) {
            return Result.Refused("ضغط هذا الملف غير معروف، فلم يُضَف.")
        }
        if (textRecords <= 0 || textRecords > recordCount) {
            return Result.Refused("ملف MOBI تالف أو غير مكتمل، فلم يُضَف.")
        }

        val text = ByteArrayOutputStream(textLength.coerceIn(1024, 64 * 1024 * 1024))
        for (index in 1..textRecords) {
            val start = offsets[index]
            val end = offsets[index + 1]
            if (start < 0 || end > bytes.size || end <= start) continue
            val chunk = bytes.copyOfRange(start, end)
            if (compression == 1) text.write(chunk) else text.write(decompress(chunk, textLength))
        }
        val raw = String(text.toByteArray(), Charsets.UTF_8)
        if (raw.isBlank()) return Result.Refused("نصّ هذا الملف مخزّن بطريقة لا تُقرأ في المكتبة بعد.")

        // The newer layout holds each part of the book twice: an empty shell that carries only the
        // head, then the part's own markup after it. Cutting at every shell gives the parts back,
        // one chapter each. The older layout is one stream with its own page breaks in it.
        val parts = if (version >= 8) {
            raw.split(Regex("(?i)<\\?xml[^>]*\\?>")).map { clean(it) }
        } else {
            clean(raw).split(Regex("(?i)<mbp:pagebreak\\s*/?>")).map { it.trim() }
        }
        val chapters = parts.filter { part -> part.contains('<') && hasWords(part) }
        if (chapters.isEmpty()) {
            return Result.Refused("نصّ هذا الملف مخزّن بطريقة لا تُقرأ في المكتبة بعد.")
        }

        val builder = EpubBuilder(
            title = title,
            author = "",
            language = if (raw.any { it in '\u0600'..'\u06FF' }) "ar" else "en",
        )
        chapters.forEachIndexed { index, part -> builder.chapter("c${index + 1}.xhtml", part) }
        return Result.Book(builder.build())
    }

    /** PalmDOC's compression undone: literals, back-references, and a space before a capital. */
    private fun decompress(data: ByteArray, expected: Int): ByteArray {
        val out = ByteArray(expected.coerceIn(1024, 64 * 1024 * 1024))
        var written = 0
        var i = 0
        fun put(value: Int) {
            if (written < out.size) out[written] = value.toByte()
            written++
        }
        fun at(index: Int): Int = if (index in out.indices) out[index].toInt() and 0xFF else 0
        while (i < data.size) {
            val c = data[i++].toInt() and 0xFF
            when {
                c == 0 -> put(0)
                c <= 8 -> {
                    repeat(c) { if (i < data.size) put(data[i++].toInt() and 0xFF) }
                }
                c <= 0x7F -> put(c)
                c <= 0xBF -> {
                    if (i >= data.size) break
                    val pair = (c shl 8) or (data[i++].toInt() and 0xFF)
                    val distance = (pair shr 3) and 0x7FF
                    val length = (pair and 0x07) + 3
                    if (distance == 0) break
                    var from = written - distance
                    repeat(length) {
                        put(at(from))
                        from++
                    }
                }
                else -> {
                    put(' '.code)
                    put(c xor 0x80)
                }
            }
        }
        return out.copyOf(written.coerceAtMost(out.size))
    }

    /**
     * The book's own markup, kept; the parts that only its original reader understood, gone. A
     * picture that points inside the MOBI file itself cannot be found from an EPUB, so it is left
     * out rather than shown as a broken frame.
     */
    private fun clean(part: String): String = part
        .replace(Regex("(?is)<style.*?</style>"), "")
        .replace(Regex("(?is)<script.*?</script>"), "")
        .replace(Regex("(?is)<head.*?</head>"), "")
        .replace(Regex("(?is)<\\?xml[^>]*\\?>"), "")
        .replace(Regex("(?is)<!DOCTYPE[^>]*>"), "")
        .replace(Regex("(?is)</?(html|body)[^>]*>"), "")
        .replace(Regex("(?is)<img[^>]*src=\"kindle:[^\"]*\"[^>]*>"), "")
        .replace(Regex("(?is)<link[^>]*>"), "")
        // A stray byte or two left over from the packing is not a word, and shows on the page as a
        // box.
        .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]"), "")
        .trim()

    /** True when the part holds words rather than markup, a stylesheet or a stray byte. */
    private fun hasWords(part: String): Boolean {
        val text = part.replace(Regex("(?is)<[^>]*>"), " ").replace(Regex("\\s+"), " ")
        return Regex("[\\p{L}\\p{N}]").containsMatchIn(text)
    }

    private fun be16(bytes: ByteArray, at: Int): Int =
        ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)

    private fun be32(bytes: ByteArray, at: Int): Int =
        ((bytes[at].toInt() and 0xFF) shl 24) or
            ((bytes[at + 1].toInt() and 0xFF) shl 16) or
            ((bytes[at + 2].toInt() and 0xFF) shl 8) or
            (bytes[at + 3].toInt() and 0xFF)
}
