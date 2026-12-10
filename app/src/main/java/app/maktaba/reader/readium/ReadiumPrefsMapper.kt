package app.maktaba.reader.readium

import app.maktaba.reader.ui.ReaderPrefs
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.ColumnCount
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.navigator.preferences.ReadingProgression

/** The fonts we ship in assets/fonts and register with the navigator. */
const val AMIRI = "Amiri"

/** Two faces for Latin text, beside Amiri for Arabic: a serif and a sans. */
const val GARAMOND = "EB Garamond"
const val INTER_LATIN = "Inter"

/**
 * Our own settings, expressed as Readium preferences. Direction is the important one: an Arabic
 * EPUB that does not declare RTL in its spine would otherwise lay out left-to-right.
 */
fun ReaderPrefs.toEpubPreferences(): EpubPreferences = EpubPreferences(
    fontFamily = when (fontFamily) {
        "serif" -> FontFamily.SERIF
        "sans" -> FontFamily.SANS_SERIF
        "garamond" -> FontFamily(GARAMOND)
        "inter" -> FontFamily(INTER_LATIN)
        else -> FontFamily(AMIRI)
    },
    fontWeight = fontWeight.toDouble(),
    // Readium writes this setting into the book with a percent formatter, so it is a fraction of
    // the normal size: 1.0 is 100%. Our stored value keeps the reader's old scale where 20 is
    // normal, so 20 -> 1.0 -> "100%". Passing 70 here produced "7,000%" on his phone.
    fontSize = fontSize / 20.0,
    lineHeight = lineHeight.toDouble(),
    pageMargins = pageMargins.toDouble(),
    paragraphSpacing = 0.6,
    textAlign = when (textAlign) {
        "center" -> TextAlign.CENTER
        "start" -> TextAlign.START
        else -> TextAlign.JUSTIFY
    },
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
