package app.maktaba.reader.epub

import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Pulls the title, the author, the language and the cover out of an EPUB 2 or 3 file. */
object EpubParser {

    data class Meta(
        val title: String,
        val author: String,
        val language: String,
        val description: String,
        val cover: ByteArray?,
    )

    /**
     * True when the file really is an EPUB: a zip holding a package document, with the
     * container the format requires (or the mimetype it declares). A PDF, a ZIP of
     * something else, or a renamed file answers false.
     */
    fun isEpub(file: File): Boolean = try {
        ZipFile(file).use { zip ->
            val declared = zip.getEntry("mimetype")?.let { entry ->
                zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
            }?.trim()
            val hasContainer = zip.getEntry("META-INF/container.xml") != null
            val declaresEpub = declared.equals("application/epub+zip", ignoreCase = true)
            firstEntry(zip, ".opf") != null && (hasContainer || declaresEpub)
        }
    } catch (e: Exception) {
        false
    }

    fun parse(file: File): Meta {
        var title = ""
        var author = ""
        var language = ""
        var description = ""
        var cover: ByteArray? = null
        try {
            ZipFile(file).use { zip ->
                val container = entryText(zip, "META-INF/container.xml") ?: ""
                val opfPath = Regex("<rootfile[^>]*full-path\\s*=\\s*\"([^\"]+)\"")
                    .find(container)?.groupValues?.get(1)
                val opfEntry = when {
                    opfPath != null && zip.getEntry(opfPath) != null -> zip.getEntry(opfPath)
                    else -> firstEntry(zip, ".opf")
                }
                if (opfEntry != null) {
                    val opf = entryText(zip, opfEntry.name) ?: ""
                    title = tagText(opf, "dc:title").ifEmpty { tagText(opf, "title") }
                    author = tagText(opf, "dc:creator").ifEmpty { tagText(opf, "creator") }
                    language = tagText(opf, "dc:language")
                    description = tagText(opf, "dc:description").ifEmpty { tagText(opf, "description") }
                    val base = opfEntry.name.substringBeforeLast('/', "")
                    val href = coverHref(opf)?.let { resolve(base, it) }
                    if (href != null) cover = entryBytes(zip, href)
                }
            }
        } catch (e: Exception) {
            // a broken file still imports; it just falls back to its file name
        }
        return Meta(
            title = title.trim(),
            author = author.trim(),
            language = language.trim(),
            description = description.replace(Regex("\\s+"), " ").trim(),
            cover = cover,
        )
    }

    private fun firstEntry(zip: ZipFile, suffix: String): ZipEntry? {
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.name.endsWith(suffix, ignoreCase = true)) return entry
        }
        return null
    }

    private fun entryText(zip: ZipFile, name: String): String? {
        val entry = zip.getEntry(name) ?: return null
        return entryBytes(zip, entry.name)?.toString(Charsets.UTF_8)
    }

    private fun entryBytes(zip: ZipFile, name: String): ByteArray? = try {
        val entry = zip.getEntry(name) ?: return null
        zip.getInputStream(entry).use { it.readBytes() }
    } catch (e: Exception) {
        null
    }

    private fun tagText(opf: String, tag: String): String {
        val pattern = "<" + Regex.escape(tag) + "(?:\\s[^>]*)?>(.*?)</" + Regex.escape(tag) + ">"
        val match = Regex(pattern, setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(opf) ?: return ""
        val inner = match.groupValues[1].replace(Regex("<[^>]+>"), " ")
        return unescape(inner).trim()
    }

    private fun coverHref(opf: String): String? {
        val withProperty = Regex("<item[^>]*properties\\s*=\\s*\"[^\"]*cover-image[^\"]*\"[^>]*>")
            .find(opf)?.value
        withProperty?.let { tag -> attr(tag, "href")?.let { return it } }

        val coverMeta = Regex("<meta[^>]*name\\s*=\\s*\"cover\"[^>]*>").find(opf)?.value
        val id = coverMeta?.let { attr(it, "content") }
        if (id != null) {
            for (item in Regex("<item[^>]*>").findAll(opf)) {
                if (attr(item.value, "id") == id) {
                    attr(item.value, "href")?.let { return it }
                }
            }
        }

        val image = Regex("<item[^>]*media-type\\s*=\\s*\"image/[^\"]*\"[^>]*>").find(opf)?.value
        image?.let { tag -> attr(tag, "href")?.let { return it } }
        return null
    }

    private fun attr(tag: String, name: String): String? =
        Regex("\\b" + Regex.escape(name) + "\\s*=\\s*\"([^\"]*)\"")
            .find(tag)?.groupValues?.get(1)

    private fun resolve(base: String, href: String): String {
        val decoded = try {
            URLDecoder.decode(href, "UTF-8")
        } catch (e: Exception) {
            href
        }
        val path = if (base.isEmpty()) decoded else "$base/$decoded"
        val out = ArrayList<String>()
        for (part in path.split("/")) {
            when (part) {
                "", "." -> Unit
                ".." -> if (out.isNotEmpty()) out.removeAt(out.size - 1)
                else -> out.add(part)
            }
        }
        return out.joinToString("/")
    }

    private fun unescape(text: String): String {
        var out = text
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
        out = Regex("&#x([0-9a-fA-F]+);").replace(out) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null) String(Character.toChars(code)) else match.value
        }
        out = Regex("&#([0-9]+);").replace(out) { match ->
            val code = match.groupValues[1].toIntOrNull()
            if (code != null) String(Character.toChars(code)) else match.value
        }
        return out
    }
}
