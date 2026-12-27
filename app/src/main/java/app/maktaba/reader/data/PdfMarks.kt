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
        /** «شدة التظليل» he gave this mark, 0 when it follows the reader's own setting. */
        val alpha: Int = 0,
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

    /** A mark as a note's text field: the page, the boxes the words sat in, and its own strength. */
    fun cfiOf(page: Int, boxes: List<FloatArray>, alpha: Int = 0): String {
        val array = JSONArray()
        for (box in boxes) {
            array.put(
                JSONArray().put(box[0].toDouble()).put(box[1].toDouble())
                    .put(box[2].toDouble()).put(box[3].toDouble()),
            )
        }
        val place = JSONObject().put("page", page).put("boxes", array).toString()
        return MarkIntensity.with(place, alpha)
    }

    /** The page a note sits on, read from its own field. */
    fun pageOf(cfi: String): Int? = runCatching {
        JSONObject(cfi).optInt("page", -1).takeIf { it >= 0 }
    }.getOrNull()

    /** The boxes a note covers, read from its own field. */
    fun boxesOf(cfi: String): List<FloatArray> = runCatching {
        val array = JSONObject(cfi).optJSONArray("boxes") ?: JSONArray()
        val out = ArrayList<FloatArray>(array.length())
        for (i in 0 until array.length()) {
            val box = array.getJSONArray(i)
            out += floatArrayOf(
                box.getDouble(0).toFloat(),
                box.getDouble(1).toFloat(),
                box.getDouble(2).toFloat(),
                box.getDouble(3).toFloat(),
            )
        }
        out
    }.getOrDefault(emptyList())

    /** A stored note, said the way the page draws it. */
    fun markOf(id: String, cfi: String, quote: String, note: String, colour: Int, createdAt: Long): Mark? {
        val page = pageOf(cfi) ?: return null
        return Mark(id, page, boxesOf(cfi), quote, note, colour, createdAt, MarkIntensity.of(cfi))
    }

    /** The flag that says this book's marks have been carried into the notes table already. */
    private fun marker(context: Context, bookId: String): File =
        File(context.filesDir, "ocr/$bookId/marks.migrated")

    /** Whether the carrying-over has already been done for this book. */
    fun migrated(context: Context, bookId: String): Boolean = marker(context, bookId).isFile

    /**
     * The file an older build kept its marks in is set aside once they are in the notes table. The
     * flag is written **first**: a rename that fails must not let the carrying-over run a second
     * time and write the old mark over what he changed after it.
     */
    fun markMigrated(context: Context, bookId: String) {
        runCatching { marker(context, bookId).writeText("1", Charsets.UTF_8) }
        runCatching {
            file(context, bookId).renameTo(File(context.filesDir, "ocr/$bookId/marks.moved.json"))
        }
    }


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
