package app.maktaba.reader.convert

import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * An OpenDocument text in, an EPUB out. ODT is a zip holding one XML document, so the book is read
 * from that document: headings at their level, paragraphs, bold and italic, tables, lists, notes
 * and the pictures it carries. What the format does not say — a page's exact look — is said to the
 * reader before anything is written.
 */
object OdtToEpub {

    const val KEEPS = "يبقى: النصّ، والعناوين بمستوياتها، والتشديد (عريض ومائل)، والجداول، " +
        "والقوائم، والحواشي، والصور."

    const val LOSS = "يضيع: مقاس الصفحة وهوامشها، وألوان النصّ وخلفياته، والخطوط المضمّنة، " +
        "وتخطيط الصفحات المتعددة الأعمدة؛ فالقارئ يعيد ترتيب النص على شاشته."

    const val LIMIT = "وما لا تحمله الصيغة: مقاس الصفحة وهوامشها وتخطيط الأعمدة، " +
        "فالقارئ يعيد ترتيب النصّ على شاشته."

    fun convert(bytes: ByteArray, title: String): Result<ByteArray> = runCatching {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }
        val content = entries["content.xml"]?.toString(Charsets.UTF_8)
            ?: error("الملف ليس مستندًا مفتوحًا (لا content.xml فيه)")
        val root = Markup.parse(content)
        val body = root.find("office:text") ?: root
        // The document names its styles, and says what each one is: T1 may mean bold, and only the
        // automatic styles tell us so. Without this a bold word arrives plain.
        val styles = HashMap<String, Pair<Boolean, Boolean>>()
        for (style in root.findAll("style:style")) {
            val name = style.attr("style:name")
            if (name.isEmpty()) continue
            val props = style.find("style:text-properties") ?: continue
            val bold = props.attr("fo:font-weight").contains("bold")
            val italic = props.attr("fo:font-style").contains("italic")
            if (bold || italic) styles[name] = bold to italic
        }
        val builder = EpubBuilder(title = title.ifBlank { "كتاب" }, author = "", language = "ar")
        var index = 0
        var chapter = StringBuilder()
        var chapterTitle: String? = null
        var first = true

        fun flush() {
            if (chapter.isNotBlank()) {
                index++
                builder.chapter("ch$index.xhtml", chapter.toString(), chapterTitle)
                chapter = StringBuilder()
            }
            chapterTitle = null
        }

        fun emit(node: Markup) {
            when (node.tag) {
                "text:h" -> {
                    flush()
                    chapterTitle = node.plain()
                    val level = node.attr("text:outline-level").toIntOrNull() ?: 1
                    val tag = "h" + level.coerceIn(1, 6)
                    chapter.append("<$tag>").append(xmlEscape(node.plain())).append("</$tag>\n")
                }
                "text:p" -> {
                    val notes = ArrayList<Pair<String, String>>()
                    val inner = inline(node, entries, builder, styles, notes) { name ->
                        if (first) first = false
                    }
                    if (inner.isNotBlank()) chapter.append("<p>").append(inner).append("</p>\n")
                    // A note is printed at the foot of the page its marker is on, as the book has it.
                    for ((id, text) in notes) {
                        chapter.append("<aside epub:type=\"footnote\" id=\"").append(id)
                            .append("\"><p>").append(xmlEscape(text)).append("</p></aside>\n")
                    }
                }
                "text:list" -> {
                    for (item in node.findAll("text:list-item")) {
                        val text = item.children.filter { it.tag == "text:p" }
                            .joinToString(" ") { inline(it, entries, builder, styles) {} }
                        if (text.isNotBlank()) chapter.append("<p>• ").append(text).append("</p>\n")
                    }
                }
                "table:table" -> chapter.append(table(node, entries, builder, styles))
                "draw:image", "draw:frame" -> {
                    val href = node.attr("xlink:href").ifBlank {
                        node.findAll("draw:image").firstOrNull()?.attr("xlink:href").orEmpty()
                    }
                    val data = entries[href] ?: entries[href.removePrefix("./")]
                    if (data != null) {
                        val name = "img${builder.images() + 1}." + href.substringAfterLast('.', "png")
                        builder.image(name, data)
                        chapter.append("<p><img src=\"../images/").append(name).append("\"/></p>\n")
                    }
                }
                else -> node.children.forEach { emit(it) }
            }
        }

        for (child in body.children) emit(child)
        flush()
        if (index == 0) error("لا نصّ في هذا المستند")
        builder.build()
    }

    private fun inline(
        node: Markup,
        entries: Map<String, ByteArray>,
        builder: EpubBuilder,
        styles: Map<String, Pair<Boolean, Boolean>>,
        notes: MutableList<Pair<String, String>> = ArrayList(),
        onImage: (String) -> Unit,
    ): String {
        val out = StringBuilder()
        fun walk(parent: Markup, bold: Boolean, italic: Boolean) {
            for (child in parent.children) {
                when (child.tag) {
                    "#text" -> out.append(xmlEscape(child.text))
                    "text:span" -> {
                        val raw = child.attr("text:style-name")
                        val style = raw.lowercase()
                        val named = styles[raw]
                        val b = bold || named?.first == true || style.contains("bold") || style.contains("strong")
                        val i = italic || named?.second == true || style.contains("italic") || style.contains("emphasis")
                        val open = StringBuilder()
                        if (b && !bold) open.append("<strong>")
                        if (i && !italic) open.append("<em>")
                        val before = out.length
                        out.append(open)
                        walk(child, b, i)
                        if (open.isNotEmpty()) {
                            val close = StringBuilder()
                            if (i && !italic) close.append("</em>")
                            if (b && !bold) close.append("</strong>")
                            out.append(close)
                        }
                        if (out.length == before) Unit
                    }
                    "text:note" -> {
                        // An ODT footnote: its body becomes an aside, its citation the marker.
                        val body = child.findAll("text:note-body").firstOrNull()?.plain().orEmpty()
                        if (body.isNotBlank()) {
                            val id = "note" + (notes.size + 1)
                            val citation = child.findAll("text:note-citation")
                                .firstOrNull()?.plain().orEmpty()
                            notes += id to body
                            out.append("<a href=\"#").append(id)
                                .append("\" epub:type=\"noteref\"><sup>")
                                .append(if (citation.isBlank()) (notes.size).toString() else citation)
                                .append("</sup></a>")
                        }
                    }
                    "text:line-break" -> out.append(" ")
                    "text:s" -> out.append(" ")
                    "draw:image" -> {
                        val href = child.attr("xlink:href")
                        val data = entries[href] ?: entries[href.removePrefix("./")]
                        if (data != null) {
                            val name = "img${builder.images() + 1}." + href.substringAfterLast('.', "png")
                            builder.image(name, data)
                            out.append("<img src=\"../images/").append(name).append("\"/>")
                            onImage(name)
                        }
                    }
                    "text:a" -> walk(child, bold, italic)
                    else -> walk(child, bold, italic)
                }
            }
        }
        walk(node, false, false)
        return out.toString().trim()
    }

    private fun table(
        node: Markup,
        entries: Map<String, ByteArray>,
        builder: EpubBuilder,
        styles: Map<String, Pair<Boolean, Boolean>>,
    ): String {
        val out = StringBuilder("<table>\n")
        for (row in node.findAll("table:table-row")) {
            out.append("<tr>")
            for (cell in row.children.filter { it.tag == "table:table-cell" }) {
                out.append("<td>")
                val text = cell.findAll("text:p").joinToString(" ") {
                    inline(it, entries, builder, styles) {}
                }
                out.append(text)
                out.append("</td>")
            }
            out.append("</tr>\n")
        }
        out.append("</table>\n")
        return out.toString()
    }
}
