package app.maktaba.reader.pdf

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Writing on a page of a document. Nothing here touches the file: a mark is its own record, kept by
 * page and by layer, so it can be restyled, hidden, undone or thrown away long after it was drawn.
 * A point is stored as a fraction of the page, so the same mark sits in the same place whatever
 * size the page is drawn at.
 */
enum class Nib(val label: String, val weight: Float) {
    Fountain("قلم حبر", 1f),
    Ballpoint("قلم جاف", 0.75f),
    Pencil("قلم رصاص", 0.65f),
    Brush("فرشاة", 1.5f),
    Calligraphy("قلم خط", 1.15f),
}

/**
 * The colour the highlighter opens with (the reader's page wash uses its own HIGHLIGHT_COLOUR). A marker is a light wash laid over words; the ink palette
 * starts at a near-black, which is the one colour a highlighter should not be — at any strength it
 * reads as a smudge over the line rather than a mark under it.
 */
const val MARKER_COLOUR = 0xFFF2E14C.toInt()

/** How much of what lies under a highlighter stays visible: on screen and in the written file alike. */
const val HIGHLIGHT_ALPHA = 0.32f

/** «ضبط سمك النص»: the three thicknesses his picture offers, as a share of the highlighter's width. */
val TEXT_WEIGHTS = floatArrayOf(0.7f, 1f, 1.35f)

/** The three shapes of the laser: a point, a short line, a long line. */
val LASER_WIDTHS = floatArrayOf(1.1f, 0.7f, 1.9f)


data class InkStroke(
    val id: Long,
    val nib: Nib,
    val colour: Int,
    /** The stroke's thickness, as a fraction of the page's width. */
    val width: Float,
    val points: List<InkPoint>,
    val highlighter: Boolean = false,
    /** How much of the page under a highlight stays visible. A pen's ink is opaque. */
    val alpha: Float = HIGHLIGHT_ALPHA,
    /** A laser in «قوس قزح»: the colour walks along the stroke instead of staying one colour. */
    val rainbow: Boolean = false,
) {
    fun bounds(): FloatArray {
        var minX = 1f
        var minY = 1f
        var maxX = 0f
        var maxY = 0f
        points.forEach {
            minX = min(minX, it.x); maxX = maxOf(maxX, it.x)
            minY = min(minY, it.y); maxY = maxOf(maxY, it.y)
        }
        return floatArrayOf(minX, minY, maxX, maxY)
    }

    /** Whether an eraser at this place, this wide, touches the stroke. */
    fun touchedBy(x: Float, y: Float, radius: Float): Boolean {
        if (points.isEmpty()) return false
        val reach = radius + width / 2f
        if (points.size == 1) return hypot(points[0].x - x, points[0].y - y) <= reach
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            if (distanceToSegment(x, y, a, b) <= reach) return true
        }
        return false
    }

    /** Whether the whole stroke lies within the box, not merely some of it. */
    fun whollyInside(box: FloatArray): Boolean {
        val b = bounds()
        return b[0] >= box[0] && b[1] >= box[1] && b[2] <= box[2] && b[3] <= box[3]
    }

    /** Whether any point of the stroke falls inside the loop he drew with «تحديد حر». */
    fun anyInsideLoop(loop: List<InkPoint>): Boolean = points.any { insideLoop(it, loop) }

    /** Whether every point of the stroke falls inside that loop. */
    fun allInsideLoop(loop: List<InkPoint>): Boolean =
        points.isNotEmpty() && points.all { insideLoop(it, loop) }

    fun inside(box: FloatArray): Boolean {
        val b = bounds()
        return b[2] >= box[0] && b[0] <= box[2] && b[3] >= box[1] && b[1] <= box[3]
    }

    fun with(colour: Int = this.colour, width: Float = this.width): InkStroke =
        copy(colour = colour, width = width)

    /**
     * What an area eraser leaves of this stroke: the parts that lie outside its circle, each part
     * its own stroke. A stroke that runs into the eraser and out again comes back as two, which is
     * what «ممحاة المنطقة» means — the eraser takes a bite out of the line, not the whole line.
     */
    fun splitOutside(cx: Float, cy: Float, radius: Float): List<List<InkPoint>> {
        if (points.isEmpty()) return emptyList()
        val reach = radius + width / 2f
        val runs = ArrayList<List<InkPoint>>()
        var run = ArrayList<InkPoint>()
        points.forEach { p ->
            if (hypot(p.x - cx, p.y - cy) <= reach) {
                if (run.size > 2) runs.add(run)
                run = ArrayList()
            } else {
                run.add(p)
            }
        }
        // Two points left at the end of a line are a dot on the page, not a piece of the line: it
        // goes with the rest of what the eraser took.
        if (run.size > 2 || (points.size == 1 && run.size == 1)) runs.add(run)
        return runs
    }
}

/** Whether a point sits inside the loop a free selection drew, by counting the crossings of a ray. */
private fun insideLoop(p: InkPoint, loop: List<InkPoint>): Boolean {
    if (loop.size < 3) return false
    var inside = false
    var j = loop.size - 1
    for (i in loop.indices) {
        val a = loop[i]
        val b = loop[j]
        if ((a.y > p.y) != (b.y > p.y) &&
            p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x
        ) {
            inside = !inside
        }
        j = i
    }
    return inside
}

data class InkLayer(
    val id: String,
    val name: String,
    val visible: Boolean = true,
    val strokes: List<InkStroke> = emptyList(),
    val texts: List<InkText> = emptyList(),
)

private fun distanceToSegment(px: Float, py: Float, a: InkPoint, b: InkPoint): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val length = dx * dx + dy * dy
    if (length == 0f) return hypot(px - a.x, py - a.y)
    var t = ((px - a.x) * dx + (py - a.y) * dy) / length
    t = t.coerceIn(0f, 1f)
    return hypot(px - (a.x + t * dx), py - (a.y + t * dy))
}

/**
 * The paper a band is laid on and the ink of the words under it: what decides whether the band is
 * drawn as a multiply and how strong it may be drawn. Made once for the page he is reading, so the
 * answer for a colour is worked out once and not at every frame.
 */
class BandUnder(val paper: Int, val ink: Int) {
    /** A light paper takes the band as a multiply: the band looks the same and the words stay dark. */
    val light: Boolean = relativeLuminance(paper) > 0.5

    private val caps = HashMap<Int, Float>()

    /** The strongest a band of [colour] may be drawn on this paper. A light paper has no limit. */
    fun capFor(colour: Int): Float = caps.getOrPut(colour) {
        if (light) 1f else readableStrength(colour, paper, ink, 1f)
    }
}

/**
 * A stroke as it is drawn. The five nibs are not decoration: each lays the ink down differently —
 * a fountain pen thickens where the hand slows, a ballpoint keeps one weight, a pencil is thin and
 * grainy, a brush swells and thins with the speed of the hand, and a calligraphy pen is a flat nib
 * whose width depends on the direction it is dragged in.
 */
fun DrawScope.drawInkStroke(
    stroke: InkStroke,
    pageWidth: Float,
    pageHeight: Float,
    /**
     * The paper under the band, when the caller knows it. It decides two things: whether the band is
     * drawn with a multiply — on a light paper the band looks exactly as it does with a plain over,
     * while the words keep their own darkness instead of being washed toward its colour — and how
     * strong it may be drawn before the words under it stop being readable on a paper that cannot
     * take a multiply, which is a dark one.
     */
    under: BandUnder? = null,
) {
    val points = stroke.points
    if (points.isEmpty()) return
    val base = stroke.width * pageWidth
    val ink = Color(stroke.colour)
    // The very alpha the written file carries, so the mark on screen is the mark he gets — unless
    // the paper cannot take a multiply and the words under the band would stop being readable, and
    // then the band is drawn weaker here while the file keeps the strength he chose. The limit is
    // only asked for on a paper that cannot take the multiply: on a light paper the answer is
    // always the strength he chose, and asking for it on every stroke of every frame is work for
    // nothing.
    val capped = if (stroke.highlighter && under != null && !under.light) under.capFor(stroke.colour) else 1f
    val strength = if (stroke.highlighter) minOf(stroke.alpha, capped) else ink.alpha
    val colour = ink.copy(alpha = strength)
    // A light paper takes the band as a multiply; anything else is a plain over, as before.
    val blend = if (stroke.highlighter && under != null && under.light) BlendMode.Multiply else BlendMode.SrcOver
    fun at(p: InkPoint) = Offset(p.x * pageWidth, p.y * pageHeight)

    if (points.size == 1) {
        drawCircle(colour, radius = base / 2f, center = at(points[0]), blendMode = blend)
        return
    }

    if (stroke.highlighter) {
        // A highlighter is not a pen: it lays one band of even width, and the band is drawn once so
        // the overlaps at every joint do not darken it into a smear. A soft edge under it, a touch
        // wider and fainter, is what makes it read as a marker rather than a strip of paint.
        val band = Path()
        band.moveTo(at(points[0]).x, at(points[0]).y)
        for (i in 1 until points.size) {
            val p = at(points[i])
            band.lineTo(p.x, p.y)
        }
        val wide = base.coerceAtLeast(1.5f)
        drawPath(
            band,
            colour.copy(alpha = colour.alpha * BAND_HALO_SHARE),
            style = Stroke(width = wide * 1.18f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            blendMode = blend,
        )
        drawPath(
            band,
            colour,
            style = Stroke(width = wide, cap = StrokeCap.Round, join = StrokeJoin.Round),
            blendMode = blend,
        )
        return
    }

    for (i in 1 until points.size) {
        val a = at(points[i - 1])
        val b = at(points[i])
        val run = (b - a).getDistance()
        if (run <= 0.01f) continue
        val speed = (run / 18f).coerceIn(0f, 1f)
        val w = when (stroke.nib) {
            Nib.Ballpoint -> base
            Nib.Fountain -> base * (1.15f - 0.45f * speed)
            Nib.Pencil -> base * 0.9f
            Nib.Brush -> base * (1.35f - 0.75f * speed)
            Nib.Calligraphy -> {
                val angle = atan2(b.y - a.y, b.x - a.x)
                base * (0.25f + 0.75f * abs(sin(angle - CALLIGRAPHY_ANGLE)))
            }
        }
        val cap = if (stroke.highlighter) StrokeCap.Square else StrokeCap.Round
        // A rainbow laser steps through the hues as the finger travels; one colour stays one colour.
        val seg = if (stroke.rainbow) {
            Color.hsv((i * 24f) % 360f, 0.85f, 1f).copy(alpha = ink.alpha)
        } else colour
        drawLine(
            color = seg,
            start = a,
            end = b,
            strokeWidth = w.coerceAtLeast(0.8f),
            cap = cap,
        )
        // A pencil leaves a little grain beside the line, which is what makes it read as graphite.
        if (stroke.nib == Nib.Pencil && !stroke.highlighter) {
            drawLine(
                color = colour.copy(alpha = 0.28f),
                start = a + Offset(0.7f, -0.5f),
                end = b + Offset(0.7f, -0.5f),
                strokeWidth = w * 0.8f,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** The angle a calligraphy nib is held at, measured from the page's own horizontal. */
private const val CALLIGRAPHY_ANGLE = 0.7853982f // 45°

/**
 * «تسوية الخطوط»: a shaking hand is made to draw a straight line. Points are thinned, then each
 * stretch that is already nearly straight is pulled onto one line, and the rest is smoothed.
 */
fun straighten(points: List<InkPoint>): List<InkPoint> {
    if (points.size < 3) return points
    val thinned = ArrayList<InkPoint>(points.size)
    points.forEach { p ->
        val last = thinned.lastOrNull()
        if (last == null || hypot(p.x - last.x, p.y - last.y) > 0.0015f) thinned.add(p)
    }
    if (thinned.size < 3) return thinned
    val first = thinned.first()
    val last = thinned.last()
    val spanX = last.x - first.x
    val spanY = last.y - first.y
    val span = hypot(spanX, spanY)
    if (span > 0f) {
        // How far the hand wandered from the straight line between its first and last point.
        var wander = 0f
        thinned.forEach { p ->
            val d = abs((p.x - first.x) * spanY - (p.y - first.y) * spanX) / span
            if (d > wander) wander = d
        }
        if (wander < span * 0.06f) return listOf(first, last)
    }
    // Not a line: a light smoothing that keeps the shape but takes the tremble out.
    val out = ArrayList<InkPoint>(thinned.size)
    out.add(thinned.first())
    for (i in 1 until thinned.size - 1) {
        val a = thinned[i - 1]
        val b = thinned[i]
        val c = thinned[i + 1]
        out.add(InkPoint((a.x + 2 * b.x + c.x) / 4f, (a.y + 2 * b.y + c.y) / 4f))
    }
    out.add(thinned.last())
    return out
}

