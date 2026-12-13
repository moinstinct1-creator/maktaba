package app.maktaba.reader.convert

import java.io.File
import java.util.zip.ZipInputStream

/**
 * An EPUB in, an FB2 out — kept as close to the book as FB2 allows. Headings become nested
 * sections at their own level, bold and italic stay bold and italic, a table stays a table, verse
 * stays verse, a footnote stays a note with its link, and a picture sits where it sat. Only what
 * FB2 has no room for is flattened, and the reader is told which those are before it runs.
 */
object EpubToFb2 {

    /** What this direction keeps, and what it cannot carry. Said before he decides. */
    const val KEEPS = "يبقى: النصّ كما هو، والتشكيل، والعناوين بمستوياتها، والتشديد (عريض ومائل)، " +
        "والجداول، والشعر، والحواشي بروابطها، والصور في موضعها، والقوائم."

    const val LOSS = "يضيع: تنسيق الكتاب (الألوان والخطوط والهوامش)، فـFB2 يحمل بنية النص لا شكله، " +
        "والهوامش المعلّقة تصير حواشيَ في آخر الكتاب."

    const val LIMIT = "وما لا تحمله الصيغة: الجدول، فـFB2 لا يعرف عنصر جدول؛ يُكتب نصًّا بحدوده."

    fun convert(file: File, title: String): Result<String> = runCatching {
        val book = read(file)
        if (book.parts.isEmpty()) error("لا نصّ في هذا الكتاب يُنقل إلى FB2")
        build(book, title.ifBlank { "كتاب" })
    }

    // ------------------------------------------------------------------ the book as read

    private class Part(val level: Int, val title: String?, val body: String)

    private class Book(
        val parts: List<Part>,
        val notes: List<Pair<String, String>>,
        val images: Map<String, String>,
    )

    private class Node(
        val tag: String,
        val attrs: Map<String, String> = emptyMap(),
        val children: MutableList<Node> = ArrayList(),
        val text: String = "",
    ) {
        fun attr(name: String): String = attrs[name].orEmpty()
        val classes: String get() = attr("class").lowercase()
        val id: String get() = attr("id")
    }

    private fun read(file: File): Book {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(file.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }
        val empty = Book(emptyList(), emptyList(), emptyMap())
        val container = entries["META-INF/container.xml"]?.toString(Charsets.UTF_8) ?: return empty
        val opfPath = Regex("full-path=\"([^\"]+)\"").find(container)?.groupValues?.get(1) ?: return empty
        val opf = entries[opfPath]?.toString(Charsets.UTF_8) ?: return empty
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

        val images = LinkedHashMap<String, String>()
        val notes = ArrayList<Pair<String, String>>()
        val parts = ArrayList<Part>()
        var counter = 0

        // The whole book is one stream of blocks, so a heading opens a section that stays open
        // across the file it came from: chapters are not the same thing as files.
        val open = ArrayList<Int>()   // the level of each section still open
        var current: StringBuilder? = null
        var currentTitle: String? = null
        var currentLevel = 0
        fun flush() {
            val body = current ?: return
            if (body.isNotBlank() || currentTitle != null) {
                parts += Part(currentLevel, currentTitle, body.toString())
            }
            current = null
            currentTitle = null
        }

        for (path in spine) {
            val html = entries[path]?.toString(Charsets.UTF_8) ?: continue
            val docBase = path.substringBeforeLast('/', "")
            val root = Parser(html).parse()
            val bodyNode = root.find("body") ?: root
            for (child in bodyNode.children) {
                when {
                    child.tag.matches(Regex("h[1-6]")) -> {
                        val level = child.tag.substring(1).toIntOrNull() ?: 1
                        flush()
                        while (open.isNotEmpty() && open.last() >= level) open.removeAt(open.lastIndex)
                        open += level
                        currentLevel = open.size
                        currentTitle = inline(child, docBase, entries, images, notes, ++counter)
                        current = StringBuilder()
                    }
                    child.tag == "section" || child.tag == "div" || child.tag == "article" -> {
                        if (isPoem(child)) {
                            current?.append(poem(child, docBase, entries, images, notes))
                        } else if (isFootnote(child)) {
                            addNote(child, docBase, entries, images, notes, notes)
                        } else {
                            for (inner in child.children) emitBlock(inner, docBase, entries, images, notes) { block ->
                                if (current == null) {
                                    currentTitle = null
                                    currentLevel = open.size.coerceAtLeast(1)
                                    current = StringBuilder()
                                }
                                current?.append(block)
                            }
                        }
                    }
                    else -> emitBlock(child, docBase, entries, images, notes) { block ->
                        if (current == null) {
                            currentTitle = null
                            currentLevel = open.size.coerceAtLeast(1)
                            current = StringBuilder()
                        }
                        current?.append(block)
                    }
                }
            }
        }
        flush()
        return Book(parts, notes, images)
    }

    private fun emitBlock(
        node: Node,
        base: String,
        entries: Map<String, ByteArray>,
        images: MutableMap<String, String>,
        notes: MutableList<Pair<String, String>>,
        out: (String) -> Unit,
    ) {
        when {
            node.tag == "p" || node.tag.matches(Regex("h[1-6]")) -> {
                val text = inline(node, base, entries, images, notes, images.size + 1)
                if (text.isNotBlank()) out("<p>$text</p>\n")
            }
            node.tag == "table" -> out(table(node, base, entries, images, notes))
            node.tag == "ul" || node.tag == "ol" -> out(list(node, base, entries, images, notes))
            node.tag == "blockquote" -> {
                val text = inline(node, base, entries, images, notes, images.size + 1)
                if (text.isNotBlank()) out("<cite><p>$text</p></cite>\n")
            }
            node.tag == "img" -> {
                val name = picture(node, base, entries, images)
                if (name != null) out("<image l:href=\"#$name\"/>\n")
            }
            node.tag == "br" -> Unit
            node.children.isNotEmpty() -> {
                for (child in node.children) emitBlock(child, base, entries, images, notes, out)
            }
        }
    }

    private fun isPoem(node: Node): Boolean {
        val mark = node.classes + " " + node.attr("type") + " " + node.attr("epub:type")
        return listOf("poem", "verse", "stanza", "شعر", "بيت").any { mark.contains(it) }
    }

    private fun isFootnote(node: Node): Boolean {
        val mark = node.classes + " " + node.attr("type") + " " + node.attr("epub:type")
        return listOf("footnote", "note", "endnote", "حاشية", "هامش").any { mark.contains(it) }
    }

    private fun poem(
        node: Node,
        base: String,
        entries: Map<String, ByteArray>,
        images: MutableMap<String, String>,
        notes: MutableList<Pair<String, String>>,
    ): String {
        val out = StringBuilder("<poem>\n")
        val stanzas = node.children.filter { it.tag == "div" || it.tag == "p" || it.tag == "section" }
        val grouped = if (stanzas.any { it.tag == "div" || it.tag == "section" }) {
            stanzas
        } else {
            listOf(node)
        }
        for (stanza in grouped) {
            out.append("<stanza>\n")
            val lines = if (stanza === node) stanzas else stanza.children.filter { it.tag == "p" }
            for (line in lines) {
                val text = inline(line, base, entries, images, notes, images.size + 1)
                if (text.isNotBlank()) out.append("<v>").append(text).append("</v>\n")
            }
            out.append("</stanza>\n")
        }
        out.append("</poem>\n")
        return out.toString()
    }

    private fun table(
        node: Node,
        base: String,
        entries: Map<String, ByteArray>,
        images: MutableMap<String, String>,
        notes: MutableList<Pair<String, String>>,
    ): String {
        val out = StringBuilder("<table>\n")
        fun rows(parent: Node) {
            for (child in parent.children) {
                when (child.tag) {
                    "tr" -> {
                        out.append("<tr>")
                        for (cell in child.children) {
                            val tag = if (cell.tag == "th") "th" else "td"
                            val text = inline(cell, base, entries, images, notes, images.size + 1)
                            out.append("<$tag>")
                            if (text.isNotBlank()) out.append("<p>").append(text).append("</p>")
                            out.append("</$tag>")
                        }
                        out.append("</tr>\n")
                    }
                    "thead", "tbody", "tfoot" -> rows(child)
                }
            }
        }
        rows(node)
        out.append("</table>\n")
        return out.toString()
    }

    private fun list(
        node: Node,
        base: String,
        entries: Map<String, ByteArray>,
        images: MutableMap<String, String>,
        notes: MutableList<Pair<String, String>>,
    ): String {
        // FB2 has no list element: an item is a paragraph, and it keeps the mark that told it
        // apart from the one before it.
        val out = StringBuilder()
        var number = 0
        for (item in node.children) {
            if (item.tag != "li") continue
            number++
            val mark = if (node.tag == "ol") arabicNumber(number) + ". " else "• "
            val text = inline(item, base, entries, images, notes, images.size + 1)
            if (text.isNotBlank()) out.append("<p>").append(mark).append(text).append("</p>\n")
        }
        return out.toString()
    }

    private fun addNote(
        node: Node,
        base: String,
        entries: Map<String, ByteArray>,
        images: MutableMap<String, String>,
        notes: MutableList<Pair<String, String>>,
        target: MutableList<Pair<String, String>>,
    ) {
        val id = node.id.ifBlank { "note${notes.size + 1}" }
        val text = inline(node, base, entries, images, notes, images.size + 1)
        if (text.isNotBlank()) target += id to text
    }

    /** The words of a block, with what FB2 can carry of its shape kept. */
    private fun inline(
        node: Node,
        base: String,
        entries: Map<String, ByteArray>,
        images: MutableMap<String, String>,
        notes: MutableList<Pair<String, String>>,
        counter: Int,
    ): String {
        val out = StringBuilder()
        fun walk(parent: Node) {
            for (child in parent.children) {
                when (child.tag) {
                    "#text" -> out.append(escape(child.text))
                    "strong", "b" -> out.append("<strong>").also { walk(child) }.append("</strong>")
                    "em", "i" -> out.append("<em>").also { walk(child) }.append("</em>")
                    "sup" -> out.append("<sup>").also { walk(child) }.append("</sup>")
                    "sub" -> out.append("<sub>").also { walk(child) }.append("</sub>")
                    "br" -> out.append(" ")
                    "img" -> {
                        val name = picture(child, base, entries, images)
                        if (name != null) out.append("<image l:href=\"#$name\"/>")
                    }
                    "a" -> {
                        val href = child.attr("href")
                        val kind = child.attr("type") + " " + child.attr("epub:type")
                        if (href.startsWith("#") && (kind.contains("note") || isNoteTarget(href, notes))) {
                            out.append("<a l:href=\"").append(escape(href)).append("\" type=\"note\">")
                            walk(child)
                            out.append("</a>")
                        } else {
                            walk(child)
                        }
                    }
                    else -> walk(child)
                }
            }
        }
        walk(node)
        return out.toString().trim()
    }

    private fun isNoteTarget(href: String, notes: List<Pair<String, String>>): Boolean =
        notes.any { it.first == href.removePrefix("#") }

    private fun picture(
        node: Node,
        base: String,
        entries: Map<String, ByteArray>,
        images: MutableMap<String, String>,
    ): String? {
        val src = node.attr("src").ifBlank { node.attr("xlink:href") }
        if (src.isBlank()) return null
        val path = resolve(base, src)
        val data = entries[path] ?: entries[src] ?: return null
        val name = "img${images.size + 1}." + path.substringAfterLast('.', "jpg")
        images[name] = java.util.Base64.getEncoder().encodeToString(data)
        return name
    }

    // ------------------------------------------------------------------ the file as written

    private fun build(book: Book, title: String): String {
        val out = StringBuilder()
        out.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        out.append("<FictionBook xmlns=\"http://www.gribuser.ru/xml/fictionbook/2.0\" ")
        out.append("xmlns:l=\"http://www.w3.org/1999/xlink\">\n")
        out.append("<description><title-info><genre>prose</genre>")
        out.append("<book-title>").append(escape(title)).append("</book-title>")
        out.append("<lang>ar</lang></title-info>")
        out.append("<document-info><program-used>مكتبة</program-used>")
        out.append("<id>").append(System.currentTimeMillis()).append("</id>")
        out.append("<version>1.0</version></document-info></description>\n")

        out.append("<body>\n")
        var depth = 0
        for (part in book.parts) {
            val level = part.level.coerceAtLeast(1)
            while (depth >= level) {
                out.append("</section>\n")
                depth--
            }
            while (depth < level - 1) {
                out.append("<section>\n")
                depth++
            }
            out.append("<section>\n")
            depth++
            part.title?.let {
                out.append("<title><p>").append(it).append("</p></title>\n")
            }
            out.append(part.body)
        }
        while (depth > 0) {
            out.append("</section>\n")
            depth--
        }
        out.append("</body>\n")

        if (book.notes.isNotEmpty()) {
            out.append("<body name=\"notes\">\n<section>\n")
            for ((id, text) in book.notes) {
                out.append("<title><p>حواشٍ</p></title>\n")
                out.append("<aside id=\"").append(escape(id)).append("\"><p>")
                out.append(text).append("</p></aside>\n")
            }
            out.append("</section>\n</body>\n")
        }

        for ((name, data) in book.images) {
            val type = when (name.substringAfterLast('.').lowercase()) {
                "png" -> "image/png"
                "gif" -> "image/gif"
                "svg" -> "image/svg+xml"
                "webp" -> "image/webp"
                else -> "image/jpeg"
            }
            out.append("<binary id=\"").append(name).append("\" content-type=\"")
            out.append(type).append("\">").append(data).append("</binary>\n")
        }
        out.append("</FictionBook>\n")
        return out.toString()
    }

    /** A number as Arabic writes it. */
    private fun arabicNumber(number: Int): String {
        val digits = "٠١٢٣٤٥٦٧٨٩"
        return buildString {
            for (c in number.toString()) append(if (c in '0'..'9') digits[c - '0'] else c)
        }
    }

    private fun escape(text: String): String = xmlClean(text)
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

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

    // ------------------------------------------------------------------ a small HTML reader

    /** Just enough of a reader: elements, their attributes, and their text, in the order read. */
    private class Parser(private val html: String) {

        private var index = 0

        fun parse(): Node {
            val root = Node("#root")
            val stack = ArrayDeque<Node>().apply { addLast(root) }
            while (index < html.length) {
                val at = html.indexOf('<', index)
                if (at < 0) {
                    appendText(stack.last(), html.substring(index))
                    break
                }
                if (at > index) appendText(stack.last(), html.substring(index, at))
                if (html.startsWith("<!--", at)) {
                    val end = html.indexOf("-->", at).let { if (it < 0) html.length else it + 3 }
                    index = end
                    continue
                }
                if (html.startsWith("<!", at) || html.startsWith("<?", at)) {
                    val end = html.indexOf('>', at).let { if (it < 0) html.length else it + 1 }
                    index = end
                    continue
                }
                val close = html.indexOf('>', at)
                if (close < 0) break
                val raw = html.substring(at + 1, close)
                index = close + 1
                if (raw.startsWith("/")) {
                    val name = raw.drop(1).trim().lowercase()
                    for (i in stack.lastIndex downTo 1) {
                        if (stack[i].tag == name) {
                            while (stack.size > i) stack.removeLast()
                            break
                        }
                    }
                    continue
                }
                val selfClosing = raw.endsWith("/")
                val body = raw.removeSuffix("/").trim()
                val name = body.takeWhile { !it.isWhitespace() }.lowercase()
                if (name.isEmpty()) continue
                val node = Node(name, attributes(body))
                stack.last().children += node
                if (!selfClosing && name !in VOID) stack.addLast(node)
            }
            return root
        }

        private fun appendText(parent: Node, text: String) {
            if (text.isEmpty()) return
            parent.children += Node("#text", text = decode(text))
        }

        private fun attributes(body: String): Map<String, String> {
            val out = HashMap<String, String>()
            for (match in ATTR.findAll(body)) {
                out[match.groupValues[1].lowercase()] = decode(match.groupValues[2])
            }
            return out
        }

        private fun decode(text: String): String = text
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&amp;", "&")

        private val ATTR = Regex("([\\w:.-]+)\\s*=\\s*\"([^\"]*)\"")
        private val VOID = setOf("br", "img", "hr", "meta", "link", "input", "col", "area", "base", "source")
    }

    private fun Node.find(tag: String): Node? {
        if (this.tag == tag) return this
        for (child in children) child.find(tag)?.let { return it }
        return null
    }
}
