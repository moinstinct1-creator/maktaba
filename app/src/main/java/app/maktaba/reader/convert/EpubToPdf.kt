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

    internal sealed interface Block
    internal class Para(
        val text: String,
        val heading: Int,
        /** The notes this paragraph's marker points at, in the order they are marked. */
        val notes: List<String> = emptyList(),
    ) : Block

    internal class Pic(val bitmap: Bitmap) : Block

    /** A note as the book holds it: its own text, kept to be printed under the page it belongs to. */
    internal class Note(val id: String, val text: String) : Block

    fun convert(
        context: Context,
        file: File,
        title: String,
        look: PdfLook,
        onProgress: (Float) -> Unit = {},
    ): Result<Uri> = runCatching {
        synchronized(building) {
        val document = build(context, file, look, Int.MAX_VALUE, onProgress)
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
        val document = build(context, file, look, 1) {}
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
            val (pageW, pageH) = when (look.page) {
                "a4" -> 595 to 842
                else -> 420 to 595
            }
            // The margins are the reader's to choose, and a margin that leaves no room is refused
            // rather than quietly squeezed: a page of nothing is worse than a word of explanation.
            val contentW = pageW - 2 * look.marginPt
            require(contentW >= 60f) { "الهوامش تترك للصفحة ${contentW.toInt()} نقطة، لا تكفي سطرًا" }
            val contentH = pageH - 2 * look.marginPt
            require(contentH >= 60f) { "الهوامش تترك للصفحة ${contentH.toInt()} نقطة في الارتفاع" }
            var number = 1
            var page = document.startPage(info(pageW, pageH, number))
            var canvas = page.canvas
            var y = look.marginPt
            var pagesWritten = 0
            var stopped = false

            // The notes that belong to the page being written, and the room they take at its foot.
            val notesById = LinkedHashMap<String, String>()
            val pageNotes = LinkedHashSet<String>()
            val noteLayouts = HashMap<String, StaticLayout>()
            var notesHeight = 0f

            fun noteLayout(text: String): StaticLayout {
                val small = TextPaint(paint)
                small.textSize = look.sizePt * 0.72f
                return StaticLayout.Builder
                    .obtain("$text", 0, text.length, small, contentW.toInt())
                    .setLineSpacing(0f, 1.25f)
                    .setIncludePad(false)
                    .build()
            }

            /** The notes of this page, at its foot, under a hairline — the way a book prints them. */
            fun drawNotes() {
                if (pageNotes.isEmpty()) return
                var at = pageH - look.marginPt - notesHeight
                val rule = Paint().apply { color = 0x66000000; strokeWidth = 0.6f }
                canvas.drawLine(look.marginPt, at - look.sizePt * 0.45f, look.marginPt + contentW, at - look.sizePt * 0.45f, rule)
                for (id in pageNotes) {
                    val layout = noteLayouts[id] ?: continue
                    canvas.save()
                    canvas.translate(look.marginPt, at)
                    layout.draw(canvas)
                    canvas.restore()
                    at += layout.height + look.sizePt * 0.5f
                }
            }

            fun newPage() {
                drawNotes()
                pageNotes.clear()
                noteLayouts.clear()
                notesHeight = 0f
                document.finishPage(page)
                number++
                pagesWritten++
                if (pagesWritten >= limit || pagesWritten >= MAX_PAGES) {
                    stopped = true
                    return
                }
                page = document.startPage(info(pageW, pageH, number))
                canvas = page.canvas
                y = look.marginPt
            }

            ZipFile(file).use { zip ->
                // Notes first: a note is printed on the page its marker is on, so every note has to
                // be known before the first page is laid out.
                for (entry in pages) {
                    val html = runCatching {
                        zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                    }.getOrNull() ?: continue
                    for (block in blocks(html, entry.name.substringBeforeLast('/', ""), zip)) {
                        if (block is Note) notesById[block.id] = block.text
                    }
                }
                pages.forEachIndexed { index, entry ->
                    if (stopped) return@forEachIndexed
                    val html = runCatching {
                        zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                    }.getOrNull() ?: return@forEachIndexed
                    val base = entry.name.substringBeforeLast('/', "")
                    blocks(html, base, zip).forEach { block ->
                        if (stopped) return@forEach
                        when (block) {
                            is Para -> {
                                // A chapter starts on a page of its own: a heading that follows
                                // text opens a new page rather than continuing the one before it.
                                if (block.heading in 1..6 && y > look.marginPt + 1f && !stopped) {
                                    newPage()
                                }
                                // The room the notes of this paragraph will take is taken before
                                // the paragraph is drawn, so the note never has to move.
                                for (id in block.notes) {
                                    val text = notesById[id] ?: continue
                                    if (!pageNotes.add(id)) continue
                                    val layout = noteLayout(text)
                                    noteLayouts[id] = layout
                                    notesHeight += layout.height + look.sizePt * 0.5f
                                }
                                val layout = layoutOf(block, paint, contentW, look, align, justify)
                                var line = 0
                                while (line < layout.lineCount) {
                                    if (stopped) break
                                    val room = pageH - look.marginPt - y - notesHeight
                                    if (room <= look.sizePt && y > look.marginPt) {
                                        newPage()
                                        if (stopped) break
                                        continue
                                    }
                                    var last = line
                                    while (last < layout.lineCount &&
                                        layout.getLineBottom(last) - layout.getLineTop(line) <= room
                                    ) {
                                        last++
                                    }
                                    if (last == line) last = line + 1
                                    canvas.save()
                                    canvas.translate(look.marginPt, y)
                                    canvas.clipRect(0f, 0f, contentW, room)
                                    canvas.translate(0f, -layout.getLineTop(line).toFloat())
                                    layout.draw(canvas)
                                    canvas.restore()
                                    y += (layout.getLineBottom(last - 1) - layout.getLineTop(line)).toFloat()
                                    line = last
                                    // A page already finished must never be finished again, and a
                                    // build that has reached its last page stops drawing here.
                                    if (line < layout.lineCount && !stopped) {
                                        newPage()
                                    }
                                }
                                y += if (block.heading > 0) look.sizePt * 0.8f else look.sizePt * 0.35f
                            }
                            is Note -> Unit
                            is Pic -> {
                                val maxH = pageH - 2 * look.marginPt
                                var w = contentW
                                var h = w * block.bitmap.height / block.bitmap.width
                                if (h > maxH) {
                                    h = maxH
                                    w = h * block.bitmap.width / block.bitmap.height
                                }
                                if (y + h > pageH - look.marginPt && y > look.marginPt) {
                                    newPage()
                                    if (stopped) return@forEach
                                }
                                val left = look.marginPt + (contentW - w) / 2f
                                canvas.drawBitmap(
                                    block.bitmap,
                                    null,
                                    RectF(left, y, left + w, y + h),
                                    Paint(Paint.FILTER_BITMAP_FLAG),
                                )
                                y += h + look.sizePt * 0.6f
                            }
                        }
                    }
                    onProgress((index + 1).toFloat() / pages.size)
                }
            }
            if (!stopped) {
                drawNotes()
                pageNotes.clear()
                document.finishPage(page)
                pagesWritten++
            }
        }
        return document
    }

    /** A stop that keeps a runaway layout from eating the phone: no book is this long. */
    private const val MAX_PAGES = 4000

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

    internal fun blocks(html: String, base: String, zip: ZipFile): List<Block> {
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

        fun flush() {
            val text = clean(buffer.toString())
            buffer.setLength(0)
            if (text.isNotEmpty()) out += Para(text, heading, referenced.toList())
            referenced.clear()
        }

        val tagPattern = Regex("(?s)<[^>]*>")
        var cursor = 0
        tagPattern.findAll(body).forEach { match ->
            buffer.append(body.substring(cursor, match.range.first))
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
                    // A note's marker: its own number stays where it was, and the note it names is
                    // remembered for the page that carries it.
                    val href = attr(tag, "href").orEmpty()
                    val kind = attr(tag, "epub:type").orEmpty() + " " + attr(tag, "class").orEmpty()
                    val id = href.removePrefix("#")
                    if (href.startsWith("#") && notes.containsKey(id) &&
                        (kind.contains("note") || kind.contains("ref"))
                    ) {
                        if (closing) {
                            if (id !in referenced) referenced += id
                        }
                    }
                }
                "br", "p", "div", "li", "tr", "blockquote", "section", "article" -> flush()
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
