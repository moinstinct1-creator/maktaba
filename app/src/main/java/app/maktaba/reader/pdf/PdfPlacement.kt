package app.maktaba.reader.pdf

/**
 * Where a page of a document may be moved to, and what the lock holds. Every decision here is plain
 * arithmetic with no screen and no platform in it, so the rule can be run and checked on its own;
 * the reader only keeps the numbers and draws them.
 *
 * The lock is his, exactly as he wrote it: it holds the horizontal place the page is in at the
 * moment he takes hold of it, while vertical movement and turning carry on as they were, and it
 * lets go when he taps again or when the page is back at its own size.
 */
object PdfPlacement {

    /** How far a page may be brought closer. */
    const val MAX_ZOOM = 6f

    /** At or below this a page counts as being at its own size. */
    const val OWN_SIZE = 1.01f

    /**
     * The smallest the column may be brought: about a third of the page's own width. There the
     * shape of the text and the page breaks are still clear and the words are not, which is what a
     * column of many pages is for. Below it the pages are slivers and the scroll is long for
     * nothing, so it stops here rather than running down to nothing.
     */
    const val MIN_COLUMN = 0.35f

    /**
     * How far the page may be moved sideways before its own edge would leave the screen. In
     * «تمرير» the column is the thing that is wider, so its width is what counts.
     */
    fun roomX(scrolling: Boolean, zoom: Float, pageWidth: Float, viewWidth: Float): Float {
        val span = if (scrolling) viewWidth * zoom else pageWidth * zoom
        return ((span - viewWidth) / 2f).coerceAtLeast(0f)
    }

    /** The same up and down. A column is moved by its own scrolling, so it has no room of its own. */
    fun roomY(scrolling: Boolean, zoom: Float, pageHeight: Float, viewHeight: Float): Float =
        if (scrolling) 0f else ((pageHeight * zoom - viewHeight) / 2f).coerceAtLeast(0f)

    /**
     * Bringing the page closer or further, kept between [floor] and the furthest he may go. A page
     * on its own never goes below its own size, and the column stops at the screen's width.
     */
    fun zoomedTo(current: Float, factor: Float, floor: Float = 1f): Float {
        val next = current * factor
        return if (next <= floor) floor else next.coerceAtMost(MAX_ZOOM)
    }

    /**
     * Where the page stands sideways after a movement. Held by the lock, it is the very place it
     * was locked at — not a step from it, so nothing can drift or snap while he reads.
     */
    fun movedX(x: Float, dx: Float, room: Float, locked: Boolean, held: Float): Float =
        if (locked) held.coerceIn(-room, room) else (x + dx).coerceIn(-room, room)

    fun movedY(y: Float, dy: Float, room: Float): Float = (y + dy).coerceIn(-room, room)

    /** Whether the page is closer than its own size, which is when the lock is offered to him. */
    fun holds(zoom: Float): Boolean = zoom > OWN_SIZE

    /** Not yet far enough to say which way the finger is going. */
    const val NOT_YET = 0
    /** Sideways: the way the lock holds, and the way a page turns. */
    const val SIDEWAYS = 1
    /** Up and down: the way a column of pages is read. */
    const val UP_AND_DOWN = 2

    /** Which way a finger is going, once it has gone far enough for the answer to be sure. */
    fun direction(dx: Float, dy: Float, slop: Float): Int = when {
        kotlin.math.abs(dx) < slop && kotlin.math.abs(dy) < slop -> NOT_YET
        kotlin.math.abs(dx) > kotlin.math.abs(dy) -> SIDEWAYS
        else -> UP_AND_DOWN
    }

    /**
     * Whether a finger going this way is the page's to follow. Sideways always is. Up and down is
     * the page's only where the page is its own thing; in «تمرير» the column scrolls itself, and
     * taking that movement here would freeze the column the moment the page was brought closer.
     */
    fun movesPage(scrolling: Boolean, way: Int): Boolean = when (way) {
        SIDEWAYS -> true
        UP_AND_DOWN -> !scrolling
        else -> false
    }
}
