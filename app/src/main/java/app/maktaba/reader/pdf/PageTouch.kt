package app.maktaba.reader.pdf

/**
 * Where a touch falls on the page, in the page's own fractions.
 *
 * [viewWidth] and [viewHeight] are the box that receives the touch. [pageWidth] and [pageHeight] are
 * the size the page is drawn at inside it, before [zoom]; [panX] and [panY] are where he has moved
 * it; [shiftY] is how far the page stands below the middle of that box, because the reader fits it
 * between the two strips and then draws it in the middle of what is left rather than of the screen.
 *
 * Null means the touch was not on the paper at all: more than [slack] outside it, in fractions of
 * the page. A touch inside that margin is pinned to the nearest edge, so a finger that runs a hair
 * over the edge still marks the edge instead of losing the stroke.
 */
fun pagePoint(
    atX: Float,
    atY: Float,
    viewWidth: Float,
    viewHeight: Float,
    pageWidth: Float,
    pageHeight: Float,
    zoom: Float,
    panX: Float,
    panY: Float,
    shiftY: Float = 0f,
    slack: Float = 0.02f,
): InkPoint? {
    if (pageWidth <= 0f || pageHeight <= 0f || zoom <= 0f) return null
    val localX = (atX - viewWidth / 2f + pageWidth * zoom / 2f - panX) / zoom
    val localY = (atY - viewHeight / 2f - shiftY + pageHeight * zoom / 2f - panY) / zoom
    val nx = localX / pageWidth
    val ny = localY / pageHeight
    if (nx < -slack || nx > 1f + slack || ny < -slack || ny > 1f + slack) return null
    return InkPoint(nx.coerceIn(0f, 1f), ny.coerceIn(0f, 1f))
}
