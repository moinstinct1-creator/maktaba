package app.maktaba.reader.readium

import app.maktaba.reader.ui.ReaderPrefs
import app.maktaba.reader.ui.customPageColour
import app.maktaba.reader.ui.customTextColour
import app.maktaba.reader.ui.isDarkColour
import app.maktaba.reader.ui.readerTheme
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Color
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

/** One of our stored font choices, as a CSS family name the page can use. */
fun cssFamily(choice: String): String = when (choice) {
    "serif" -> "serif"
    "sans" -> "sans-serif"
    "amiri" -> "'" + AMIRI + "'"
    "garamond" -> "'" + GARAMOND + "'"
    "inter" -> "'" + INTER_LATIN + "'"
    else -> "'" + choice.substringAfter(':').replace("'", "") + "'"
}

/**
 * Our own settings, expressed as Readium preferences. Direction is the important one: an Arabic
 * EPUB that does not declare RTL in its spine would otherwise lay out left-to-right.
 */
fun ReaderPrefs.toEpubPreferences(): EpubPreferences = EpubPreferences(
    // The engine takes one family. The Arabic one is the base; the Latin face is laid over it as a
    // stack by the fragment, because both scripts run through the same text.
    fontFamily = when (fontArabic) {
        "serif" -> FontFamily.SERIF
        "sans" -> FontFamily.SANS_SERIF
        "amiri" -> FontFamily(AMIRI)
        // A font he brought in, or one the phone already has: the engine takes it by its name.
        else -> FontFamily(fontArabic.substringAfter(':'))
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
    theme = when (readerTheme()) {
        "night" -> Theme.DARK
        "sepia" -> Theme.SEPIA
        // His own page: the engine is told which of its two appearances is nearer, only so that the
        // small things it colours itself (a link, an image filter) are not jarring; the page and the
        // writing themselves come from the two colours below, which he picked.
        "custom" -> if (isDarkColour(customPageColour())) Theme.DARK else Theme.LIGHT
        else -> Theme.LIGHT
    },
    // The engine takes a page colour and a writing colour of its own; they are applied to the page
    // itself, so the bands around the page can use the very same numbers.
    backgroundColor = if (readerTheme() == "custom") Color(customPageColour()) else null,
    textColor = if (readerTheme() == "custom") Color(customTextColour()) else null,
    readingProgression = when (direction) {
        "rtl" -> ReadingProgression.RTL
        "ltr" -> ReadingProgression.LTR
        else -> null
    },
)
