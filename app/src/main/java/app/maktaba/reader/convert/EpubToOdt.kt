package app.maktaba.reader.convert

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * An EPUB in, an OpenDocument text out: the book's parts in order, headings at their level,
 * paragraphs with their bold and italic, tables, and the pictures it carries. A word processor
 * opens the result and he can edit it, which is the point of the direction.
 */
object EpubToOdt {

    const val KEEPS = "يبقى: النصّ، والعناوين بمستوياتها، والتشديد (عريض ومائل)، والجداول، " +
        "والقوائم بعلامتها، والصور، والحواشي حواشيَ حقيقية أسفل الصفحة."

    const val LOSS = "يضيع: الشعر يصير فقرات."

    const val LIMIT = "وما لا تحمله الصيغة: تصميم الكتاب كما نشره ناشره (الخطوط والألوان والتخطيط)."

    fun convert(file: File, title: String): Result<ByteArray> = runCatching {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(file.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }
        val container = entries["META-INF/container.xml"]?.toString(Charsets.UTF_8)
            ?: error("الملف ليس EPUB")
        val opfPath = Regex("full-path=\"([^\"]+)\"").find(container)?.groupValues?.get(1)
            ?: error("لا فهرس للكتاب في الملف")
        val opf = entries[opfPath]?.toString(Charsets.UTF_8) ?: error("تعذّر قراءة فهرس الكتاب")
        val base = opfPath.substringBeforeLast('/', "")
        val manifest = LinkedHashMap<String, String>()
        for (item in Regex("<item\\b[^>]*>").findAll(opf)) {
            val id = attribute(item.value, "id") ?: continue
            val href = attribute(item.value, "href") ?: continue
            manifest[id] = if (base.isEmpty()) href else "$base/$href"
        }
        val spine = Regex("<itemref\\b[^>]*>").findAll(opf)
            .mapNotNull { attribute(it.value, "idref") }
            .mapNotNull { manifest[it] }
            .toList()

        val pictures = LinkedHashMap<String, ByteArray>()
        val content = StringBuilder()
        for (path in spine) {
            val html = entries[path]?.toString(Charsets.UTF_8) ?: continue
            val docBase = path.substringBeforeLast('/', "")
            val root = Markup.parse(html)
            val body = root.find("body") ?: root
            // The notes of the chapter are known before its text is written, so a marker can
            // become a real note of the document instead of a stray number.
            val notes = LinkedHashMap<String, String>()
            for (aside in body.findAll("aside")) {
                val id = aside.attr("id")
                val text = aside.plain()
                if (id.isNotEmpty() && text.isNotEmpty()) notes[id] = text
            }
            for (div in body.findAll("div")) {
                if (div.classes.contains("footnote") || div.classes.contains("note")) {
                    val id = div.attr("id")
                    val text = div.plain()
                    if (id.isNotEmpty() && text.isNotEmpty()) notes[id] = text
                }
            }
            val counter = intArrayOf(0)
            for (block in body.children) {
                writeBlock(block, docBase, entries, pictures, content, notes, counter)
            }
        }
        if (content.isBlank()) error("لا نصّ في هذا الكتاب")
        write(title.ifBlank { "كتاب" }, content.toString(), pictures)
    }

    private fun writeBlock(
        node: Markup,
        base: String,
        entries: Map<String, ByteArray>,
        pictures: MutableMap<String, ByteArray>,
        out: StringBuilder,
        notes: Map<String, String>,
        counter: IntArray,
    ) {
        when {
            node.tag.matches(Regex("h[1-6]")) -> {
                val level = node.tag.substring(1).toIntOrNull() ?: 1
                out.append("<text:h text:style-name=\"Heading_20_")
                    .append(level).append("\" text:outline-level=\"").append(level).append("\">")
                out.append(inline(node, base, entries, pictures, notes, counter))
                out.append("</text:h>\n")
            }
            node.tag == "p" -> {
                val text = inline(node, base, entries, pictures, notes, counter)
                if (text.isNotBlank()) out.append("<text:p>").append(text).append("</text:p>\n")
            }
            node.tag == "table" -> {
                out.append("<table:table table:name=\"Table\">\n")
                for (row in node.findAll("tr")) {
                    out.append("<table:table-row>")
                    for (cell in row.children.filter { it.tag == "td" || it.tag == "th" }) {
                        out.append("<table:table-cell><text:p>")
                        out.append(inline(cell, base, entries, pictures, notes, counter))
                        out.append("</text:p></table:table-cell>")
                    }
                    out.append("</table:table-row>\n")
                }
                out.append("</table:table>\n")
            }
            node.tag == "ul" || node.tag == "ol" -> {
                var number = 0
                for (item in node.children.filter { it.tag == "li" }) {
                    number++
                    val mark = if (node.tag == "ol") arabicNumber(number) + ". " else "• "
                    out.append("<text:p>").append(mark)
                        .append(inline(item, base, entries, pictures, notes, counter)).append("</text:p>\n")
                }
            }
            node.tag == "blockquote" -> {
                out.append("<text:p>").append(inline(node, base, entries, pictures, notes, counter))
                    .append("</text:p>\n")
            }
            node.tag == "img" -> {
                val name = picture(node, base, entries, pictures)
                if (name != null) {
                    out.append("<text:p><draw:frame draw:name=\"").append(name)
                        .append("\"><draw:image xlink:href=\"Pictures/").append(name)
                        .append("\" xlink:type=\"simple\" xlink:show=\"embed\" xlink:actuate=\"onLoad\"/>")
                        .append("</draw:frame></text:p>\n")
                }
            }
            // A note is written where its marker is, not again where it sat at the chapter's end.
            node.tag == "aside" -> Unit
            else -> node.children.forEach { writeBlock(it, base, entries, pictures, out, notes, counter) }
        }
    }

    /** A number as Arabic writes it. */
    private fun arabicNumber(number: Int): String {
        val digits = "٠١٢٣٤٥٦٧٨٩"
        return buildString {
            for (c in number.toString()) append(if (c in '0'..'9') digits[c - '0'] else c)
        }
    }

    private fun inline(
        node: Markup,
        base: String,
        entries: Map<String, ByteArray>,
        pictures: MutableMap<String, ByteArray>,
        notes: Map<String, String>,
        counter: IntArray,
    ): String {
        val out = StringBuilder()
        fun walk(parent: Markup, bold: Boolean, italic: Boolean) {
            for (child in parent.children) {
                when (child.tag) {
                    "#text" -> out.append(xmlEscape(child.text))
                    "strong", "b" -> {
                        if (bold) walk(child, true, italic) else {
                            out.append("<text:span text:style-name=\"Bold\">")
                            walk(child, true, italic)
                            out.append("</text:span>")
                        }
                    }
                    "em", "i" -> {
                        if (italic) walk(child, bold, true) else {
                            out.append("<text:span text:style-name=\"Italic\">")
                            walk(child, bold, true)
                            out.append("</text:span>")
                        }
                    }
                    "a" -> {
                        val href = child.attr("href")
                        val id = href.removePrefix("#")
                        val note = notes[id]
                        if (href.startsWith("#") && note != null) {
                            counter[0]++
                            out.append("<text:note text:id=\"ftn").append(counter[0])
                                .append("\" text:note-class=\"footnote\">")
                                .append("<text:note-citation>").append(counter[0])
                                .append("</text:note-citation><text:note-body><text:p>")
                                .append(xmlEscape(note)).append("</text:p></text:note-body></text:note>")
                        } else {
                            walk(child, bold, italic)
                        }
                    }
                    "br" -> out.append(" ")
                    "img" -> {
                        val name = picture(child, base, entries, pictures)
                        if (name != null) {
                            out.append("<draw:frame draw:name=\"").append(name)
                                .append("\"><draw:image xlink:href=\"Pictures/").append(name)
                                .append("\" xlink:type=\"simple\"/></draw:frame>")
                        }
                    }
                    else -> walk(child, bold, italic)
                }
            }
        }
        walk(node, false, false)
        return out.toString().trim()
    }

    private fun picture(
        node: Markup,
        base: String,
        entries: Map<String, ByteArray>,
        pictures: MutableMap<String, ByteArray>,
    ): String? {
        val src = node.attr("src").ifBlank { node.attr("xlink:href") }
        if (src.isBlank()) return null
        val path = resolve(base, src)
        val data = entries[path] ?: entries[src] ?: return null
        val name = "img${pictures.size + 1}." + path.substringAfterLast('.', "png")
        pictures[name] = data
        return name
    }

    private fun write(title: String, content: String, pictures: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val mime = "application/vnd.oasis.opendocument.text".toByteArray(Charsets.UTF_8)
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mime.size.toLong()
                compressedSize = mime.size.toLong()
                crc = CRC32().apply { update(mime) }.value
            })
            zip.write(mime)
            zip.closeEntry()

            fun text(name: String, body: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            val manifest = StringBuilder()
            manifest.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            manifest.append("<manifest:manifest xmlns:manifest=\"urn:oasis:names:tc:opendocument:xmlns:manifest:1.0\" manifest:version=\"1.2\">\n")
            manifest.append("<manifest:file-entry manifest:full-path=\"/\" manifest:media-type=\"application/vnd.oasis.opendocument.text\"/>\n")
            manifest.append("<manifest:file-entry manifest:full-path=\"content.xml\" manifest:media-type=\"text/xml\"/>\n")
            manifest.append("<manifest:file-entry manifest:full-path=\"styles.xml\" manifest:media-type=\"text/xml\"/>\n")
            manifest.append("<manifest:file-entry manifest:full-path=\"meta.xml\" manifest:media-type=\"text/xml\"/>\n")
            for (name in pictures.keys) {
                manifest.append("<manifest:file-entry manifest:full-path=\"Pictures/").append(name)
                    .append("\" manifest:media-type=\"").append(mediaType(name)).append("\"/>\n")
            }
            manifest.append("</manifest:manifest>\n")
            text("META-INF/manifest.xml", manifest.toString())

            text(
                "meta.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                    "<office:document-meta xmlns:office=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\" " +
                    "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" office:version=\"1.2\">" +
                    "<office:meta><dc:title>" + xmlEscape(title) + "</dc:title></office:meta>" +
                    "</office:document-meta>",
            )

            text(
                "styles.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                    "<office:document-styles " + NAMESPACES + " office:version=\"1.2\">" +
                    "<office:styles>" +
                    "<style:style style:name=\"Bold\" style:family=\"text\"><style:text-properties fo:font-weight=\"bold\"/></style:style>" +
                    "<style:style style:name=\"Italic\" style:family=\"text\"><style:text-properties fo:font-style=\"italic\"/></style:style>" +
                    "</office:styles></office:document-styles>",
            )

            text(
                "content.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                    "<office:document-content " + NAMESPACES + " office:version=\"1.2\">" +
                    "<office:body><office:text>" + content + "</office:text></office:body>" +
                    "</office:document-content>",
            )

            for ((name, data) in pictures) {
                zip.putNextEntry(ZipEntry("Pictures/$name"))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun mediaType(name: String): String = when (name.substringAfterLast('.').lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        else -> "image/png"
    }

    private fun resolve(base: String, href: String): String {
        val parts = ArrayList<String>()
        for (part in (if (base.isEmpty()) href else "$base/$href").split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts += part
            }
        }
        return parts.joinToString("/")
    }

    private fun attribute(tag: String, name: String): String? =
        Regex("$name\\s*=\\s*\"([^\"]*)\"").find(tag)?.groupValues?.get(1)

    private const val NAMESPACES =
        "xmlns:office=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\" " +
            "xmlns:text=\"urn:oasis:names:tc:opendocument:xmlns:text:1.0\" " +
            "xmlns:style=\"urn:oasis:names:tc:opendocument:xmlns:style:1.0\" " +
            "xmlns:fo=\"urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0\" " +
            "xmlns:table=\"urn:oasis:names:tc:opendocument:xmlns:table:1.0\" " +
            "xmlns:draw=\"urn:oasis:names:tc:opendocument:xmlns:drawing:1.0\" " +
            "xmlns:xlink=\"http://www.w3.org/1999/xlink\""
}
