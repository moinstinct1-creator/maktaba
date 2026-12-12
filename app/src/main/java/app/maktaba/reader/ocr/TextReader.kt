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
 */
object TextReader {

    data class Read(val words: List<OcrText.Word>, val millis: Long, val language: String)

    /**
     * Reads [bitmap] in [language] («ara», «eng», or both as «ara+eng»). A page that comes back
     * empty is read again as one block, because auto segmentation is what fails on a framed or
     * two-column page.
     */
    suspend fun read(context: Context, bitmap: Bitmap, language: String): Result<Read> =
        withContext(Dispatchers.Default) {
            runCatching {
                val started = System.currentTimeMillis()
                val base = TessBaseAPI()
                try {
                    if (!base.init(OcrModels.folder(context).absolutePath, language)) {
                        error("تعذّر تحميل نموذج اللغة.")
                    }
                    base.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
                    base.setVariable("preserve_interword_spaces", "1")
                    base.setImage(bitmap)
                    var words = collect(base, bitmap)
                    if (words.isEmpty()) {
                        base.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
                        base.setImage(bitmap)
                        words = collect(base, bitmap)
                    }
                    Read(words, System.currentTimeMillis() - started, language)
                } finally {
                    runCatching { base.recycle() }
                }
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
