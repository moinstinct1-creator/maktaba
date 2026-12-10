package app.maktaba.reader.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.maktaba.reader.data.FontScript
import org.json.JSONObject

class ReaderPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("reader", Context.MODE_PRIVATE)

    /**
     * The reading page's own colours. "auto" means it follows the app's appearance, so a phone in
     * its dark hours opens the book dark without him setting the same thing twice; anything he
     * picks by hand stays picked.
     */
    var theme by mutableStateOf(prefs.getString("theme", "auto") ?: "auto")
        private set
    /** The app's own appearance: "auto" follows the phone, "day" and "night" hold one palette. */
    var appNight by mutableStateOf(prefs.getString("appNight", "auto") ?: "auto")
        private set
    var fontSize by mutableStateOf(prefs.getInt("fontSize", 20))
        private set
    var lineHeight by mutableStateOf(prefs.getFloat("lineHeight", 1.9f))
        private set
    var direction by mutableStateOf(prefs.getString("direction", "auto") ?: "auto")
        private set
    var fontWeight by mutableStateOf(prefs.getFloat("fontWeight", 1.0f))
        private set
    /**
     * Two faces, one per script: the Arabic one draws the book's letters, the Latin one the words
     * inside it. They were a single choice until he asked for a field for each.
     */
    var fontArabic by mutableStateOf(storedFontArabic())
        private set
    var fontLatin by mutableStateOf(storedFontLatin())
        private set
    var textAlign by mutableStateOf(prefs.getString("textAlign", "justify") ?: "justify")
        private set
    var pageMargins by mutableStateOf(prefs.getFloat("pageMargins", 1.2f))
        private set
    var fullscreen by mutableStateOf(prefs.getBoolean("fullscreen", false))
        private set
    var animatedTurns by mutableStateOf(prefs.getBoolean("animatedTurns", true))
        private set
    var volumeKeys by mutableStateOf(prefs.getBoolean("volumeKeys", true))
        private set
    var bookStyles by mutableStateOf(prefs.getBoolean("bookStyles", false))
        private set
    var renderMode by mutableStateOf(prefs.getString("renderMode", "hw") ?: "hw")
        private set
    /** "paged" or "scroll". The reader falls back to "scroll" when paged paints nothing. */
    var layoutMode by mutableStateOf(prefs.getString("layoutMode", "paged") ?: "paged")
        private set

    fun chooseAppNight(value: String) {
        appNight = value
        prefs.edit().putString("appNight", value).apply()
    }

    fun chooseTheme(value: String) {
        theme = value
        prefs.edit().putString("theme", value).apply()
    }

    fun chooseFontSize(value: Int) {
        fontSize = value.coerceIn(14, 44)
        prefs.edit().putInt("fontSize", fontSize).apply()
    }

    fun chooseLineHeight(value: Float) {
        lineHeight = value.coerceIn(1.6f, 2.6f)
        prefs.edit().putFloat("lineHeight", lineHeight).apply()
    }

    fun chooseDirection(value: String) {
        direction = value
        prefs.edit().putString("direction", value).apply()
    }

    fun chooseBookStyles(value: Boolean) {
        bookStyles = value
        prefs.edit().putBoolean("bookStyles", value).apply()
    }

    fun chooseAnimatedTurns(value: Boolean) {
        animatedTurns = value
        prefs.edit().putBoolean("animatedTurns", value).apply()
    }

    fun chooseVolumeKeys(value: Boolean) {
        volumeKeys = value
        prefs.edit().putBoolean("volumeKeys", value).apply()
    }

    fun chooseFullscreen(value: Boolean) {
        fullscreen = value
        prefs.edit().putBoolean("fullscreen", value).apply()
    }

    fun chooseFontWeight(value: Float) {
        fontWeight = value
        prefs.edit().putFloat("fontWeight", value).apply()
    }

    fun chooseFontArabic(value: String) {
        fontArabic = value
        prefs.edit().putString("fontArabic", value).apply()
    }

    fun chooseFontLatin(value: String) {
        fontLatin = value
        prefs.edit().putString("fontLatin", value).apply()
    }

    /**
     * The single value this used to be. A Latin face moves to the Latin field; anything else was
     * the Arabic one, and the Latin field keeps the serif it shipped with.
     */
    private fun storedFontArabic(): String {
        prefs.getString("fontArabic", null)?.let { return it }
        val old = prefs.getString("fontFamily", null) ?: return "amiri"
        return if (old == "garamond" || old == "inter") "amiri" else old
    }

    private fun storedFontLatin(): String {
        prefs.getString("fontLatin", null)?.let { return it }
        val old = prefs.getString("fontFamily", null)
        return if (old == "garamond" || old == "inter") old else "garamond"
    }

    /**
     * The faces each field shows. He chooses them himself in «إدارة الخطوط»; until he does, the four
     * faces we ship are what both fields offer.
     */
    var shownArabic by mutableStateOf(storedShown("shownArabic", DEFAULT_ARABIC))
        private set
    var shownLatin by mutableStateOf(storedShown("shownLatin", DEFAULT_LATIN))
        private set

    /** How the library shows itself: two books a row, or one a row with the book's details. */
    var libraryView by mutableStateOf(prefs.getString("libraryView", "grid") ?: "grid")
        private set

    fun chooseLibraryView(value: String) {
        libraryView = value
        prefs.edit().putString("libraryView", value).apply()
    }

    fun shownFor(script: FontScript): List<String> =
        if (script == FontScript.ARABIC) shownArabic else shownLatin

    fun addShown(script: FontScript, value: String) {
        if (value in shownFor(script)) return
        saveShown(script, shownFor(script) + value)
    }

    fun removeShown(script: FontScript, value: String) {
        saveShown(script, shownFor(script).filterNot { it == value })
    }

    private fun saveShown(script: FontScript, list: List<String>) {
        val key = if (script == FontScript.ARABIC) "shownArabic" else "shownLatin"
        prefs.edit().putString(key, list.joinToString("\n")).apply()
        if (script == FontScript.ARABIC) shownArabic = list else shownLatin = list
    }

    private fun storedShown(key: String, fallback: List<String>): List<String> {
        val raw = prefs.getString(key, null) ?: return fallback
        return raw.split('\n').filter { it.isNotBlank() }
    }

    fun chooseTextAlign(value: String) {
        textAlign = value
        prefs.edit().putString("textAlign", value).apply()
    }

    fun choosePageMargins(value: Float) {
        pageMargins = value
        prefs.edit().putFloat("pageMargins", value).apply()
    }

    fun chooseLayoutMode(value: String) {
        layoutMode = value
        prefs.edit().putString("layoutMode", value).apply()
    }

    fun chooseRenderMode(value: String) {
        renderMode = value
        prefs.edit().putString("renderMode", value).apply()
    }

    fun json(): String = JSONObject()
        .put("theme", theme)
        .put("fontSize", fontSize)
        .put("lineHeight", lineHeight.toDouble())
        .put("direction", direction)
        .put("bookStyles", bookStyles)
        .toString()

    companion object {
        val DEFAULT_ARABIC = listOf("amiri", "serif", "sans")
        val DEFAULT_LATIN = listOf("garamond", "inter")
    }
}

/**
 * The reading page's theme once "auto" is settled: the app's appearance decides, so the page and
 * the app never wear opposite colours.
 */
fun ReaderPrefs.readerTheme(): String = when (theme) {
    "auto" -> if (MaktabaPalette.night) "night" else "day"
    else -> theme
}
