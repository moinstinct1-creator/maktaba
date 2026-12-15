// The lock and the finger, written down as cases and run: what he described on his phone.
import app.maktaba.reader.pdf.PdfPlacement
import kotlin.math.abs

class Surface(
    val scrolling: Boolean,
    pageW: Float = 1000f,
    pageH: Float = 1400f,
    viewW: Float = 1080f,
    viewH: Float = 2000f,
) {
    var zoom = 1f
    var panX = 0f
    var panY = 0f
    var lock = false
    var held = 0f
    var columnScrolled = 0f
    var travelledX = 0f
    var travelledY = 0f
    val slop = 24f
    val pw = pageW
    val ph = pageH
    val vw = viewW
    val vh = viewH

    fun roomX(at: Float) = PdfPlacement.roomX(scrolling, at, pw, vw)
    fun roomY(at: Float) = PdfPlacement.roomY(scrolling, at, ph, vh)

    fun bring(factor: Float) {
        val floor = if (scrolling) PdfPlacement.MIN_COLUMN else 1f
        val target = PdfPlacement.zoomedTo(zoom, factor, floor)
        if (!scrolling && target <= PdfPlacement.OWN_SIZE) {
            zoom = 1f; lock = false; held = 0f; panX = 0f; panY = 0f; return
        }
        if (scrolling && target <= PdfPlacement.OWN_SIZE && lock) { lock = false; held = 0f }
        zoom = target
        val room = roomX(target)
        if (lock) held = held.coerceIn(-room, room)
        panX = PdfPlacement.movedX(panX, 0f, room, lock, held)
        panY = PdfPlacement.movedY(panY, 0f, roomY(target))
    }

    fun toggleLock() { if (lock) lock = false else { held = panX; lock = true } }

    fun newGesture() { travelledX = 0f; travelledY = 0f }

    /** One finger, one move event, exactly as the reader answers it. */
    fun finger(dx: Float, dy: Float) {
        travelledX += dx; travelledY += dy
        if (PdfPlacement.holds(zoom)) {
            val way = PdfPlacement.direction(travelledX, travelledY, slop)
            if (PdfPlacement.movesPage(scrolling, way)) {
                panX = PdfPlacement.movedX(panX, dx, roomX(zoom), lock, held)
                panY = PdfPlacement.movedY(panY, if (scrolling) 0f else dy, roomY(zoom))
            } else if (way == PdfPlacement.UP_AND_DOWN) {
                // left to the column
                if (scrolling) columnScrolled += dy
            }
        } else if (scrolling) {
            columnScrolled += dy
        }
    }
}

fun main() {
    var failed = 0
    var run = 0
    fun case(name: String, ok: Boolean, detail: String) {
        run++
        if (!ok) { failed++; println("FAIL  " + name + "  -> " + detail) } else println("pass  " + name)
    }
    // 1. A locked page pushed sideways must not move.
    Surface(scrolling = false).apply {
        bring(2.5f); toggleLock(); newGesture()
        val before = panX
        repeat(6) { finger(40f, 0f) }
        case("locked page pushed sideways stays put", abs(panX - before) < 0.01f, "panX $before -> $panX")
    }
    // 2. A locked page pushed up and down must move.
    Surface(scrolling = false).apply {
        bring(2.5f); toggleLock(); newGesture()
        val before = panY
        repeat(6) { finger(0f, 40f) }
        case("locked page pushed up and down moves", abs(panY - before) > 1f, "panY $before -> $panY")
    }
    // 3. The lock is off after a fresh pinch, until he taps it.
    Surface(scrolling = false).apply {
        bring(2.5f)
        case("lock is off after a pinch", !lock, "lock=$lock")
        newGesture(); val before = panX
        repeat(6) { finger(40f, 0f) }
        case("unlocked page follows a sideways finger", abs(panX - before) > 1f, "panX $before -> $panX")
    }
    // 4. «تمرير»: the column keeps its own up and down even when the page is closer.
    Surface(scrolling = true).apply {
        bring(2.5f); newGesture()
        repeat(6) { finger(0f, 40f) }
        case("column still scrolls when the page is closer", columnScrolled > 1f, "scrolled=$columnScrolled panY=$panY")
    }
    // 5. «تمرير»: a sideways finger still moves the page sideways.
    Surface(scrolling = true).apply {
        bring(2.5f); newGesture()
        repeat(6) { finger(40f, 0f) }
        case("sideways finger moves the closer page", abs(panX) > 1f, "panX=$panX")
    }
    // 6. «تمرير», locked: sideways holds, up and down still reaches the column.
    Surface(scrolling = true).apply {
        bring(2.5f); toggleLock(); newGesture()
        val before = panX
        repeat(6) { finger(40f, 0f) }
        case("locked column page holds sideways", abs(panX - before) < 0.01f, "panX $before -> $panX")
        newGesture()
        val scrolled = columnScrolled
        repeat(6) { finger(0f, 40f) }
        case("locked column page still scrolls up and down", columnScrolled - scrolled > 1f, "scrolled +${columnScrolled - scrolled}")
    }
    // 7. A page back at its own size lets the lock go by itself.
    Surface(scrolling = false).apply {
        bring(2.5f); toggleLock(); bring(0.2f)
        case("lock lets go at its own size", !lock && zoom == 1f, "lock=$lock zoom=$zoom")
    }
    // 8. Pages mode, closer, unlocked: both ways follow the finger.
    Surface(scrolling = false).apply {
        bring(2.5f); newGesture()
        repeat(6) { finger(30f, 30f) }
        case("pages mode follows both ways", abs(panX) > 1f && abs(panY) > 1f, "panX=$panX panY=$panY")
    }
    // 9. A diagonal finger in «تمرير» is not split into two moves: it goes the way it leans.
    Surface(scrolling = true).apply {
        bring(2.5f); newGesture()
        repeat(6) { finger(40f, 10f) }
        case("diagonal sideways finger moves sideways, not down", abs(panX) > 1f && columnScrolled == 0f, "panX=$panX scrolled=$columnScrolled")
    }
    // 10. The column may be brought below the page's own width, and stops at the floor.
    Surface(scrolling = true).apply {
        repeat(12) { bring(0.8f) }
        case("column stops at its floor", abs(zoom - PdfPlacement.MIN_COLUMN) < 0.001f, "zoom=$zoom")
    }
    // 11. A page on its own never shrinks past its own size.
    Surface(scrolling = false).apply {
        repeat(12) { bring(0.8f) }
        case("a page on its own stays at its own size", zoom == 1f, "zoom=$zoom")
    }
    // 12. Narrower than the screen the lock lets go, since there is nothing to hold.
    Surface(scrolling = true).apply {
        bring(2f); toggleLock()
        repeat(12) { bring(0.8f) }
        case("lock lets go when the column is narrower than the screen", !lock, "lock=$lock zoom=$zoom")
    }
    println("\n$run cases, $failed failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
