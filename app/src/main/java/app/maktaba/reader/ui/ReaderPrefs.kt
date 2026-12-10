package app.maktaba.reader.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

class ReaderPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("reader", Context.MODE_PRIVATE)

    var theme by mutableStateOf(prefs.getString("theme", "day") ?: "day")
        private set
    var fontSize by mutableStateOf(prefs.getInt("fontSize", 20))
        private set
    var lineHeight by mutableStateOf(prefs.getFloat("lineHeight", 1.9f))
        private set
    var direction by mutableStateOf(prefs.getString("direction", "auto") ?: "auto")
        private set
    var fontWeight by mutableStateOf(prefs.getFloat("fontWeight", 1.0f))
        private set
    var fontFamily by mutableStateOf(prefs.getString("fontFamily", "amiri") ?: "amiri")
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

    fun chooseFontFamily(value: String) {
        fontFamily = value
        prefs.edit().putString("fontFamily", value).apply()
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
}
