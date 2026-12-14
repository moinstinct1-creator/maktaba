package app.maktaba.reader.pdf

/**
 * Which box a point of the page falls on: the last one laid, because that is the one drawn on top.
 *
 * The bounds that count are the ones a box is drawn with, not the lines it stores: words that wrap,
 * a line spacing above 1, or a face with its own leading all make the drawn box taller than the
 * count of stored lines suggests. A tap in the lower half of such a box is a tap on the box, not on
 * the empty page under it — which is why the measured size is handed in, and why the count is only
 * the fallback for a box that has not been drawn yet.
 *
 * [drawn] maps a box id to its measured bounds as fractions of the page: x, y, width, height.
 */
fun boxAt(
    boxes: List<InkText>,
    drawn: Map<Long, FloatArray>,
    px: Float,
    py: Float,
    slack: Float = 0.008f,
): InkText? = boxes.lastOrNull { box ->
    val rect = drawn[box.id]
    if (rect != null) {
        px >= rect[0] - slack && px <= rect[0] + rect[2] + slack &&
            py >= rect[1] - slack && py <= rect[1] + rect[3] + slack
    } else {
        box.holds(px, py, slack)
    }
}
