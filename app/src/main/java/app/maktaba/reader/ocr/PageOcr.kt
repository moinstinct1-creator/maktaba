package app.maktaba.reader.ocr

import android.content.Context
import android.graphics.Bitmap
import app.maktaba.reader.data.OcrModels

/**
 * Which engine reads a page, decided per page and not by a setting.
 *
 * The two engines are good at different things, so the app asks the one that is better at what is
 * in front of it:
 *
 * - A page that already carries text is read from its own text layer, and neither engine is asked.
 * - A scanned Arabic page goes to «وارقة», which keeps its diacritics.
 * - A page written in Latin letters is «النصّاص»'s: «وارقة» was trained on Arabic print, and its
 *   alphabet has no Latin letters in it.
 * - A page «وارقة» is not installed for, or could not load, is read by «النصّاص».
 *
 * Knowing which page is which costs three lines, not a whole page: «وارقة» reads the first lines
 * before it reads the rest (see [WaraqaEngine.inspect]), and a page whose first lines are Latin
 * words with no Arabic in them is handed over before the rest of it is read. Every other page is
 * read by «وارقة» first; there is no score that sends an Arabic page away from it.
 *
 * Whatever is decided, the words that come back are the same [app.maktaba.reader.data.OcrText.Word]
 * «النصّاص» has always produced, so selection, copy, search, the dictionary, the notes and the export
 * behave exactly as they did.
 */
object PageOcr {

    /**
     * The words of a page. [waraqa] is null when the screen has none — a book opened before the
     * models were installed, or a phone where they were removed.
     */
    suspend fun read(
        context: Context,
        tesseract: OcrEngine,
        waraqa: WaraqaEngine?,
        bitmap: Bitmap,
        language: String,
    ): TextReader.Outcome {
        if (waraqa == null || !waraqa.ready()) return byTesseract(tesseract, bitmap, language)
        val inspection = waraqa.inspect(bitmap)
        if (inspection is WaraqaEngine.Inspection.Unavailable) {
            return byTesseract(tesseract, bitmap, language, inspection.outcome)
        }
        val page = (inspection as WaraqaEngine.Inspection.Ready).page
        // The one page handed over before it is read: a page whose first lines are Latin words and
        // no Arabic at all. Anything less certain than that is read by «وارقة» first.
        if (page.clearlyLatin) return byTesseract(tesseract, bitmap, language)
        val first = waraqa.read(page)
        // Arabic words are «وارقة»'s, whatever its own score says: on Arabic print it is the better
        // engine even when it is not a confident one, and a low score is not a reason to hand the
        // page to an engine that does worse.
        if (first is TextReader.Outcome.Read && first.words.any { it.hasArabic() }) return first
        // A page it read with no Arabic letter in it is a Latin page, which is «النصّاص»'s work.
        if (first is TextReader.Outcome.Read && first.words.isNotEmpty()) {
            return byTesseract(tesseract, bitmap, language, first)
        }
        // A page that came out blank is a render that failed, not an engine with nothing to say.
        if (first is TextReader.Outcome.Empty && first.diagnosis.dark == 0) return first
        // Nothing usable at all: the other engine is asked, and its answer is kept if it has one.
        return byTesseract(tesseract, bitmap, language, first)
    }

    /** Whether a word carries a letter from the Arabic block. */
    private fun app.maktaba.reader.data.OcrText.Word.hasArabic(): Boolean =
        text.any { it in '\u0600'..'\u06FF' }

    /** «النصّاص», or the answer already in hand when it has no model to read with. */
    private suspend fun byTesseract(
        tesseract: OcrEngine,
        bitmap: Bitmap,
        language: String,
        held: TextReader.Outcome? = null,
    ): TextReader.Outcome {
        if (language.isBlank()) return held ?: TextReader.Outcome.NoModel(language)
        return tesseract.read(bitmap, language)
    }

    /** The language string to hand «النصّاص»: what is installed, or blank when nothing is. */
    fun tesseractLanguage(context: Context): String = OcrModels.installedLanguages(context)

}
