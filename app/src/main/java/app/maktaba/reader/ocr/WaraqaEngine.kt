package app.maktaba.reader.ocr

import android.content.Context
import android.graphics.Bitmap
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import app.maktaba.reader.data.OcrText
import app.maktaba.reader.data.WaraqaModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * «وارقة»: the second recogniser, for the pages «النصّاص» reads worst — a scanned page of a printed
 * Arabic book, with its diacritics, its two columns and its poetry.
 *
 * It works in three moves, and each one is the reason the next can be trusted. The line finder
 * says where the lines are; the page is put in reading order — right column first, headings
 * holding the bands together, a sideways or upside-down page turned back the right way; then each
 * line is cropped the way the reader was trained and read in one pass of a CTC model, which reports
 * the column of every letter it keeps. The columns become words, and the words become the very same
 * [OcrText.Word] «النصّاص» hands over — so selection, copy, search, the dictionary, the notes and
 * the export all keep working without knowing which engine read the page.
 *
 * A page is looked at before it is read: [inspect] finds the lines and reads three of them, which is
 * enough to say whether this page is Arabic at all and how sure the engine is of it. That answer is
 * what lets the app send an English page to «النصّاص» without paying for the whole page twice, and
 * it is the same three lines that decide whether the page was handed to the phone upside down.
 *
 * Nothing here downloads or changes a model: that is [WaraqaModels]. One engine serves one book, the
 * sessions are opened once and closed with the screen, and the lock keeps a page and the page after
 * it from standing on each other.
 */
class WaraqaEngine(private val context: Context) {

    /**
     * A page that has been looked at: its lines, and three of them read. It carries the grey page
     * it was made from, so reading the rest costs no second rendering and no second line finding.
     */
    class Prepared internal constructor(
        internal val gray: ByteArray,
        internal val width: Int,
        internal val height: Int,
        internal val lines: List<WaraqaLayout.Box>,
        internal val sample: Map<WaraqaLayout.Box, Line>,
        internal val started: Long,
        /** Whether the words it has already read are written in Arabic letters. */
        val arabic: Boolean,
        /** How many words those first lines gave, so a title page is not taken for a Latin page. */
        val sampleWords: Int,
        /** How sure the engine was of those three lines, from zero to one. */
        val confidence: Float,
    ) {
        /**
         * A page whose first lines are Latin words and hold no Arabic at all. It has to be more
         * than a title or a page number: a handful of words is a line of prose, and only that is
         * taken for a Latin page.
         */
        val clearlyLatin: Boolean
            get() = !arabic && sampleWords >= CLEARLY_LATIN_WORDS
    }

    /** What looking at a page gave: either a page to read, or why it could not be looked at. */
    sealed interface Inspection {
        class Ready(val page: Prepared) : Inspection
        class Unavailable(val outcome: TextReader.Outcome) : Inspection
    }

    private val lock = Mutex()
    private var environment: OrtEnvironment? = null
    private var reader: OrtSession? = null
    private var finderSession: OrtSession? = null
    private var finderInput: String = "x"
    private var alphabet: List<String> = emptyList()
    private var lineHeight = DEFAULT_LINE_HEIGHT
    private var maxWidth = DEFAULT_MAX_WIDTH

    /** Whether this phone can offer the engine at all: both models on disk. */
    fun ready(): Boolean = WaraqaModels.installed(context)

    /** Looks at a page: where its lines are, whether it is Arabic, and how sure the engine is. */
    suspend fun inspect(bitmap: Bitmap): Inspection = lock.withLock {
        if (!WaraqaModels.installed(context)) {
            return@withLock Inspection.Unavailable(TextReader.Outcome.NoModel(ARABIC))
        }
        withContext(Dispatchers.Default) {
            try {
                Inspection.Ready(prepare(bitmap))
            } catch (error: Throwable) {
                // A model that will not load, a phone without the room for it, a page that is not a
                // page: each of them is said plainly, and the caller falls back to «النصّاص».
                Inspection.Unavailable(
                    TextReader.Outcome.Failed(error.message ?: error.javaClass.simpleName, 0),
                )
            }
        }
    }

    /** Reads every line of a page that was already looked at. */
    suspend fun read(prepared: Prepared): TextReader.Outcome = lock.withLock {
        withContext(Dispatchers.Default) {
            try {
                finish(prepared)
            } catch (error: Throwable) {
                TextReader.Outcome.Failed(error.message ?: error.javaClass.simpleName, 0)
            }
        }
    }

    /** Looks at a page and reads it in one go, for a caller that does not need the split. */
    suspend fun read(bitmap: Bitmap): TextReader.Outcome = when (val inspection = inspect(bitmap)) {
        is Inspection.Ready -> read(inspection.page)
        is Inspection.Unavailable -> inspection.outcome
    }

    fun close() {
        runCatching { reader?.close() }
        runCatching { finderSession?.close() }
        reader = null
        finderSession = null
        alphabet = emptyList()
    }

    // ---------------------------------------------------------------- one page

    private fun prepare(bitmap: Bitmap): Prepared {
        val started = System.currentTimeMillis()
        open()
        val ready = if (bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
        }
        var gray = grey(ready)
        var width = ready.width
        var height = ready.height
        val finder = WaraqaFinder(finderSession!!, environment!!, finderInput)

        var boxes = finder.detect(gray, width, height)
        // A page photographed on its side gives lines that are taller than they are wide. Turned
        // back, the same lines are wide and short, which is what a line of writing is.
        if (boxes.isNotEmpty() && boxes.count { it.height > it.width } * 2 > boxes.size) {
            for (quarter in intArrayOf(1, 3)) {
                val turned = rotate(gray, width, height, quarter)
                val found = finder.detect(turned.gray, turned.width, turned.height)
                if (found.isNotEmpty() && found.count { it.height > it.width } * 2 <= found.size) {
                    gray = turned.gray
                    width = turned.width
                    height = turned.height
                    boxes = found
                    break
                }
            }
        }
        var lines = WaraqaLayout.readingOrder(boxes, width.toFloat())
        var sample = sample(gray, width, height, lines)
        // A page held the other way up gives the right shape of line and the wrong words. The model
        // says so itself: an upside-down line comes back at a much lower confidence than an upright
        // one, so a few lines are read both ways and the page goes with the reading that agrees
        // with itself.
        if (lines.size >= 3 && sample.confidence < UPSIDE_DOWN_BELOW) {
            val flipped = rotate(gray, width, height, 2)
            val found = WaraqaLayout.readingOrder(
                finder.detect(flipped.gray, flipped.width, flipped.height),
                flipped.width.toFloat(),
            )
            if (found.isNotEmpty()) {
                val other = sample(flipped.gray, flipped.width, flipped.height, found)
                if (other.confidence > sample.confidence + 0.05f) {
                    gray = flipped.gray
                    width = flipped.width
                    height = flipped.height
                    lines = found
                    sample = other
                }
            }
        }
        return Prepared(
            gray = gray,
            width = width,
            height = height,
            lines = lines,
            sample = sample.lines,
            started = started,
            arabic = sample.arabic,
            sampleWords = sample.words,
            confidence = sample.confidence,
        )
    }

    /** The first lines of a page, read: what the page is written in, and how sure the engine is. */
    private class Sample(
        val lines: Map<WaraqaLayout.Box, Line>,
        val arabic: Boolean,
        val words: Int,
        val confidence: Float,
    )

    private fun sample(gray: ByteArray, width: Int, height: Int, lines: List<WaraqaLayout.Box>): Sample {
        val read = LinkedHashMap<WaraqaLayout.Box, Line>()
        var arabic = false
        var words = 0
        var total = 0f
        var count = 0
        for (box in lines.take(SAMPLE_LINES)) {
            val line = readLine(gray, width, height, box) ?: continue
            read[box] = line
            words += line.words.size
            if (!arabic && line.words.any { word -> word.text.any { it in ARABIC_LETTERS } }) arabic = true
            if (line.confidenceCount > 0) {
                total += line.confidence
                count++
            }
        }
        return Sample(read, arabic, words, if (count > 0) total / count else 0f)
    }

    /** Every line of a page, as the same words «النصّاص» hands over. */
    private fun finish(prepared: Prepared): TextReader.Outcome {
        val words = ArrayList<OcrText.Word>()
        var total = 0f
        var count = 0
        for (box in prepared.lines) {
            val line = prepared.sample[box]
                ?: readLine(prepared.gray, prepared.width, prepared.height, box)
                ?: continue
            words += line.words
            if (line.confidenceCount > 0) {
                total += line.confidence * line.confidenceCount
                count += line.confidenceCount
            }
        }
        val millis = System.currentTimeMillis() - prepared.started
        val (samples, dark) = ink(prepared.gray)
        val mean = if (count > 0) total / count else 0f
        val diagnosis = diagnosis(
            width = prepared.width,
            height = prepared.height,
            samples = samples,
            dark = dark,
            lines = prepared.lines.size,
            words = words.size,
            started = prepared.started,
            confidence = mean,
        )
        return if (words.isEmpty()) {
            TextReader.Outcome.Empty(millis, ARABIC, diagnosis)
        } else {
            TextReader.Outcome.Read(
                words = words,
                millis = millis,
                language = ARABIC,
                pass = "وارقة — ${prepared.lines.size} سطرًا",
                diagnosis = diagnosis,
            )
        }
    }

    /** One line: cut out, scaled to the height the reader was trained on, and read. */
    private fun readLine(gray: ByteArray, width: Int, height: Int, box: WaraqaLayout.Box): Line? {
        if (box.width < 4f || box.height < 4f) return null
        val air = (0.10f * box.height).roundToInt()
        val left = (box.left.toInt() - air).coerceIn(0, width - 1)
        val right = (ceil(box.right.toDouble()).toInt() + air).coerceIn(left + 1, width)
        val top = box.top.toInt().coerceIn(0, height - 1)
        val bottom = ceil(box.bottom.toDouble()).toInt().coerceIn(top + 1, height)
        val cropWidth = right - left
        val cropHeight = bottom - top
        if (cropWidth < 4 || cropHeight < 4) return null
        val crop = ByteArray(cropWidth * cropHeight)
        for (row in 0 until cropHeight) {
            System.arraycopy(gray, (top + row) * width + left, crop, row * cropWidth, cropWidth)
        }
        val scaledWidth = (cropWidth.toFloat() * lineHeight / cropHeight).roundToInt().coerceIn(8, maxWidth)
        val ink = scale(crop, cropWidth, cropHeight, scaledWidth)
        val read = recognise(ink, scaledWidth) ?: return null
        if (read.visual.isBlank()) return Line(emptyList(), 0, 0f, 0)
        val words = WaraqaLayout.wordsOf(
            visual = read.visual,
            steps = read.steps,
            scaledWidth = scaledWidth,
            crop = crop,
            cropWidth = cropWidth,
            cropHeight = cropHeight,
            span = WaraqaLayout.Box(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat()),
            pageWidth = width,
            pageHeight = height,
            rightToLeft = WaraqaBidi.paragraphBase(read.visual) == 1,
        )
        return Line(
            words = words.map { OcrText.Word(it.text, it.left, it.top, it.right, it.bottom) },
            characters = read.visual.length,
            confidence = read.confidence,
            confidenceCount = read.confidenceCount,
        )
    }

    /** What the reader answered for one line, before it is cut into words. */
    internal class Line(
        val words: List<OcrText.Word>,
        val characters: Int,
        val confidence: Float,
        val confidenceCount: Int,
    )

    /**
     * The line as the reader takes it: one channel, the trained height, ink 1 and paper 0, padded on
     * the right so the last letter is not against the edge. The width is rounded up to four because
     * the model's first layers halve and halve again, and a ragged edge is a ragged last letter.
     */
    private fun recognise(ink: FloatArray, scaledWidth: Int): Read? {
        val session = reader ?: return null
        val env = environment ?: return null
        val tensorWidth = roundUp(scaledWidth + PAD_RIGHT, 4)
        val data = FloatArray(lineHeight * tensorWidth)
        for (row in 0 until lineHeight) {
            System.arraycopy(ink, row * scaledWidth, data, row * tensorWidth, scaledWidth)
        }
        val image = OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(data),
            longArrayOf(1, 1, lineHeight.toLong(), tensorWidth.toLong()),
        )
        val widths = OnnxTensor.createTensor(
            env,
            LongBuffer.wrap(longArrayOf(scaledWidth.toLong())),
            longArrayOf(1),
        )
        image.use { picture ->
            widths.use { length ->
                session.run(mapOf("image" to picture, "widths" to length)).use { result ->
                    @Suppress("UNCHECKED_CAST")
                    val logprobs = result[0].value as Array<Array<FloatArray>>
                    val lengths = result[1].value as LongArray
                    val steps = lengths[0].toInt().coerceAtMost(logprobs[0].size)
                    val visual = StringBuilder(steps)
                    val kept = ArrayList<Int>(steps)
                    val confidences = ArrayList<Float>(steps)
                    var previous = 0
                    for (step in 0 until steps) {
                        val row = logprobs[0][step]
                        var best = 0
                        var bestScore = row[0]
                        for (index in 1 until row.size) {
                            if (row[index] > bestScore) {
                                bestScore = row[index]
                                best = index
                            }
                        }
                        if (best != 0 && best != previous) {
                            val letter = alphabet.getOrNull(best - 1) ?: ""
                            if (letter.isNotEmpty()) {
                                visual.append(letter)
                                kept.add(step)
                                confidences.add(exp(bestScore.toDouble()).toFloat())
                            }
                        }
                        previous = best
                    }
                    val mean = if (confidences.isEmpty()) 0f else confidences.average().toFloat()
                    return Read(visual.toString(), kept.toIntArray(), mean, confidences.size)
                }
            }
        }
    }

    private class Read(
        val visual: String,
        val steps: IntArray,
        val confidence: Float,
        val confidenceCount: Int,
    )

    // ---------------------------------------------------------------- pieces

    /** Opens the sessions once, and says plainly what stopped it when it cannot. */
    private fun open() {
        if (reader != null && finderSession != null) return
        try {
            val env = environment ?: OrtEnvironment.getEnvironment().also { environment = it }
            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(THREADS)
                setInterOpNumThreads(1)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            val readerFile = WaraqaModels.file(context, WaraqaModels.READER)
            val finderFile = WaraqaModels.file(context, WaraqaModels.FINDER)
            check(readerFile.isFile && finderFile.isFile) { "ملفات وارقة غير موجودة." }
            val opened = env.createSession(readerFile.absolutePath, options)
            val found = runCatching { env.createSession(finderFile.absolutePath, options) }.getOrElse { error ->
                runCatching { opened.close() }
                throw error
            }
            val metadata = opened.metadata.customMetadata
            val letters = metadata["alphabet"] ?: run {
                runCatching { opened.close() }
                runCatching { found.close() }
                error("نموذج وارقة بلا أبجدية.")
            }
            alphabet = parseAlphabet(letters)
            lineHeight = metadata["line_height"]?.toIntOrNull() ?: DEFAULT_LINE_HEIGHT
            maxWidth = metadata["max_width"]?.toIntOrNull() ?: DEFAULT_MAX_WIDTH
            reader = opened
            finderSession = found
            finderInput = found.inputNames.firstOrNull() ?: "x"
        } catch (error: Throwable) {
            reader = null
            finderSession = null
            throw error
        }
    }

    /** The model's letters, in the order its classes stand for. */
    internal fun parseAlphabet(json: String): List<String> {
        val out = ArrayList<String>()
        var index = 0
        while (index < json.length) {
            if (json[index] != '"') {
                index++
                continue
            }
            index++
            val text = StringBuilder()
            while (index < json.length && json[index] != '"') {
                if (json[index] == '\\' && index + 1 < json.length) {
                    index++
                    when (val escape = json[index]) {
                        'n' -> text.append('\n')
                        't' -> text.append('\t')
                        'r' -> text.append('\r')
                        'b' -> text.append('\b')
                        'f' -> text.append('\u000C')
                        'u' -> {
                            val hex = json.substring(index + 1, min(index + 5, json.length))
                            index += 4
                            hex.toIntOrNull(16)?.let { text.append(it.toChar()) }
                        }
                        else -> text.append(escape)
                    }
                } else {
                    text.append(json[index])
                }
                index++
            }
            index++
            out.add(text.toString())
        }
        return out
    }

    /** The page as one byte of grey a pixel. */
    private fun grey(bitmap: Bitmap): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val out = ByteArray(width * height)
        val row = IntArray(width)
        for (y in 0 until height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            val at = y * width
            for (x in 0 until width) {
                val pixel = row[x]
                val luma = (((pixel shr 16) and 0xFF) * 299 +
                    ((pixel shr 8) and 0xFF) * 587 +
                    (pixel and 0xFF) * 114) / 1000
                out[at + x] = luma.toByte()
            }
        }
        return out
    }

    private class Turned(val gray: ByteArray, val width: Int, val height: Int)

    /** The page turned a quarter, a half or three quarters clockwise. */
    private fun rotate(gray: ByteArray, width: Int, height: Int, quarter: Int): Turned {
        if (quarter == 2) {
            val out = ByteArray(gray.size)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    out[(height - 1 - y) * width + (width - 1 - x)] = gray[y * width + x]
                }
            }
            return Turned(out, width, height)
        }
        val out = ByteArray(gray.size)
        val newWidth = height
        val newHeight = width
        for (y in 0 until height) {
            for (x in 0 until width) {
                val value = gray[y * width + x]
                if (quarter == 1) {
                    out[x * newWidth + (height - 1 - y)] = value
                } else {
                    out[(width - 1 - x) * newWidth + y] = value
                }
            }
        }
        return Turned(out, newWidth, newHeight)
    }

    /**
     * The line's picture scaled to the height the reader was trained on, keeping its shape, as ink:
     * one is black and zero is paper, which is what the model's first layer expects.
     */
    private fun scale(crop: ByteArray, cropWidth: Int, cropHeight: Int, scaledWidth: Int): FloatArray {
        val out = FloatArray(lineHeight * scaledWidth)
        for (y in 0 until lineHeight) {
            val sourceY = ((y + 0.5f) * cropHeight / lineHeight - 0.5f).coerceIn(0f, cropHeight - 1f)
            val y0 = sourceY.toInt()
            val y1 = min(y0 + 1, cropHeight - 1)
            val fy = sourceY - y0
            for (x in 0 until scaledWidth) {
                val sourceX = ((x + 0.5f) * cropWidth / scaledWidth - 0.5f).coerceIn(0f, cropWidth - 1f)
                val x0 = sourceX.toInt()
                val x1 = min(x0 + 1, cropWidth - 1)
                val fx = sourceX - x0
                val top = (crop[y0 * cropWidth + x0].toInt() and 0xFF) * (1 - fx) +
                    (crop[y0 * cropWidth + x1].toInt() and 0xFF) * fx
                val bottom = (crop[y1 * cropWidth + x0].toInt() and 0xFF) * (1 - fx) +
                    (crop[y1 * cropWidth + x1].toInt() and 0xFF) * fx
                val value = top * (1 - fy) + bottom * fy
                out[y * scaledWidth + x] = 1f - value / 255f
            }
        }
        return out
    }

    /** How much of the page is ink, for the diagnosis: a blank page and a full one are told apart. */
    private fun ink(gray: ByteArray): Pair<Int, Int> {
        val step = (gray.size / 20_000).coerceAtLeast(1)
        var samples = 0
        var dark = 0
        var index = 0
        while (index < gray.size) {
            if ((gray[index].toInt() and 0xFF) < 200) dark++
            samples++
            index += step
        }
        return samples to dark
    }

    private fun diagnosis(
        width: Int,
        height: Int,
        samples: Int,
        dark: Int,
        lines: Int,
        words: Int,
        started: Long,
        confidence: Float = 0f,
    ): TextReader.Diagnosis = TextReader.Diagnosis(
        path = File(context.filesDir, "waraqa").absolutePath,
        language = ARABIC,
        initLanguages = "وارقة v1-int8",
        width = width,
        height = height,
        samples = samples,
        dark = dark,
        thresholded = "$lines سطرًا",
        probes = listOf(
            TextReader.Probe(
                pass = "وارقة",
                psm = 0,
                chars = words,
                words = lines,
                confidence = (confidence * 100).roundToInt(),
                millis = System.currentTimeMillis() - started,
            ),
        ),
    )

    private fun roundUp(value: Int, multiple: Int): Int = ((value + multiple - 1) / multiple) * multiple

    companion object {
        /** The model reads Arabic; the app's language for it is the one «النصّاص» is asked for. */
        const val ARABIC = "ara"

        private const val DEFAULT_LINE_HEIGHT = 64
        private const val DEFAULT_MAX_WIDTH = 2048
        private const val PAD_RIGHT = 16

        /** How many lines are read to learn what a page is before the rest of it is read. */
        private const val SAMPLE_LINES = 3

        /** Words of Latin prose in the first lines that make a page a Latin page. */
        private const val CLEARLY_LATIN_WORDS = 12

        /** Below this a page's lines are read the other way up and compared. */
        private const val UPSIDE_DOWN_BELOW = 0.55f

        /** The letters that make a page Arabic: the block the model was trained to read. */
        private val ARABIC_LETTERS = '\u0600'..'\u06FF'

        /**
         * Two threads: the reader is a small transformer and one thread leaves a phone waiting, while
         * more than two fights the app for the little cores. Measured on a desktop at one thread,
         * a line takes about 76 ms; the phone's own numbers are what the reader reports on the page.
         */
        private val THREADS = max(1, min(2, Runtime.getRuntime().availableProcessors() / 2))
    }
}
