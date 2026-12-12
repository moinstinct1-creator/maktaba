package app.maktaba.reader.pdf

import app.maktaba.reader.data.OcrText
import java.io.File

/**
 * A page of a PDF read from the file's own text layer, in the shape the reader already speaks:
 * words as fractions of the page, top left first, so a page of text behaves exactly like a page of
 * a scanned book that «النصّاص» has read. A page with no text layer gives nothing, and the reader
 * falls back to reading its picture.
 */
object PdfTextPage {

    /** The file's words on a page, or null when the page carries no text of its own. */
    fun words(pdf: PdfFile, index: Int): List<OcrText.Word>? {
        val page = PdfText.read(pdf, index) ?: return null
        if (page.words.isEmpty()) return null
        val width = page.width.coerceAtLeast(1f)
        val height = page.height.coerceAtLeast(1f)
        return page.words.mapNotNull { word ->
            val left = (word.left / width).coerceIn(0f, 1f)
            val right = (word.right / width).coerceIn(0f, 1f)
            val top = ((height - word.bottom) / height).coerceIn(0f, 1f)
            val bottom = ((height - word.top) / height).coerceIn(0f, 1f)
            if (right <= left || bottom <= top) {
                null
            } else {
                OcrText.Word(word.text, left, top, right, bottom)
            }
        }.ifEmpty { null }
    }

    /** The index a printed page's own table of contents gives, when the file has one. */
    fun outline(file: File): List<PdfOutline.Entry> = PdfOutline.read(file)

    /**
     * The table of contents printed on a page of the book — «فهرس الموضوعات» — read as entries.
     * A page qualifies when most of its lines end in a number, and the first of them is found by
     * the title it carries. Each entry is then placed on the page where its own title begins, so
     * the printed number is never trusted on its own: it is only a hint when nothing matches.
     */
    fun contents(pdf: PdfFile, pages: Int): List<PdfOutline.Entry> {
        val limit = minOf(pages, 20)
        val texts = ArrayList<PdfText.Page?>(limit)
        for (index in 0 until limit) texts += PdfText.read(pdf, index)
        var found: Pair<Int, List<Pair<String, Int>>>? = null
        for (index in 0 until limit) {
            val page = texts[index] ?: continue
            val lines = page.lines.filter { it.isNotBlank() }
            if (lines.size < 3) continue
            val numbered = lines.mapNotNull { line -> numbered(line) }
            if (numbered.size < 3 || numbered.size * 2 < lines.size) continue
            val head = lines.first()
            val titled = HEADINGS.any { head.contains(it) }
            if (!titled && numbered.size < 5) continue
            found = index to numbered
            break
        }
        val hit = found ?: return emptyList()
        val (tocPage, entries) = hit
        // Where each title really begins: the first page whose opening lines carry it.
        val starts = HashMap<String, Int>()
        for (index in tocPage + 1 until pages) {
            val page = texts.getOrNull(index) ?: PdfText.read(pdf, index) ?: continue
            val head = page.lines.take(4).joinToString(" ")
            for ((title, _) in entries) {
                if (starts.containsKey(title)) continue
                if (head.contains(title.take(12))) starts[title] = index
            }
        }
        // A printed number is the book's own count, and a running head repeats a title on every
        // page of its chapter, so the number is what is followed once the gap between it and the
        // page it points at is known from the first entry that can be found.
        var offset: Int? = null
        for ((title, printed) in entries) {
            val at = starts[title] ?: continue
            offset = at - printed
            break
        }
        val out = ArrayList<PdfOutline.Entry>(entries.size)
        for ((title, printed) in entries) {
            val at = offset?.let { printed + it } ?: starts[title]
            if (at != null && at in 0 until pages) out += PdfOutline.Entry(title, at, 0)
        }
        return out
    }

    private fun numbered(line: String): Pair<String, Int>? {
        val match = TRAILING.find(line.trim()) ?: return null
        val digits = match.groupValues[1].map { ch ->
            if (ch in '٠'..'٩') ('0' + (ch - '٠')) else ch
        }.joinToString("")
        val number = digits.toIntOrNull() ?: return null
        val title = line.trim().substring(0, match.range.first).trim()
            .trimEnd('ـ', '…', '.', '·', ' ')
        if (title.length < 2) return null
        return title to number
    }

    private val TRAILING = Regex("(\\d{1,4}|[٠-٩]{1,4})\\s*$")
    private val HEADINGS = listOf("فهرس", "محتويات", "المحتويات", "الموضوعات", "الأبواب", "الفصول")
}
