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
        return writesRightToLeft(box.text)
    }

    /**
     * The same question asked of words that stand on their own: the quote a mark keeps. A mark has
     * no box and no direction of its own, so its words are read the way the page would read them.
     */
    fun writesRightToLeft(text: String): Boolean {
        for (ch in text) {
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
     * The words' own left and right, from the bounds of the lines the page laid out: the union of
     * them, so a paragraph whose last line is short is touched where its longest line reaches and
     * no further. The lines carry their own alignment and direction, so nothing here has to guess
     * which side an Arabic line starts on.
     */
    fun wordsSpan(lefts: FloatArray, rights: FloatArray): FloatArray {
        var left = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        for (i in lefts.indices) {
            if (lefts[i] < left) left = lefts[i]
            if (i < rights.size && rights[i] > right) right = rights[i]
        }
        if (left > right) return floatArrayOf(0f, 0f)
        return floatArrayOf(left, right)
    }

    /**
     * The words' rectangle on the page: the box's own place, and the words' size inside its frame
     * as the page measured it — [words] is the left, the top, the width and the height as shares of
     * the page. The box is read now, not when it was measured, so a box that moves, is brought
     * closer or has its alignment changed carries its words with it and the rectangle never lags.
     */
    fun wordsRect(box: InkText, words: FloatArray): FloatArray {
        val left = box.x + words[0]
        val top = box.y + words[1]
        return floatArrayOf(left, top, left + words[2], top + words[3])
    }

    /**
     * The boxes of a selection as bands: one rectangle for each line of it, from its first letter to
     * its last, covering the space between the words — so a marked passage reads as one stroke of
     * light rather than a row of separate boxes. The band is lifted a little above the letters and
     * dropped a little below them, because the dots of the Arabic letters sit outside the box the
     * engine reports.
     *
     * It lives here, away from the screen, because the page and the written file both draw a mark
     * with it: what he sees on the page is what leaves in the PDF, so the two cannot drift apart.
     */
    fun lineBands(boxes: List<FloatArray>): List<FloatArray> {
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
            val inOrder = line.sortedBy { it[0] }
            val tall = (inOrder.maxOf { it[3] } - inOrder.minOf { it[1] }).coerceAtLeast(0.0005f)
            var from = 0
            for (index in 1..inOrder.size) {
                val cut = index == inOrder.size ||
                    inOrder[index][0] - inOrder[index - 1][2] > tall * 2.2f
                if (!cut) continue
                val part = inOrder.subList(from, index)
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
     * How strong a mark's wash is: the strength it carries itself when it has one, and the reader's
     * own setting when it does not. Both are on the same 0..255 scale, and the answer is 0..1.
     */
    fun washOf(markAlpha: Int, setting: Int): Float =
        (if (markAlpha in 1..255) markAlpha else setting).coerceIn(0, 255) / 255f

    /**
     * Whether a point of the page falls on the words of a box, within [slack] of their edge. A box
     * the page has not laid out yet has no measured words, and its frame is all there is to go by.
     */
    fun wordsHold(box: InkText, words: FloatArray?, px: Float, py: Float, slack: Float = 0.02f): Boolean {
        val r = if (words != null) wordsRect(box, words) else box.rect()
        return px >= r[0] - slack && px <= r[2] + slack && py >= r[1] - slack && py <= r[3] + slack
    }

    /** How big «علامة الملاحظة» is, as a share of the page's width, and the bounds it may take. */
    const val NOTE_TAG = 0.022f
    const val NOTE_TAG_MIN = 0.008f
    const val NOTE_TAG_MAX = 0.05f

    /**
     * «علامة الملاحظة»: the small square that says a marked passage carries words he wrote. It
     * stands at the end of the passage's last line, on the side the writing finishes at, so it
     * never sits on the words themselves: the left of an Arabic line, the right of a Latin one.
     * [band] is left, top, right and bottom as shares of the page, and the answer is the same kind
     * of rectangle, held inside the sheet on every side so a passage that reaches the margin keeps
     * its mark on the paper.
     */
    fun noteMarker(band: FloatArray, rightToLeft: Boolean, size: Float = NOTE_TAG): FloatArray {
        val s = size.coerceIn(NOTE_TAG_MIN, NOTE_TAG_MAX)
        // At the end the writing finishes at, and on the other side of the words when the sheet
        // leaves no room there: a passage that reaches the margin keeps its tag off the words, never
        // on them. Only a passage as wide as the sheet itself has nowhere else to stand.
        val before = band[0] - s
        val after = band[2]
        val x = if (rightToLeft) {
            if (before >= 0f) before else after
        } else {
            if (after + s <= 1f) after else before
        }
        val middle = (band[1] + band[3]) / 2f
        return floatArrayOf(
            x.coerceIn(0f, 1f - s),
            (middle - s / 2f).coerceIn(0f, 1f - s),
            s,
            s,
        )
    }
}
