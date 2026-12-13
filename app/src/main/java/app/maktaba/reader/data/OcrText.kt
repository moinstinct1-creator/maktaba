package app.maktaba.reader.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The text of a page of a PDF, read once and kept: every word with the box it sat in, as fractions
 * of the page's width and height, in reading order. It is what makes a scanned page selectable, and
 * it is the same material a PDF to EPUB or DOCX conversion would need later — page, words, boxes,
 * order — so nothing here is shaped around selection alone.
 */
object OcrText {

    /** One recognised word, and where it lies on the page. */
    data class Word(
        val text: String,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    )

    private fun folder(context: Context, bookId: String): File =
        File(context.filesDir, "ocr/$bookId").apply { mkdirs() }

    private fun file(context: Context, bookId: String, page: Int): File =
        File(folder(context, bookId), "$page.json")

    fun words(context: Context, bookId: String, page: Int): List<Word>? {
        val file = file(context, bookId, page)
        if (!file.isFile) return null
        // A file with no words in it is a page that was never really read: it is treated as absent,
        // so an older build's empty record can never stand in the way of reading it again.
        val held = read(file)
        return if (held.isNullOrEmpty()) null else held
    }

    fun save(context: Context, bookId: String, page: Int, words: List<Word>) {
        runCatching { file(context, bookId, page).writeText(json(words)) }
    }

    /**
     * A part of the page, in «تمرير»: the strip that was on the screen is read on its own and kept
     * on its own, so scrolling reads each strip once and never again. [band] is its number, and the
     * strip itself is a quarter of the page with a tenth of a page of overlap on either side.
     */
    fun bandWords(context: Context, bookId: String, page: Int, band: Int): List<Word>? {
        val file = File(folder(context, bookId), "$page.$band.json")
        if (!file.isFile) return null
        return read(file)
    }

    fun saveBand(context: Context, bookId: String, page: Int, band: Int, words: List<Word>) {
        runCatching { File(folder(context, bookId), "$page.$band.json").writeText(json(words)) }
    }

    /** Every strip of the page that has been read, merged, with the overlaps taken out once. */
    fun everyWord(context: Context, bookId: String, page: Int): List<Word> {
        val whole = words(context, bookId, page)
        if (whole != null && whole.isNotEmpty()) return whole
        val folder = folder(context, bookId)
        val strips = folder.listFiles()
            ?.filter { it.name.startsWith("$page.") && it.name.endsWith(".json") }
            ?.sortedBy { it.name }
            .orEmpty()
        if (strips.isEmpty()) return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<Word>()
        for (strip in strips) {
            for (word in read(strip).orEmpty()) {
                // The strips overlap by a tenth of the page: a word in the seam is kept once.
                val key = word.text + "|" + (word.left * 500).toInt() + "|" + (word.top * 500).toInt()
                if (seen.add(key)) out.add(word)
            }
        }
        return out.sortedWith(compareBy({ it.top }, { it.left }))
    }

    private fun read(file: File): List<Word>? = runCatching {
        val array = JSONObject(file.readText()).optJSONArray("words") ?: JSONArray()
        val out = ArrayList<Word>(array.length())
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            out += Word(
                text = item.optString("t"),
                left = item.optDouble("l").toFloat(),
                top = item.optDouble("t0").toFloat(),
                right = item.optDouble("r").toFloat(),
                bottom = item.optDouble("b").toFloat(),
            )
        }
        out
    }.getOrNull()

    private fun json(words: List<Word>): String {
        val array = JSONArray()
        for (word in words) {
            array.put(
                JSONObject()
                    .put("t", word.text)
                    .put("l", word.left.toDouble())
                    .put("t0", word.top.toDouble())
                    .put("r", word.right.toDouble())
                    .put("b", word.bottom.toDouble()),
            )
        }
        return JSONObject().put("words", array).toString()
    }

    /** The page as one line of text, in the order it was read. */
    fun text(words: List<Word>): String = words.joinToString(" ") { it.text }

    /** The pages of this book that have been read, in order: what an export can be made of. */
    fun pagesRead(context: Context, bookId: String): List<Int> =
        folder(context, bookId).listFiles()
            ?.mapNotNull { it.name.removeSuffix(".json").toIntOrNull() }
            ?.distinct()
            ?.sorted()
            .orEmpty()

    /** True when a page has been read already, so a second look costs nothing. */
    fun has(context: Context, bookId: String, page: Int): Boolean = file(context, bookId, page).isFile
}
