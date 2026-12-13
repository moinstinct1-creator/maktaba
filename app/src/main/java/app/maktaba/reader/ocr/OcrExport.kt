package app.maktaba.reader.ocr

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import app.maktaba.reader.data.OcrText
import java.io.File
import kotlin.math.abs

/**
 * «النصّاص» out of the app: the words a page gave, put back into lines and paragraphs as a text
 * file he keeps. The lines are rebuilt from the boxes the words sat in, because a line of a book is
 * a row of words on the page, not a string the engine happened to return in one piece.
 */
object OcrExport {

    /**
     * One page as lines. A line is a row of words on the page, so the words are grouped by the
     * height they sit at and the lines run from the top down; inside a line the order is the
     * direction of its own words — right to left for Arabic, left to right for English — because
     * the order the words arrive in depends on how the page was read, not on how it is written.
     */
    fun pageText(words: List<OcrText.Word>): String {
        if (words.isEmpty()) return ""
        val rows = ArrayList<MutableList<OcrText.Word>>()
        for (word in words.sortedBy { it.top }) {
            val row = rows.lastOrNull()
            val height = (word.bottom - word.top).coerceAtLeast(0.0005f)
            val sameRow = row != null && abs(row.first().top - word.top) <= height * 0.6f
            if (sameRow) row!!.add(word) else rows.add(mutableListOf(word))
        }
        return rows.joinToString("\n") { row ->
            val ordered = if (isRightToLeft(row)) row.sortedByDescending { it.left } else row.sortedBy { it.left }
            ordered.joinToString(" ") { it.text.trim() }
        }
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    /** A row is read right to left when most of its words are written in Arabic letters. */
    private fun isRightToLeft(row: List<OcrText.Word>): Boolean {
        var arabic = 0
        for (word in row) {
            if (word.text.any { it in '\u0600'..'\u06FF' || it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFF' }) {
                arabic++
            }
        }
        return arabic * 2 > row.size
    }

    /**
     * The block the recognised words fill, as one box of page fractions: left, top, right, bottom.
     * A word whose box is degenerate or off the page is not counted — a note anchored to a box that
     * is not there is a note on the wrong place. Null when no word on the page has a usable box.
     */
    fun blockBox(words: List<OcrText.Word>): FloatArray? {
        var left = Float.MAX_VALUE
        var top = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        var any = false
        for (word in words) {
            if (!word.left.isFinite() || !word.top.isFinite()) continue
            if (!word.right.isFinite() || !word.bottom.isFinite()) continue
            if (word.right - word.left <= 0f || word.bottom - word.top <= 0f) continue
            if (word.left < -0.02f || word.top < -0.02f) continue
            if (word.right > 1.02f || word.bottom > 1.02f) continue
            any = true
            if (word.left < left) left = word.left
            if (word.top < top) top = word.top
            if (word.right > right) right = word.right
            if (word.bottom > bottom) bottom = word.bottom
        }
        if (!any) return null
        return floatArrayOf(
            left.coerceIn(0f, 1f),
            top.coerceIn(0f, 1f),
            right.coerceIn(0f, 1f),
            bottom.coerceIn(0f, 1f),
        )
    }

    /** One page as a file in the downloads folder, named after the book and the page. */
    fun exportPage(
        context: Context,
        title: String,
        page: Int,
        words: List<OcrText.Word>,
    ): Result<Uri> = runCatching {
        val text = pageText(words)
        if (text.isBlank()) error("لا نصّ في هذه الصفحة ليُصدَّر.")
        val name = "${safe(title)} — الصفحة ${page + 1}.txt"
        write(context, name, text.toByteArray(Charsets.UTF_8))
    }

    /**
     * Every page that has been read, in page order, under its own heading. A page that was never
     * read is left out rather than exported empty, and the number of pages is said in the head.
     */
    fun exportBook(
        context: Context,
        bookId: String,
        title: String,
        pages: List<Int> = OcrText.pagesRead(context, bookId),
    ): Result<Uri> = runCatching {
        val read = pages.sorted().mapNotNull { page ->
            val words = OcrText.everyWord(context, bookId, page)
            val text = pageText(words)
            if (text.isBlank()) null else page to text
        }
        if (read.isEmpty()) error("لا صفحات مقروءة في هذا الكتاب بعد.")
        val body = buildString {
            append("# ").append(title.ifBlank { "كتاب" }).append('\n')
            append("الصفحات المقروءة: ").append(read.size).append(" من ").append(pages.maxOrNull()?.plus(1) ?: 0).append('\n')
            for ((page, text) in read) {
                append('\n').append("## الصفحة ").append(page + 1).append('\n')
                append(text).append('\n')
            }
        }
        write(context, "${safe(title)} — نصّ مقروء.txt", body.toByteArray(Charsets.UTF_8))
    }

    /** A book title is not a file name: the characters a file system refuses are made spaces. */
    private fun safe(title: String): String =
        title.trim().ifBlank { "كتاب" }.replace(Regex("[/\\\\:*?\"<>|]"), " ").take(60)

    private fun write(context: Context, name: String, bytes: ByteArray): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("تعذّر إنشاء الملف في التنزيلات")
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: error("تعذّرت الكتابة في التنزيلات")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        }
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
            "",
        )
        dir.mkdirs()
        val out = File(dir, name)
        out.writeBytes(bytes)
        return Uri.fromFile(out)
    }
}
