package app.maktaba.reader.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.maktaba.reader.data.FontScript
import org.json.JSONObject
import kotlin.math.roundToInt

/** The strongest a band may be and still let the words under it read. */
const val HIGHLIGHT_ALPHA_CEILING = 0.55f

class ReaderPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("reader", Context.MODE_PRIVATE)

    /**
     * The reading page's own colours. "auto" means it follows the app's appearance, so a phone in
     * its dark hours opens the book dark without him setting the same thing twice; anything he
     * picks by hand stays picked.
     */
    var theme by mutableStateOf(prefs.getString("theme", "auto") ?: "auto")
        private set
    /**
     * His own reading colours, picked by hand: the page and the writing, as ARGB. The strip below
     * moves both of them together along lightness, so the pair he set keeps its relation.
     */
    var customPage by mutableStateOf(prefs.getInt("customPage", 0xFFF8F2E4.toInt()))
        private set
    var customText by mutableStateOf(prefs.getInt("customText", 0xFF2C2620.toInt()))
        private set
    var customShift by mutableStateOf(prefs.getInt("customShift", 0))
        private set
    /**
     * How a page of a document moves: «صفحات» turns it sideways by swipe, «تمرير» moves it up and
     * down and turns it at its end. One control, kept apart from the book reader's own mode, so a
     * choice he makes for a PDF never changes his books. It replaces the old vertical switch: a
     * value he set there is carried over here the first time, so nothing he chose is lost.
     */
    var pdfViewMode by mutableStateOf(
        prefs.getString("pdfViewMode", null)
            ?: if (prefs.getBoolean("pdfVertical", false)) "scroll" else "pages",
    )
        private set

    /** The old switch, read from the one control now: true when he chose «تمرير». */
    val pdfVertical: Boolean get() = pdfViewMode == "scroll"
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

    fun choosePdfViewMode(value: String) {
        pdfViewMode = value
        prefs.edit().putString("pdfViewMode", value).apply()
    }

    init {
        // The carried-over value is written once, so the old switch is read and never needed again.
        if (prefs.getString("pdfViewMode", null) == null) {
            prefs.edit().putString("pdfViewMode", pdfViewMode).apply()
        }
    }

    fun chooseCustomPage(value: Int) {
        customPage = value
        prefs.edit().putInt("customPage", value).apply()
    }

    fun chooseCustomText(value: Int) {
        customText = value
        prefs.edit().putInt("customText", value).apply()
    }

    fun chooseCustomShift(value: Int) {
        customShift = value.coerceIn(-SHIFT_LIMIT, SHIFT_LIMIT)
        prefs.edit().putInt("customShift", customShift).apply()
    }

    /**
     * The sets of writing colours he has turned on, a bit for each set as his picture shows them.
     * The first four are the ones he had ticked, so a fresh install offers the same row he saw.
     */
    var inkSets by mutableStateOf(prefs.getInt("inkSets", app.maktaba.reader.pdf.INK_SETS_DEFAULT))

    /**
     * Whether a document's paper takes the screen's own colour. In the night theme it does, and then
     * the page and the screen are one colour and the page's edge is lost; he asked for a switch, so
     * that when he needs the edge he can have it back.
     */
    var paperFollowsScreen by mutableStateOf(prefs.getBoolean("paperFollowsScreen", true))

    fun choosePaperFollowsScreen(value: Boolean) {
        paperFollowsScreen = value
        prefs.edit().putBoolean("paperFollowsScreen", value).apply()
    }

    /**
     * Whether a document may be written on at all. He asked for a switch to turn the whole editing
     * mode off: with it off the app is a reader, the pen has no entry and the tools never appear.
     * On by default, so nothing changes until he asks for it.
     */
    var pdfEditing by mutableStateOf(prefs.getBoolean("pdfEditing", true))

    fun choosePdfEditing(value: Boolean) {
        pdfEditing = value
        prefs.edit().putBoolean("pdfEditing", value).apply()
    }

    /** «مسح قلم التحديد فقط»: the eraser lifts the highlighter's bands and leaves the ink. */
    var eraseHighlightOnly by mutableStateOf(prefs.getBoolean("eraseHighlightOnly", false))

    fun chooseEraseHighlightOnly(value: Boolean) {
        eraseHighlightOnly = value
        prefs.edit().putBoolean("eraseHighlightOnly", value).apply()
    }

    /** «تحديد حر» draws a loop; «مستطيل» draws a box. */
    var selectionFree by mutableStateOf(prefs.getBoolean("selectionFree", false))

    fun chooseSelectionFree(value: Boolean) {
        selectionFree = value
        prefs.edit().putBoolean("selectionFree", value).apply()
    }

    /** «تضمينُ العناصر المحددة جزئيًّا»: whether a mark the loop only clips comes with it. */
    var selectionPartial by mutableStateOf(prefs.getBoolean("selectionPartial", true))

    fun chooseSelectionPartial(value: Boolean) {
        selectionPartial = value
        prefs.edit().putBoolean("selectionPartial", value).apply()
    }

    /** How much of the page under a highlight stays visible, 0.15 dark to 1 solid. */
    var highAlpha by mutableStateOf(prefs.getFloat("highAlpha", 0.32f))

    fun chooseHighAlpha(value: Float) {
        // A band laid at full strength paints over the words it is meant to mark, and the page
        // under it is a picture: nothing of the text comes back. The ceiling is where the letters
        // still read through the colour.
        highAlpha = value.coerceIn(0.15f, HIGHLIGHT_ALPHA_CEILING)
        prefs.edit().putFloat("highAlpha", highAlpha).apply()
    }

    /** «ضبط سمك النص»: whether the highlighter takes the thickness he chose, and which one. */
    var textWeightOn by mutableStateOf(prefs.getBoolean("textWeightOn", true))

    fun chooseTextWeightOn(value: Boolean) {
        textWeightOn = value
        prefs.edit().putBoolean("textWeightOn", value).apply()
    }

    /** 0 fine, 1 medium, 2 broad. */
    var textWeight by mutableStateOf(prefs.getInt("textWeight", 1))

    fun chooseTextWeight(value: Int) {
        textWeight = value.coerceIn(0, 2)
        prefs.edit().putInt("textWeight", textWeight).apply()
    }

    /** The laser's shape: 0 a point, 1 a short line, 2 a long line. */
    var laserShape by mutableStateOf(prefs.getInt("laserShape", 0))

    fun chooseLaserShape(value: Int) {
        laserShape = value.coerceIn(0, 2)
        prefs.edit().putInt("laserShape", laserShape).apply()
    }

    /** Whether the laser runs through the hues («قوس قزح») or keeps one colour. */
    var laserRainbow by mutableStateOf(prefs.getBoolean("laserRainbow", false))

    fun chooseLaserRainbow(value: Boolean) {
        laserRainbow = value
        prefs.edit().putBoolean("laserRainbow", value).apply()
    }

    /** The colours he made himself, newest first, kept on the phone between one page and the next. */
    var inkCustom by mutableStateOf(storedInkCustom())

    fun chooseInkSets(mask: Int) {
        inkSets = mask
        prefs.edit().putInt("inkSets", mask).apply()
    }

    /**
     * The sets of colours he has turned on for his notes. The sets are his own, the same ones the
     * pen and the highlighter offer; this only says which of them he wants in front of him there,
     * so turning a set off for notes leaves the pen as he set it.
     */
    var noteSets by mutableStateOf(prefs.getInt("noteSets", app.maktaba.reader.pdf.INK_SETS_DEFAULT))

    /** «وضع الشاشة الدائمة»: while a book is open the screen does not go dark on its own. */
    var keepAwake by mutableStateOf(prefs.getBoolean("keepAwake", false))

    /**
     * «زمن ظهور قائمة الملاحظات»: how long the reader waits between two looks at what is selected.
     * This is our own timer, not the platform's long press: nought asks as fast as the page can
     * answer, five hundred is the lazy end.
     */
    var selectionDelay by mutableStateOf(prefs.getInt("selectionDelay", 100))

    fun chooseSelectionDelay(value: Int) {
        selectionDelay = value.coerceIn(0, 500)
        prefs.edit().putInt("selectionDelay", selectionDelay).apply()
    }

    /**
     * How strong the wash under a highlight is, from faint to firm. It is one number for the whole
     * app: a book and a page take the same wash, so a mark reads the same in either.
     */
    var highlightAlpha by mutableStateOf(prefs.getInt("highlightAlpha", HIGHLIGHT_ALPHA_DEFAULT))

    fun chooseHighlightAlpha(value: Int) {
        highlightAlpha = value.coerceIn(HIGHLIGHT_ALPHA_MIN, HIGHLIGHT_ALPHA_MAX)
        prefs.edit().putInt("highlightAlpha", highlightAlpha).apply()
    }

    fun chooseKeepAwake(value: Boolean) {
        keepAwake = value
        prefs.edit().putBoolean("keepAwake", value).apply()
    }

    fun chooseNoteSets(mask: Int) {
        noteSets = mask
        prefs.edit().putInt("noteSets", mask).apply()
    }

    /** Keeps a colour he made, at the front of his own row, and never twice. */
    fun keepInkColour(argb: Int) {
        val next = (listOf(argb) + inkCustom.filter { it != argb }).take(INK_CUSTOM_LIMIT)
        inkCustom = next
        prefs.edit()
            .putString("inkCustom", next.joinToString(",") { Integer.toHexString(it) })
            .apply()
    }

    private fun storedInkCustom(): List<Int> {
        val stored = prefs.getString("inkCustom", null) ?: return emptyList()
        return stored.split(',')
            .mapNotNull { runCatching { it.toLong(16).toInt() }.getOrNull() }
            .take(INK_CUSTOM_LIMIT)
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

/** How far the strip can move a colour either way, in percent of lightness. */
const val SHIFT_LIMIT = 30

/** How many colours of his own he keeps at hand. */
const val INK_CUSTOM_LIMIT = 12

/** His colour with its lightness moved and its hue and saturation kept exactly as he picked them. */
fun shiftedColour(argb: Int, percent: Int): Int {
    if (percent == 0) return argb
    val hsl = toHsl(argb)
    return fromHsl(hsl[0], hsl[1], (hsl[2] + percent / 100f).coerceIn(0f, 1f))
}

/** Red, green and blue as hue, saturation and lightness. Written out here so the shift does not
 *  depend on a platform call that is not available on every phone he may carry. */
private fun toHsl(argb: Int): FloatArray {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val l = (max + min) / 2f
    if (max == min) return floatArrayOf(0f, 0f, l)
    val d = max - min
    val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
    val h = when (max) {
        r -> (g - b) / d + if (g < b) 6f else 0f
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } * 60f
    return floatArrayOf(h, s, l)
}

private fun fromHsl(hue: Float, saturation: Float, lightness: Float): Int {
    fun part(p: Float, q: Float, t0: Float): Float {
        var t = t0
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 1f / 2f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }
    }
    val h = hue / 360f
    val q = if (lightness < 0.5f) lightness * (1f + saturation) else lightness + saturation - lightness * saturation
    val p = 2f * lightness - q
    val r = (part(p, q, h + 1f / 3f) * 255f).roundToInt().coerceIn(0, 255)
    val g = (part(p, q, h) * 255f).roundToInt().coerceIn(0, 255)
    val b = (part(p, q, h - 1f / 3f) * 255f).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

fun ReaderPrefs.customPageColour(): Int = shiftedColour(customPage, customShift)

fun ReaderPrefs.customTextColour(): Int = shiftedColour(customText, customShift)

/** How bright a colour is to the eye, 0 for black and 1 for white. */
fun luminanceOf(argb: Int): Double {
    fun channel(value: Int): Double {
        val c = value / 255.0
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }
    val r = channel((argb shr 16) and 0xFF)
    val g = channel((argb shr 8) and 0xFF)
    val b = channel(argb and 0xFF)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** How far apart two colours are, the way the eye feels it. 1 is invisible, 21 is black on white. */
fun contrastRatio(a: Int, b: Int): Double {
    val la = luminanceOf(a)
    val lb = luminanceOf(b)
    val hi = maxOf(la, lb)
    val lo = minOf(la, lb)
    return (hi + 0.05) / (lo + 0.05)
}

/** Whether a colour is dark enough that the engine should treat the page as a dark one. */
fun isDarkColour(argb: Int): Boolean = luminanceOf(argb) < 0.35

/** The wash he starts with: what the pages have had until now, so nothing changes until he moves it. */
const val HIGHLIGHT_ALPHA_DEFAULT = 87

/** From a whisper to nearly solid: past this the words under the mark are lost. */
const val HIGHLIGHT_ALPHA_MIN = 40
const val HIGHLIGHT_ALPHA_MAX = 170
