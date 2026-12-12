package app.maktaba.reader.ocr

import android.content.Context
import android.graphics.Bitmap
import app.maktaba.reader.data.OcrModels
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * One engine for one book. The model is loaded once, and every page it reads after that pays only
 * for the reading — which is the difference between a page that takes a third of a second to start
 * and one that starts at once. The engine is not safe to share between threads, so a lock guards it
 * and pages are read one at a time.
 */
class OcrEngine(private val context: Context) {

    private val lock = Mutex()
    private var base: TessBaseAPI? = null
    private var language: String? = null

    suspend fun read(bitmap: Bitmap, wanted: String): TextReader.Outcome = lock.withLock {
        val engine = base
        if (engine == null || language != wanted) {
            runCatching { engine?.recycle() }
            base = null
            language = null
            val fresh = TessBaseAPI()
            val refused = TextReader.prepare(context, fresh, wanted)
            if (refused != null) {
                runCatching { fresh.recycle() }
                return@withLock refused
            }
            base = fresh
            language = wanted
            return@withLock withContext(Dispatchers.Default) {
                TextReader.readOn(context, fresh, bitmap, wanted)
            }
        }
        withContext(Dispatchers.Default) { TextReader.readOn(context, engine, bitmap, wanted) }
    }

    fun close() {
        runCatching { base?.recycle() }
        base = null
        language = null
    }
}
