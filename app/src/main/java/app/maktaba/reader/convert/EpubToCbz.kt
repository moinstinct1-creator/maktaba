package app.maktaba.reader.convert

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * An EPUB in, a comic in a zip (CBZ) out: the pictures of the book, in the order the book shows
 * them. A comic holds pictures and nothing else, so a book of text has nothing to give here, and
 * that is said before the file is written rather than discovered afterwards.
 */
object EpubToCbz {

    const val KEEPS = "يبقى: صور الكتاب بترتيب صفحاتها."

    const val LOSS = "يبقى ما في الكتاب من صور بترتيب صفحاتها. يضيف: كل نص الكتاب يضيع، " +
        "فـCBZ صور لا نص، والكتاب الذي لا صور فيه لا يخرج منه ملف."

    const val LIMIT = "وما لا تحمله الصيغة: النصّ، فـCBZ صور لا نصّ."

    fun convert(file: File, title: String): Result<ByteArray> = runCatching {
        val pages = pages(file)
        if (pages.isEmpty()) error("لا صور في هذا الكتاب، وCBZ لا يحمل نصًّا")
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            pages.forEachIndexed { index, (extension, data) ->
                val name = "page-%04d.%s".format(index + 1, extension)
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        out.toByteArray()
    }

    private fun pages(file: File): List<Pair<String, ByteArray>> {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(file.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }
        val container = entries["META-INF/container.xml"]?.toString(Charsets.UTF_8) ?: return emptyList()
        val opfPath = Regex("full-path=\"([^\"]+)\"").find(container)?.groupValues?.get(1)
            ?: return emptyList()
        val opf = entries[opfPath]?.toString(Charsets.UTF_8) ?: return emptyList()
        val base = opfPath.substringBeforeLast('/', "")
        val manifest = HashMap<String, String>()
        for (item in Regex("<item\\b[^>]*>").findAll(opf)) {
            val id = attribute(item.value, "id") ?: continue
            val href = attribute(item.value, "href") ?: continue
            manifest[id] = if (base.isEmpty()) href else "$base/$href"
        }
        val spine = Regex("<itemref\\b[^>]*>").findAll(opf)
            .mapNotNull { attribute(it.value, "idref") }
            .mapNotNull { manifest[it] }
            .toList()
        val pages = ArrayList<Pair<String, ByteArray>>()
        for (path in spine) {
            val html = entries[path]?.toString(Charsets.UTF_8) ?: continue
            val docBase = path.substringBeforeLast('/', "")
            for (match in IMG.findAll(html)) {
                val src = attribute(match.value, "src") ?: continue
                val full = resolve(docBase, src)
                val data = entries[full] ?: entries[src] ?: continue
                pages += full.substringAfterLast('.', "jpg").lowercase() to data
            }
        }
        // A book of pictures may hold them all in one manifest entry per page, never mentioned in
        // the text: whatever is a picture and was not already taken is added in manifest order.
        for ((_, href) in manifest) {
            if (pages.any { it.second === entries[href] }) continue
            val data = entries[href] ?: continue
            val extension = href.substringAfterLast('.', "").lowercase()
            if (extension !in PICTURES) continue
            pages += extension to data
        }
        return pages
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

    private fun attribute(tag: String, name: String): String? =
        Regex("$name\\s*=\\s*\"([^\"]*)\"").find(tag)?.groupValues?.get(1)

    private val IMG = Regex("(?is)<img\\b[^>]*>")
    private val PICTURES = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")
}
