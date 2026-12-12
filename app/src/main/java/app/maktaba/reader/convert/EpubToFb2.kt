package app.maktaba.reader.convert

import java.io.File
import java.util.zip.ZipInputStream

/**
 * An EPUB in, an FB2 out. FB2 is a book of sections: a title, then paragraphs, then the next
 * title. The EPUB's own parts are walked in reading order, so a heading becomes a section and
 * everything under it stays under it. What FB2 cannot hold — the styling, the exact placement of
 * a picture, a table's columns — is said to the reader before anything is written.
 */
object EpubToFb2 {

    /** What this direction loses, said plainly, before he decides. */
    const val LOSS = "يبقى النص والعناوين والصور والتشكيل. يضيع: تنسيق الكتاب وألوانه وخطوطه، " +
        "وموضع الصورة داخل السطر يصير صورةً بين فقرتين، والجداول تصير فقرات، والهوامش المعلّقة تصير نصًّا."

    fun convert(file: File, title: String): Result<String> = runCatching {
        val read = read(file)
        if (read.first.isEmpty()) error("لا نصّ في هذا الكتاب يُنقل إلى FB2")
        build(read.first, read.second, title.ifBlank { "كتاب" })
    }

    private class Part(val title: String?, val body: String)

    private fun read(file: File): Pair<List<Part>, Map<String, String>> {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(file.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }
        val container = entries["META-INF/container.xml"]?.toString(Charsets.UTF_8)
            ?: return emptyList<Part>() to emptyMap()
        val opfPath = Regex("full-path=\"([^\"]+)\"").find(container)?.groupValues?.get(1)
            ?: return emptyList<Part>() to emptyMap()
        val opf = entries[opfPath]?.toString(Charsets.UTF_8) ?: return emptyList<Part>() to emptyMap()
        val base = opfPath.substringBeforeLast('/', "")
        val manifest = HashMap<String, String>()
        for (item in Regex("<item\\b[^>]*>").findAll(opf)) {
            val tag = item.value
            val id = attribute(tag, "id") ?: continue
            val href = attribute(tag, "href") ?: continue
            manifest[id] = if (base.isEmpty()) href else "$base/$href"
        }
        val spine = Regex("<itemref\\b[^>]*>").findAll(opf)
            .mapNotNull { attribute(it.value, "idref") }
            .mapNotNull { manifest[it] }
            .toList()
        val images = HashMap<String, String>()
        var index = 0
        val parts = ArrayList<Part>()
        for (path in spine) {
            val html = entries[path]?.toString(Charsets.UTF_8) ?: continue
            // A picture inside a chapter is named from the chapter's own folder, not the OPF's.
            val docBase = path.substringBeforeLast('/', "")
            val body = html.substringAfter("<body", html).substringAfter(">", html)
                .substringBeforeLast("</body>", "")
            val blocks = ArrayList<Pair<String, String>>()
            for (match in BLOCK.findAll(body)) {
                val tag = match.groupValues[1].lowercase()
                if (tag.isEmpty()) {
                    // A picture written on its own, with no closing tag.
                    val src = attribute(match.groupValues[4], "src") ?: continue
                    val name = picture(src, docBase, entries, ++index) ?: continue
                    images[name] = entries[resolve(docBase, src)]?.let {
                        java.util.Base64.getEncoder().encodeToString(it)
                    } ?: continue
                    blocks += "image" to name
                    continue
                }
                val inner = match.groupValues[3]
                when {
                    tag in HEADINGS -> blocks += "title" to text(inner)
                    tag == "img" -> {
                        val src = attribute(match.value, "src") ?: continue
                        val name = picture(src, docBase, entries, ++index) ?: continue
                        images[name] = entries[resolve(docBase, src)]?.let {
                            java.util.Base64.getEncoder().encodeToString(it)
                        } ?: continue
                        blocks += "image" to name
                    }
                    else -> {
                        val t = text(inner)
                        if (t.isNotBlank()) blocks += "p" to t
                    }
                }
            }
            var heading: String? = null
            val out = StringBuilder()
            for ((kind, value) in blocks) {
                when (kind) {
                    "title" -> {
                        if (out.isNotEmpty()) parts += Part(heading, out.toString())
                        out.setLength(0)
                        heading = value
                    }
                    "p" -> out.append("<p>").append(escape(value)).append("</p>\n")
                    "image" -> out.append("<image l:href=\"#").append(value).append("\"/>\n")
                }
            }
            if (out.isNotEmpty()) parts += Part(heading, out.toString())
        }
        return parts to images
    }

    /** The name a picture is given, and whether the book really holds it. */
    private fun picture(
        src: String,
        base: String,
        entries: Map<String, ByteArray>,
        index: Int,
    ): String? {
        val full = resolve(base, src)
        if (entries[full] == null && entries[src] == null) return null
        return "img$index." + full.substringAfterLast('.', "jpg")
    }

    /** A path as the zip holds it: `OEBPS/../images/a.png` is `images/a.png`. */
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

    private fun build(parts: List<Part>, binaries: Map<String, String>, title: String): String {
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
        for (part in parts) {
            out.append("<section>\n")
            part.title?.let {
                out.append("<title><p>").append(escape(it)).append("</p></title>\n")
            }
            out.append(part.body)
            out.append("</section>\n")
        }
        out.append("</body>\n")
        for ((name, data) in binaries) {
            val type = when (name.substringAfterLast('.').lowercase()) {
                "png" -> "image/png"
                "gif" -> "image/gif"
                "svg" -> "image/svg+xml"
                else -> "image/jpeg"
            }
            out.append("<binary id=\"").append(name).append("\" content-type=\"")
            out.append(type).append("\">").append(data).append("</binary>\n")
        }
        out.append("</FictionBook>\n")
        return out.toString()
    }

    private fun text(html: String): String = html
        .replace(Regex("(?is)<br\\s*/?>"), " ")
        .replace(Regex("(?is)<[^>]+>"), "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun attribute(tag: String, name: String): String? =
        Regex("$name\\s*=\\s*\"([^\"]*)\"").find(tag)?.groupValues?.get(1)

    private val BLOCK = Regex(
        "(?is)<(h1|h2|h3|h4|h5|h6|p|div|img)\\b([^>]*)>(.*?)</\\1>|<img\\b([^>]*)/?>",
    )
    private val HEADINGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")
}
