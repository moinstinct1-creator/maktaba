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
    fontSize = fontSize.toDouble(),
    lineHeight = lineHeight.toDouble(),
    pageMargins = 1.2,
    paragraphSpacing = 0.6,
    textAlign = TextAlign.JUSTIFY,
    hyphens = false,
    publisherStyles = bookStyles,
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
