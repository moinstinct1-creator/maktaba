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
        return runCatching {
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
    }

    fun save(context: Context, bookId: String, page: Int, words: List<Word>) {
        runCatching {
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
            file(context, bookId, page).writeText(JSONObject().put("words", array).toString())
        }
    }

    /** The page as one line of text, in the order it was read. */
    fun text(words: List<Word>): String = words.joinToString(" ") { it.text }

    /** True when a page has been read already, so a second look costs nothing. */
    fun has(context: Context, bookId: String, page: Int): Boolean = file(context, bookId, page).isFile
}
