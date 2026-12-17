package app.maktaba.reader.pdf

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput

/**
 * A page under the finger: which page it is, where its paper stands on the screen, and the point on
 * it as fractions of its width and height.
 */
data class NoteSpot(val page: Int, val area: Rect, val x: Float, val y: Float)

/**
 * The point on the paper under the finger, or null when the finger is off every page. [pages] is
 * what is on the screen right now — one sheet in «صفحات», every sheet the column has drawn in
 * «تمرير» — so the page a note belongs to is the page he actually drew on, not the page the reader
 * happens to be standing at.
 */
fun noteSpotAt(pages: List<Pair<Int, Rect>>, at: Offset): NoteSpot? =
    pages.firstOrNull { (_, area) -> area.width > 0f && area.height > 0f && area.contains(at) }
        ?.let { (page, area) ->
            NoteSpot(
                page = page,
                area = area,
                x = ((at.x - area.left) / area.width).coerceIn(0f, 1f),
                y = ((at.y - area.top) / area.height).coerceIn(0f, 1f),
            )
        }

/**
 * The box from where the drag began to where the finger is now, held to the page it began on: a
 * finger that runs off the paper stops at its edge instead of dragging the box into the margin.
 */
fun noteBoxOn(spot: NoteSpot, at: Offset): FloatArray {
    val x = ((at.x - spot.area.left) / spot.area.width).coerceIn(0f, 1f)
    val y = ((at.y - spot.area.top) / spot.area.height).coerceIn(0f, 1f)
    return floatArrayOf(minOf(spot.x, x), minOf(spot.y, y), maxOf(spot.x, x), maxOf(spot.y, y))
}

/**
 * The layer a note is drawn on. It is put over the page while he has asked for a note, and while it
 * is there it takes the drag before the page's own moving, turning and scrolling — the page keeps
 * its gestures only when this layer is not standing over it.
 *
 * It says what is happening as it happens: [onStart] which page the box belongs to, [onBox] the box
 * as it grows (so the rectangle is drawn under his finger, not only when he lifts), [onDrawn] when
 * he lifts with a box big enough to hold a note, [onTooSmall] when he lifts with one that is not,
 * and [onNowhere] when the drag began off the paper.
 */
@Composable
fun NoteDragLayer(
    armed: Boolean,
    least: Float,
    pageAt: (Offset) -> NoteSpot?,
    onStart: (NoteSpot) -> Unit,
    onBox: (FloatArray?) -> Unit,
    onDrawn: (NoteSpot, FloatArray) -> Unit,
    onTooSmall: () -> Unit,
    onNowhere: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!armed) return
    Box(
        modifier
            .fillMaxSize()
            .pointerInput(armed) {
                var spot: NoteSpot? = null
                var box: FloatArray? = null

                // What he drew, taken once: a second finger on the glass must not throw the box
                // away, so the cancel path takes it exactly as the lift does.
                fun take() {
                    val heldSpot = spot
                    val heldBox = box
                    spot = null
                    box = null
                    onBox(null)
                    if (heldSpot == null || heldBox == null) return
                    if (heldBox[2] - heldBox[0] > least && heldBox[3] - heldBox[1] > least) {
                        onDrawn(heldSpot, heldBox)
                    } else {
                        onTooSmall()
                    }
                }

                detectDragGestures(
                    onDragStart = { at ->
                        val found = pageAt(at)
                        spot = found
                        box = found?.let { floatArrayOf(it.x, it.y, it.x, it.y) }
                        if (found == null) {
                            onBox(null)
                            onNowhere()
                        } else {
                            onStart(found)
                            onBox(box)
                        }
                    },
                    onDrag = { change, _ ->
                        // Taken here, before the page sees it: the page's own pan and turn read the
                        // same finger, and a box that moved the page under itself would never close.
                        change.consume()
                        val began = spot ?: return@detectDragGestures
                        box = noteBoxOn(began, change.position)
                        onBox(box)
                    },
                    onDragEnd = { take() },
                    onDragCancel = { take() },
                )
            },
    )
}
