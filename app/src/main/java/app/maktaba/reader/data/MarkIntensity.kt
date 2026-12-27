package app.maktaba.reader.data

import org.json.JSONObject

/**
 * «شدة التظليل» for one mark.
 *
 * The number lives inside the mark's own place record — the JSON a note keeps in its `cfi` — so one
 * highlight can be faint while another is firm, and the notes table needs no new column. A mark
 * written before this existed carries no number at all, and 0 says so: it follows the reader's own
 * setting, which is exactly what it had until now, so no old mark changes colour when the app is
 * updated.
 */
object MarkIntensity {

    /** The strength this mark was given, 0 when it follows the reader's setting. */
    fun of(anchor: String): Int = runCatching {
        JSONObject(anchor).optInt(KEY, 0)
    }.getOrDefault(0).coerceIn(0, 255)

    /**
     * The same place record with this mark's own strength written into it. Everything else in it —
     * a page's number and boxes, a book's locator — is kept as it was. A strength of 0 takes the
     * number out, so the mark follows the setting again.
     */
    fun with(anchor: String, alpha: Int): String = runCatching {
        val json = JSONObject(anchor)
        val value = alpha.coerceIn(0, 255)
        if (value == 0) json.remove(KEY) else json.put(KEY, value)
        json.toString()
    }.getOrDefault(anchor)

    /**
     * The same record with the strength taken out: a book's reader is handed its own locator, and a
     * field it never wrote is not put in front of it.
     */
    fun without(anchor: String): String = runCatching {
        val json = JSONObject(anchor)
        if (json.has(KEY)) {
            json.remove(KEY)
            json.toString()
        } else {
            anchor
        }
    }.getOrDefault(anchor)

    private const val KEY = "alpha"
}
