// Where a finger lands on the page, written down as cases and run: the middle, both page edges,
// the page brought closer, the page moved sideways, and the touch that misses the paper.
import app.maktaba.reader.pdf.pagePoint

fun main() {
    var failed = 0
    fun check(name: String, ok: Boolean) {
        println((if (ok) "ok   " else "FAIL ") + name)
        if (!ok) failed++
    }

    // A page 400 wide and 600 tall, standing in the middle of a 1000 x 800 view.
    val vw = 1000f
    val vh = 800f
    val pw = 400f
    val ph = 600f
    val left = (vw - pw) / 2f
    val top = (vh - ph) / 2f

    fun at(x: Float, y: Float, zoom: Float = 1f, panX: Float = 0f, panY: Float = 0f) =
        pagePoint(x, y, vw, vh, pw, ph, zoom, panX, panY)

    check("the middle of the screen is the middle of the page", at(500f, 400f)?.let {
        kotlin.math.abs(it.x - 0.5f) < 0.001f && kotlin.math.abs(it.y - 0.5f) < 0.001f
    } == true)
    check("the top edge of the paper is the top of the page", at(left + 200f, top)?.let {
        kotlin.math.abs(it.y) < 0.001f
    } == true)
    check("the bottom edge of the paper is the bottom of the page", at(left + 200f, top + ph)?.let {
        kotlin.math.abs(it.y - 1f) < 0.001f
    } == true)
    check("the left edge of the paper is the left of the page", at(left, top + 300f)?.let {
        kotlin.math.abs(it.x) < 0.001f
    } == true)
    check("the right edge of the paper is the right of the page", at(left + pw, top + 300f)?.let {
        kotlin.math.abs(it.x - 1f) < 0.001f
    } == true)
    check("a touch well off the paper is not on the page", at(50f, 400f) == null)
    check("a touch a hair over the bottom edge still marks the bottom", at(left + 200f, top + ph + 4f)?.let {
        kotlin.math.abs(it.y - 1f) < 0.001f
    } == true)

    // Brought closer, the page is drawn at twice the size about the middle: a point a quarter of
    // the way down the paper is now a quarter of the way down twice the height, measured from the
    // middle of the screen.
    val zoom = 2f
    val quarterY = top + ph * 0.25f
    val zoomedY = vh / 2f - (ph * zoom) / 2f + (ph * zoom) * 0.25f
    check("at double size the same point of the paper is still that point", at(vw / 2f, zoomedY, zoom)?.let {
        kotlin.math.abs(it.y - 0.25f) < 0.001f && kotlin.math.abs(it.x - 0.5f) < 0.001f
    } == true)

    // Moved sideways by a tenth of the view: the paper slid right, so the same screen point is now
    // that much further back along it.
    check("moving the page sideways moves what the finger is over", at(vw / 2f, vh / 2f, 1f, panX = 40f)?.let {
        kotlin.math.abs(it.x - (0.5f - 40f / pw)) < 0.001f
    } == true)

    // The old mapping's own margin: a finger just past the bottom of the paper is pinned to the
    // edge, which is what makes a band appear above the finger at the end of a page.
    val justPast = at(left + 200f, top + ph + 10f)
    check("a finger 10px past the bottom edge is pinned to the bottom edge", justPast?.y == 1f)
    check(
        "and that pin is what puts the band above the finger",
        justPast != null && justPast.y < (top + ph + 10f - top) / ph,
    )

    // The page is drawn in the band between the two strips, not in the middle of the screen. With
    // the strips uneven — a tall card at the bottom in landscape — the page stands below the middle,
    // and the mapping has to be told by how much.
    val smallPage = 300f
    val shift = 100f
    val drawnTop = (vh - smallPage) / 2f + shift
    val drawnBottom = drawnTop + smallPage
    fun shifted(x: Float, y: Float) =
        pagePoint(x, y, vw, vh, pw, smallPage, 1f, 0f, 0f, shift)

    check(
        "the bottom edge of a page drawn below the middle is the bottom of the page",
        shifted(vw / 2f, drawnBottom)?.let { kotlin.math.abs(it.y - 1f) < 0.001f } == true,
    )
    check(
        "and its top edge is the top of the page",
        shifted(vw / 2f, drawnTop)?.let { kotlin.math.abs(it.y) < 0.001f } == true,
    )
    check(
        "without the shift the same touch is off the paper altogether",
        pagePoint(vw / 2f, drawnBottom, vw, vh, pw, smallPage, 1f, 0f, 0f, 0f) == null,
    )
    check(
        "and half way down the drawn page is half way down the paper",
        shifted(vw / 2f, drawnTop + smallPage / 2f)?.let { kotlin.math.abs(it.y - 0.5f) < 0.001f } == true,
    )

    // In the column a page is drawn at its own size and the touch is measured against that same
    // size, so the mapping there is the identity: what he touches is where the mark goes, at any
    // point of the paper. This is what the ink canvas must be given — the paper's own bounds.
    var worstColumn = 0f
    for (i in 0..10) {
        for (j in 0..10) {
            val fx = i / 10f
            val fy = j / 10f
            val got = pagePoint(fx * pw, fy * ph, pw, ph, pw, ph, 1f, 0f, 0f, 0f)
            if (got == null) {
                worstColumn = 1f
            } else {
                worstColumn = maxOf(worstColumn, kotlin.math.abs(got.x - fx), kotlin.math.abs(got.y - fy))
            }
        }
    }
    check("in the column a touch lands where it is drawn, over the whole paper", worstColumn < 0.0001f)

    println(if (failed == 0) "all cases passed" else "$failed case(s) failed")
    if (failed != 0) kotlin.system.exitProcess(1)
}
