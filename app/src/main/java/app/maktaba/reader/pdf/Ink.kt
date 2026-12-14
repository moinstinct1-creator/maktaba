package app.maktaba.reader.pdf

import android.content.Context
import androidx.compose.ui.geometry.Offset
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

/** How much of what lies under a highlighter stays visible: on screen and in the written file alike. */
const val HIGHLIGHT_ALPHA = 0.32f

/** «ضبط سمك النص»: the three thicknesses his picture offers, as a share of the highlighter's width. */
val TEXT_WEIGHTS = floatArrayOf(0.7f, 1f, 1.35f)

/** The three shapes of the laser: a point, a short line, a long line. */
val LASER_WIDTHS = floatArrayOf(1.1f, 0.7f, 1.9f)

data class InkPoint(val x: Float, val y: Float)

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

/** Typed words on the page: a box he placed, with the size, colour and alignment he chose. */
data class InkText(
    val id: Long,
    val x: Float,
    val y: Float,
    val text: String,
    val size: Float,
    val colour: Int,
    /** The thickness of the letters: 0 light, 1 as the face has them, 2 bold. «عريض» and «سماكة»
     *  are the same thing seen from two places, so they set the one value. */
    val weight: Int = 1,
    val italic: Boolean = false,
    val underline: Boolean = false,
    /** 0 at the start of the line, 1 in the middle, 2 at its end. */
    val align: Int = 0,
    /** The face he chose: 0 is the app's own Amiri, and a box keeps the face it was written in. */
    val face: Int = 0,
    /** How far the lines after the first are pushed in, in ems. */
    val indent: Int = 0,
    /** 0 plain, 1 with a mark before each line, 2 with a number before each line. */
    val list: Int = 0,
    /** 0 follows the writing on the page, 1 is written left to right. */
    val direction: Int = 0,
    /** How far apart the lines sit, 1 being the face's own leading. */
    val spacing: Float = 1f,
    /** 0 no frame, 1 a line round the words, 2 a wash behind them. */
    val boxStyle: Int = 0,
    /** How wide the box is, as a share of the page's width; and how tall, 0 being as tall as the words. */
    val wide: Float = 0.86f,
    val high: Float = 0f,
)

/**
 * Where a box sits on the page, as fractions of it: its left, top, right and bottom. A box whose
 * height he never set is as tall as the words it holds, counted by their lines, so a tap lands on
 * the words and not on the page under them.
 */
fun InkText.rect(): FloatArray {
    val wide = this.wide.coerceIn(0.12f, 1f)
    val lines = text.lines().size.coerceAtLeast(1)
    val high = if (this.high > 0f) this.high
    else (size * 1.35f * lines + size * 0.5f).coerceAtLeast(size * 1.35f)
    return floatArrayOf(x, y, x + wide, y + high)
}

/** Whether a point of the page falls on the words of this box, within [slack] of its edge. */
fun InkText.holds(px: Float, py: Float, slack: Float = 0.008f): Boolean {
    val r = rect()
    return px >= r[0] - slack && px <= r[2] + slack && py >= r[1] - slack && py <= r[3] + slack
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
 * A stroke as it is drawn. The five nibs are not decoration: each lays the ink down differently —
 * a fountain pen thickens where the hand slows, a ballpoint keeps one weight, a pencil is thin and
 * grainy, a brush swells and thins with the speed of the hand, and a calligraphy pen is a flat nib
 * whose width depends on the direction it is dragged in.
 */
fun DrawScope.drawInkStroke(stroke: InkStroke, pageWidth: Float, pageHeight: Float) {
    val points = stroke.points
    if (points.isEmpty()) return
    val base = stroke.width * pageWidth
    val ink = Color(stroke.colour)
    // The very alpha the written file carries, so the mark on screen is the mark he gets.
    val colour = ink.copy(alpha = if (stroke.highlighter) stroke.alpha else ink.alpha)
    fun at(p: InkPoint) = Offset(p.x * pageWidth, p.y * pageHeight)

    if (points.size == 1) {
        drawCircle(colour, radius = base / 2f, center = at(points[0]))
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
            colour.copy(alpha = colour.alpha * 0.35f),
            style = Stroke(width = wide * 1.18f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawPath(
            band,
            colour,
            style = Stroke(width = wide, cap = StrokeCap.Round, join = StrokeJoin.Round),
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

/** His marks on one document, page by page, layer by layer, kept beside the app and not in the file. */
class InkStore(context: Context) {

    private val dir = File(context.applicationContext.filesDir, "ink").apply { mkdirs() }

    fun load(bookId: String): Map<Int, List<InkLayer>> {
        val file = File(dir, "$bookId.json")
        if (!file.exists()) return emptyMap()
        return runCatching {
            val root = JSONObject(file.readText())
            val pages = root.optJSONObject("pages") ?: return emptyMap()
            val out = LinkedHashMap<Int, List<InkLayer>>()
            pages.keys().forEach { key ->
                val index = key.toIntOrNull() ?: return@forEach
                out[index] = readLayers(pages.getJSONArray(key))
            }
            out
        }.getOrDefault(emptyMap())
    }

    fun save(bookId: String, pages: Map<Int, List<InkLayer>>) {
        runCatching {
            val root = JSONObject()
            val pagesJson = JSONObject()
            pages.forEach { (index, layers) ->
                if (layers.any { it.strokes.isNotEmpty() || it.texts.isNotEmpty() }) {
                    pagesJson.put(index.toString(), writeLayers(layers))
                }
            }
            root.put("pages", pagesJson)
            File(dir, "$bookId.json").writeText(root.toString())
        }
    }

    private fun readLayers(array: JSONArray): List<InkLayer> {
        val out = ArrayList<InkLayer>()
        for (i in 0 until array.length()) {
            val layer = array.getJSONObject(i)
            val strokesJson = layer.optJSONArray("strokes") ?: JSONArray()
            val strokes = ArrayList<InkStroke>()
            for (s in 0 until strokesJson.length()) {
                val stroke = strokesJson.getJSONObject(s)
                val pointsJson = stroke.getJSONArray("points")
                val points = ArrayList<InkPoint>(pointsJson.length() / 2)
                var p = 0
                while (p + 1 < pointsJson.length()) {
                    points.add(
                        InkPoint(
                            pointsJson.getDouble(p).toFloat(),
                            pointsJson.getDouble(p + 1).toFloat(),
                        ),
                    )
                    p += 2
                }
                strokes.add(
                    InkStroke(
                        id = stroke.optLong("id"),
                        nib = runCatching { Nib.valueOf(stroke.optString("nib")) }
                            .getOrDefault(Nib.Fountain),
                        colour = stroke.optInt("colour"),
                        width = stroke.optDouble("width", 0.004).toFloat(),
                        points = points,
                        highlighter = stroke.optBoolean("highlighter"),
                        alpha = stroke.optDouble("alpha", HIGHLIGHT_ALPHA.toDouble()).toFloat(),
                    ),
                )
            }
            val textsJson = layer.optJSONArray("texts") ?: JSONArray()
            val texts = ArrayList<InkText>()
            for (t in 0 until textsJson.length()) {
                val text = textsJson.getJSONObject(t)
                texts.add(
                    InkText(
                        id = text.optLong("id"),
                        x = text.optDouble("x").toFloat(),
                        y = text.optDouble("y").toFloat(),
                        text = text.optString("text"),
                        size = text.optDouble("size", 0.03).toFloat(),
                        colour = text.optInt("colour"),
                        // Files written before the thickness had three steps stored a plain flag.
                        weight = text.optInt("weight", if (text.optBoolean("bold")) 2 else 1),
                        italic = text.optBoolean("italic"),
                        underline = text.optBoolean("underline"),
                        align = text.optInt("align"),
                        face = text.optInt("face"),
                        indent = text.optInt("indent"),
                        list = text.optInt("list"),
                        direction = text.optInt("direction"),
                        spacing = text.optDouble("spacing", 1.0).toFloat(),
                        boxStyle = text.optInt("boxStyle"),
                        wide = text.optDouble("wide", 0.86).toFloat(),
                        high = text.optDouble("high", 0.0).toFloat(),
                    ),
                )
            }
            out.add(
                InkLayer(
                    id = layer.optString("id"),
                    name = layer.optString("name"),
                    visible = layer.optBoolean("visible", true),
                    strokes = strokes,
                    texts = texts,
                ),
            )
        }
        return out
    }

    private fun writeLayers(layers: List<InkLayer>): JSONArray {
        val out = JSONArray()
        layers.forEach { layer ->
            val strokesJson = JSONArray()
            layer.strokes.forEach { stroke ->
                val pointsJson = JSONArray()
                stroke.points.forEach {
                    pointsJson.put(it.x.toDouble())
                    pointsJson.put(it.y.toDouble())
                }
                strokesJson.put(
                    JSONObject()
                        .put("id", stroke.id)
                        .put("nib", stroke.nib.name)
                        .put("colour", stroke.colour)
                        .put("width", stroke.width.toDouble())
                        .put("highlighter", stroke.highlighter)
                        .put("alpha", stroke.alpha.toDouble())
                        .put("points", pointsJson),
                )
            }
            val textsJson = JSONArray()
            layer.texts.forEach { text ->
                textsJson.put(
                    JSONObject()
                        .put("id", text.id)
                        .put("x", text.x.toDouble())
                        .put("y", text.y.toDouble())
                        .put("text", text.text)
                        .put("size", text.size.toDouble())
                        .put("colour", text.colour)
                        .put("weight", text.weight)
                        .put("italic", text.italic)
                        .put("underline", text.underline)
                        .put("align", text.align)
                        .put("face", text.face)
                        .put("indent", text.indent)
                        .put("list", text.list)
                        .put("direction", text.direction)
                        .put("spacing", text.spacing.toDouble())
                        .put("boxStyle", text.boxStyle)
                        .put("wide", text.wide.toDouble())
                        .put("high", text.high.toDouble()),
                )
            }
            out.put(
                JSONObject()
                    .put("id", layer.id)
                    .put("name", layer.name)
                    .put("visible", layer.visible)
                    .put("strokes", strokesJson)
                    .put("texts", textsJson),
            )
        }
        return out
    }
}
