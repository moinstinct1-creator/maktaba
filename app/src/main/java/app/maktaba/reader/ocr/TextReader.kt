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
 * A page that does not become words says why, with numbers: what the engine was given, what it
 * answered at each segmentation mode, and what it saw after thresholding. A failure that names its
 * cause is worth more than a failure that only reports itself.
 */
object TextReader {

    /** One attempt at one segmentation mode, with the numbers it produced. */
    data class Probe(
        val pass: String,
        val psm: Int,
        val chars: Int,
        val words: Int,
        val confidence: Int,
        val millis: Long,
    )

    /** Everything measured about one page. */
    data class Diagnosis(
        val path: String,
        val language: String,
        val initLanguages: String,
        val width: Int,
        val height: Int,
        val samples: Int,
        val dark: Int,
        val thresholded: String,
        val probes: List<Probe>,
    )

    /** Why a page did or did not become words. */
    sealed interface Outcome {
        val diagnosis: Diagnosis?

        data class Read(
            val words: List<OcrText.Word>,
            val millis: Long,
            val language: String,
            val pass: String,
            override val diagnosis: Diagnosis,
        ) : Outcome

        /** The engine ran and returned no word at all, though the picture was whole. */
        data class Empty(
            val millis: Long,
            val language: String,
            override val diagnosis: Diagnosis,
        ) : Outcome

        /** Nothing is installed for this language. */
        data class NoModel(val language: String) : Outcome {
            override val diagnosis: Diagnosis? = null
        }

        /** A model is installed, but tesseract would not load it from that path. */
        data class NotLoaded(val language: String, val path: String) : Outcome {
            override val diagnosis: Diagnosis? = null
        }

        /** The engine itself threw. */
        data class Failed(val reason: String, val millis: Long) : Outcome {
            override val diagnosis: Diagnosis? = null
        }
    }

    /**
     * What the engine is asked, in order: the whole page as it finds it, one block of it, then a
     * page of scattered lines — which is what a title page or a page of poetry is.
     */
    private val PASSES = listOf(
        TessBaseAPI.PageSegMode.PSM_AUTO to "auto",
        TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK to "block",
        TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT to "sparse",
    )

    suspend fun read(context: Context, bitmap: Bitmap, language: String): Outcome =
        withContext(Dispatchers.Default) {
            val base = TessBaseAPI()
            try {
                prepare(context, base, language)?.let { return@withContext it }
                readOn(context, base, bitmap, language)
            } finally {
                runCatching { base.recycle() }
            }
        }

    /**
     * Loads the model into [base] once. Null when it is ready, and the failure said plainly when it
     * is not — so a book can keep one engine and pay this cost once, not once for every page.
     */
    fun prepare(context: Context, base: TessBaseAPI, language: String): Outcome? {
        if (language.isBlank()) return Outcome.NoModel(language)
        // Tesseract looks for <path>/tessdata/<language>.traineddata, and OcrModels keeps the files
        // exactly there.
        val path = OcrModels.folder(context).absolutePath
        if (base.init(path, language)) return null
        return if (OcrModels.installedLanguages(context).isBlank()) {
            Outcome.NoModel(language)
        } else {
            Outcome.NotLoaded(language, path)
        }
    }

    /** Reads a page with an engine that is already loaded. */
    fun readOn(
        context: Context,
        base: TessBaseAPI,
        bitmap: Bitmap,
        language: String,
    ): Outcome {
        val started = System.currentTimeMillis()
        return try {
            val path = OcrModels.folder(context).absolutePath
            val initLanguages = runCatching { base.getInitLanguagesAsString() }.getOrNull().orEmpty()
            base.setVariable("preserve_interword_spaces", "1")
            // A rendered page carries no resolution of its own; without this the engine assumes a
            // screen's, and treats the page as far smaller than it is.
            base.setVariable("user_defined_dpi", "288")
            // The engine reads ARGB_8888; anything else is copied once rather than handed over.
            val ready = if (bitmap.config == Bitmap.Config.ARGB_8888) {
                bitmap
            } else {
                bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
            }
            val (samples, dark) = ink(ready)
            val probes = ArrayList<Probe>(PASSES.size)
            var found: Pair<List<OcrText.Word>, String>? = null
            var thresholded = "لا شيء"
            for ((psm, name) in PASSES) {
                val began = System.currentTimeMillis()
                base.pageSegMode = psm
                base.setImage(ready)
                val text = runCatching { base.getUTF8Text() }.getOrNull().orEmpty()
                val confidence = runCatching { base.meanConfidence() }.getOrDefault(-1)
                val words = collect(base, ready)
                probes += Probe(name, psm, text.length, words.size, confidence, System.currentTimeMillis() - began)
                if (thresholded == "لا شيء") {
                    thresholded = runCatching {
                        val pix = base.getThresholdedImage()
                        if (pix == null) {
                            "لا شيء"
                        } else {
                            val size = "${pix.width}×${pix.height}"
                            pix.recycle()
                            size
                        }
                    }.getOrDefault("لا شيء")
                }
                if (found == null && words.isNotEmpty()) found = words to name
                // Once a page has read, the other ways of reading it are not tried.
                if (found != null) break
            }
            val diagnosis = Diagnosis(
                path = path,
                language = language,
                initLanguages = initLanguages,
                width = ready.width,
                height = ready.height,
                samples = samples,
                dark = dark,
                thresholded = thresholded,
                probes = probes,
            )
            val read = found
            if (read != null) {
                Outcome.Read(read.first, System.currentTimeMillis() - started, language, read.second, diagnosis)
            } else {
                Outcome.Empty(System.currentTimeMillis() - started, language, diagnosis)
            }
        } catch (error: Throwable) {
            Outcome.Failed(
                reason = error.message ?: error.javaClass.simpleName,
                millis = System.currentTimeMillis() - started,
            )
        }
    }

    /** The diagnosis as lines he can read on the phone, or send on. */
    fun describe(diagnosis: Diagnosis): String = buildString {
        append("المسار: ").append(diagnosis.path).append('\n')
        append("اللغة المطلوبة: ").append(diagnosis.language)
        append(" — المحرك يحمل: ")
        append(diagnosis.initLanguages.ifBlank { "لا شيء" }).append('\n')
        append("الصورة: ").append(diagnosis.width).append('×').append(diagnosis.height)
        append(" — العيّنات: ").append(diagnosis.samples)
        append(" — غير البيضاء: ").append(diagnosis.dark).append('\n')
        append("الصورة بعد العتبة: ").append(diagnosis.thresholded).append('\n')
        diagnosis.probes.forEach { probe ->
            append("psm ").append(probe.psm).append(" (").append(probe.pass).append("): ")
            append(probe.chars).append(" حرفًا، ").append(probe.words).append(" كلمة، ثقة ")
            append(probe.confidence).append("، ").append(probe.millis).append(" م.ث\n")
        }
    }.trimEnd()

    /**
     * How much of the picture is ink: a sample across the page, counted where the pixel is darker
     * than paper. A page that arrives blank and a page that arrives whole are told apart here.
     */
    private fun ink(bitmap: Bitmap): Pair<Int, Int> {
        if (bitmap.config == Bitmap.Config.HARDWARE) return 0 to 0
        val stepX = (bitmap.width / 200).coerceAtLeast(1)
        val stepY = (bitmap.height / 200).coerceAtLeast(1)
        var samples = 0
        var dark = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                val luma = (((pixel shr 16) and 0xFF) * 299 +
                    ((pixel shr 8) and 0xFF) * 587 +
                    (pixel and 0xFF) * 114) / 1000
                if (luma < 200) dark++
                samples++
                x += stepX
            }
            y += stepY
        }
        return samples to dark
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
