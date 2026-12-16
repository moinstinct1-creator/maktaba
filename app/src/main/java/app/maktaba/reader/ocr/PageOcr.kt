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
 * - A page «وارقة» is not installed for, could not load, or was not sure of, is read by «النصّاص».
 *
 * Knowing which page is which costs three lines, not a whole page: «وارقة» reads the first lines
 * before it reads the rest (see [WaraqaEngine.inspect]), and those three lines say whether the page
 * is Arabic and how sure the engine is of it. Only when that answer is unclear is the page read by
 * both engines, and then the surer reading is kept.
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
        // A page with no Arabic in the lines it has already read is not this engine's work: it is
        // handed to «النصّاص» before the rest of the page is read at all.
        if (!page.arabic) return byTesseract(tesseract, bitmap, language)
        val first = waraqa.read(page)
        // A page that came out blank is a render that failed, not an engine with nothing to say.
        if (first is TextReader.Outcome.Empty && first.diagnosis.dark == 0) return first
        val sure = first is TextReader.Outcome.Read && confidence(first) >= SURE
        if (sure) return first
        val second = byTesseract(tesseract, bitmap, language, first)
        return better(first, second)
    }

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

    /**
     * The surer of two readings of the same page. A reading with words in it beats one without, and
     * between two readings with words the one the engine was surer of wins; a page's own length is
     * only the tie-breaker, because a confident short reading is not worse than a doubtful long one.
     */
    private fun better(first: TextReader.Outcome, second: TextReader.Outcome): TextReader.Outcome {
        val firstWords = (first as? TextReader.Outcome.Read)?.words?.size ?: 0
        val secondWords = (second as? TextReader.Outcome.Read)?.words?.size ?: 0
        if (firstWords == 0 && secondWords == 0) return if (first is TextReader.Outcome.Read) first else second
        if (firstWords == 0) return second
        if (secondWords == 0) return first
        val gap = confidence(first) - confidence(second)
        return when {
            gap > 0.02f -> first
            gap < -0.02f -> second
            firstWords >= secondWords -> first
            else -> second
        }
    }

    /**
     * How sure an engine was, from zero to one. Each engine reports its own kind of confidence —
     * «النصّاص» a mean over words, «وارقة» a mean over the letters it kept — so the two numbers are
     * compared as a rough guide, which is why the thorough mode is his to turn on and not the default.
     */
    fun confidence(outcome: TextReader.Outcome): Float {
        val read = outcome as? TextReader.Outcome.Read ?: return 0f
        val probe = read.diagnosis.probes.maxByOrNull { it.confidence } ?: return 0f
        return (probe.confidence / 100f).coerceIn(0f, 1f)
    }

    /** The language string to hand «النصّاص»: what is installed, or blank when nothing is. */
    fun tesseractLanguage(context: Context): String = OcrModels.installedLanguages(context)

    /** Below this a reading is not trusted on its own, and the other engine is asked too. */
    private const val SURE = 0.55f
}
