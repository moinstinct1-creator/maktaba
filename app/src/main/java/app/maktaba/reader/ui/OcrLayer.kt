package app.maktaba.reader.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import app.maktaba.reader.data.OcrText
import app.maktaba.reader.data.PdfMarks
import kotlin.math.abs

/**
 * The layer that makes a read page behave like a page of an EPUB: a long press and a drag over the
 * words selects, and what he has marked is drawn where it lies.
 *
 * It works in the page's own fractions and converts them with the same arithmetic the pen uses
 * (see [pageRect]) — the page's fitted size, the zoom and the place he has moved to. Drawing in
 * fractions and converting once is what keeps a highlight on its word: the boxes come from the
 * recogniser as fractions of the page, and the only thing that changes between the picture and the
 * screen is the rectangle the page occupies.
 */
@Composable
fun OcrOverlay(
    words: List<OcrText.Word>?,
    marks: List<PdfMarks.Mark>,
    selected: Pair<Int, Int>?,
    enabled: Boolean,
    viewWidth: Int,
    viewHeight: Int,
    fitted: Offset,
    zoom: Float,
    pan: Offset,
    onPick: (Pair<Int, Int>?) -> Unit,
    onTapMark: (String) -> Unit = {},
) {
    if (words == null && marks.isEmpty()) return
    var anchor by remember { mutableStateOf<Int?>(null) }
    var stretching by remember { mutableStateOf(0) }
    // The gesture is keyed on the words alone. Keyed on the selection too, every word the finger
    // crossed would restart the gesture and the drag would die after the first word — which is
    // exactly a selection that never grows past one word.
    val liveSelection by rememberUpdatedState(selected)
    val handleReach = with(LocalDensity.current) { HANDLE_REACH_DP.dp.toPx() }

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val page = pageRect(viewWidth, viewHeight, fitted, zoom, pan)
            if (page.width <= 1f || page.height <= 1f) return@Canvas
            for (mark in marks) {
                for (band in lineBands(mark.boxes)) {
                    drawRect(
                        color = Color(mark.colour),
                        topLeft = page.topLeft + Offset(band[0] * page.width, band[1] * page.height),
                        size = Size((band[2] - band[0]) * page.width, (band[3] - band[1]) * page.height),
                    )
                }
            }
            val range = selected
            if (range != null && words != null && words.isNotEmpty()) {
                val from = range.first.coerceIn(0, words.lastIndex)
                val to = range.second.coerceIn(0, words.lastIndex)
                val boxes = (from..to).map {
                    val word = words[it]
                    floatArrayOf(word.left, word.top, word.right, word.bottom)
                }
                for (band in lineBands(boxes)) {
                    drawRect(
                        color = SELECTION,
                        topLeft = page.topLeft + Offset(band[0] * page.width, band[1] * page.height),
                        size = Size((band[2] - band[0]) * page.width, (band[3] - band[1]) * page.height),
                    )
                }
                // The two handles: one at the first word, one at the last, where a finger pulls the
                // selection further or back.
                val first = words[from]
                val last = words[to]
                val start = page.topLeft + Offset(
                    first.left * page.width,
                    ((first.top + first.bottom) / 2f) * page.height,
                )
                val end = page.topLeft + Offset(
                    last.right * page.width,
                    ((last.top + last.bottom) / 2f) * page.height,
                )
                // Handles as a reader's: a circle big enough for a finger, with a white ring so it
                // reads on any page, and they grow with the page because they are measured in dp.
                val knob = 13.dp.toPx()
                drawCircle(HANDLE_RING, knob, start)
                drawCircle(HANDLE, knob * 0.55f, start)
                drawCircle(HANDLE_RING, knob, end)
                drawCircle(HANDLE, knob * 0.55f, end)
            }
        }

        if (words != null && enabled) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(words) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { at ->
                                val point = toPage(at, viewWidth, viewHeight, fitted, zoom, pan)
                                if (point == null) {
                                    anchor = null
                                    stretching = 0
                                    return@detectDragGesturesAfterLongPress
                                }
                                val range = liveSelection
                                val firstWord = range?.let { words.getOrNull(it.first) }
                                val lastWord = range?.let { words.getOrNull(it.second) }
                                val onFirst = firstWord != null &&
                                    withinHandle(at, firstWord, viewWidth, viewHeight, fitted, zoom, pan, handleReach)
                                val onLast = lastWord != null &&
                                    withinHandle(at, lastWord, viewWidth, viewHeight, fitted, zoom, pan, handleReach)
                                when {
                                    // A finger on a handle stretches the selection it belongs to.
                                    onFirst -> stretching = -1
                                    onLast -> stretching = 1
                                    else -> {
                                        stretching = 0
                                        val index = indexAt(words, point)
                                        anchor = index
                                        onPick(index?.let { it to it })
                                    }
                                }
                            },
                            onDrag = { change, _ ->
                                val point = toPage(change.position, viewWidth, viewHeight, fitted, zoom, pan)
                                    ?: return@detectDragGesturesAfterLongPress
                                val index = indexAt(words, point)
                                val range = liveSelection
                                when {
                                    stretching != 0 && range != null && index != null -> {
                                        val (from, to) = range
                                        onPick(
                                            if (stretching < 0) minOf(index, to) to to
                                            else from to maxOf(index, from),
                                        )
                                    }
                                    stretching == 0 -> {
                                        val start = anchor
                                        if (start != null && index != null) {
                                            onPick(minOf(start, index) to maxOf(start, index))
                                        }
                                    }
                                }
                            },
                            onDragEnd = {
                                anchor = null
                                stretching = 0
                            },
                            onDragCancel = {
                                anchor = null
                                stretching = 0
                            },
                        )
                    }
                    .pointerInput(marks) {
                        detectTapGestures { at ->
                            // A tap on a mark opens it; a tap that ended a selection is not one.
                            if (liveSelection != null) return@detectTapGestures
                            val point = toPage(at, viewWidth, viewHeight, fitted, zoom, pan)
                                ?: return@detectTapGestures
                            val hit = marks.lastOrNull { mark ->
                                mark.boxes.any { box ->
                                    point.x >= box[0] && point.x <= box[2] &&
                                        point.y >= box[1] && point.y <= box[3]
                                }
                            }
                            if (hit != null) onTapMark(hit.id)
                        }
                    },
            )
        }
    }
}

/** Where the page sits on the screen, in pixels: the same arithmetic the pen writes with. */
private fun pageRect(
    viewWidth: Int,
    viewHeight: Int,
    fitted: Offset,
    zoom: Float,
    pan: Offset,
): Rect {
    if (viewWidth <= 0 || viewHeight <= 0 || fitted.x <= 0f || fitted.y <= 0f || zoom <= 0f) {
        return Rect.Zero
    }
    val wide = fitted.x * zoom
    val high = fitted.y * zoom
    val left = viewWidth / 2f - wide / 2f + pan.x
    val top = viewHeight / 2f - high / 2f + pan.y
    return Rect(left, top, left + wide, top + high)
}

/** A touch on the screen, said as a fraction of the page — or null when it misses the page. */
private fun toPage(
    at: Offset,
    viewWidth: Int,
    viewHeight: Int,
    fitted: Offset,
    zoom: Float,
    pan: Offset,
): Offset? {
    val page = pageRect(viewWidth, viewHeight, fitted, zoom, pan)
    if (page.width <= 1f || page.height <= 1f) return null
    val x = (at.x - page.left) / page.width
    val y = (at.y - page.top) / page.height
    if (x < 0f || x > 1f || y < 0f || y > 1f) return null
    return Offset(x, y)
}

/** Where a word's handle stands on the screen. */
private fun withinHandle(
    at: Offset,
    word: OcrText.Word,
    viewWidth: Int,
    viewHeight: Int,
    fitted: Offset,
    zoom: Float,
    pan: Offset,
    reach: Float,
): Boolean {
    val page = pageRect(viewWidth, viewHeight, fitted, zoom, pan)
    val middle = (word.top + word.bottom) / 2f
    val left = page.left + word.left * page.width
    val right = page.left + word.right * page.width
    val y = page.top + middle * page.height
    return abs(at.x - left) <= reach && abs(at.y - y) <= reach ||
        abs(at.x - right) <= reach && abs(at.y - y) <= reach
}

/**
 * The words as bands: one rectangle for each line of the selection, from its first letter to its
 * last, covering the space between the words — so a marked passage reads as one stroke of light
 * rather than a row of separate boxes. The band is lifted a little above the letters and dropped a
 * little below them, because the dots of the Arabic letters sit outside the box the engine reports.
 */
private fun lineBands(boxes: List<FloatArray>): List<FloatArray> {
    if (boxes.isEmpty()) return emptyList()
    val sorted = boxes.sortedWith(compareBy({ it[1] }, { it[0] }))
    val lines = ArrayList<MutableList<FloatArray>>()
    for (box in sorted) {
        val line = lines.lastOrNull()
        val sameLine = line != null && line.any { it[1] < box[3] && box[1] < it[3] }
        if (sameLine) line!!.add(box) else lines.add(mutableListOf(box))
    }
    return lines.map { line ->
        val top = line.minOf { it[1] }
        val bottom = line.maxOf { it[3] }
        val air = (bottom - top) * 0.18f
        floatArrayOf(
            line.minOf { it[0] },
            (top - air).coerceIn(0f, 1f),
            line.maxOf { it[2] },
            (bottom + air).coerceIn(0f, 1f),
        )
    }
}

/** The word nearest a point of the page, so a finger between two words still selects one. */
private fun indexAt(words: List<OcrText.Word>, point: Offset): Int? {
    words.forEachIndexed { index, word ->
        if (point.x >= word.left && point.x <= word.right &&
            point.y >= word.top && point.y <= word.bottom
        ) {
            return index
        }
    }
    var best: Int? = null
    var bestDistance = Float.MAX_VALUE
    words.forEachIndexed { index, word ->
        val middle = (word.top + word.bottom) / 2f
        val distance = if (point.y >= word.top && point.y <= word.bottom) {
            abs(point.x - ((word.left + word.right) / 2f))
        } else {
            abs(middle - point.y) * 4f + abs(point.x - ((word.left + word.right) / 2f))
        }
        if (distance < bestDistance) {
            bestDistance = distance
            best = index
        }
    }
    return best
}

private val SELECTION = Color(0x553F6E9B)
private val HANDLE = Color(0xFF3F6E9B)
private val HANDLE_RING = Color(0xFFFFFFFF)

/** How near a finger must come to a handle to take hold of it, in dp. */
private const val HANDLE_REACH_DP = 28f

/** The words a stored mark covers, so a tap on a highlight opens the selection it was made on. */
fun rangeOfBoxes(words: List<OcrText.Word>, boxes: List<FloatArray>): Pair<Int, Int>? {
    if (words.isEmpty() || boxes.isEmpty()) return null
    val indices = boxes.mapNotNull { box ->
        indexAt(words, Offset((box[0] + box[2]) / 2f, (box[1] + box[3]) / 2f))
    }
    if (indices.isEmpty()) return null
    return indices.min() to indices.max()
}
