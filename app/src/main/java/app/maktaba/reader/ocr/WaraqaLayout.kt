package app.maktaba.reader.ocr

/**
 * Where a page's lines are and in what order they are read, and where the words inside one line
 * sit — the arithmetic the reader stands on, kept apart from the engine so it can be checked
 * without a phone and without a model.
 *
 * Two things are decided here. First, reading order: a page of a printed book is not read top to
 * bottom but column by column — right column first in Arabic — with a heading that runs across the
 * whole page breaking it into bands. Second, word boxes: the recogniser hands back a line of text
 * and the column each character came from, and a word's box is built from those columns and from
 * the ink inside them, so a word can be picked, looked up and marked like a word of an EPUB.
 */
object WaraqaLayout {

    /** A rectangle on the page, in the page's own pixels. */
    data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width: Float get() = (right - left).coerceAtLeast(0f)
        val height: Float get() = (bottom - top).coerceAtLeast(0f)
        val middleX: Float get() = (left + right) / 2f
        val middleY: Float get() = (top + bottom) / 2f
    }

    /** One recognised word: its text, and its box as fractions of the page. */
    data class Word(
        val text: String,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    )

    /**
     * The lines of a page in the order they are read.
     *
     * The page is first asked whether it has two columns: the gap between them is the one place
     * down the middle that the lines do not reach, so a page whose lines all cross the middle is
     * one column and is read straight down. On a two-column page the columns are read one after the
     * other, the right one first, because that is how an Arabic page is laid out; a heading that
     * runs across both columns belongs to neither, and it closes one band and opens the next, so the
     * text under it is never read before it.
     */
    fun readingOrder(boxes: List<Box>, pageWidth: Float): List<Box> {
        if (boxes.isEmpty()) return emptyList()
        // A heading that runs the whole page cannot fill the gap it crosses, so it is left out of
        // the question of whether there is a gap at all.
        val narrow = boxes.filter { it.width < 0.92f * pageWidth }
        val gap = gutter(narrow, pageWidth)
        // Two columns of prose, and two columns of verse, look alike and are read differently: a
        // poem is a row of half-verses and is read across the page, a page of prose is read down one
        // column and then the other. What tells them apart is the line's own length — a verse stops
        // well short of its column, a line of prose runs to the end of it.
        if (gap != null && !isVerse(boxes, gap, pageWidth)) return columns(boxes, gap)
        return rows(boxes)
    }

    /** A page read as rows: each row right to left, rows from the top down. */
    fun rows(boxes: List<Box>): List<Box> {
        if (boxes.isEmpty()) return emptyList()
        val height = median(boxes.map { it.height }).coerceAtLeast(1f)
        val sorted = boxes.sortedBy { it.middleY }
        val out = ArrayList<Box>(boxes.size)
        var row = ArrayList<Box>()
        var middle = 0f
        fun flush() {
            if (row.isNotEmpty()) out += row.sortedBy { -it.left }
            row = ArrayList()
        }
        for (box in sorted) {
            if (row.isNotEmpty() && box.middleY - middle > height * 0.6f) flush()
            row.add(box)
            middle = if (row.size == 1) box.middleY else (middle * (row.size - 1) + box.middleY) / row.size
        }
        flush()
        return out
    }

    /** Whether the two columns hold half-verses that pair across the page rather than prose. */
    fun isVerse(boxes: List<Box>, gap: Float, pageWidth: Float): Boolean {
        val right = boxes.filter { it.middleX >= gap && it.width < 0.92f * pageWidth }
        val left = boxes.filter { it.middleX < gap && it.width < 0.92f * pageWidth }
        if (right.size < 4 || left.size < 4) return false
        val height = median(boxes.map { it.height }).coerceAtLeast(1f)
        // A column is as wide as its own lines reach, not as wide as the page allows: a page's
        // margin is not part of the column, and counting it would make prose look like verse.
        val rightExtent = (right.maxOf { it.right } - gap).coerceAtLeast(1f)
        val leftExtent = (gap - left.minOf { it.left }).coerceAtLeast(1f)
        val rightFill = median(right.map { it.width }) / rightExtent
        val leftFill = median(left.map { it.width }) / leftExtent
        // A line of prose fills its column; a half-verse stops short of it, and its partner is on
        // the other side of the page at the same height.
        if (rightFill > 0.86f || leftFill > 0.86f) return false
        val paired = left.count { line -> right.any { Math.abs(it.middleY - line.middleY) < height * 0.6f } }
        return paired * 10 >= left.size * 6
    }

    /** A page read as columns: the right column down, then the left, with headings holding bands. */
    private fun columns(boxes: List<Box>, gap: Float): List<Box> {
        val out = ArrayList<Box>(boxes.size)
        var top = 0f
        val heads = boxes.filter { it.left < gap && it.right > gap }.sortedBy { it.top }
        for (head in heads + listOf(null)) {
            val bottom = head?.top ?: Float.MAX_VALUE
            val inside = boxes.filter {
                it !== head && it.middleY >= top && it.middleY < bottom &&
                    !(it.left < gap && it.right > gap)
            }
            out += inside.filter { it.middleX >= gap }.sortedBy { it.top }
            out += inside.filter { it.middleX < gap }.sortedBy { it.top }
            if (head != null) {
                out.add(head)
                top = head.bottom
            }
        }
        return out
    }

    /**
     * The middle of the empty band that runs down the page between two columns, or null when the
     * page is one column. A few lines may still reach into the gap — a page number, a marginal note
     * — and the gap stays a gap; but the lines of one column, which run through the middle, close it.
     */
    fun gutter(boxes: List<Box>, pageWidth: Float): Float? {
        if (boxes.size < 6) return null
        val wide = pageWidth.toInt().coerceAtLeast(1)
        val cover = IntArray(wide + 1)
        for (box in boxes) {
            val from = box.left.toInt().coerceIn(0, wide)
            val to = box.right.toInt().coerceIn(0, wide)
            for (x in from until to) cover[x]++
        }
        // Two lines out of twenty may cross the gap without it being one column.
        val allowed = (0.15f * boxes.size).toInt().coerceAtLeast(1)
        var best = 0
        var run = 0
        var middle: Int? = null
        for (x in (0.30f * pageWidth).toInt().coerceAtLeast(0) until (0.70f * pageWidth).toInt().coerceAtMost(wide)) {
            run = if (cover[x] <= allowed) run + 1 else 0
            if (run > best) {
                best = run
                middle = x - run / 2
            }
        }
        val found = middle ?: return null
        val needed = maxOf(8, (0.02f * pageWidth).toInt())
        return if (best < needed) null else found.toFloat()
    }

    /**
     * The words of one line, each with the box it sits in, as fractions of the page.
     *
     * The recogniser walks the line in steps of four columns and reports one step for every letter
     * it keeps, so a word's columns are known exactly: the step of its first letter to the step of
     * its last. The height comes from the ink itself — the letters' own rows inside those columns,
     * diacritics above them included — which keeps a word's box on the word rather than on the line
     * it happens to share. Words are handed over in reading order: the rightmost first on a line
     * that is read right to left, and each word's own letters in reading order too.
     *
     * [crop] is the line's picture as it was given to the engine, one byte of grey per pixel, so the
     * ink rows are read from the same pixels the recogniser saw.
     */
    fun wordsOf(
        visual: String,
        steps: IntArray,
        scaledWidth: Int,
        crop: ByteArray,
        cropWidth: Int,
        cropHeight: Int,
        span: Box,
        pageWidth: Int,
        pageHeight: Int,
        rightToLeft: Boolean,
        ink: Int = 0,
    ): List<Word> {
        if (visual.isEmpty() || scaledWidth <= 0 || cropWidth <= 0 || cropHeight <= 0) return emptyList()
        val groups = ArrayList<IntArray>() // positions in `visual` of the characters of one word
        var current = IntArray(8)
        var size = 0
        for (index in visual.indices) {
            if (visual[index] == ' ') {
                if (size > 0) {
                    groups.add(current.copyOf(size))
                    size = 0
                }
            } else {
                if (size == current.size) current = current.copyOf(size * 2)
                current[size++] = index
            }
        }
        if (size > 0) groups.add(current.copyOf(size))
        if (groups.isEmpty()) return emptyList()
        val ordered = if (rightToLeft) groups.reversed() else groups
        // Where this line's ink starts: the paper's own level, less a margin, so a faint scan and a
        // dark one are both read for their letters rather than against a number chosen for one.
        val level = ink.takeIf { it > 0 } ?: paperLevel(crop)
        val words = ArrayList<Word>(ordered.size)
        val wide = span.width.coerceAtLeast(1f)
        for (group in ordered) {
            var firstStep = Int.MAX_VALUE
            var lastStep = Int.MIN_VALUE
            for (index in group) {
                val step = steps.getOrElse(index) { 0 }
                if (step < firstStep) firstStep = step
                if (step > lastStep) lastStep = step
            }
            if (firstStep == Int.MAX_VALUE) continue
            // A step covers four columns of the scaled line, and the scaled line covers the crop.
            val fromColumn = (firstStep * STEP_COLUMNS).toFloat() / scaledWidth
            val toColumn = ((lastStep + 1) * STEP_COLUMNS).toFloat() / scaledWidth
            val left = span.left + fromColumn.coerceIn(0f, 1f) * wide
            val right = span.left + toColumn.coerceIn(0f, 1f) * wide
            val inkFrom = (fromColumn * cropWidth).toInt().coerceIn(0, cropWidth - 1)
            val inkTo = (toColumn * cropWidth).toInt().coerceIn(inkFrom + 1, cropWidth)
            var top = -1
            var bottom = -1
            for (row in 0 until cropHeight) {
                var marked = false
                val base = row * cropWidth
                for (column in inkFrom until inkTo) {
                    if ((crop[base + column].toInt() and 0xFF) < level) {
                        marked = true
                        break
                    }
                }
                if (marked) {
                    if (top < 0) top = row
                    bottom = row
                }
            }
            if (top < 0) {
                top = 0
                bottom = cropHeight - 1
            }
            val text = WaraqaBidi.logicalFromVisual(
                buildString { for (index in group) append(visual[index]) },
            )
            if (text.isBlank()) continue
            words.add(
                Word(
                    text = text,
                    left = (left / pageWidth).coerceIn(0f, 1f),
                    top = ((span.top + top) / pageHeight).coerceIn(0f, 1f),
                    right = (right / pageWidth).coerceIn(0f, 1f),
                    bottom = ((span.top + bottom + 1) / pageHeight).coerceIn(0f, 1f),
                ),
            )
        }
        return words
    }

    /**
     * The brightness below which a pixel of this line is ink: the paper's own level, less a margin,
     * read from a sample of the line so a faint page and a dark one both give their letters.
     */
    fun paperLevel(crop: ByteArray): Int {
        if (crop.isEmpty()) return 160
        val step = (crop.size / 512).coerceAtLeast(1)
        val sample = IntArray(crop.size / step + 1)
        var count = 0
        var index = 0
        while (index < crop.size) {
            sample[count++] = crop[index].toInt() and 0xFF
            index += step
        }
        val sorted = sample.copyOf(count).also { it.sort() }
        if (count == 0) return 160
        val paper = sorted[(count * 0.75f).toInt().coerceIn(0, count - 1)]
        return (paper - 45).coerceIn(40, 235)
    }

    /** The middle value of a set of measurements, which is what a page's own line height is. */
    fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 1f
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[middle - 1] + sorted[middle]) / 2f else sorted[middle]
    }

    /** Columns of the scaled line one recognition step stands for. */
    const val STEP_COLUMNS = 4
}
