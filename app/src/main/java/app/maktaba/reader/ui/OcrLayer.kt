package app.maktaba.reader.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import app.maktaba.reader.data.OcrText
import app.maktaba.reader.data.PdfMarks
import kotlin.math.abs

/**
 * The layer that makes a read page behave like a page of an EPUB: the recognised words carry their
 * boxes, a long press and a drag over them selects, and what he has already marked is drawn where
 * it lies. It sits over the page picture and under his finger, in the page's own coordinates, so it
 * follows the zoom and the pan without any arithmetic of its own.
 */
@Composable
fun OcrOverlay(
    words: List<OcrText.Word>?,
    marks: List<PdfMarks.Mark>,
    selected: Pair<Int, Int>?,
    enabled: Boolean,
    fitted: Offset,
    zoom: Float,
    pan: Offset,
    onPick: (Pair<Int, Int>?) -> Unit,
) {
    if (words == null && marks.isEmpty()) return
    val density = LocalDensity.current
    var anchor by remember { mutableStateOf<Int?>(null) }

    Box(
        Modifier
            .size(with(density) { fitted.x.toDp() }, with(density) { fitted.y.toDp() })
            .graphicsLayer(
                scaleX = zoom,
                scaleY = zoom,
                translationX = pan.x,
                translationY = pan.y,
                transformOrigin = TransformOrigin(0.5f, 0.5f),
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            for (mark in marks) {
                for (box in mark.boxes) {
                    drawRect(
                        color = Color(mark.colour),
                        topLeft = Offset(box[0] * size.width, box[1] * size.height),
                        size = androidx.compose.ui.geometry.Size(
                            (box[2] - box[0]) * size.width,
                            (box[3] - box[1]) * size.height,
                        ),
                    )
                }
            }
            if (selected != null && words != null) {
                val from = selected.first.coerceIn(0, words.lastIndex)
                val to = selected.second.coerceIn(0, words.lastIndex)
                for (index in from..to) {
                    val word = words[index]
                    drawRect(
                        color = SELECTION,
                        topLeft = Offset(word.left * size.width, word.top * size.height),
                        size = androidx.compose.ui.geometry.Size(
                            (word.right - word.left) * size.width,
                            (word.bottom - word.top) * size.height,
                        ),
                    )
                }
            }
        }

        if (words != null && enabled) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(words) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { at ->
                                anchor = indexAt(words, at.x / size.width, at.y / size.height)
                                onPick(anchor?.let { it to it })
                            },
                            onDrag = { change, _ ->
                                val index = indexAt(
                                    words,
                                    change.position.x / size.width,
                                    change.position.y / size.height,
                                )
                                val start = anchor
                                if (start != null && index != null) {
                                    onPick(minOf(start, index) to maxOf(start, index))
                                }
                            },
                            onDragEnd = { anchor = null },
                            onDragCancel = { anchor = null },
                        )
                    },
            )
        }
    }
}

/** The word under the finger, or the nearest one on the same line when it falls between two. */
private fun indexAt(words: List<OcrText.Word>, x: Float, y: Float): Int? {
    if (x < 0f || x > 1f || y < 0f || y > 1f) return null
    words.forEachIndexed { index, word ->
        if (x >= word.left && x <= word.right && y >= word.top && y <= word.bottom) return index
    }
    var best: Int? = null
    var bestDistance = Float.MAX_VALUE
    words.forEachIndexed { index, word ->
        val middle = (word.top + word.bottom) / 2f
        if (y >= word.top - 0.01f && y <= word.bottom + 0.01f) {
            val distance = abs(x - ((word.left + word.right) / 2f))
            if (distance < bestDistance) {
                bestDistance = distance
                best = index
            }
        } else if (abs(middle - y) < bestDistance) {
            bestDistance = abs(middle - y)
            best = index
        }
    }
    return best
}

private val SELECTION = Color(0x553F6E9B)
