package app.maktaba.reader.ocr

import android.content.Context
import android.graphics.Bitmap
import app.maktaba.reader.data.OcrModels

/**
 * Which engine reads a page, and what happens when the one that was picked cannot.
 *
 * The order is fixed and it is the whole point of the pair: a page that already carries text is
 * read from its own text layer and neither engine is asked; a page that is a picture goes to
 * «وارقة» when it is installed and chosen, because it is the one that keeps the diacritics of a
 * printed book; and «النصّاص» stays the engine for what «وارقة» is not built for — English and
 * other Latin text — and the net under everything else. A page «وارقة» answers nothing for, and a
 * phone that could not load it, both end at «النصّاص» with the same page, so a reader is never left
 * with a page and no words because a second engine was in the way.
 */
object PageOcr {

    /** Whether «وارقة» should be asked first, as he set it in the reader's settings. */
    fun wanted(context: Context): Boolean =
        context.getSharedPreferences("reader", Context.MODE_PRIVATE).getBoolean("waraqaEngine", true)

    fun setWanted(context: Context, on: Boolean) {
        context.getSharedPreferences("reader", Context.MODE_PRIVATE).edit()
            .putBoolean("waraqaEngine", on).apply()
    }

    /**
     * The words of a page. [waraqa] is null when the screen has none — a book opened before the
     * models were installed, or a phone where the engine was turned off.
     */
    suspend fun read(
        context: Context,
        tesseract: OcrEngine,
        waraqa: WaraqaEngine?,
        bitmap: Bitmap,
        language: String,
    ): TextReader.Outcome {
        val useWaraqa = waraqa != null && wanted(context) && waraqa.ready()
        if (useWaraqa) {
            val outcome = waraqa!!.read(bitmap, language.ifBlank { WaraqaEngine.ARABIC })
            when (outcome) {
                is TextReader.Outcome.Read -> {
                    // Words with no Arabic letter in them on a page with ink are an English page,
                    // which is «النصّاص»'s work; the page is handed to it rather than kept.
                    if (outcome.words.any { word -> word.text.any { it in '\u0600'..'\u06FF' } }) return outcome
                    if (outcome.words.isEmpty()) return outcome
                }
                is TextReader.Outcome.Empty -> if (outcome.diagnosis.dark == 0) return outcome
                else -> Unit
            }
        }
        if (language.isBlank()) {
            // Nothing is installed for «النصّاص», and «وارقة» had nothing to say: the page is said
            // to be unreadable rather than silently left blank.
            return TextReader.Outcome.NoModel(language)
        }
        return tesseract.read(bitmap, language)
    }

    /** The language string to hand «النصّاص»: what is installed, or its own name when nothing is. */
    fun tesseractLanguage(context: Context): String = OcrModels.installedLanguages(context)
}
