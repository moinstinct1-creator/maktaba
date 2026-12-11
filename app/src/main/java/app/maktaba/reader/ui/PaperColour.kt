package app.maktaba.reader.ui

import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import org.readium.r2.navigator.preferences.Theme

/**
 * The paper a page of a document is printed on, and the ink on it, taken from the very choice a book
 * uses: تلقائي، نهار، ورقي، ليل، لوني. A document cannot repaint itself the way text can — its page
 * is a picture — so the same choice is laid over the picture as a filter instead. Nothing of the
 * file is changed, and the two colours come from the engine's own values, so a book and a document
 * can never disagree about what «ورقي» means.
 */
fun ReaderPrefs.paperPage(): Int = when {
    // The switch is off: the page keeps its own paper, and its edge stands against the screen.
    !paperFollowsScreen -> Theme.LIGHT.backgroundColor
    else -> when (readerTheme()) {
        "night" -> Theme.DARK.backgroundColor
        "sepia" -> Theme.SEPIA.backgroundColor
        "custom" -> customPageColour()
        else -> Theme.LIGHT.backgroundColor
    }
}

fun ReaderPrefs.paperInk(): Int = when {
    !paperFollowsScreen -> Theme.LIGHT.contentColor
    else -> when (readerTheme()) {
        "night" -> Theme.DARK.contentColor
        "sepia" -> Theme.SEPIA.contentColor
        "custom" -> customTextColour()
        else -> Theme.LIGHT.contentColor
    }
}

/**
 * The filter that moves a rendered page onto his paper: the paper's white becomes his page colour
 * and its black becomes his ink, and every tone between them follows the same straight line. A
 * photograph printed on the page turns along with the text, which is why this is his to switch and
 * not something done to every page behind his back. When the choice is the plain day page there is
 * nothing to move, and no filter is handed back at all.
 */
fun paperFilter(page: Int, ink: Int): ColorFilter? {
    if (page == 0xFFFFFFFF.toInt() && ink == 0xFF121212.toInt()) return null
    fun channel(argb: Int, shift: Int): Float = ((argb shr shift) and 0xFF) / 255f
    val paperR = channel(page, 16)
    val paperG = channel(page, 8)
    val paperB = channel(page, 0)
    val inkR = channel(ink, 16)
    val inkG = channel(ink, 8)
    val inkB = channel(ink, 0)
    val matrix = ColorMatrix(
        floatArrayOf(
            paperR - inkR, 0f, 0f, 0f, inkR * 255f,
            0f, paperG - inkG, 0f, 0f, inkG * 255f,
            0f, 0f, paperB - inkB, 0f, inkB * 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
    return ColorFilter.colorMatrix(matrix)
}
