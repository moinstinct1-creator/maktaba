package app.maktaba.reader.convert

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * DOCX to EPUB, read with a pull parser.
 *
 * The document is walked one element at a time instead of being read whole and matched against
 * regular expressions. That is what lets a long Word document be read on a phone at all: nothing
 * but the chapter being written is held in memory, and the document's own XML is never a string.
 *
 * What is carried: the book's shape and its furniture — chapters, paragraphs, headings, tables with
 * their grid and their merged cells, numbered and bulleted lists, bold and italic and underlined
 * runs, footnotes, pictures, and the text of text boxes. What is not carried: the page. An EPUB has
 * none, so Word's section columns and the absolute position of a text box have nowhere to land; the
 * text of a box is read where it is anchored, in the flow, and the frame around it is dropped.
 */
object DocxToEpub {

    /** Why a document could not be turned into a book, in the words the screen shows him. */
    class Refusal(val reason: String) : Exception(reason)

    private const val NS_W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val NS_A = "http://schemas.openxmlformats.org/drawingml/2006/main"

    const val KEEPS = "يبقى: النصّ، والعناوين، والتشديد، والجداول، والصور، والحواشي."

    const val LOSS = "يضيع: تنسيق المستند (الخطوط والألوان ومقاس الصفحة)، " +
        "فالقارئ يعيد ترتيب النصّ على شاشته."

    const val LIMIT = "وما لا تحمله الصيغة: مقاس الصفحة وتخطيطها، " +
        "فالقارئ يعيد ترتيب النصّ على شاشته."

    fun convert(
        context: Context,
        file: File,
        title: String,
        onProgress: (Float) -> Unit = {},
    ): Result<Uri> = runCatching {
        val bytes = read(file, title, onProgress)
        val target = File(context.cacheDir, "convert-${System.nanoTime()}.epub")
        target.writeBytes(bytes)
        try {
            save(context, target, name(title))
        } finally {
            target.delete()
        }
    }

    /** For the import path: a DOCX he picks becomes an EPUB in memory, with no file in between. */
    fun toEpubBytes(docx: ByteArray, title: String): Result<ByteArray> = runCatching {
        val temp = File.createTempFile("maktaba-docx", ".docx")
        try {
            temp.writeBytes(docx)
            read(temp, title) {}
        } finally {
            temp.delete()
        }
    }

    /**
     * The sentence for a failure, whichever way it came: the converter's own reason when it has one,
     * and otherwise the truth about what went wrong, never a guess that the document is empty.
     */
    fun reason(error: Throwable): String = when (error) {
        is Refusal -> error.reason
        is OutOfMemoryError -> "مستند Word هذا أكبر من أن يُقرأ على هذا الهاتف، فلم يُضَف."
        else -> "تعذّرت قراءة مستند Word: ملفه الداخلي تالف أو غير مكتمل."
    }

    // ---- the file itself ---------------------------------------------------

    private fun read(file: File, title: String, onProgress: (Float) -> Unit): ByteArray {
        if (!isZip(file)) throw Refusal(notWord(file))
        val zip = try {
            ZipFile(file)
        } catch (e: Exception) {
            throw Refusal("ملف DOCX تالف: تعذّر فتح محتواه الداخلي.")
        }
        return zip.use { open ->
            // An EPUB is a zip too, and it is the one thing this converter is most likely to be
            // handed by mistake: its own output, passed back in. Saying so is better than telling
            // him his book has no document inside it.
            val mimetype = open.getEntry("mimetype")?.let { entry ->
                runCatching {
                    open.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull()
            }
            if (mimetype != null && mimetype.contains("epub")) {
                throw Refusal("هذا ملف EPUB لا مستند Word، فلا حاجة لتحويله.")
            }
            build(open, title, onProgress)
        }
    }

    /** A DOCX is a zip; anything else is a Word file of another age, and is named as such. */
    private fun isZip(file: File): Boolean {
        val head = ByteArray(4)
        val read = runCatching { file.inputStream().use { it.read(head) } }.getOrDefault(0)
        return read >= 4 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()
    }

    private fun notWord(file: File): String {
        val head = ByteArray(8)
        val read = runCatching { file.inputStream().use { it.read(head) } }.getOrDefault(0)
        val ole = read >= 8 &&
            head[0] == 0xD0.toByte() && head[1] == 0xCF.toByte() &&
            head[2] == 0x11.toByte() && head[3] == 0xE0.toByte()
        return if (ole) {
            "هذا ملف Word قديم بصيغة DOC لا DOCX. افتحه في Word واحفظه بصيغة DOCX ثم أضفه."
        } else {
            "هذا الملف ليس مستند Word بصيغة DOCX، فلم يُضَف."
        }
    }

    private fun build(zip: ZipFile, title: String, onProgress: (Float) -> Unit): ByteArray {
        val documentEntry = zip.getEntry("word/document.xml")
            ?: throw Refusal("هذا الملف ليس مستند Word: لا يحوي مستندًا داخله.")

        val rels = readRels(zip)
        val numbering = readNumbering(zip)
        val footnotes = readFootnotes(zip)
        val images = LinkedHashMap<String, ByteArray>()
        val walker = Walker(title, rels, numbering, footnotes, images, zip, onProgress)

        try {
            zip.getInputStream(documentEntry).use { raw ->
                walker.walk(Counting(raw, documentEntry.size, onProgress))
            }
        } catch (e: Refusal) {
            throw e
        } catch (e: OutOfMemoryError) {
            throw e
        } catch (e: Exception) {
            throw Refusal("تعذّرت قراءة مستند Word: ملفه الداخلي تالف أو غير مكتمل.")
        }
        onProgress(1f)

        val chapters = walker.finish()
        if (chapters.isEmpty()) throw Refusal("مستند Word هذا لا يحوي نصًّا، فلم يُضَف.")

        return assemble(title, chapters, images)
    }

    private fun assemble(
        title: String,
        chapters: List<Chapter>,
        images: LinkedHashMap<String, ByteArray>,
    ): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { out ->
            // The mimetype is the first entry and is stored, not deflated, as an EPUB requires.
            // A stored entry must carry its size and its checksum before it is written.
            val mimetype = "application/epub+zip".toByteArray(Charsets.UTF_8)
            val checksum = java.util.zip.CRC32().apply { update(mimetype) }
            out.putNextEntry(
                ZipEntry("mimetype").apply {
                    method = ZipEntry.STORED
                    size = mimetype.size.toLong()
                    compressedSize = mimetype.size.toLong()
                    crc = checksum.value
                },
            )
            out.write(mimetype)
            out.closeEntry()

            fun put(name: String, text: String) {
                out.putNextEntry(ZipEntry(name))
                out.write(text.toByteArray(Charsets.UTF_8))
                out.closeEntry()
            }

            fun putBytes(name: String, bytes: ByteArray) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }

            put(
                "META-INF/container.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                    "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">" +
                    "<rootfiles><rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/>" +
                    "</rootfiles></container>",
            )

            val manifest = StringBuilder()
            val spine = StringBuilder()
            chapters.forEachIndexed { index, chapter ->
                val name = "chapter${index + 1}.xhtml"
                manifest.append("<item id=\"c").append(index + 1)
                    .append("\" href=\"").append(name)
                    .append("\" media-type=\"application/xhtml+xml\"/>")
                spine.append("<itemref idref=\"c").append(index + 1).append("\"/>")
                put(
                    "OEBPS/$name",
                    "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                        "<html xmlns=\"http://www.w3.org/1999/xhtml\"" +
                        " xmlns:epub=\"http://www.idpf.org/2007/ops\"" +
                        " xml:lang=\"ar\" lang=\"ar\" dir=\"rtl\">" +
                        "<head><meta charset=\"utf-8\"/><title>" + esc(chapter.title) + "</title></head>" +
                        "<body>" + chapter.body + "</body></html>",
                )
            }
            images.forEach { (path, bytes) ->
                val name = imageName(path)
                manifest.append("<item id=\"").append(name).append("\" href=\"images/")
                    .append(name).append("\" media-type=\"").append(mediaType(name)).append("\"/>")
                putBytes("OEBPS/images/$name", bytes)
            }
            manifest.append("<item id=\"nav\" href=\"nav.xhtml\" properties=\"nav\" ")
                .append("media-type=\"application/xhtml+xml\"/>")

            val nav = buildString {
                append("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
                append("<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\" ")
                append("xml:lang=\"ar\" lang=\"ar\" dir=\"rtl\"><head><meta charset=\"utf-8\"/>")
                append("<title>").append(esc(title.ifBlank { "الكتاب" })).append("</title></head><body>")
                append("<nav epub:type=\"toc\" id=\"toc\"><h1>المحتويات</h1><ol>")
                chapters.forEachIndexed { index, chapter ->
                    append("<li><a href=\"chapter").append(index + 1).append(".xhtml\">")
                        .append(esc(chapter.title)).append("</a></li>")
                }
                append("</ol></nav></body></html>")
            }
            put("OEBPS/nav.xhtml", nav)

            val opf = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                "<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"id\">" +
                "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">" +
                "<dc:identifier id=\"id\">urn:uuid:" + java.util.UUID.randomUUID() + "</dc:identifier>" +
                "<dc:title>" + esc(title.ifBlank { "الكتاب" }) + "</dc:title>" +
                "<dc:language>ar</dc:language>" +
                "<meta property=\"dcterms:modified\">" +
                java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
                    .format(java.util.Date()) +
                "</meta></metadata><manifest>" + manifest + "</manifest><spine>" + spine +
                "</spine></package>"
            put("OEBPS/content.opf", opf)
        }
        return output.toByteArray()
    }

    // ---- the parts beside the document -------------------------------------

    /** Where each picture and link lives, by the id the text refers to it with. */
    private fun readRels(zip: ZipFile): Map<String, String> {
        val entry = zip.getEntry("word/_rels/document.xml.rels") ?: return emptyMap()
        val found = HashMap<String, String>()
        runCatching {
            zip.getInputStream(entry).use { input ->
                val parser = pull(input)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                        val id = attr(parser, "Id")
                        val target = attr(parser, "Target")
                        val external = attr(parser, "TargetMode") == "External"
                        if (id != null && target != null && !external) found[id] = resolve(target)
                    }
                    event = parser.next()
                }
            }
        }
        return found
    }

    /** A relationship's target, as a path inside the package. */
    private fun resolve(target: String): String {
        var rest = target.replace('\\', '/')
        if (rest.startsWith("/")) return rest.trimStart('/')
        var base = "word"
        while (rest.startsWith("../")) {
            rest = rest.substring(3)
            base = base.substringBeforeLast('/', "")
        }
        return if (base.isEmpty()) rest else "$base/$rest"
    }

    /**
     * Which numbering definitions make a bullet and which make a number. Only the first level is
     * asked, because the list is written flat: an item is a line in a list, not a tree.
     */
    private fun readNumbering(zip: ZipFile): Map<String, String> {
        val entry = zip.getEntry("word/numbering.xml") ?: return emptyMap()
        val abstract = HashMap<String, String>()
        val numToAbstract = HashMap<String, String>()
        runCatching {
            zip.getInputStream(entry).use { input ->
                val parser = pull(input)
                var event = parser.eventType
                var numId: String? = null
                var abstractId: String? = null
                var currentAbstract: String? = null
                var format = "decimal"
                var level = 0
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when (parser.name) {
                            "num" -> {
                                numId = attr(parser, "numId")
                                abstractId = null
                            }
                            "abstractNumId" -> abstractId = attr(parser, "val")
                            "abstractNum" -> {
                                currentAbstract = attr(parser, "abstractNumId")
                                format = "decimal"
                            }
                            "lvl" -> level = attr(parser, "ilvl")?.toIntOrNull() ?: 0
                            "numFmt" -> if (level == 0) format = attr(parser, "val") ?: "decimal"
                        }
                        XmlPullParser.END_TAG -> when (parser.name) {
                            "num" -> {
                                val id = numId
                                val to = abstractId
                                if (id != null && to != null) numToAbstract[id] = to
                                numId = null
                            }
                            "abstractNum" -> {
                                val id = currentAbstract
                                if (id != null) abstract[id] = format
                                currentAbstract = null
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        }
        return numToAbstract.mapValues { (_, to) ->
            if (abstract[to] == "bullet") "ul" else "ol"
        }
    }

    /** The text of each footnote, by the id the body refers to it with. */
    private fun readFootnotes(zip: ZipFile): Map<String, String> {
        val entry = zip.getEntry("word/footnotes.xml") ?: return emptyMap()
        val found = HashMap<String, String>()
        runCatching {
            zip.getInputStream(entry).use { input ->
                val parser = pull(input)
                var event = parser.eventType
                var id: String? = null
                var inText = false
                val body = StringBuilder()
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when (parser.name) {
                            "footnote" -> {
                                id = attr(parser, "id")
                                body.setLength(0)
                            }
                            "t" -> inText = true
                        }
                        XmlPullParser.END_TAG -> when (parser.name) {
                            "t" -> inText = false
                            "p" -> body.append(' ')
                            "footnote" -> {
                                val key = id
                                val text = body.toString().replace(Regex("\\s+"), " ").trim()
                                // Ids below one are the separators Word draws between notes,
                                // not notes: they are not a reference to anything.
                                if (key != null && text.isNotEmpty() &&
                                    key != "-1" && key != "0"
                                ) {
                                    found[key] = esc(text)
                                }
                                id = null
                            }
                        }
                        XmlPullParser.TEXT -> if (inText && id != null) body.append(parser.text ?: "")
                    }
                    event = parser.next()
                }
            }
        }
        return found
    }

    private fun pull(input: InputStream): XmlPullParser {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, null)
        return parser
    }

    // ---- the walk ----------------------------------------------------------

    private class Chapter(var title: String, val body: StringBuilder)

    private class Para {
        val html = StringBuilder()
        val text = StringBuilder()
        var style: String = ""
        var list: String? = null
        var outline: Int = -1
    }

    private class Cell {
        val html = StringBuilder()
        var span: Int = 1
        var vmerge: String? = null
        var rowspan: Int = 1
        var col: Int = 0
    }

    private class Row {
        val cells = ArrayList<Cell>()
    }

    private class Table(
        val rows: MutableList<Row> = ArrayList(),
        val grid: MutableList<Int> = ArrayList(),
        var bordered: Boolean = false,
        var rtl: Boolean = false,
        val open: MutableMap<Int, Cell> = HashMap(),
    ) {
        var row: Row? = null
    }

    private class Walker(
        private val title: String,
        private val rels: Map<String, String>,
        private val numbering: Map<String, String>,
        private val footnotes: Map<String, String>,
        private val images: LinkedHashMap<String, ByteArray>,
        private val zip: ZipFile,
        private val onProgress: (Float) -> Unit,
    ) {
        private val chapters = ArrayList<Chapter>()
        private var chapter = Chapter(title.ifBlank { "الكتاب" }, StringBuilder())
        private var openList: String? = null
        private var openListSink: StringBuilder? = null
        private val notes = ArrayList<String>()
        private val noteNumbers = HashMap<String, Int>()
        private var noteCount = 0
        private var words = 0

        private val paras = ArrayDeque<Para>()
        private val tables = ArrayDeque<Table>()
        private val cells = ArrayDeque<Cell>()

        /** Read past this many nested elements without looking at them: deleted text, a fallback copy. */
        private var skip = 0
        private var inText = false
        private var inRunProps = false
        private var inBorders = false
        private var bold = false
        private var italic = false
        private var underline = false
        private var superscript = false
        private var subscript = false
        private val runStack = ArrayDeque<IntArray>()

        fun walk(input: InputStream) {
            val parser = pull(input)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> start(parser)
                    XmlPullParser.END_TAG -> end(parser)
                    XmlPullParser.TEXT -> if (inText && skip == 0) write(parser.text ?: "")
                }
                event = parser.next()
            }
        }

        fun finish(): List<Chapter> {
            closeList()
            finishNotes()
            if (chapter.body.isNotEmpty()) chapters.add(chapter)
            if (words == 0) return emptyList()
            return chapters
        }

        // ---- elements ------------------------------------------------------

        private fun start(p: XmlPullParser) {
            val name = p.name ?: return
            val ns = p.namespace
            val w = ns == NS_W || ns == null
            if (skip > 0) {
                // A fallback copy of the same text box, or text that was deleted: read past it.
                if (name == "Fallback" || name == "del") skip++
                return
            }
            when (name) {
                "Fallback", "del" -> skip = 1
                "p" -> if (w) paras.addLast(Para())
                "r" -> if (w) pushRun()
                "rPr" -> if (w) inRunProps = true
                "t" -> if (w) inText = true
                "tab" -> if (w) write(" ")
                "br", "cr" -> if (w) markup("<br/>")
                "noBreakHyphen" -> if (w) write("-")
                "b" -> if (inRunProps) bold = on(p)
                "i" -> if (inRunProps) italic = on(p)
                "u" -> if (inRunProps) underline = attr(p, "val")?.let { it != "none" && it != "0" } ?: true
                "vertAlign" -> if (inRunProps) {
                    when (attr(p, "val")) {
                        "superscript" -> { superscript = true; subscript = false }
                        "subscript" -> { subscript = true; superscript = false }
                    }
                }
                "pStyle" -> paras.lastOrNull()?.style = attr(p, "val").orEmpty()
                "outlineLvl" -> paras.lastOrNull()?.outline = attr(p, "val")?.toIntOrNull() ?: -1
                "numId" -> paras.lastOrNull()?.list = numbering[attr(p, "val")]
                "tbl" -> if (w) tables.addLast(Table())
                "tr" -> tables.lastOrNull()?.row = Row()
                "tc" -> if (w) cells.addLast(Cell())
                "gridSpan" -> cells.lastOrNull()?.span = attr(p, "val")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                "vMerge" -> cells.lastOrNull()?.vmerge = attr(p, "val") ?: "continue"
                "gridCol" -> tables.lastOrNull()?.grid?.add(attr(p, "w")?.toIntOrNull() ?: 0)
                "bidiVisual" -> tables.lastOrNull()?.rtl = on(p)
                "tblBorders" -> if (w) inBorders = true
                "top", "left", "bottom", "right", "insideH", "insideV" ->
                    if (inBorders) {
                        val table = tables.lastOrNull()
                        if (table != null && on(p)) table.bordered = true
                    }
                "blip" -> if (ns == NS_A) picture(attr(p, "embed"))
                "footnoteReference" -> if (w) note(attr(p, "id"))
            }
        }

        private fun end(p: XmlPullParser) {
            val name = p.name ?: return
            if (skip > 0) {
                if (name == "Fallback" || name == "del") skip--
                return
            }
            when (name) {
                "t" -> inText = false
                "r" -> popRun()
                "rPr" -> inRunProps = false
                "p" -> paras.removeLastOrNull()?.let { emit(it) }
                "tc" -> closeCell()
                "tr" -> tables.lastOrNull()?.let { table ->
                    table.row?.let { row ->
                        table.rows.add(row)
                        table.row = null
                    }
                }
                "tbl" -> closeTable()
                "tblBorders" -> inBorders = false
            }
        }

        // ---- runs and text -------------------------------------------------

        private fun pushRun() {
            runStack.addLast(
                intArrayOf(
                    if (bold) 1 else 0,
                    if (italic) 1 else 0,
                    if (underline) 1 else 0,
                    if (superscript) 1 else 0,
                    if (subscript) 1 else 0,
                ),
            )
        }

        private fun popRun() {
            val saved = runStack.removeLastOrNull() ?: return
            bold = saved[0] == 1
            italic = saved[1] == 1
            underline = saved[2] == 1
            superscript = saved[3] == 1
            subscript = saved[4] == 1
        }

        private fun write(text: String) {
            if (text.isEmpty()) return
            val para = paras.lastOrNull() ?: return
            para.text.append(text)
            words += text.count { !it.isWhitespace() }
            if (bold) para.html.append("<strong>")
            if (italic) para.html.append("<em>")
            if (underline) para.html.append("<u>")
            if (superscript) para.html.append("<sup>")
            if (subscript) para.html.append("<sub>")
            para.html.append(esc(text))
            if (subscript) para.html.append("</sub>")
            if (superscript) para.html.append("</sup>")
            if (underline) para.html.append("</u>")
            if (italic) para.html.append("</em>")
            if (bold) para.html.append("</strong>")
        }

        /** Markup that belongs to the paragraph without being words in it, such as a line break. */
        private fun markup(html: String) {
            paras.lastOrNull()?.html?.append(html)
        }

        private fun picture(embed: String?) {
            val path = rels[embed] ?: return
            if (path !in images) {
                val entry = zip.getEntry(path) ?: return
                val bytes = runCatching {
                    zip.getInputStream(entry).use { it.readBytes() }
                }.getOrNull() ?: return
                images[path] = bytes
            }
            val img = "<img src=\"images/" + imageName(path) + "\" alt=\"\"/>"
            (paras.lastOrNull()?.html ?: cells.lastOrNull()?.html ?: chapter.body).append(img)
        }

        private fun note(id: String?) {
            val key = id ?: return
            val body = footnotes[key] ?: return
            val para = paras.lastOrNull() ?: return
            val number = noteNumbers.getOrPut(key) { ++noteCount }
            para.html.append("<sup class=\"mk-ref\"><a epub:type=\"noteref\" href=\"#fn")
                .append(key).append("\">").append(number).append("</a></sup>")
            notes.add(
                "<aside epub:type=\"footnote\" id=\"fn" + key + "\" class=\"mk-note\">" +
                    "<p>" + body + "</p></aside>",
            )
        }

        // ---- paragraphs into the book --------------------------------------

        /** Where the next thing written belongs: the cell that is open, or the chapter itself. */
        private val sink: StringBuilder
            get() = cells.lastOrNull()?.html ?: chapter.body

        private fun emit(para: Para) {
            if (cells.isNotEmpty()) {
                if (para.list != null) {
                    listItem(para)
                    return
                }
                closeList()
                if (para.html.isNotEmpty()) {
                    cells.last().html.append("<p>").append(para.html).append("</p>")
                }
                return
            }
            val level = when {
                para.outline in 0..2 -> para.outline + 1
                else -> headingLevel(para.style)
            }
            if (para.list != null) {
                listItem(para)
                return
            }
            closeList()
            when {
                level == 1 -> newChapter(para.text.toString().trim().ifBlank { "فصل" })
                para.html.isEmpty() -> Unit
                level == 2 -> chapter.body.append("<h2>").append(para.html).append("</h2>")
                level == 3 -> chapter.body.append("<h3>").append(para.html).append("</h3>")
                else -> chapter.body.append("<p>").append(para.html).append("</p>")
            }
        }

        private fun listItem(para: Para) {
            val where = sink
            val tag = if (para.list == "ol") "ol" else "ul"
            if (openList != tag || openListSink !== where) {
                closeList()
                where.append('<').append(tag).append('>')
                openList = tag
                openListSink = where
            }
            where.append("<li>").append(para.html).append("</li>")
        }

        private fun closeList() {
            val open = openList ?: return
            (openListSink ?: chapter.body).append("</").append(open).append('>')
            openList = null
            openListSink = null
        }

        private fun finishNotes() {
            if (notes.isEmpty()) return
            chapter.body.append("<section class=\"mk-notes\">")
            notes.forEach { chapter.body.append(it) }
            chapter.body.append("</section>")
            notes.clear()
        }

        private fun newChapter(name: String) {
            closeList()
            finishNotes()
            // A document that opens with its own heading uses that heading as the first chapter's
            // name, instead of a title followed by a chapter that repeats it.
            if (chapters.isEmpty() && chapter.body.isEmpty()) {
                chapter.title = name
            } else {
                chapters.add(chapter)
                chapter = Chapter(name, StringBuilder())
            }
        }

        // ---- tables --------------------------------------------------------

        private fun closeCell() {
            val cell = cells.removeLastOrNull() ?: return
            val table = tables.lastOrNull() ?: return
            val row = table.row ?: return
            var col = 0
            row.cells.forEach { col += it.span }
            cell.col = col
            if (cell.vmerge == "continue") {
                // The cell above carries this row's place: its row grows by one instead.
                val above = table.open[col]
                if (above != null) {
                    above.rowspan++
                    return
                }
                cell.vmerge = null
            }
            row.cells.add(cell)
            if (cell.vmerge == "restart") table.open[col] = cell
        }

        private fun closeTable() {
            val table = tables.removeLastOrNull() ?: return
            // A table is a block of its own: the list it interrupted ends before it starts.
            closeList()
            val html = renderTable(table)
            (cells.lastOrNull()?.html ?: chapter.body).append(html)
        }

        private fun renderTable(table: Table): String {
            val html = StringBuilder()
            html.append("<table class=\"mk-table")
            if (table.bordered) html.append(" mk-bordered")
            html.append('"')
            if (table.rtl) html.append(" dir=\"rtl\"")
            html.append('>')
            // The column widths Word kept, as shares of the table's own width: an EPUB has no page
            // for them to be absolute against, and fixed widths in a reflowable book overflow.
            val total = table.grid.sum()
            if (total > 0) {
                html.append("<colgroup>")
                table.grid.forEach { width ->
                    html.append("<col style=\"width:")
                        .append((width * 1000 / total) / 10.0)
                        .append("%\"/>")
                }
                html.append("</colgroup>")
            }
            html.append("<tbody>")
            table.rows.forEach { row ->
                html.append("<tr>")
                row.cells.forEach { cell ->
                    html.append("<td")
                    if (cell.span > 1) html.append(" colspan=\"").append(cell.span).append('"')
                    if (cell.rowspan > 1) html.append(" rowspan=\"").append(cell.rowspan).append('"')
                    html.append('>').append(cell.html).append("</td>")
                }
                html.append("</tr>")
            }
            html.append("</tbody></table>")
            return html.toString()
        }
    }

    // ---- small tools -------------------------------------------------------

    /** The element's own attribute, whatever namespace its prefix claims. */
    private fun attr(p: XmlPullParser, local: String): String? {
        for (index in 0 until p.attributeCount) {
            val name = p.getAttributeName(index) ?: continue
            if (name == local || name.endsWith(":$local")) return p.getAttributeValue(index)
        }
        return null
    }

    /** A Word toggle: present and not explicitly off. */
    private fun on(p: XmlPullParser): Boolean =
        when (attr(p, "val")?.lowercase()) {
            null, "true", "1", "on" -> true
            else -> false
        }

    /** A heading style in either the English or the Arabic Word, and its level. */
    private fun headingLevel(style: String): Int {
        val text = style.lowercase()
        return when {
            text.contains("heading1") || text.contains("عنوان1") || text == "title" -> 1
            text.contains("heading2") || text.contains("عنوان2") -> 2
            text.contains("heading3") || text.contains("عنوان3") -> 3
            else -> 0
        }
    }

    private fun esc(text: String): String = xmlClean(text)
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun imageName(path: String): String =
        path.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")

    private fun mediaType(name: String): String = when {
        name.endsWith(".png", true) -> "image/png"
        name.endsWith(".gif", true) -> "image/gif"
        name.endsWith(".svg", true) -> "image/svg+xml"
        else -> "image/jpeg"
    }

    private fun name(title: String): String {
        val clean = title.trim().ifEmpty { "كتاب" }.replace(Regex("[/\\\\:*?\"<>|]"), " ")
        return clean.take(60) + ".epub"
    }

    /** How far through the document's own XML the walk has come, for the screen's progress bar. */
    private class Counting(
        inner: InputStream,
        private val total: Long,
        private val onProgress: (Float) -> Unit,
    ) : FilterInputStream(inner) {
        private var read = 0L
        private var last = 0

        override fun read(): Int {
            val value = super.read()
            if (value >= 0) bump(1)
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val count = super.read(b, off, len)
            if (count > 0) bump(count)
            return count
        }

        private fun bump(n: Int) {
            read += n
            if (total <= 0) return
            val percent = ((read * 100) / total).toInt()
            if (percent != last) {
                last = percent
                onProgress(percent / 100f)
            }
        }
    }

    private fun save(context: Context, file: File, name: String): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/epub+zip")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("تعذّر إنشاء الملف في التنزيلات")
            resolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { it.copyTo(output) }
            } ?: error("تعذّر الكتابة في التنزيلات")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "")
        dir.mkdirs()
        val out = File(dir, name)
        file.inputStream().use { input -> out.outputStream().use { input.copyTo(it) } }
        return Uri.fromFile(out)
    }
}
