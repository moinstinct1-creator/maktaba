package app.maktaba.reader.convert

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.maktaba.reader.data.Fonts
import java.io.File
import java.util.zip.ZipFile

/**
 * The look he chooses before a book becomes a PDF. PDF cannot be edited afterwards, so every one
 * of these is a real setting the writer honours page after page, not a decoration.
 */
data class PdfLook(
    val font: String = "amiri",
    val sizePt: Float = 14f,
    val weight: Float = 1f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val marginPt: Float = 48f,
    val lineSpacing: Float = 1.6f,
    val align: String = "justify",
    val page: String = "a5",
)

/**
 * EPUB to PDF with Android's own PDF writer: every line is laid out here, so the face, its size,
 * its weight and style, the margins, the line spacing, the alignment and the page size are exactly
 * what he chose, and the font rides in the file (the writer embeds the subset it draws with).
 * Pictures inside the book are drawn in place.
 */
object EpubToPdf {

    /**
     * One build at a time. The preview is rebuilt on every change of a setting, and a slider sends
     * many changes a second; two builds at once mean two documents and two pictures in memory, and
     * on a phone that is a dead app rather than a slow one.
     */
    private val building = Any()

    /** A book longer than this is not a book any more, and a runaway build must stop somewhere. */
    private const val MAX_PAGES = 4000

    internal sealed interface Block
    internal class Para(
        val text: String,
        val heading: Int,
        /** The notes this paragraph's marker points at, in the order they are marked. */
        val notes: List<String> = emptyList(),
        /** Where each of [notes] sits in [text], as a character offset. */
        val marks: List<Int> = emptyList(),
        /** The list marker this paragraph is an item of, when it is one: "•" or "١.". */
        val marker: String? = null,
        /** True when the whole paragraph is bold: a title set that way instead of a heading tag. */
        val strong: Boolean = false,
    ) : Block

    /** What the book gave the writer to break pages on: headings, and titles set bold. */
    class Counts {
        var headings = 0
        var bold = 0
    }

    /** A table as the book holds it: rows of cells, each cell its own text. */
    internal class Table(val rows: List<List<String>>) : Block

    internal class Pic(val bitmap: Bitmap) : Block

    /** A note as the book holds it: its own text, kept to be printed under the page it belongs to. */
    internal class Note(val id: String, val text: String) : Block

    const val KEEPS = "يبقى: النصّ، والعناوين بمستوياتها، والتشديد، والجداول شبكةً بحدود، " +
        "والقوائم بعلامتها وترقيمها، والصور، والحواشي أسفل الصفحة التي تحمل علامتها."

    const val LOSS = "يضيع: شكل الكتاب كما صمّمه ناشره من الخطوط والألوان والهوامش، " +
        "فالصفحة تُبنى بالخطّ والحجم والهوامش التي تختارها الآن."

    const val LIMIT = "وما لا تحمله الصيغة: الرسم المتجه يخرج صورةً نقطية، فلا يبقى منه إلا شكله."

    fun convert(
        context: Context,
        file: File,
        title: String,
        look: PdfLook,
        onProgress: (Float) -> Unit = {},
        onCounts: (Counts) -> Unit = {},
    ): Result<Uri> = runCatching {
        synchronized(building) {
        val counts = Counts()
        val document = build(context, file, look, Int.MAX_VALUE, onProgress, counts)
        onCounts(counts)
        try {
            save(context, document, name(title))
        } finally {
            document.close()
        }
        }
    }

    /**
     * The first page of the same document, drawn as a picture. It is built by the same writer with
     * the same look, and the writer stops after that page, so what he is shown is what he will get
     * rather than an imitation of it.
     */
    fun preview(context: Context, file: File, look: PdfLook): Bitmap? = runCatching {
        synchronized(building) { previewOnce(context, file, look) }
    }.getOrNull()

    private fun previewOnce(context: Context, file: File, look: PdfLook): Bitmap? {
        // A name of its own per preview: a file another preview is still reading must never be
        // written over, which is how a picture of a half-written page used to come back.
        val out = File(context.cacheDir, "convert-preview-${System.nanoTime()}.pdf")
        val document = build(context, file, look, 1, {})
        try {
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
                    val height = (page.height.toFloat() * width / page.width)
                        .toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    android.graphics.Canvas(bitmap).drawColor(Color.WHITE)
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

    /** The pages themselves, built by the writer. [limit] stops it after that many pages. */
    private fun build(
        context: Context,
        file: File,
        look: PdfLook,
        limit: Int,
        onProgress: (Float) -> Unit,
        counts: Counts = Counts(),
    ): PdfDocument {
        val typeface = typeface(context, look)
        val document = PdfDocument()
        run {
            val pages = spine(file)
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = typeface
                textSize = look.sizePt
                color = Color.BLACK
            }
            val align = when (look.align) {
                "center" -> Layout.Alignment.ALIGN_CENTER
                "start" -> Layout.Alignment.ALIGN_NORMAL
                else -> Layout.Alignment.ALIGN_NORMAL
            }
            val justify = look.align == "justify"
            val (pageW, pageH) = pageSize(look.page)
            // The margins are the reader's to choose, and a margin that leaves no room is refused
            // rather than quietly squeezed: a page of nothing is worse than a word of explanation.
            val contentW = pageW - 2 * look.marginPt
            require(contentW >= 60f) { "الهوامش تترك للصفحة ${contentW.toInt()} نقطة، لا تكفي سطرًا" }
            val contentH = pageH - 2 * look.marginPt
            require(contentH >= 60f) { "الهوامش تترك للصفحة ${contentH.toInt()} نقطة في الارتفاع" }

            val noteGap = look.sizePt * 0.5f
            // The whole book is placed before a line is drawn: the pager decides, the canvas obeys.
            val pager = Pager(pageH.toFloat(), look.marginPt, noteGap, look.sizePt * 0.8f)
            val notesById = LinkedHashMap<String, String>()
            val noteLayouts = HashMap<String, StaticLayout>()

            fun noteLayout(text: String): StaticLayout {
                val small = TextPaint(paint)
                small.textSize = look.sizePt * 0.72f
                return StaticLayout.Builder
                    .obtain("$text", 0, text.length, small, contentW.toInt())
                    .setLineSpacing(0f, 1.25f)
                    .setIncludePad(false)
                    .build()
            }

            var drawnPage = 0
            var page = document.startPage(info(pageW, pageH, 1))
            var canvas = page.canvas
            var pagesWritten = 0
            var stopped = false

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
                var at = pageH - look.marginPt - total
                val rule = Paint().apply { color = 0x66000000; strokeWidth = 0.6f }
                canvas.drawLine(
                    look.marginPt, at - look.sizePt * 0.45f,
                    look.marginPt + contentW, at - look.sizePt * 0.45f, rule,
                )
                for (id in ids) {
                    val layout = noteLayouts[id] ?: continue
                    if (pager.movedNote(id)) {
                        // It would not fit the foot of the page its marker is on: it stands here,
                        // and the page says that it moved rather than cutting a word of it.
                        val label = TextPaint(paint).apply {
                            color = 0x99000000.toInt()
                            textSize = look.sizePt * 0.62f
                        }
                        canvas.drawText("حاشية متنقّلة", look.marginPt, at + look.sizePt * 0.55f, label)
                        at += look.sizePt * 0.8f
                    }
                    canvas.save()
                    canvas.translate(look.marginPt, at)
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
                    pagesWritten++
                    drawnPage++
                    if (pagesWritten >= limit || pagesWritten >= MAX_PAGES) {
                        stopped = true
                        return
                    }
                    page = document.startPage(info(pageW, pageH, drawnPage + 1))
                    canvas = page.canvas
                }
            }

            ZipFile(file).use { zip ->
                // Notes first: a note is printed on the page its marker is on, so every note has to
                // be known before the first page is laid out.
                for (entry in pages) {
                    val html = runCatching {
                        zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                    }.getOrNull() ?: continue
                    for (block in blocks(
                        html,
                        entry.name.substringBeforeLast('/', ""),
                        zip,
                        notesById.keys.toList(),
                    )) {
                        if (block is Note) notesById[block.id] = block.text
                    }
                }
                pages.forEachIndexed { index, entry ->
                    if (stopped) return@forEachIndexed
                    val html = runCatching {
                        zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                    }.getOrNull() ?: return@forEachIndexed
                    val base = entry.name.substringBeforeLast('/', "")
                    blocks(html, base, zip, notesById.keys.toList()).forEach { block ->
                        if (stopped) return@forEach
                        when (block) {
                            is Para -> {
                                val marked = if (block.marker != null) {
                                    Para(block.marker + " " + block.text, block.heading)
                                } else {
                                    block
                                }
                                val layout = layoutOf(marked, paint, contentW, look, align, justify)
                                val gap = if (block.heading > 0) look.sizePt * 0.8f else look.sizePt * 0.35f
                                if (layout.lineCount == 0) {
                                    pager.advance(gap)
                                    return@forEach
                                }
                                // Each line's own height, measured from the layout that will be
                                // drawn, so a line is placed only where it fits whole.
                                val heights = FloatArray(layout.lineCount) {
                                    (layout.getLineBottom(it) - layout.getLineTop(it)).toFloat()
                                }
                                val notes = ArrayList<Pair<String, Float>>()
                                for (id in block.notes) {
                                    val text = notesById[id] ?: continue
                                    // The note carries the number of its own marker, so a note
                                    // printed away from its page can still be found.
                                    val note = noteLayout("${notesById.keys.indexOf(id) + 1}. " + text)
                                    noteLayouts[id] = note
                                    notes += id to note.height.toFloat()
                                }
                                // Three things open a page of their own: a heading the book
                                // declares, a short line that names a chapter in the words an
                                // Arabic book uses, and a paragraph set whole in bold — the book
                                // saying "this is a title". A bold word inside a sentence is not
                                // any of them: it is emphasis, and it stays in its line.
                                val chapter = Chapter.starts(block.heading, marked.text)
                                val startsPage = chapter || block.strong
                                if (chapter) counts.headings++ else if (block.strong) counts.bold++
                                val slices = pager.placeParagraph(heights, notes, startsPage)
                                for (slice in slices) {
                                    goTo(slice.page)
                                    if (stopped) break
                                    canvas.save()
                                    canvas.translate(look.marginPt, slice.top)
                                    canvas.clipRect(0f, 0f, contentW, slice.height)
                                    canvas.translate(0f, -layout.getLineTop(slice.first).toFloat())
                                    layout.draw(canvas)
                                    canvas.restore()
                                }
                                pager.advance(gap)
                            }
                            is Note -> Unit
                            is Table -> {
                                val columns = block.rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                                val cellW = contentW.toFloat() / columns
                                val pad = look.sizePt * 0.35f
                                val cellPaint = TextPaint(paint).apply { textSize = look.sizePt * 0.88f }
                                val grid = Paint().apply {
                                    style = Paint.Style.STROKE
                                    strokeWidth = 0.7f
                                    color = 0x88000000.toInt()
                                }
                                for (cells in block.rows) {
                                    val layouts = (0 until columns).map { column ->
                                        val text = cells.getOrNull(column).orEmpty()
                                        StaticLayout.Builder
                                            .obtain(text, 0, text.length, cellPaint, (cellW - 2 * pad).toInt())
                                            .setLineSpacing(0f, 1.2f)
                                            .setIncludePad(false)
                                            .build()
                                    }
                                    val rowH = layouts.maxOfOrNull { it.height.toFloat() } ?: 0f
                                    val top = pager.placePicture(rowH + 2 * pad)
                                    goTo(pager.page)
                                    if (stopped) return@forEach
                                    canvas.drawRect(
                                        look.marginPt, top, look.marginPt + contentW, top + rowH + 2 * pad, grid,
                                    )
                                    for (column in 1 until columns) {
                                        val x = look.marginPt + column * cellW
                                        canvas.drawLine(x, top, x, top + rowH + 2 * pad, grid)
                                    }
                                    // The first column of an Arabic table is the rightmost.
                                    layouts.forEachIndexed { column, cell ->
                                        canvas.save()
                                        canvas.translate(
                                            look.marginPt + contentW - (column + 1) * cellW + pad,
                                            top + pad,
                                        )
                                        cell.draw(canvas)
                                        canvas.restore()
                                    }
                                    pager.advance(look.sizePt * 0.2f)
                                }
                                pager.advance(look.sizePt * 0.5f)
                            }
                            is Pic -> {
                                val maxH = contentH.toFloat()
                                var w = contentW.toFloat()
                                var h = w * block.bitmap.height / block.bitmap.width
                                if (h > maxH) {
                                    h = maxH
                                    w = h * block.bitmap.width / block.bitmap.height
                                }
                                val top = pager.placePicture(h)
                                goTo(pager.page)
                                if (stopped) return@forEach
                                val left = look.marginPt + (contentW - w) / 2f
                                canvas.drawBitmap(
                                    block.bitmap,
                                    null,
                                    RectF(left, top, left + w, top + h),
                                    Paint(Paint.FILTER_BITMAP_FLAG),
                                )
                                pager.advance(look.sizePt * 0.6f)
                            }
                        }
                    }
                    onProgress((index + 1).toFloat() / pages.size)
                }
            }
            if (!stopped) {
                // A note carried off the last page still has to be printed: the book does not end
                // with a marker pointing at nothing.
                if (pager.hasCarried()) {
                    pager.newPage()
                    goTo(pager.page)
                }
                if (!stopped) {
                    drawNotes(pager.page)
                    document.finishPage(page)
                    pagesWritten++
                }
            }
        }
        return document
    }

    private fun info(width: Int, height: Int, number: Int): PdfDocument.PageInfo =
        PdfDocument.PageInfo.Builder(width, height, number).create()

    private fun layoutOf(
        para: Para,
        paint: TextPaint,
        contentW: Float,
        look: PdfLook,
        align: Layout.Alignment,
        justify: Boolean,
    ): StaticLayout {
        val face = TextPaint(paint)
        face.textSize = when (para.heading) {
            1 -> look.sizePt * 1.5f
            2 -> look.sizePt * 1.3f
            3 -> look.sizePt * 1.15f
            else -> look.sizePt
        }
        if (para.strong) face.isFakeBoldText = true
        val builder = StaticLayout.Builder
            .obtain(para.text, 0, para.text.length, face, contentW.toInt())
            .setAlignment(align)
            .setLineSpacing(0f, look.lineSpacing)
            .setIncludePad(false)
        if (justify && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
        }
        return builder.build()
    }

    /**
     * The face he picked: one of the four we ship, a font he brought in, or one the phone already
     * has. The writer embeds whatever it draws with, so the file looks the same anywhere.
     */
    fun typeface(context: Context, look: PdfLook): Typeface {
        val style = when {
            look.bold && look.italic -> Typeface.BOLD_ITALIC
            look.bold -> Typeface.BOLD
            look.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val base: Typeface = when {
            look.font.startsWith("own:") -> {
                val name = look.font.removePrefix("own:")
                val fonts = Fonts(context)
                val font = fonts.list().firstOrNull { it.name == name }
                val file = font?.let { fonts.file(it) }
                if (file != null && file.exists()) {
                    runCatching { Typeface.createFromFile(file) }.getOrDefault(Typeface.SERIF)
                } else {
                    Typeface.SERIF
                }
            }
            look.font.startsWith("sys:") ->
                runCatching { Typeface.create(look.font.removePrefix("sys:"), style) }
                    .getOrDefault(Typeface.SERIF)
            look.font == "garamond" -> face(context, "fonts/EBGaramond.ttf")
            look.font == "inter" -> face(context, "fonts/Inter.ttf")
            look.font == "serif" -> Typeface.SERIF
            look.font == "sans" -> Typeface.SANS_SERIF
            else -> face(context, "fonts/Amiri-Regular.ttf")
        }
        val styled = runCatching { Typeface.create(base, style) }.getOrDefault(base)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // The weight slider is a real weight where the platform can carry one.
            runCatching {
                Typeface.create(
                    styled,
                    (look.weight.coerceIn(0.6f, 2f) * 500).toInt(),
                    look.italic,
                )
            }.getOrDefault(styled)
        } else {
            styled
        }
    }

    private fun face(context: Context, asset: String): Typeface =
        runCatching { Typeface.createFromAsset(context.assets, asset) }.getOrDefault(Typeface.SERIF)

    // ---- reading the book ----

    internal fun spine(file: File): List<java.util.zip.ZipEntry> = ZipFile(file).use { zip ->
        val container = zip.entryText("META-INF/container.xml") ?: ""
        val opfPath = Regex("<rootfile[^>]*full-path\\s*=\\s*\"([^\"]+)\"")
            .find(container)?.groupValues?.get(1)
        val opfEntry = when {
            opfPath != null && zip.getEntry(opfPath) != null -> zip.getEntry(opfPath)
            else -> zip.entries().asSequence().firstOrNull { it.name.endsWith(".opf", true) }
        } ?: return emptyList()
        val opf = zip.entryText(opfEntry.name) ?: return emptyList()
        val base = opfEntry.name.substringBeforeLast('/', "")
        val manifest = HashMap<String, String>()
        Regex("<item\\b[^>]*>").findAll(opf).forEach { match ->
            val tag = match.value
            val id = attr(tag, "id") ?: return@forEach
            val href = attr(tag, "href") ?: return@forEach
            manifest[id] = resolve(base, href)
        }
        val ordered = ArrayList<java.util.zip.ZipEntry>()
        Regex("<itemref\\b[^>]*>").findAll(opf).forEach { match ->
            val idref = attr(match.value, "idref") ?: return@forEach
            val path = manifest[idref] ?: return@forEach
            zip.getEntry(path)?.let { ordered += it }
        }
        if (ordered.isEmpty()) {
            zip.entries().asSequence()
                .filter { it.name.endsWith(".xhtml", true) || it.name.endsWith(".html", true) }
                .sortedBy { it.name }
                .forEach { ordered += it }
        }
        ordered
    }

    internal fun attr(tag: String, name: String): String? =
        Regex("\\b" + name + "\\s*=\\s*\"([^\"]*)\"").find(tag)?.groupValues?.get(1)
            ?: Regex("\\b" + name + "\\s*=\\s*'([^']*)'").find(tag)?.groupValues?.get(1)

    internal fun resolve(base: String, href: String): String {
        val clean = href.substringBefore('#')
        val decoded = runCatching { java.net.URLDecoder.decode(clean, "UTF-8") }.getOrDefault(clean)
        if (decoded.startsWith("/")) return decoded.removePrefix("/")
        val parts = ArrayList<String>()
        if (base.isNotEmpty()) parts += base.split('/')
        decoded.split('/').forEach { piece ->
            when (piece) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts += piece
            }
        }
        return parts.joinToString("/")
    }

    internal fun ZipFile.entryText(name: String): String? = runCatching {
        getEntry(name)?.let { entry -> getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) } }
    }.getOrNull()

    // ---- reading one part of the book ----

    internal fun blocks(
        html: String,
        base: String,
        zip: ZipFile,
        order: List<String> = emptyList(),
    ): List<Block> {
        val out = ArrayList<Block>()
        // A note is taken out of the running text first, and its place is kept: the marker in the
        // text will point at it, and it will be printed under the page that carries the marker.
        val notes = LinkedHashMap<String, String>()
        var body = html
            .replace(Regex("(?is)<head.*?</head>"), " ")
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("(?is)<!--.*?-->"), " ")
        for (pattern in listOf(NOTE_ASIDE, NOTE_DIV)) {
            body = pattern.replace(body) { match ->
                val id = attr(match.groupValues[1], "id").orEmpty()
                val text = clean(match.groupValues[2])
                if (id.isNotEmpty() && text.isNotEmpty()) notes[id] = text
                " "
            }
        }
        val buffer = StringBuilder()
        var heading = 0
        val referenced = ArrayList<String>()
        var markStart = -1
        var markId = ""
        var boldDepth = 0
        var plainChars = 0
        var anyBold = false

        var table: MutableList<MutableList<String>>? = null
        var row: MutableList<String>? = null
        val lists = ArrayList<Int?>()

        var cellOpen = false

        /** The text gathered so far belongs to the cell being read, not to a paragraph. */
        fun flushCell() {
            if (!cellOpen) return
            val cell = clean(buffer.toString())
            buffer.setLength(0)
            val cells = row ?: ArrayList<String>().also { row = it }
            cells += cell
            cellOpen = false
        }

        fun listMarker(): String {
            val top = lists.lastOrNull() ?: return "•"
            return if (top == null) "•" else arabic(top) + "."
        }

        fun flush(marker: String? = null) {
            if (table != null) {
                flushCell()
                return
            }
            val cleaned = clean(buffer.toString())
            buffer.setLength(0)
            val text = StringBuilder(cleaned.length)
            val marks = ArrayList<Int>()
            for (c in cleaned) {
                if (c != MARK) {
                    text.append(c)
                    continue
                }
                // The note's number stands in the text, the way a book prints it, and the same
                // number is printed under the page: a note is found from the marker that calls it.
                marks += text.length
                val id = referenced.getOrNull(marks.size - 1)
                val number = when {
                    id == null -> 0
                    order.contains(id) -> order.indexOf(id) + 1
                    else -> notes.keys.indexOf(id) + 1
                }
                if (number > 0) text.append(number)
            }
            if (text.isNotEmpty()) {
                // Whole and bold, with no ordinary word in it: the book is saying "this is a
                // title", and it is treated as one. A bold word inside a sentence is not.
                val strong = anyBold && plainChars == 0 && heading == 0
                out += Para(text.toString(), heading, referenced.toList(), marks, marker, strong)
            }
            boldDepth = 0
            plainChars = 0
            anyBold = false
            referenced.clear()
        }

        val tagPattern = Regex("(?s)<[^>]*>")
        var cursor = 0
        tagPattern.findAll(body).forEach { match ->
            val piece = body.substring(cursor, match.range.first)
            buffer.append(piece)
            if (boldDepth == 0) plainChars += piece.count { !it.isWhitespace() }
            cursor = match.range.last + 1
            val tag = match.value
            val name = Regex("<\\s*/?\\s*([a-zA-Z0-9]+)").find(tag)?.groupValues?.get(1)?.lowercase()
                ?: return@forEach
            val closing = tag.startsWith("</")
            when (name) {
                "img" -> {
                    flush()
                    val src = attr(tag, "src") ?: return@forEach
                    val path = resolve(base, src)
                    val bytes = runCatching {
                        zip.getEntry(path)?.let { e -> zip.getInputStream(e).use { it.readBytes() } }
                    }.getOrNull()
                    val bitmap = bytes?.let {
                        runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull()
                    }
                    if (bitmap != null) out += Pic(bitmap)
                }
                "a" -> {
                    // A note's marker: the book's own number is taken out and a place holder is
                    // left in its place, because a writer with real footnotes (Word) numbers them
                    // itself, and a writer without them prints the note under the page. The link
                    // is recognised on its opening tag, where the address is, and closed where it
                    // ends: a closing tag carries no address to recognise.
                    if (!closing) {
                        val href = attr(tag, "href").orEmpty()
                        val kind = attr(tag, "epub:type").orEmpty() + " " +
                            attr(tag, "class").orEmpty()
                        val id = href.removePrefix("#")
                        val isNote = href.startsWith("#") && notes.containsKey(id) &&
                            (kind.contains("note") || kind.contains("ref"))
                        markStart = if (isNote) buffer.length else -1
                        markId = if (isNote) id else ""
                    } else if (markStart >= 0) {
                        buffer.setLength(markStart)
                        markStart = -1
                        buffer.append(MARK)
                        if (markId.isNotEmpty() && markId !in referenced) referenced += markId
                        markId = ""
                    }
                }
                "ul", "ol" -> {
                    flush()
                    if (closing) {
                        if (lists.isNotEmpty()) lists.removeAt(lists.lastIndex)
                    } else {
                        lists += if (name == "ol") 0 else null
                    }
                }
                "li" -> {
                    if (closing) {
                        flush(listMarker())
                    } else {
                        flush()
                        val top = lists.lastOrNull()
                        if (top != null) lists[lists.lastIndex] = top + 1
                    }
                }
                "table" -> {
                    if (closing) {
                        flushCell()
                        row?.let { if (it.isNotEmpty()) table?.add(it) }
                        row = null
                        val rows = table
                        table = null
                        if (rows != null && rows.isNotEmpty()) out += Table(rows)
                    } else {
                        flush()
                        table = ArrayList()
                        row = null
                    }
                }
                "tr" -> {
                    if (closing) {
                        flushCell()
                        row?.let { if (it.isNotEmpty()) table?.add(it) }
                        row = null
                    } else {
                        row = ArrayList()
                    }
                }
                "td", "th" -> {
                    if (closing) {
                        flushCell()
                    } else {
                        buffer.setLength(0)
                        cellOpen = true
                    }
                }
                "strong", "b" -> {
                    boldDepth = if (closing) (boldDepth - 1).coerceAtLeast(0) else boldDepth + 1
                    if (!closing) anyBold = true
                }
                "br", "p", "div", "blockquote", "section", "article" -> flush()
                "h1", "h2", "h3", "h4", "h5", "h6" -> {
                    flush()
                    heading = if (closing) 0 else (name.substring(1).toIntOrNull() ?: 1).coerceIn(1, 6)
                }
                else -> Unit
            }
        }
        buffer.append(body.substring(cursor))
        flush()
        for ((id, text) in notes) out += Note(id, text)
        return out
    }

    /** A number as Arabic writes it. */
    private fun arabic(number: Int): String {
        val digits = "٠١٢٣٤٥٦٧٨٩"
        val text = number.toString()
        return buildString { for (c in text) append(if (c in '0'..'9') digits[c - '0'] else c) }
    }

    /** Where a note's marker stood in the text, until the cleaning of the text has been done. */
    private const val MARK = '\uE000'

    /** The elements that hold a note: an aside, or a div the book itself marks as a note. */
    private val NOTE_ASIDE = Regex("(?is)<aside\\b([^>]*)>(.*?)</aside>")
    private val NOTE_DIV = Regex(
        "(?is)<div\\b([^>]*class\\s*=\\s*\"[^\"]*(?:footnote|endnote|note)[^\"]*\"[^>]*)>(.*?)</div>",
    )

    private fun clean(raw: String): String = raw
        .replace(Regex("(?s)<[^>]*>"), " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace(Regex("[ \\t\\u00A0]+"), " ")
        .replace(Regex(" *\\n *"), " ")
        .trim()

    // ---- where it lands ----

    private fun name(title: String): String {
        val clean = title.trim().ifEmpty { "كتاب" }.replace(Regex("[/\\\\:*?\"<>|]"), " ")
        return clean.take(60) + ".pdf"
    }

    /**
     * Straight into التنزيلات, where he can find it. Android 10 and later go through MediaStore,
     * which needs no permission; older phones write to the app's own downloads folder.
     */
    private fun save(context: Context, document: PdfDocument, name: String): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("تعذّر إنشاء الملف في التنزيلات")
            resolver.openOutputStream(uri)?.use { document.writeTo(it) }
                ?: error("تعذّر الكتابة في التنزيلات")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "")
        dir.mkdirs()
        val out = File(dir, name)
        out.outputStream().use { document.writeTo(it) }
        return Uri.fromFile(out)
    }
}
