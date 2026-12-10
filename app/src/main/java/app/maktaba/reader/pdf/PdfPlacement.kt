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

    /** Bringing the page closer or further, kept between its own size and the furthest he may go. */
    fun zoomedTo(current: Float, factor: Float): Float {
        val next = current * factor
        return if (next <= OWN_SIZE) 1f else next.coerceAtMost(MAX_ZOOM)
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
}
