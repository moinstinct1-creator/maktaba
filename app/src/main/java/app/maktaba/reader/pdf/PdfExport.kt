package app.maktaba.reader.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextDirectionHeuristics
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.maktaba.reader.data.PdfMarks
import java.io.File
import kotlin.math.roundToInt

/**
 * The marks, written into a real PDF that any other program opens.
 *
 * The highlighter is not painted as a solid bar that happens to look close to the page: the mark
 * goes down with the same alpha he sees on screen, and it is multiplied into the page beneath it,
 * so the words under it stay readable in another program exactly as they do here.
 */
object PdfExport {

    /** One page of the written file, kept small enough to stay sharp on a phone at any zoom. */
    private const val RENDER_SCALE = 2.0f
    private const val MAX_PIXELS = 1400f

    class Written(val file: File, val pages: Int)

    /**
     * Reads [source] page by page, lays his marks over each page as it is, and writes the result to
     * [out]. Returns the file and how many pages it has, or null when the file could not be read.
     */
    fun write(
        source: File,
        pagesInk: Map<Int, List<InkLayer>>,
        out: File,
        /** The faces a text box may be written in, in the order the app offers them. */
        faces: List<Typeface>? = null,
        /** How wide the page stands on the screen, in dp: the padding round a box's words is in dp. */
        pageWideDp: Float = 0f,
        /** The words he marked, page by page: the wash he sees on the page goes into the file too. */
        marks: Map<Int, List<PdfMarks.Mark>> = emptyMap(),
        /** The strength a mark takes when it carries none of its own, as the reader draws it, 0..1. */
        markAlpha: Float = 0.34f,
    ): Written? {
        val descriptor = runCatching {
            ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull() ?: return null
        val document = PdfDocument()
        var written = 0
        try {
            val renderer = runCatching { PdfRenderer(descriptor) }.getOrNull() ?: return null
            try {
                for (index in 0 until renderer.pageCount) {
                    val sheet = renderer.openPage(index)
                    try {
                        val info = PdfDocument.PageInfo.Builder(
                            sheet.width,
                            sheet.height,
                            index + 1,
                        ).create()
                        val page = document.startPage(info)
                        val canvas = page.canvas
                        canvas.drawColor(Color.WHITE)
                        val picture = render(sheet)
                        if (picture != null) {
                            canvas.drawBitmap(
                                picture,
                                Rect(0, 0, picture.width, picture.height),
                                RectF(0f, 0f, sheet.width.toFloat(), sheet.height.toFloat()),
                                Paint(Paint.FILTER_BITMAP_FLAG),
                            )
                            picture.recycle()
                        }
                        pagesInk[index]?.forEach { layer ->
                            if (!layer.visible) return@forEach
                            layer.strokes.forEach { stroke ->
                                drawStroke(canvas, stroke, sheet.width.toFloat(), sheet.height.toFloat())
                            }
                            layer.texts.forEach { box ->
                                drawText(
                                    canvas,
                                    box,
                                    sheet.width.toFloat(),
                                    sheet.height.toFloat(),
                                    faces,
                                    pageWideDp,
                                )
                            }
                        }
                        // «شدة التظليل»: the wash under the words he marked, at the strength each mark
                        // carries, laid over the page the way the page draws it, so a highlight is in
                        // the copy he keeps and not only on the screen.
                        marks[index]?.forEach { mark ->
                            drawMark(
                                canvas,
                                mark,
                                sheet.width.toFloat(),
                                sheet.height.toFloat(),
                                markAlpha,
                            )
                        }
                        document.finishPage(page)
                        written++
                    } finally {
                        sheet.close()
                    }
                }
            } finally {
                runCatching { renderer.close() }
            }
            out.parentFile?.mkdirs()
            java.io.FileOutputStream(out).use { stream ->
                document.writeTo(stream)
                stream.flush()
                stream.fd.sync()
            }
            return Written(out, written)
        } catch (error: Throwable) {
            out.delete()
            return null
        } finally {
            runCatching { document.close() }
            runCatching { descriptor.close() }
        }
    }

    private fun render(sheet: PdfRenderer.Page): Bitmap? = runCatching {
        val scale = (MAX_PIXELS / sheet.width).coerceIn(1f, RENDER_SCALE)
        val width = (sheet.width * scale).toInt().coerceAtLeast(1)
        val height = (sheet.height * scale).toInt().coerceAtLeast(1)
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(image).drawColor(Color.WHITE)
        sheet.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
        image
    }.getOrNull()

    /**
     * A mark's wash, written into the file: the bands the page draws, one for each line of the
     * passage, at the colour and strength of the mark itself, multiplied into the page beneath so
     * the words under it stay words. A mark with no strength of its own takes [fallback].
     */
    private fun drawMark(
        canvas: Canvas,
        mark: PdfMarks.Mark,
        pageWidth: Float,
        pageHeight: Float,
        fallback: Float,
    ) {
        if (mark.boxes.isEmpty()) return
        val strength = TextGeometry.washOf(mark.alpha, (fallback * 255f).roundToInt())
        if (strength <= 0f) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = mark.colour
        paint.alpha = (strength.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
        for (band in TextGeometry.lineBands(mark.boxes)) {
            canvas.drawRect(
                band[0] * pageWidth,
                band[1] * pageHeight,
                band[2] * pageWidth,
                band[3] * pageHeight,
                paint,
            )
        }
    }

    private fun drawStroke(canvas: Canvas, stroke: InkStroke, pageWidth: Float, pageHeight: Float) {
        val points = stroke.points
        if (points.isEmpty()) return
        val base = stroke.width * pageWidth
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = stroke.colour
        paint.style = Paint.Style.STROKE
        paint.strokeCap = if (stroke.highlighter) Paint.Cap.SQUARE else Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        if (stroke.highlighter) {
            // The same transparency he sees on the page, and a multiply so the words under the
            // mark stay words: this is what makes the mark translucent in another program.
            paint.alpha = (stroke.alpha * 255).toInt().coerceIn(0, 255)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
        }

        if (points.size == 1) {
            val dot = Paint(paint)
            dot.style = Paint.Style.FILL
            canvas.drawCircle(points[0].x * pageWidth, points[0].y * pageHeight, base / 2f, dot)
            return
        }

        if (stroke.highlighter) {
            // The band he sees on the screen, written as one path: one even width, round ends, and
            // the transparency applied once, so the file does not carry the joins as darker patches.
            val band = Path()
            band.moveTo(points[0].x * pageWidth, points[0].y * pageHeight)
            for (i in 1 until points.size) {
                band.lineTo(points[i].x * pageWidth, points[i].y * pageHeight)
            }
            paint.strokeWidth = base.coerceAtLeast(0.8f)
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawPath(band, paint)
            return
        }

        for (i in 1 until points.size) {
            val ax = points[i - 1].x * pageWidth
            val ay = points[i - 1].y * pageHeight
            val bx = points[i].x * pageWidth
            val by = points[i].y * pageHeight
            val run = kotlin.math.hypot(bx - ax, by - ay)
            if (run <= 0.01f) continue
            val speed = (run / 18f).coerceIn(0f, 1f)
            paint.strokeWidth = when (stroke.nib) {
                Nib.Ballpoint -> base
                Nib.Fountain -> base * (1.15f - 0.45f * speed)
                Nib.Pencil -> base * 0.9f
                Nib.Brush -> base * (1.35f - 0.75f * speed)
                Nib.Calligraphy -> {
                    val angle = kotlin.math.atan2(by - ay, bx - ax)
                    base * (0.25f + 0.75f * kotlin.math.abs(kotlin.math.sin(angle - CALLIGRAPHY)))
                }
            }.coerceAtLeast(0.8f)
            val path = Path()
            path.moveTo(ax, ay)
            path.lineTo(bx, by)
            canvas.drawPath(path, paint)
        }
    }

    /** The number a line of a numbered list carries, in the digits he reads. */
    private fun arabicDigits(value: Int): String {
        val digits = "٠١٢٣٤٥٦٧٨٩"
        return value.toString().map { digits[it - '0'] }.joinToString("")
    }

    /**
     * His words written into the file the way they stand on the page: the face he chose, the
     * direction he set, the list he made, and the lines laid out right to left when the writing is
     * Arabic. A plain drawText paints the string in its logical order, which turns an Arabic line
     * round in the file while it reads correctly on the screen.
     */
    private fun drawText(
        canvas: Canvas,
        box: InkText,
        pageWidth: Float,
        pageHeight: Float,
        faces: List<Typeface>?,
        pageWideDp: Float,
    ) {
        if (box.text.isBlank()) return
        val sizePx = box.size * pageHeight
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        paint.color = box.colour
        paint.textSize = sizePx
        paint.typeface = faces?.getOrNull(box.face) ?: Typeface.SERIF
        paint.isFakeBoldText = box.weight == 2
        paint.textSkewX = if (box.italic) -0.2f else 0f
        paint.isUnderlineText = box.underline
        // The marks of a list are drawn, never typed: the same rule the page keeps.
        val shown = when (box.list) {
            1 -> box.text.lines().joinToString("\n") { "•  " + it }
            2 -> box.text.lines().mapIndexed { i, line -> arabicDigits(i + 1) + ".  " + line }
                .joinToString("\n")
            else -> box.text
        }
        val x = box.x * pageWidth
        val top = box.y * pageHeight
        val frameWide = box.wide.coerceIn(0.12f, 1f) * pageWidth
        // The page's own padding round the words, in the file's units: 3dp across and 2dp down, the
        // two steps the page shows. A dp is square, so the page's width in dp sets both, and the
        // first line of the file then stands where the first line of the page stands.
        val step = if (pageWideDp > 0f) pageWidth / pageWideDp else 0f
        val padX = TextGeometry.PAD_X_DP * step
        val padY = TextGeometry.PAD_Y_DP * step
        val rtl = TextGeometry.writesRightToLeft(box)
        val lineHigh = sizePx * 1.35f * box.spacing.coerceIn(0.7f, 2.4f)
        val glyphHigh = paint.fontMetrics.descent - paint.fontMetrics.ascent
        // The page centres the letters in a line taller than they are; the file keeps the same
        // first line and the same spacing by shifting the first line down by half of what is left
        // over and adding the other half below every line.
        val spare = ((lineHigh - glyphHigh) / 2f).coerceAtLeast(0f)
        val builder = StaticLayout.Builder
            .obtain(shown, 0, shown.length, paint, (frameWide - 2f * padX).toInt().coerceAtLeast(1))
            .setAlignment(
                when (box.align) {
                    1 -> Layout.Alignment.ALIGN_CENTER
                    2 -> Layout.Alignment.ALIGN_OPPOSITE
                    else -> Layout.Alignment.ALIGN_NORMAL
                },
            )
            .setIncludePad(false)
            .setLineSpacing(2f * spare, 1f)
            .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
        // «إزاحة السطر»: the page pushes every line after the first in by the share he set, and the
        // file keeps it. The indent is measured from the side the writing starts on, so it goes on
        // the right of a right-to-left paragraph and on the left of a left-to-right one. The first
        // line is not pushed, and every line after it is.
        val indent = (box.indent * sizePx).roundToInt().coerceAtLeast(0)
        if (indent > 0) {
            val steps = intArrayOf(0, indent)
            if (rtl) builder.setIndents(null, steps) else builder.setIndents(steps, null)
        }
        val layout = builder.build()
        // A box he set the height of keeps it; one the words make is the words and the padding
        // round them, as it is on the page.
        val frameHigh = if (box.high > 0f) box.high * pageHeight else layout.height + 2f * padY
        if (box.boxStyle != 0) {
            // «نمط الصندوق»: a line round the words or a wash behind them, written into the file as
            // well, so the page keeps what he saw on the screen.
            val frame = Paint(paint)
            frame.style = if (box.boxStyle == 1) Paint.Style.STROKE else Paint.Style.FILL
            frame.strokeWidth = (sizePx * 0.06f).coerceAtLeast(0.6f)
            frame.alpha = if (box.boxStyle == 1) 180 else 26
            canvas.drawRect(x, top, x + frameWide, top + frameHigh, frame)
        }
        canvas.save()
        canvas.translate(x + padX, top + padY + spare)
        layout.draw(canvas)
        canvas.restore()
    }

    private const val CALLIGRAPHY = 0.7853982f
}
