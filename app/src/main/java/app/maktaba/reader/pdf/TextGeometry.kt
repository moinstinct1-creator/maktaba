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
}
