package app.maktaba.reader.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.maktaba.reader.data.OcrText
import app.maktaba.reader.data.PdfMarks
import kotlin.math.abs

/**
 * The layer that makes a read page behave like a page of an EPUB: a long press on a word picks it,
 * a finger dragged across the page takes the words it crosses, and the two handles at the ends are
 * dragged straight away — no long press — the way a reader's handles are.
 *
 * It works in the page's own fractions and converts them with the same arithmetic the pen uses
 * (see [pageRect]), so a highlight sits on its word whatever the zoom and wherever the page stands.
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
    /** How strong the wash under a mark is, from the reader's own setting. */
    washAlpha: Float = HIGHLIGHT_ALPHA,
    /** True where the page shares the gesture with a scroller, so a selection's release is not a tap. */
    holdSelection: Boolean = false,
    onTapMark: (String) -> Unit = {},
    onClear: () -> Unit = {},
    onEdgeScroll: (Float) -> Unit = {},
    modifier: Modifier = Modifier.fillMaxSize(),
    found: Pair<Int, Int>? = null,
) {
    // True from the moment a long press starts selecting until the next finger comes down, so the
    // release that ends a selection is never mistaken for a tap on the page.
    var selecting by remember { mutableStateOf(false) }
    if (words == null && marks.isEmpty()) return
    var anchor by remember { mutableStateOf<Int?>(null) }
    var stretching by remember { mutableStateOf(0) }
    // What the finger is taking, kept here while it moves. The page behind is told once, when the
    // finger is lifted: telling it on every movement rebuilt the whole screen and is what made the
    // drag heavy.
    var live by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // The gestures are keyed on the words alone. Keyed on the selection too, every word the finger
    // crossed would restart the gesture and the drag would die after the first word.
    val liveSelection by rememberUpdatedState(selected)
    val handleReach = with(LocalDensity.current) { HANDLE_REACH_DP.dp.toPx() }
    val knob = with(LocalDensity.current) { KNOB_DP.dp.toPx() }

    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val page = pageRect(viewWidth, viewHeight, fitted, zoom, pan)
            if (page.width <= 1f || page.height <= 1f) return@Canvas
            for (mark in marks) {
                for (band in lineBands(mark.boxes)) {
                    drawRect(
                        // A wash, not a cover: the words beneath a highlight stay readable.
                        color = Color(mark.colour).copy(alpha = washAlpha),
                        topLeft = page.topLeft + Offset(band[0] * page.width, band[1] * page.height),
                        size = Size((band[2] - band[0]) * page.width, (band[3] - band[1]) * page.height),
                    )
                }
            }
            // The word a search brought him to, lit in its own colour for a moment: a selection is
            // something he is making, this is something he is being shown.
            if (found != null && words != null && words.isNotEmpty()) {
                val from = found.first.coerceIn(0, words.lastIndex)
                val to = found.second.coerceIn(0, words.lastIndex)
                val boxes = (from..to).map {
                    val word = words[it]
                    floatArrayOf(word.left, word.top, word.right, word.bottom)
                }
                for (band in lineBands(boxes)) {
                    drawRect(
                        color = FOUND,
                        topLeft = page.topLeft + Offset(band[0] * page.width, band[1] * page.height),
                        size = Size((band[2] - band[0]) * page.width, (band[3] - band[1]) * page.height),
                    )
                }
            }
            val range = live ?: selected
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
                // The two handles, at the first word and the last, drawn after everything so they
                // are never hidden by a highlight.
                // The handles sit on the two ends of the very band that was drawn, so a handle and
                // the light it belongs to can never stand apart.
                val bands = lineBands(boxes)
                val firstBand = bands.firstOrNull()
                val lastBand = bands.lastOrNull()
                val start = page.topLeft + Offset(
                    (firstBand?.get(0) ?: words[from].left) * page.width,
                    ((firstBand?.let { (it[1] + it[3]) / 2f } ?: words[from].top)) * page.height,
                )
                val end = page.topLeft + Offset(
                    (lastBand?.get(2) ?: words[to].right) * page.width,
                    ((lastBand?.let { (it[1] + it[3]) / 2f } ?: words[to].bottom)) * page.height,
                )
                // A reader's handle: a teardrop, its stem on the line it holds, a white ring round
                // it so it reads on any paper, and a size that stays the same on the screen however
                // far the page is brought closer.
                drawHandle(start, wordTop = start.y - knob * 1.6f, knob = knob)
                drawHandle(end, wordTop = end.y - knob * 1.6f, knob = knob)
            }
        }

        if (words != null && enabled) {
            Box(
                Modifier
                    .fillMaxSize()
                    // A finger on a handle takes it at once, with no long press: this is the way a
                    // reader's handles are dragged. A finger that lands anywhere else is left alone
                    // for the page beneath, which pans and zooms as it always did.
                    .pointerInput(words) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val range = liveSelection ?: return@awaitEachGesture
                            val firstWord = words.getOrNull(range.first) ?: return@awaitEachGesture
                            val lastWord = words.getOrNull(range.second) ?: return@awaitEachGesture
                            val onFirst = withinHandle(
                                down.position, firstWord, viewWidth, viewHeight, fitted, zoom, pan, handleReach,
                            )
                            val onLast = withinHandle(
                                down.position, lastWord, viewWidth, viewHeight, fitted, zoom, pan, handleReach,
                            )
                            if (!onFirst && !onLast) return@awaitEachGesture
                            down.consume()
                            live = liveSelection
                            val side = if (onFirst) -1 else 1
                            drag(down.id) { change ->
                                // A finger held at the edge of the screen keeps the page moving, so a
                                // passage that runs past the screen can still be taken in one pull.
                                val edge = viewHeight * 0.12f
                                if (change.position.y < edge) onEdgeScroll(-24f)
                                if (change.position.y > viewHeight - edge) onEdgeScroll(24f)
                                val point = toPage(
                                    change.position, viewWidth, viewHeight, fitted, zoom, pan,
                                ) ?: return@drag
                                val index = indexAt(words, point) ?: return@drag
                                val current = live ?: liveSelection ?: return@drag
                                live = if (side < 0) {
                                    minOf(index, current.second) to current.second
                                } else {
                                    current.first to maxOf(index, current.first)
                                }
                                change.consume()
                            }
                            live?.let { onPick(it) }
                            live = null
                        }
                    }
                    // A long press starts a selection of its own, and the same finger keeps taking
                    // words as it moves across the page.
                    .pointerInput(words) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { at ->
                                selecting = true
                                val point = toPage(at, viewWidth, viewHeight, fitted, zoom, pan)
                                val index = point?.let { indexAt(words, it) }
                                anchor = index
                                stretching = 0
                                live = index?.let { it to it }
                            },
                            onDrag = { change, _ ->
                                val edge = viewHeight * 0.12f
                                if (change.position.y < edge) onEdgeScroll(-24f)
                                if (change.position.y > viewHeight - edge) onEdgeScroll(24f)
                                val point = toPage(
                                    change.position, viewWidth, viewHeight, fitted, zoom, pan,
                                ) ?: return@detectDragGesturesAfterLongPress
                                val index = indexAt(words, point) ?: return@detectDragGesturesAfterLongPress
                                val start = anchor ?: return@detectDragGesturesAfterLongPress
                                live = minOf(start, index) to maxOf(start, index)
                            },
                            onDragEnd = {
                                anchor = null
                                live?.let { onPick(it) }
                                live = null
                            },
                            // A long press that ends without a drag is still a choice: the word it
                            // took is handed over, or a mark would vanish the moment it was made.
                            onDragCancel = {
                                anchor = null
                                live?.let { onPick(it) }
                                live = null
                            },
                        )
                    }
                    // The next finger that comes down belongs to a new gesture: from here a tap
                    // counts as a tap again.
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            selecting = false
                        }
                    }
                    // A tap on a mark opens it; a tap anywhere else lets the selection go.
                    .pointerInput(marks) {
                        detectTapGestures { at ->
                            // The release that ends a selection is the same gesture, not a tap: while
                            // this flag stands, a tap is not read as one. It is cleared by the next
                            // finger that comes down, so a deliberate tap after it still clears.
                            if (holdSelection && selecting) return@detectTapGestures
                            val point = toPage(at, viewWidth, viewHeight, fitted, zoom, pan)
                            val hit = if (point == null) {
                                null
                            } else {
                                marks.lastOrNull { mark ->
                                    mark.boxes.any { box ->
                                        point.x >= box[0] && point.x <= box[2] &&
                                            point.y >= box[1] && point.y <= box[3]
                                    }
                                }
                            }
                            if (hit != null) onTapMark(hit.id) else onClear()
                        }
                    },
            )
        }
    }
}

/** A handle as a reader draws it: a stem on the line, and a round drop a finger can see. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHandle(
    at: Offset,
    wordTop: Float,
    knob: Float,
) {
    drawLine(
        color = HANDLE,
        start = Offset(at.x, wordTop + knob * 0.4f),
        end = at,
        strokeWidth = knob * 0.42f,
        cap = androidx.compose.ui.graphics.StrokeCap.Round,
    )
    drawCircle(HANDLE_RING, knob, at)
    drawCircle(HANDLE, knob * 0.66f, at)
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

/** Whether a finger has come down near one of the two handles of a word. */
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
    // A row of words can still be two rows of a two-column page: the gap down the middle of the
    // page is far wider than the gap between two words, so the band is cut there and a highlight
    // never runs across a column it was not made on.
    val bands = ArrayList<FloatArray>()
    for (line in lines) {
        val sorted = line.sortedBy { it[0] }
        val tall = (sorted.maxOf { it[3] } - sorted.minOf { it[1] }).coerceAtLeast(0.0005f)
        var from = 0
        for (index in 1..sorted.size) {
            val cut = index == sorted.size ||
                sorted[index][0] - sorted[index - 1][2] > tall * 2.2f
            if (!cut) continue
            val part = sorted.subList(from, index)
            val top = part.minOf { it[1] }
            val bottom = part.maxOf { it[3] }
            val air = (bottom - top) * 0.18f
            bands.add(
                floatArrayOf(
                    part.minOf { it[0] },
                    (top - air).coerceIn(0f, 1f),
                    part.maxOf { it[2] },
                    (bottom + air).coerceIn(0f, 1f),
                ),
            )
            from = index
        }
    }
    return bands
}

/**
 * The word under the finger. The page is taken line by line — the same lines the highlight is drawn
 * in — and the word is the one the finger is over, or the nearest one on that line. That way a drag
 * moves a word at a time and never jumps a passage at once.
 */
private fun indexAt(words: List<OcrText.Word>, point: Offset): Int? {
    if (words.isEmpty()) return null
    words.forEachIndexed { index, word ->
        if (point.x >= word.left && point.x <= word.right &&
            point.y >= word.top && point.y <= word.bottom
        ) {
            return index
        }
    }
    // The line the finger is nearest to: its own height decides, not the whole page.
    val lines = LinkedHashMap<Int, MutableList<Int>>()
    words.forEachIndexed { index, word ->
        val band = (word.top * 100f).toInt()
        val key = lines.keys.firstOrNull { existing ->
            val sample = words[lines.getValue(existing).first()]
            val middle = (sample.top + sample.bottom) / 2f
            abs(middle - ((word.top + word.bottom) / 2f)) < (sample.bottom - sample.top).coerceAtLeast(0.004f)
        } ?: band
        lines.getOrPut(key) { ArrayList() }.add(index)
    }
    var bestLine: List<Int>? = null
    var bestDistance = Float.MAX_VALUE
    for (line in lines.values) {
        val first = words[line.first()]
        val last = words[line.last()]
        val middle = (first.top + last.bottom) / 2f
        val distance = when {
            point.y < first.top -> first.top - point.y
            point.y > last.bottom -> point.y - last.bottom
            else -> 0f
        } + abs(middle - point.y) * 0.001f
        if (distance < bestDistance) {
            bestDistance = distance
            bestLine = line
        }
    }
    val line = bestLine ?: return null
    return line.minByOrNull { index ->
        val word = words[index]
        val inside = if (point.x >= word.left && point.x <= word.right) 0f else {
            minOf(abs(point.x - word.left), abs(point.x - word.right))
        }
        inside
    }
}

/** The words a stored mark covers, so a tap on a highlight opens the selection it was made on. */
fun rangeOfBoxes(words: List<OcrText.Word>, boxes: List<FloatArray>): Pair<Int, Int>? {
    if (words.isEmpty() || boxes.isEmpty()) return null
    // A stored mark keeps the boxes it was made on, and those boxes are what the reader saw. The
    // word is the one that shares the most area with the box, so a mark opens on its own words
    // whatever has been read since; the nearest word is only a fallback when nothing overlaps.
    val indices = boxes.mapNotNull { box ->
        var best = -1
        var bestArea = 0f
        words.forEachIndexed { index, word ->
            val width = minOf(box[2], word.right) - maxOf(box[0], word.left)
            val height = minOf(box[3], word.bottom) - maxOf(box[1], word.top)
            if (width > 0f && height > 0f) {
                val area = width * height
                if (area > bestArea) {
                    bestArea = area
                    best = index
                }
            }
        }
        if (best >= 0) best else indexAt(words, Offset((box[0] + box[2]) / 2f, (box[1] + box[3]) / 2f))
    }
    if (indices.isEmpty()) return null
    return indices.min() to indices.max()
}

private const val HIGHLIGHT_ALPHA = 0.34f

private val SELECTION = Color(0x553F6E9B)

/** The colour of the word a search led to: warm, and never mistaken for a highlight he made. */
private val FOUND = Color(0x66C08A2E)
private val HANDLE = Color(0xFF128C8C)
private val HANDLE_RING = Color(0xFFFFFFFF)

/** How near a finger must come to a handle to take hold of it, in dp. */
private const val HANDLE_REACH_DP = 24f

/** The size of a handle on the page, in dp. */
private const val KNOB_DP = 13f
