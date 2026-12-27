package app.maktaba.reader.pdf

import kotlin.math.min

/**
 * The page's own size on the screen, kept away from the screen so it can be read and tested on its
 * own: the room the two strips leave, and the smallest the page may be fitted to.
 */
object PageFit {

    /** The share of the room the page never shrinks below, however much the strips take. */
    const val FLOOR_SHARE = 0.45f

    /** The widest the page may be, as a share of the screen, so its edge never sits on the edge. */
    const val WIDEST_SHARE = 0.99f

    /**
     * The page's width and height: as tall as the room between the two strips allows, never wider
     * than the screen, and keeping the document's own proportions. [chromeTop] and [chromeBottom]
     * are the room the strips take, and [viewHeight] is what the page has to stand in — with the
     * keyboard already taken out of it. The page keeps [FLOOR_SHARE] of that height at least, so a
     * keyboard that leaves little room still leaves a page to write in.
     */
    fun fitted(
        pageAspect: Float,
        viewWidth: Int,
        viewHeight: Int,
        chromeTop: Float,
        chromeBottom: Float,
    ): FloatArray {
        if (pageAspect <= 0f || viewWidth == 0 || viewHeight == 0) return floatArrayOf(0f, 0f)
        val usable = (viewHeight - chromeTop - chromeBottom)
            .coerceAtLeast(viewHeight * FLOOR_SHARE)
        val wide = min(viewWidth * WIDEST_SHARE, usable * pageAspect)
        return floatArrayOf(wide, wide / pageAspect)
    }
}
