package app.maktaba.reader.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * What he marked on a page of a PDF: the words he selected, the boxes they sat in, and the note he
 * wrote on them. It sits beside the recognised text of the same book, page by page, so a highlight
 * or a note is found again the way an EPUB note is — and it carries its quote, because a highlight
 * without the words it was made on is useless a month later.
 */
object PdfMarks {

    data class Mark(
        val id: String,
        val page: Int,
        /** The boxes, as fractions of the page: left, top, right, bottom. */
        val boxes: List<FloatArray>,
        val quote: String,
        val note: String,
        val colour: Int,
        val createdAt: Long,
    )

    private fun file(context: Context, bookId: String): File =
        File(context.filesDir, "ocr/$bookId/marks.json").apply { parentFile?.mkdirs() }

    fun all(context: Context, bookId: String): List<Mark> {
        val file = file(context, bookId)
        if (!file.isFile) return emptyList()
        return runCatching {
            val array = JSONArray(file.readText())
            val out = ArrayList<Mark>(array.length())
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val boxes = ArrayList<FloatArray>()
                val list = item.optJSONArray("boxes") ?: JSONArray()
                for (j in 0 until list.length()) {
                    val box = list.getJSONArray(j)
                    boxes += floatArrayOf(
                        box.getDouble(0).toFloat(),
                        box.getDouble(1).toFloat(),
                        box.getDouble(2).toFloat(),
                        box.getDouble(3).toFloat(),
                    )
                }
                out += Mark(
                    id = item.optString("id"),
                    page = item.optInt("page"),
                    boxes = boxes,
                    quote = item.optString("quote"),
                    note = item.optString("note"),
                    colour = item.optInt("colour"),
                    createdAt = item.optLong("at"),
                )
            }
            out
        }.getOrNull().orEmpty()
    }

    fun add(context: Context, bookId: String, mark: Mark) {
        val existing = all(context, bookId).filterNot { it.id == mark.id }
        write(context, bookId, existing + mark)
    }

    fun remove(context: Context, bookId: String, id: String) {
        write(context, bookId, all(context, bookId).filterNot { it.id == id })
    }

    fun newId(): String = UUID.randomUUID().toString()

    private fun write(context: Context, bookId: String, marks: List<Mark>) {
        runCatching {
            val array = JSONArray()
            for (mark in marks) {
                val boxes = JSONArray()
                for (box in mark.boxes) {
                    boxes.put(JSONArray().put(box[0].toDouble()).put(box[1].toDouble())
                        .put(box[2].toDouble()).put(box[3].toDouble()))
                }
                array.put(
                    JSONObject()
                        .put("id", mark.id)
                        .put("page", mark.page)
                        .put("boxes", boxes)
                        .put("quote", mark.quote)
                        .put("note", mark.note)
                        .put("colour", mark.colour)
                        .put("at", mark.createdAt),
                )
            }
            file(context, bookId).writeText(array.toString())
        }
    }
}
