package app.maktaba.reader.convert

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Debug
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.StyleSpan
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile

/**
 * «تحويل إلى PDF»: a Word document becomes a PDF inside the library, laid out again at A4.
 *
 * The document is read by the same reader that turns a DOCX into an EPUB — the same paragraphs,
 * headings, bold and italic runs, lists, tables, pictures and footnotes — and that text is laid out
 * here once more, page by page, in the face he reads in. Nothing of Word's own rendering is chased:
 * a table row that falls at the foot of a page moves whole to the next one, and a floating object
 * with text wrapped around it is not placed at all.
 */
object DocxToPdf {

    /** How the conversion ended, so the app can say what it cost on his own phone. */
    data class Outcome(val bytes: ByteArray, val millis: Long, val peakBytes: Long)

    fun convert(
        context: Context,
        docx: ByteArray,
        title: String,
        look: PdfLook = PdfLook(page = "a4"),
        onProgress: (Float) -> Unit = {},
    ): Result<Outcome> = runCatching {
        val started = System.currentTimeMillis()
        val epub = DocxToEpub.toEpubBytes(docx, title).getOrThrow()
        val temp = File(context.cacheDir, "docx-to-pdf.epub")
        temp.writeBytes(epub)
        val document = PdfDocument()
        try {
            draw(context, temp, look, document, onProgress)
            val out = ByteArrayOutputStream()
            document.writeTo(out)
            Outcome(out.toByteArray(), System.currentTimeMillis() - started, peak())
        } finally {
            document.close()
            temp.delete()
        }
    }

    private fun peak(): Long = runCatching { Debug.getNativeHeapAllocatedSize() }.getOrDefault(0L)

    // ---- the blocks the document is read into ---------------------------------

    private sealed interface Block
    private class Para(val runs: List<Run>, val heading: Int, val marker: String?) : Block
    private class Grid(val rows: List<List<List<Run>>>) : Block
    private class Pic(val bitmap: Bitmap) : Block
    private class Run(val text: String, val bold: Boolean, val italic: Boolean)

    // ---- reading one part of the book -----------------------------------------

    private fun blocks(html: String, base: String, zip: ZipFile): List<Block> {
        val body = html
            .replace(Regex("(?is)<head.*?</head>"), " ")
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("(?is)<!--.*?-->"), " ")

        val out = ArrayList<Block>()
        var runs = ArrayList<Run>()
        var bold = 0
        var italic = 0
        var heading = 0
        var marker: String? = null
        var list: String? = null
        var counted = 0
        var table: ArrayList<ArrayList<ArrayList<Run>>>? = null
        var row: ArrayList<ArrayList<Run>>? = null
        var cell: ArrayList<Run>? = null

        fun sink(): ArrayList<Run> = cell ?: runs

        fun flush() {
            val target = sink()
            if (target.isEmpty()) return
            if (cell != null) {
                // A cell is one paragraph: what is written in it stays on its own line.
                cell = target
                return
            }
            val text = target.toList()
            target.clear()
            out += Para(text, heading, marker)
            marker = null
        }

        fun add(text: String) {
            if (text.isEmpty()) return
            val target = sink()
            target += Run(text, bold > 0, italic > 0)
        }

        val tagPattern = Regex("(?s)<[^>]*>")
        var cursor = 0
        tagPattern.findAll(body).forEach { match ->
            add(clean(body.substring(cursor, match.range.first)))
            cursor = match.range.last + 1
            val tag = match.value
            val name = Regex("<\\s*/?\\s*([a-zA-Z0-9]+)").find(tag)?.groupValues?.get(1)?.lowercase()
                ?: return@forEach
            val closing = tag.startsWith("</")
            when (name) {
                "strong", "b" -> if (closing) bold = (bold - 1).coerceAtLeast(0) else bold++
                "em", "i" -> if (closing) italic = (italic - 1).coerceAtLeast(0) else italic++
                "img" -> if (!closing) {
                    flush()
                    val src = EpubToPdf.attr(tag, "src") ?: return@forEach
                    val path = EpubToPdf.resolve(base, src)
                    val bytes = runCatching {
                        zip.getEntry(path)?.let { e -> zip.getInputStream(e).use { it.readBytes() } }
                    }.getOrNull()
                    val bitmap = bytes?.let { picture(it) }
                    if (bitmap != null) out += Pic(bitmap)
                }
                "br" -> add("\n")
                "h1", "h2", "h3", "h4" -> {
                    if (closing) {
                        flush()
                        heading = 0
                    } else {
                        flush()
                        heading = (name.substring(1).toIntOrNull() ?: 1).coerceAtMost(3)
                    }
                }
                "ul", "ol" -> {
                    flush()
                    if (closing) {
                        list = null
                        counted = 0
                    } else {
                        list = name
                    }
                }
                "li" -> {
                    if (closing) {
                        flush()
                    } else {
                        flush()
                        marker = if (list == "ol") "${++counted}. " else "• "
                    }
                }
                "table" -> {
                    flush()
                    if (closing) {
                        val done = table
                        if (done != null && done.isNotEmpty()) out += Grid(done)
                        table = null
                        row = null
                        cell = null
                    } else {
                        table = ArrayList()
                    }
                }
                "tr" -> {
                    if (table == null) return@forEach
                    if (closing) {
                        val r = row
                        if (r != null && r.isNotEmpty()) table!!.add(r)
                        row = null
                        cell = null
                    } else {
                        row = ArrayList()
                        cell = null
                    }
                }
                "td", "th" -> {
                    if (table == null) return@forEach
                    if (closing) {
                        val c = cell
                        if (c != null) {
                            val clean = ArrayList(c)
                            if (row == null) row = ArrayList()
                            row!!.add(clean)
                        }
                        cell = null
                    } else {
                        cell = ArrayList()
                    }
                }
                "p", "div", "blockquote", "section", "article", "aside" -> {
                    if (closing) flush()
                }
                else -> Unit
            }
        }
        add(clean(body.substring(cursor)))
        flush()
        return out
    }

    /**
     * A picture no wider than a page: a phone photograph is decoded at a quarter of its size rather
     * than held whole in memory, because a chapter of them is what would empty his phone's.
     */
    private fun picture(bytes: ByteArray): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 1600) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }.getOrNull()

    private fun clean(raw: String): String = raw
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace(Regex("[ \\t\\u00A0]+"), " ")

    // ---- drawing the pages ----------------------------------------------------

    private fun draw(
        context: Context,
        epub: File,
        look: PdfLook,
        document: PdfDocument,
        onProgress: (Float) -> Unit,
    ) {
        val face = EpubToPdf.typeface(context, look)
        val pageW = 595
        val pageH = 842
        val margin = look.marginPt
        val contentW = (pageW - 2 * margin).coerceAtLeast(80f)
        val bottom = pageH - margin

        var number = 1
        var page = document.startPage(info(pageW, pageH, number))
        var canvas: Canvas = page.canvas
        var y = margin

        fun newPage() {
            document.finishPage(page)
            number++
            page = document.startPage(info(pageW, pageH, number))
            canvas = page.canvas
            y = margin
        }

        fun room(): Float = bottom - y

        val parts = EpubToPdf.spine(epub)
        ZipFile(epub).use { zip ->
            parts.forEachIndexed { index, entry ->
                val html = runCatching {
                    zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull() ?: return@forEachIndexed
                val base = entry.name.substringBeforeLast('/', "")
                blocks(html, base, zip).forEach { block ->
                    when (block) {
                        is Para -> {
                            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                typeface = face
                                textSize = when (block.heading) {
                                    1 -> look.sizePt * 1.5f
                                    2 -> look.sizePt * 1.3f
                                    3 -> look.sizePt * 1.15f
                                    else -> look.sizePt
                                }
                                color = Color.BLACK
                            }
                            val text = styled(block.runs)
                            val arabic = arabic(text)
                            val align = when (look.align) {
                                "center" -> Layout.Alignment.ALIGN_CENTER
                                else -> Layout.Alignment.ALIGN_NORMAL
                            }
                            val indent = if (block.marker != null) look.sizePt * 1.2f else 0f
                            val width = (contentW - indent).toInt().coerceAtLeast(40)
                            val builder = StaticLayout.Builder
                                .obtain(text, 0, text.length, paint, width)
                                .setAlignment(align)
                                .setLineSpacing(0f, look.lineSpacing)
                                .setIncludePad(false)
                                .setTextDirection(
                                    if (arabic) TextDirectionHeuristics.RTL
                                    else TextDirectionHeuristics.LTR,
                                )
                            if (look.align == "justify") {
                                builder.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                            }
                            val layout = builder.build()
                            var line = 0
                            while (line < layout.lineCount) {
                                if (room() <= look.sizePt && y > margin) newPage()
                                var last = line
                                while (last < layout.lineCount &&
                                    layout.getLineBottom(last) - layout.getLineTop(line) <= room()
                                ) {
                                    last++
                                }
                                if (last == line) last = line + 1
                                canvas.save()
                                canvas.translate(margin + indent, y)
                                canvas.clipRect(0f, 0f, width.toFloat(), room())
                                canvas.translate(0f, -layout.getLineTop(line).toFloat())
                                layout.draw(canvas)
                                canvas.restore()
                                y += (layout.getLineBottom(last - 1) - layout.getLineTop(line)).toFloat()
                                line = last
                                if (line < layout.lineCount) newPage()
                            }
                            y += if (block.heading > 0) look.sizePt * 0.8f else look.sizePt * 0.35f
                        }
                        is Pic -> {
                            val maxH = pageH - 2 * margin
                            var w = contentW
                            var h = w * block.bitmap.height / block.bitmap.width
                            if (h > maxH) {
                                h = maxH
                                w = h * block.bitmap.width / block.bitmap.height
                            }
                            if (y + h > bottom && y > margin) newPage()
                            val left = margin + (contentW - w) / 2f
                            canvas.drawBitmap(
                                block.bitmap,
                                null,
                                RectF(left, y, left + w, y + h),
                                Paint(Paint.FILTER_BITMAP_FLAG),
                            )
                            y += h + look.sizePt * 0.6f
                        }
                        is Grid -> {
                            val columns = block.rows.maxOfOrNull { it.size } ?: 0
                            if (columns == 0) return@forEach
                            val colW = contentW / columns
                            val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                typeface = face
                                textSize = look.sizePt * 0.9f
                                color = Color.BLACK
                            }
                            val line = Paint().apply {
                                style = Paint.Style.STROKE
                                strokeWidth = 0.7f
                                color = Color.GRAY
                            }
                            block.rows.forEach { cells ->
                                val layouts = cells.map { runs ->
                                    val text = styled(runs)
                                    val builder = StaticLayout.Builder
                                        .obtain(text, 0, text.length, cellPaint, (colW - 8f).toInt().coerceAtLeast(20))
                                        .setIncludePad(false)
                                        .setTextDirection(
                                            if (arabic(text)) TextDirectionHeuristics.RTL
                                            else TextDirectionHeuristics.LTR,
                                        )
                                    builder.build()
                                }
                                val height = (layouts.maxOfOrNull { it.height } ?: 0).toFloat() + 8f
                                if (y + height > bottom && y > margin) newPage()
                                var x = margin
                                layouts.forEach { layout ->
                                    val top = y + 4f
                                    canvas.save()
                                    canvas.translate(x + 4f, top)
                                    canvas.clipRect(0f, 0f, colW - 8f, height)
                                    layout.draw(canvas)
                                    canvas.restore()
                                    canvas.drawRect(x, y, x + colW, y + height, line)
                                    x += colW
                                }
                                y += height
                            }
                            y += look.sizePt * 0.6f
                        }
                    }
                }
                onProgress((index + 1).toFloat() / parts.size.coerceAtLeast(1))
            }
        }
        document.finishPage(page)
    }

    /** The paragraph's runs as one string, with the face's own bold and italic where he had them. */
    private fun styled(runs: List<Run>): SpannableString {
        val text = StringBuilder()
        val spans = ArrayList<Triple<Int, Int, Int>>()
        for (run in runs) {
            val start = text.length
            text.append(run.text)
            val end = text.length
            if (end > start) {
                when {
                    run.bold && run.italic -> spans += Triple(start, end, Typeface.BOLD_ITALIC)
                    run.bold -> spans += Triple(start, end, Typeface.BOLD)
                    run.italic -> spans += Triple(start, end, Typeface.ITALIC)
                }
            }
        }
        val out = SpannableString(text.toString())
        for ((start, end, style) in spans) {
            out.setSpan(StyleSpan(style), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return out
    }

    private fun arabic(text: CharSequence): Boolean {
        for (i in text.indices) {
            val c = text[i]
            if (c in '\u0600'..'\u06FF' || c in '\u0750'..'\u077F') return true
            if (c.isLetter()) return false
        }
        return false
    }

    private fun info(width: Int, height: Int, number: Int): PdfDocument.PageInfo =
        PdfDocument.PageInfo.Builder(width, height, number).create()
}
