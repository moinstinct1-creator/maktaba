package app.maktaba.reader.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/** What a touch zone can do. The names are his, from his description of the page. */
enum class ZoneAction(val label: String) {
    None("بلا وظيفة"),
    Next("تقلب لليمين"),
    Prev("تقلب لليسار"),
    Options("خيارات القارئ"),
    Bookmark("إشارة مرجعية"),
    Theme("تغيير وضع القراءة"),
}

/**
 * One touch zone: where it sits, how big it is, and what it does. Position is fixed by the corner
 * or side it belongs to; size is his to change, as is the function.
 */
data class TouchZone(
    val id: String,
    val label: String,
    val action: ZoneAction,
    val widthPercent: Int,
    val heightPercent: Int,
) {

    /**
     * Whether a touch at this point belongs to the zone. The point is given in fractions of the
     * page, from its top-left corner, whatever the reading direction.
     */
    fun contains(x: Float, y: Float): Boolean {
        val w = widthPercent.coerceIn(5, 100) / 100f
        val h = heightPercent.coerceIn(5, 100) / 100f
        val x0: Float
        val x1: Float
        when (id) {
            "left", "topLeft" -> { x0 = 0f; x1 = w }
            "right", "topRight" -> { x0 = 1f - w; x1 = 1f }
            else -> { x0 = (1f - w) / 2f; x1 = (1f + w) / 2f }
        }
        val y0: Float
        val y1: Float
        when (id) {
            "topLeft", "topRight" -> { y0 = 0f; y1 = h }
            else -> { y0 = (1f - h) / 2f; y1 = (1f + h) / 2f }
        }
        return x >= x0 && x <= x1 && y >= y0 && y <= y1
    }
}

/**
 * The zone a touch falls in. The two top corners are asked first: the side columns run under them,
 * so without that order a corner would never answer. A zone he set to «بلا وظيفة» still takes the
 * touch, which is what a zone with no function means.
 */
/**
 * The one place a turn is given its direction. A zone's action names the side the page turns
 * toward: «تقلب لليمين» is a turn to the right, «تقلب لليسار» a turn to the left. In an Arabic book,
 * which runs right to left, the page that follows lies on the left: so a rightward turn takes him
 * back a page and a leftward turn takes him forward. The buttons, the zones and the swipe all ask
 * this same question, so they cannot point different ways again.
 */
fun ZoneAction.towardPage(rtl: Boolean): ZoneAction = when {
    this == ZoneAction.Next -> if (rtl) ZoneAction.Prev else ZoneAction.Next
    this == ZoneAction.Prev -> if (rtl) ZoneAction.Next else ZoneAction.Prev
    else -> this
}

/** True when the book runs right to left, which is the app's own default for Arabic. */
fun isRightToLeft(direction: String): Boolean = direction != "ltr"

/** The scripts a book is written in from right to left. */
private val RIGHT_TO_LEFT_LANGUAGES = setOf(
    "ar", "he", "fa", "ur", "ps", "sd", "ug", "yi", "dv", "ku", "ckb", "arc", "nqo",
)

/**
 * The book's own direction, decided once and then obeyed by the buttons, the zones and the swipe.
 * The file's declared reading progression comes first, then its language; when the book says
 * nothing, or says several things at once, his own setting decides, and an Arabic app with no
 * setting answers right to left. One answer per book, never per page.
 */
fun bookIsRightToLeft(
    languages: List<String>,
    progression: String?,
    setting: String,
): Boolean {
    when (progression?.uppercase()) {
        "RTL" -> return true
        "LTR" -> return false
    }
    val first = languages.firstOrNull()?.substringBefore('-')?.substringBefore('_')?.lowercase()
    if (first != null && first.isNotBlank()) return first in RIGHT_TO_LEFT_LANGUAGES
    return isRightToLeft(setting)
}

fun zoneAt(zones: List<TouchZone>, x: Float, y: Float): TouchZone? {
    val order = listOf("topRight", "topLeft", "middle", "right", "left")
    return zones.sortedBy { zone ->
        val i = order.indexOf(zone.id)
        if (i < 0) order.size else i
    }.firstOrNull { it.contains(x, y) }
}

/**
 * His touch zones, saved. The defaults are the five he marked on his screenshot: the middle column
 * opens the reader's options, the right turns one way, the left the other, and the two top corners
 * carry the bookmark and the reading mode.
 */
class ZonePrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("zones", Context.MODE_PRIVATE)

    var zones by mutableStateOf(read())
        private set

    fun setAction(id: String, action: ZoneAction) {
        zones = zones.map { if (it.id == id) it.copy(action = action) else it }
        save()
    }

    fun setSize(id: String, width: Int, height: Int) {
        zones = zones.map {
            if (it.id == id) it.copy(widthPercent = width.coerceIn(5, 100), heightPercent = height.coerceIn(5, 100))
            else it
        }
        save()
    }

    private fun save() {
        val array = JSONArray()
        zones.forEach { zone ->
            array.put(
                JSONObject()
                    .put("id", zone.id)
                    .put("label", zone.label)
                    .put("action", zone.action.name)
                    .put("width", zone.widthPercent)
                    .put("height", zone.heightPercent),
            )
        }
        prefs.edit().putString("zones", array.toString()).apply()
    }

    private fun read(): List<TouchZone> {
        val saved = prefs.getString("zones", null) ?: return defaults()
        val out = ArrayList<TouchZone>()
        runCatching {
            val array = JSONArray(saved)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                val action = runCatching { ZoneAction.valueOf(o.getString("action")) }
                    .getOrDefault(ZoneAction.None)
                out += TouchZone(
                    id = o.getString("id"),
                    label = o.getString("label"),
                    action = action,
                    widthPercent = o.optInt("width", 30),
                    heightPercent = o.optInt("height", 90),
                )
            }
        }
        return if (out.isEmpty()) defaults() else out
    }

    private fun defaults(): List<TouchZone> = listOf(
        TouchZone("middle", "الوسط", ZoneAction.Options, widthPercent = 34, heightPercent = 80),
        TouchZone("right", "اليمين", ZoneAction.Next, widthPercent = 33, heightPercent = 100),
        TouchZone("left", "اليسار", ZoneAction.Prev, widthPercent = 33, heightPercent = 100),
        TouchZone("topRight", "أعلى اليمين", ZoneAction.Bookmark, widthPercent = 18, heightPercent = 10),
        TouchZone("topLeft", "أعلى اليسار", ZoneAction.Theme, widthPercent = 18, heightPercent = 10),
    )
}
