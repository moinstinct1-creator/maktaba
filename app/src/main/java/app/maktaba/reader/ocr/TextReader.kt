package app.maktaba.reader.ocr

import android.content.Context
import android.graphics.Bitmap
import app.maktaba.reader.data.OcrModels
import app.maktaba.reader.data.OcrText
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * «النصّاص»: a page becomes words, each with the box it sat in. The boxes are fractions of the
 * page, so they stay right whatever size the page is drawn at, and the words are in the order the
 * recogniser read them — which is also what a conversion to EPUB or DOCX would need.
 *
 * A page that does not become words says why, in a named result rather than a bare failure: no
 * model, a model that would not load, a picture that never arrived, or an engine that looked at a
 * clear page and found nothing. The four are told apart here, so the screen can tell them apart.
 */
object TextReader {

    /** Why a page did or did not become words. */
    sealed interface Outcome {
        data class Read(
            val words: List<OcrText.Word>,
            val millis: Long,
            val language: String,
            val pass: String,
        ) : Outcome

        /** The engine ran and returned no word at all, though the picture was whole. */
        data class Empty(
            val millis: Long,
            val language: String,
            val width: Int,
            val height: Int,
        ) : Outcome

        /** Nothing is installed for this language. */
        data class NoModel(val language: String) : Outcome

        /** A model is installed, but tesseract would not load it from that path. */
        data class NotLoaded(val language: String, val path: String) : Outcome

        /** The engine itself threw. */
        data class Failed(val reason: String, val millis: Long) : Outcome
    }

    /** What the engine is asked, in order: the whole page, one block of it, then a sparse page. */
    private val PASSES = listOf(
        TessBaseAPI.PageSegMode.PSM_AUTO to "auto",
        TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK to "block",
        TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT to "sparse",
    )

    suspend fun read(context: Context, bitmap: Bitmap, language: String): Outcome =
        withContext(Dispatchers.Default) {
            val started = System.currentTimeMillis()
            if (language.isBlank()) return@withContext Outcome.NoModel(language)
            val base = TessBaseAPI()
            try {
                // Tesseract looks for <path>/tessdata/<language>.traineddata, and OcrModels keeps
                // the files exactly there.
                val path = OcrModels.folder(context).absolutePath
                if (!base.init(path, language)) {
                    return@withContext if (OcrModels.installedLanguages(context).isBlank()) {
                        Outcome.NoModel(language)
                    } else {
                        Outcome.NotLoaded(language, path)
                    }
                }
                base.setVariable("preserve_interword_spaces", "1")
                // The engine reads ARGB_8888; anything else is copied once rather than handed over.
                val ready = if (bitmap.config == Bitmap.Config.ARGB_8888) {
                    bitmap
                } else {
                    bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
                }
                for ((mode, name) in PASSES) {
                    base.pageSegMode = mode
                    base.setImage(ready)
                    val words = collect(base, ready)
                    if (words.isNotEmpty()) {
                        return@withContext Outcome.Read(
                            words = words,
                            millis = System.currentTimeMillis() - started,
                            language = language,
                            pass = name,
                        )
                    }
                }
                Outcome.Empty(
                    millis = System.currentTimeMillis() - started,
                    language = language,
                    width = ready.width,
                    height = ready.height,
                )
            } catch (error: Throwable) {
                Outcome.Failed(
                    reason = error.message ?: error.javaClass.simpleName,
                    millis = System.currentTimeMillis() - started,
                )
            } finally {
                runCatching { base.recycle() }
            }
        }

    /** Every word the recogniser kept, with its box, as fractions of the picture it was given. */
    private fun collect(base: TessBaseAPI, bitmap: Bitmap): List<OcrText.Word> {
        val out = ArrayList<OcrText.Word>()
        val iterator = base.resultIterator ?: return out
        val wide = bitmap.width.toFloat().coerceAtLeast(1f)
        val high = bitmap.height.toFloat().coerceAtLeast(1f)
        runCatching {
            iterator.begin()
            do {
                val text = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD).trim()
                if (text.isNotEmpty()) {
                    val box = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                    if (box != null && box.width() > 0 && box.height() > 0) {
                        out += OcrText.Word(
                            text = text,
                            left = (box.left / wide).coerceIn(0f, 1f),
                            top = (box.top / high).coerceIn(0f, 1f),
                            right = (box.right / wide).coerceIn(0f, 1f),
                            bottom = (box.bottom / high).coerceIn(0f, 1f),
                        )
                    }
                }
            } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
        }
        runCatching { iterator.delete() }
        return out
    }
}
