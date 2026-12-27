package app.maktaba.reader.pdf

/**
 * The arithmetic of a box of words, kept away from the screen so it can be read and tested on its
 * own: where a new box may stand, what a pulled corner makes of it, and which boxes are worth
 * keeping.
 */
object TextGeometry {

    /** The narrowest a box may be, and the shortest, as shares of the page. */
    const val MIN_WIDE = 0.12f
    const val MIN_HIGH = 0.02f

    /** The width a new box opens at, as a share of the page. */
    const val OPEN_WIDE = 0.86f

    /**
     * Where a new box stands when he taps at [px], [py]: inside the sheet on every side, with its
     * own width taken into account, so a box placed at the edge does not run off the paper.
     */
    fun placement(px: Float, py: Float, wide: Float = OPEN_WIDE): FloatArray {
        val w = wide.coerceIn(MIN_WIDE, 1f)
        return floatArrayOf(
            px.coerceIn(0f, 1f - w),
            py.coerceIn(0f, 1f - MIN_HIGH),
            w,
        )
    }

    /**
     * The box after a corner is pulled. [start] is x, y, wide, high as they were when the finger
     * took hold, and [dx], [dy] are the whole travel since, so a fast pull never counts from a
     * value that has already moved. [sx] and [sy] say which corner: -1 the left or the top, 1 the
     * right or the bottom, 0 an edge that does not move on that axis.
     */
    fun pulledCorner(
        sx: Float,
        sy: Float,
        start: FloatArray,
        dx: Float,
        dy: Float,
    ): FloatArray {
        var x = start[0]
        var y = start[1]
        var wide = start[2].coerceIn(MIN_WIDE, 1f)
        var high = start[3].coerceAtLeast(MIN_HIGH)
        if (sx < 0f) {
            x += dx
            wide -= dx
        } else if (sx > 0f) {
            wide += dx
        }
        if (sy < 0f) {
            y += dy
            high -= dy
        } else if (sy > 0f) {
            high += dy
        }
        if (wide < MIN_WIDE) {
            x -= MIN_WIDE - wide
            wide = MIN_WIDE
        }
        if (high < MIN_HIGH) {
            y -= MIN_HIGH - high
            high = MIN_HIGH
        }
        // The paper is the bound on every side: a corner pulled past the sheet stops there instead
        // of carrying the box off it.
        x = x.coerceIn(0f, 1f - MIN_WIDE)
        y = y.coerceIn(0f, 1f - MIN_HIGH)
        wide = wide.coerceIn(MIN_WIDE, 1f - x)
        high = high.coerceIn(MIN_HIGH, 1f - y)
        return floatArrayOf(x, y, wide, high)
    }

    /** Whether a box holds no words at all: such a box is nothing on the page and is not kept. */
    fun isEmpty(box: InkText): Boolean = box.text.isBlank()

    /** The same layers with the boxes that hold no words taken out, on every page. */
    fun withoutEmpty(layers: List<InkLayer>): List<InkLayer> =
        layers.map { layer ->
            val kept = layer.texts.filterNot { isEmpty(it) }
            if (kept.size == layer.texts.size) layer else layer.copy(texts = kept)
        }

    /** Whether a page has a box with no words on it. */
    fun hasEmpty(layers: List<InkLayer>): Boolean = layers.any { layer -> layer.texts.any { isEmpty(it) } }

    /** The page's padding round the words in a box, as the screen draws it: 3dp across, 2dp down. */
    const val PAD_X_DP = 3f
    const val PAD_Y_DP = 2f

    /**
     * Whether the words read right to left: the direction he set, or, when they follow the writing
     * on the page, the first letter that has a direction of its own. The page and the file have to
     * agree on this, or the words stand in the file differently from the page he sees.
     */
    fun writesRightToLeft(box: InkText): Boolean {
        if (box.direction == 1) return false
        for (ch in box.text) {
            when {
                ch in '\u0590'..'\u08FF' -> return true
                ch in '\uFB1D'..'\uFDFF' || ch in '\uFE70'..'\uFEFF' -> return true
                ch in 'A'..'Z' || ch in 'a'..'z' -> return false
                ch in '\u00C0'..'\u024F' -> return false
            }
        }
        // Nothing in the words carries a direction of its own: the app writes Arabic.
        return true
    }

    /**
     * Which side of its frame the words stand on: 0 at the page's left, 1 centred, 2 at its right.
     * The frame is his to set; the words inside it are what a finger means to touch.
     */
    fun wordsSide(box: InkText): Int {
        val rtl = writesRightToLeft(box)
        return when (box.align) {
            1 -> 1
            2 -> if (rtl) 0 else 2
            else -> if (rtl) 2 else 0
        }
    }

    /**
     * The rectangle the words themselves fill, from the size the page laid them out at. [wide] and
     * [high] are that size as shares of the page, and [padX], [padY] the padding the page puts
     * round them. The frame is not the touch: the empty part of a wide box is the page, and a tap
     * there belongs to the page, not to the words.
     */
    fun wordsRect(box: InkText, wide: Float, high: Float, padX: Float, padY: Float): FloatArray {
        val frameWide = box.wide.coerceIn(MIN_WIDE, 1f)
        val w = wide.coerceIn(0f, (frameWide - 2f * padX).coerceAtLeast(0f))
        val left = when (wordsSide(box)) {
            1 -> box.x + (frameWide - w) / 2f
            2 -> box.x + frameWide - padX - w
            else -> box.x + padX
        }
        val top = box.y + padY
        return floatArrayOf(left, top, left + w, top + high)
    }

    /**
     * Whether a point of the page falls on the words of a box, within [slack] of their edge. A box
     * the page has not laid out yet has no measured words, and its frame is all there is to go by.
     */
    fun wordsHold(box: InkText, words: FloatArray?, px: Float, py: Float, slack: Float = 0.02f): Boolean {
        val r = words ?: return box.holds(px, py, slack)
        return px >= r[0] - slack && px <= r[2] + slack && py >= r[1] - slack && py <= r[3] + slack
    }
}
