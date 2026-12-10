package app.maktaba.reader.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A place he marked in a book: where it is, what the page was called, and when he marked it. */
data class Bookmark(
    val href: String,
    val progression: Double,
    val title: String,
    val at: Long,
)

/**
 * The marks he puts on pages, kept per book. A mark is a place in the file, not a page number, so
 * it still lands on the same words after the font or the margins change.
 */
class Bookmarks(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("bookmarks", Context.MODE_PRIVATE)

    fun list(bookId: String): List<Bookmark> {
        val raw = prefs.getString(bookId, null) ?: return emptyList()
        val out = ArrayList<Bookmark>()
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                out += Bookmark(
                    href = o.getString("href"),
                    progression = o.optDouble("progression", 0.0),
                    title = o.optString("title"),
                    at = o.optLong("at"),
                )
            }
        }
        return out.sortedByDescending { it.at }
    }

    /** Adds the mark, unless the same place is already marked. Returns whether it was added. */
    fun add(bookId: String, mark: Bookmark): Boolean {
        val marks = list(bookId)
        val near = marks.any { it.href == mark.href && kotlin.math.abs(it.progression - mark.progression) < 0.0005 }
        if (near) return false
        write(bookId, marks + mark)
        return true
    }

    fun remove(bookId: String, at: Long) {
        write(bookId, list(bookId).filterNot { it.at == at })
    }

    private fun write(bookId: String, marks: List<Bookmark>) {
        val array = JSONArray()
        marks.forEach { mark ->
            array.put(
                JSONObject()
                    .put("href", mark.href)
                    .put("progression", mark.progression)
                    .put("title", mark.title)
                    .put("at", mark.at),
            )
        }
        prefs.edit().putString(bookId, array.toString()).apply()
    }
}
