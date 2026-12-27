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
    data class Outcome(
        val bytes: ByteArray,
        val millis: Long,
        val peakBytes: Long,
        /** How many pages were written. */
        val pages: Int = 0,
        /** True when the document was longer than [MAX_PAGES] and the rest was not converted. */
        val truncated: Boolean = false,
    )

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
            val drawn = draw(context, temp, look, document, onProgress)
            val out = ByteArrayOutputStream()
            document.writeTo(out)
            Outcome(
                out.toByteArray(),
                System.currentTimeMillis() - started,
                peak(),
                drawn.pages,
                truncated = drawn.capped,
            )
        } finally {
            document.close()
            temp.delete()
        }
    }

    /**
     * The first page of the same document, drawn as a picture. It is built by the same writer with
     * the same look, and the writer stops after that page, so what he is shown is what he will get
     * rather than an imitation of it.
     */
    fun preview(
        context: Context,
        docx: ByteArray,
        title: String,
        look: PdfLook = PdfLook(page = "a4"),
    ): Bitmap? = runCatching {
        val epub = DocxToEpub.toEpubBytes(docx, title).getOrThrow()
        val temp = File(context.cacheDir, "docx-preview-${System.nanoTime()}.epub")
        temp.writeBytes(epub)
        try {
            previewOnce(context, temp, look)
        } finally {
            runCatching { temp.delete() }
        }
    }.getOrNull()

    private fun previewOnce(context: Context, epub: File, look: PdfLook): Bitmap? {
        val out = File(context.cacheDir, "docx-preview-${System.nanoTime()}.pdf")
        val document = PdfDocument()
        try {
            draw(context, epub, look, document, {}, 1)
            java.io.FileOutputStream(out).use { document.writeTo(it) }
            android.graphics.pdf.PdfRenderer(
                android.os.ParcelFileDescriptor.open(
                    out,
                    android.os.ParcelFileDescriptor.MODE_READ_ONLY,
                ),
            ).use { renderer ->
                if (renderer.pageCount <= 0) return null
                renderer.openPage(0).use { page ->
                    val width = 760
                    val height = (page.height.toFloat() * width / page.width).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    Canvas(bitmap).drawColor(Color.WHITE)
                    page.render(
                        bitmap,
                        null,
                        null,
                        android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
                    )
                    return bitmap
                }
            }
        } finally {
            document.close()
            runCatching { out.delete() }
        }
    }

    /** A document longer than this is not a document any more: the writer stops here. */
    private const val MAX_PAGES = 4000

    private fun peak(): Long = runCatching { Debug.getNativeHeapAllocatedSize() }.getOrDefault(0L)

    // ---- the blocks the document is read into ---------------------------------

    private sealed interface Block
    private class Para(
        val runs: List<Run>,
        val heading: Int,
        val marker: String?,
        /** The notes whose markers stand in this paragraph: they print at the foot of its page. */
        val notes: List<String> = emptyList(),
        /** True when the whole paragraph is set in bold: the book saying "this is a title". */
        val strong: Boolean = false,
    ) : Block

    private class Grid(val rows: List<List<List<Run>>>) : Block
    private class Pic(val bitmap: Bitmap) : Block
    private class Run(val text: String, val bold: Boolean, val italic: Boolean)

    // ---- reading one part of the book -----------------------------------------

    private fun blocks(
        html: String,
        base: String,
        zip: ZipFile,
        notes: Set<String> = emptySet(),
    ): List<Block> {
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
        // The notes whose markers stand in the paragraph being read: they print at its foot.
        var pending = ArrayList<String>()
        // Whether the paragraph about to be read is the caption of the picture before it: a
        // caption set in bold is still a caption, not a title.
        val captions = Captions()
        var list: String? = null
        var counted = 0
        var table: ArrayList<ArrayList<ArrayList<Run>>>? = null
        var row: ArrayList<ArrayList<Run>>? = null
        var cell: ArrayList<Run>? = null

        fun sink(): ArrayList<Run> = cell ?: runs

        fun flush() {
            val target = sink()
            if (target.isEmpty()) {
                // A paragraph that carried nothing is the end of the picture's own paragraph: what
                // comes after it is the next paragraph of the book, not a caption under the picture.
                captions.paragraph()
                return
            }
            if (cell != null) {
                // A cell is one paragraph: what is written in it stays on its own line.
                cell = target
                return
            }
            val text = target.toMutableList()
            target.clear()
            // A break at the end of a paragraph leaves an empty line nobody asked for.
            while (text.isNotEmpty()) {
                val last = text.last()
                if (last.text.isEmpty()) {
                    text.removeAt(text.size - 1)
                    continue
                }
                if (!last.text.endsWith('\n')) break
                text[text.size - 1] = Run(last.text.trimEnd('\n'), last.bold, last.italic)
                break
            }
            if (text.isEmpty()) {
                captions.paragraph()
                return
            }
            // The line a title would stand on: what is set before the first break inside the
            // paragraph, because a break means the body starts there.
            var lead = StringBuilder()
            var leadBold = true
            for (run in text) {
                val piece = run.text.substringBefore('\n')
                lead.append(piece)
                if (piece.isNotEmpty() && !run.bold) leadBold = false
                if (run.text.contains('\n')) break
            }
            val strong = titleLike(lead.toString(), leadBold, marker != null, captions.isCaption())
            out += Para(text, heading, marker, pending.toList(), strong)
            pending = ArrayList()
            marker = null
            captions.paragraph()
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
                    if (bitmap != null) {
                        out += Pic(bitmap)
                        captions.picture()
                    }
                }
                "br" -> add("\n")
                "a" -> if (!closing) {
                    // The marker of a note: the paragraph keeps the id, so the note is printed on
                    // the page the marker landed on rather than the page it was written on.
                    val id = EpubToPdf.attr(tag, "href")?.removePrefix("#")
                    if (id != null && id in notes && id !in pending) pending += id
                }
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

    /**
     * The notes, taken out of the pages they were written on and kept by the id their markers point
     * at. A note is not a paragraph of the book: it is printed at the foot of the page that calls
     * it, and it is never cut — what does not fit the foot of its own page moves to the next one.
     */
    internal fun extractNotes(html: String, into: MutableMap<String, String>): String {
        val aside = Regex("(?is)<aside\\b[^>]*class\\s*=\\s*\"mk-note\"[^>]*>.*?</aside>")
        val blank = ArrayList<String>()
        var out = aside.replace(html) { match ->
            val open = Regex("(?is)^<aside\\b[^>]*>").find(match.value)?.value ?: ""
            val id = EpubToPdf.attr(open, "id")
            if (id != null) {
                val body = match.value
                    .replace(Regex("(?is)^<aside\\b[^>]*>"), " ")
                    .replace(Regex("(?is)</aside>\\s*$"), " ")
                    .replace(Regex("(?is)<[^>]*>"), " ")
                val text = clean(body).replace(Regex("\\s+"), " ").trim()
                if (text.isNotEmpty()) into[id] = text else blank += id
            }
            " "
        }
        // A note with nothing in it leaves no marker behind: a marker pointing at nothing is worse
        // than no marker at all.
        for (id in blank) {
            val escaped = Regex.escape(id)
            out = out.replace(
                Regex(
                    "(?is)<sup\\b[^>]*>\\s*<a\\b[^>]*href\\s*=\\s*\"#" + escaped +
                        "\"[^>]*>.*?</a>\\s*</sup>",
                ),
                " ",
            )
            out = out.replace(
                Regex("(?is)<a\\b[^>]*href\\s*=\\s*\"#" + escaped + "\"[^>]*>.*?</a>"),
                " ",
            )
        }
        return out
    }

    /**
     * The markers in the text, numbered the way the notes are printed. A document's own numbering is
     * not the order its notes stand in once the pages are laid out again, so both sides are given
     * the same number here.
     */
    internal fun numberReferences(html: String, numbers: Map<String, Int>): String {
        if (numbers.isEmpty()) return html
        // One pass over the page, not one pass per note: a book with a note on every page is a
        // book whose conversion would otherwise cost more in re-reading the page than in reading it.
        val marker = Regex(
            "(?is)(<a\\b[^>]*href\\s*=\\s*\"#)([^\"]+)(\"[^>]*>)(.*?)(</a>)",
        )
        return marker.replace(html) { match ->
            val number = numbers[match.groupValues[2]]
            if (number == null) {
                match.value
            } else {
                match.groupValues[1] + match.groupValues[2] + match.groupValues[3] +
                    number + match.groupValues[5]
            }
        }
    }

    /**
     * Whether the paragraph being read is the caption of the picture before it. A picture that
     * stands in a paragraph of its own leaves no caption behind: the paragraph after it is the next
     * paragraph of the book, and a title there is a title.
     */
    internal class Captions {
        private var after = false

        /** A picture was just read. */
        fun picture() {
            after = true
        }

        /** A paragraph ended — with words, or with nothing at all. */
        fun paragraph() {
            after = false
        }

        /** Whether the paragraph about to be read stands under that picture. */
        fun isCaption(): Boolean = after
    }

    /** The longest line set whole in bold that is still a title rather than a paragraph of prose. */
    const val TITLE_MOST = 40

    /**
     * Whether a paragraph is the book's own way of writing a title: set whole in bold, and short.
     * A list item, a caption under a picture, a sentence that ends like a sentence and a line of
     * prose are not titles, however bold they are. A line that names a chapter in the words Arabic
     * books use gets the longer length that rule already allows.
     */
    internal fun titleLike(
        text: String,
        bold: Boolean,
        listItem: Boolean,
        afterPicture: Boolean,
    ): Boolean {
        if (!bold || listItem || afterPicture) return false
        val line = Chapter.plain(text)
        if (line.isEmpty() || Chapter.endsSentence(line)) return false
        val named = Chapter.OPENERS.any { line.startsWith(it) }
        return line.length <= if (named) Chapter.MOST else TITLE_MOST
    }

    private fun clean(raw: String): String = raw
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace(Regex("[ \\t\\u00A0]+"), " ")

    // ---- drawing the pages ----------------------------------------------------

    /** What the writer did: how many pages it wrote, and whether the ceiling stopped it. */
    private class Drawn(val pages: Int, val capped: Boolean)

    private fun draw(
        context: Context,
        epub: File,
        look: PdfLook,
        document: PdfDocument,
        onProgress: (Float) -> Unit,
        limit: Int = Int.MAX_VALUE,
    ): Drawn {
        val face = EpubToPdf.typeface(context, look)
        val (pageW, pageH) = pageSize(look.page)
        val margin = look.marginPt
        val contentW = (pageW.toFloat() - 2 * margin).coerceAtLeast(80f)
        val noteGap = look.sizePt * 0.5f
        // The whole book is placed before a line is drawn: the pager decides, the canvas obeys.
        val pager = Pager(pageH.toFloat(), margin, noteGap, look.sizePt * 0.8f)
        val notesById = LinkedHashMap<String, String>()
        val noteLayouts = HashMap<String, StaticLayout>()

        fun noteLayout(text: String): StaticLayout {
            val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = face
                textSize = look.sizePt * 0.72f
                color = Color.BLACK
            }
            return StaticLayout.Builder
                .obtain(text, 0, text.length, small, contentW.toInt())
                .setLineSpacing(0f, 1.25f)
                .setIncludePad(false)
                .setTextDirection(
                    if (arabic(text)) TextDirectionHeuristics.RTL
                    else TextDirectionHeuristics.LTR,
                )
                .build()
        }

        var drawnPage = 0
        var page = document.startPage(info(pageW, pageH, 1))
        var canvas = page.canvas
        var written = 0
        var stopped = false
        var capped = false

        /** The notes of a page, at its foot, under a hairline — the way a book prints them. */
        fun drawNotes(which: Int) {
            val ids = pager.notesOf(which)
            if (ids.isEmpty()) return
            var total = 0f
            for (id in ids) {
                total += (noteLayouts[id]?.height?.toFloat() ?: 0f) + noteGap
                // The line that says the note moved is part of what the foot has to hold.
                if (pager.movedNote(id)) total += look.sizePt * 0.8f
            }
            var at = pageH - margin - total
            val rule = Paint().apply { color = 0x66000000; strokeWidth = 0.6f }
            canvas.drawLine(
                margin, at - look.sizePt * 0.45f,
                margin + contentW, at - look.sizePt * 0.45f, rule,
            )
            for (id in ids) {
                val layout = noteLayouts[id] ?: continue
                if (pager.movedNote(id)) {
                    // It would not fit the foot of the page its marker is on: it stands here, and
                    // the page says that it moved rather than cutting a word of it.
                    val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0x99000000.toInt()
                        textSize = look.sizePt * 0.62f
                        typeface = face
                    }
                    canvas.drawText("حاشية متنقّلة", margin, at + look.sizePt * 0.55f, label)
                    at += look.sizePt * 0.8f
                }
                canvas.save()
                canvas.translate(margin, at)
                layout.draw(canvas)
                canvas.restore()
                at += layout.height + noteGap
            }
        }

        /** Finishes the page being drawn and opens the pages up to the one the plan asks for. */
        fun goTo(target: Int) {
            while (!stopped && drawnPage < target) {
                drawNotes(drawnPage)
                document.finishPage(page)
                written++
                drawnPage++
                // A document longer than this is not a document any more, and a runaway build has
                // to stop somewhere — the same ceiling the EPUB writer keeps.
                if (written >= limit || written >= MAX_PAGES) {
                    // The ceiling counts as reached only when it is what stopped the writing: a
                    // document of exactly that many pages is a whole document.
                    if (written >= MAX_PAGES && limit > MAX_PAGES) capped = true
                    stopped = true
                    return
                }
                page = document.startPage(info(pageW, pageH, drawnPage + 1))
                canvas = page.canvas
            }
        }

        val parts = EpubToPdf.spine(epub)
        ZipFile(epub).use { zip ->
            parts.forEachIndexed { index, entry ->
                val raw = runCatching {
                    zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull() ?: return@forEachIndexed
                // The notes are taken out of the page they were written on and kept by the id the
                // text refers to them with: they are printed at the foot of the page that refers.
                val html = extractNotes(raw, notesById)
                // The markers are numbered as the notes are printed: a note taken out of its page
                // is found under the number that stands in the text.
                val numbers = LinkedHashMap<String, Int>()
                notesById.keys.forEachIndexed { i, id -> numbers[id] = i + 1 }
                val numbered = numberReferences(html, numbers)
                val base = entry.name.substringBeforeLast('/', "")
                blocks(numbered, base, zip, notesById.keys).forEach { block ->
                    if (stopped) return@forEach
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
                            // The marker is part of the line: it is set in the indent that was
                            // kept for it, and it reads in the direction the paragraph reads.
                            val marked = if (block.marker != null) {
                                listOf(Run(block.marker, false, false)) + block.runs
                            } else {
                                block.runs
                            }
                            val text = styled(marked)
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
                            if (layout.lineCount == 0) return@forEach
                            val heights = FloatArray(layout.lineCount) {
                                (layout.getLineBottom(it) - layout.getLineTop(it)).toFloat()
                            }
                            val notes = ArrayList<Pair<String, Float>>()
                            for (id in block.notes) {
                                val body = notesById[id] ?: continue
                                // The note carries the number of its own marker, so a note printed
                                // on the page after its marker can still be found.
                                val note = noteLayout("${notesById.keys.indexOf(id) + 1}. " + body)
                                noteLayouts[id] = note
                                notes += id to note.height.toFloat()
                            }
                            // A heading, a chapter line, or a paragraph set whole in bold opens a
                            // page of its own; a bold word inside a sentence does not.
                            val starts = Chapter.starts(
                                block.heading,
                                text.toString().substringBefore('\n'),
                            ) || block.strong
                            val slices = pager.placeParagraph(heights, notes, starts)
                            for (slice in slices) {
                                if (stopped) break
                                goTo(slice.page)
                                if (stopped) break
                                canvas.save()
                                canvas.translate(margin + indent, slice.top)
                                canvas.clipRect(0f, 0f, width.toFloat(), slice.height)
                                canvas.translate(0f, -layout.getLineTop(slice.first).toFloat())
                                layout.draw(canvas)
                                canvas.restore()
                            }
                            pager.advance(if (block.heading > 0) look.sizePt * 0.8f else look.sizePt * 0.35f)
                        }
                        is Pic -> {
                            val maxH = pageH - 2 * margin
                            var w = contentW
                            var h = w * block.bitmap.height / block.bitmap.width
                            if (h > maxH) {
                                h = maxH
                                w = h * block.bitmap.width / block.bitmap.height
                            }
                            val top = pager.placePicture(h)
                            goTo(pager.page)
                            if (stopped) return@forEach
                            val left = margin + (contentW - w) / 2f
                            canvas.drawBitmap(
                                block.bitmap,
                                null,
                                RectF(left, top, left + w, top + h),
                                Paint(Paint.FILTER_BITMAP_FLAG),
                            )
                            pager.advance(look.sizePt * 0.6f)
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
                                if (stopped) return@forEach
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
                                if (pager.room() < height) {
                                    pager.newPage()
                                    goTo(pager.page)
                                    if (stopped) return@forEach
                                }
                                val top = pager.y
                                var x = margin
                                layouts.forEach { layout ->
                                    canvas.save()
                                    canvas.translate(x + 4f, top + 4f)
                                    canvas.clipRect(0f, 0f, colW - 8f, height)
                                    layout.draw(canvas)
                                    canvas.restore()
                                    canvas.drawRect(x, top, x + colW, top + height, line)
                                    x += colW
                                }
                                pager.advance(height)
                            }
                            pager.advance(look.sizePt * 0.6f)
                        }
                    }
                }
                if (stopped) return@use
                onProgress((index + 1).toFloat() / parts.size.coerceAtLeast(1))
            }
        }
        if (!stopped) {
            // A note carried off the last page still has to be printed: the book does not end with
            // a marker pointing at nothing.
            if (pager.hasCarried()) pager.newPage()
            goTo(pager.page)
            if (!stopped) {
                drawNotes(pager.page)
                document.finishPage(page)
                written++
            }
        }
        return Drawn(written, capped)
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
