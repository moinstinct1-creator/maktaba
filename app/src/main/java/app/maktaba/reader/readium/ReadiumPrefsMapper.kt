package app.maktaba.reader.readium

import app.maktaba.reader.ui.ReaderPrefs
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.ColumnCount
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.navigator.preferences.ReadingProgression

/** The font we ship in assets/fonts and register with the navigator. */
const val AMIRI = "Amiri"

/**
 * Our own settings, expressed as Readium preferences. Direction is the important one: an Arabic
 * EPUB that does not declare RTL in its spine would otherwise lay out left-to-right.
 */
fun ReaderPrefs.toEpubPreferences(): EpubPreferences = EpubPreferences(
    fontFamily = FontFamily(AMIRI),
    // Readium takes a CSS percentage (100 = 100%), not points. Our stored value keeps the
    // reader's old scale where 20 is the normal size, so 20 -> 100%.
    fontSize = (fontSize * 5).toDouble(),
    lineHeight = lineHeight.toDouble(),
    pageMargins = 1.2,
    paragraphSpacing = 0.6,
    textAlign = TextAlign.JUSTIFY,
    hyphens = false,
    // Readium applies our typography (font size, line height, spacing, alignment) only in its
    // "advanced" mode, which is switched on when publisher styles are off. The old book-styles
    // toggle belonged to the WebView engine and is not exposed in this reader.
    publisherStyles = false,
    columnCount = ColumnCount.AUTO,
    scroll = layoutMode == "scroll",
    verticalText = false,
    theme = when (theme) {
        "night" -> Theme.DARK
        "sepia" -> Theme.SEPIA
        else -> Theme.LIGHT
    },
    readingProgression = when (direction) {
        "rtl" -> ReadingProgression.RTL
        "ltr" -> ReadingProgression.LTR
        else -> null
    },
)
