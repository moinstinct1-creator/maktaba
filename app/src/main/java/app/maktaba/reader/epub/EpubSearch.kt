package app.maktaba.reader.epub

import java.io.File
import java.util.zip.ZipFile

/**
 * A word search inside an EPUB, done on the file itself: Readium 3.4.0's navigator ships no search
 * API, so the text is read from the book and each hit knows which part of the book it sits in and
 * how far into that part it is. Arabic is matched without its marks, so a word typed plainly finds
 * it in a vocalised text.
 */
object EpubSearch {

    data class Hit(
        val href: String,
        val progression: Double,
        val snippet: String,
        val chapter: String,
    )

    private val MARKS = Regex("[\\u064B-\\u0652\\u0670\\u0640\\u06D6-\\u06ED]")
    private val TAGS = Regex("<[^>]+>")
    private val SPACES = Regex("\\s+")

    fun search(file: File, query: String, limit: Int = 200): List<Hit> {
        val needle = normalise(query)
        if (needle.length < 2) return emptyList()
        val hits = ArrayList<Hit>()
        ZipFile(file).use { zip ->
            val opfDir = opfDir(zip)
            val entries = zip.entries().toList().filter {
                val name = it.name.lowercase()
                !it.isDirectory && (name.endsWith(".xhtml") || name.endsWith(".html") || name.endsWith(".htm"))
            }
            for (entry in entries) {
                if (hits.size >= limit) break
                val raw = runCatching {
                    zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull() ?: continue
                val text = plain(raw)
                val flat = normalise(text)
                var from = flat.indexOf(needle)
                while (from >= 0 && hits.size < limit) {
                    val snippet = snippetOf(text, from, needle.length)
                    val progression = if (flat.isEmpty()) 0.0 else from.toDouble() / flat.length
                    val href = entry.name.removePrefix(opfDir).removePrefix("/")
                    hits += Hit(
                        href = href,
                        progression = progression.coerceIn(0.0, 1.0),
                        snippet = snippet,
                        chapter = chapterName(entry.name),
                    )
                    from = flat.indexOf(needle, from + needle.length)
                }
            }
        }
        return hits
    }

    private fun normalise(text: String): String = MARKS.replace(text, "").lowercase()

    private fun plain(html: String): String {
        val withoutHead = html.replace(Regex("(?is)<(head|style|script)[^>]*>.*?</\\1>"), " ")
        val noTags = TAGS.replace(withoutHead, " ")
        return SPACES.replace(
            noTags.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'"),
            " ",
        ).trim()
    }

    /** The visible text and the match index live in the same string once marks are removed. */
    private fun snippetOf(text: String, index: Int, length: Int): String {
        val start = (index - 50).coerceAtLeast(0)
        val end = (index + length + 70).coerceAtMost(text.length)
        val cut = text.substring(start, end).trim()
        return (if (start > 0) "…" else "") + cut + (if (end < text.length) "…" else "")
    }

    private fun chapterName(entryName: String): String =
        entryName.substringAfterLast('/').substringBeforeLast('.')

    private fun opfDir(zip: ZipFile): String {
        val container = runCatching {
            zip.getEntry("META-INF/container.xml")?.let { entry ->
                zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
            }
        }.getOrNull() ?: return ""
        val path = Regex("full-path=\"([^\"]+)\"").find(container)?.groupValues?.get(1) ?: return ""
        val dir = path.substringBeforeLast('/', "")
        return if (dir.isEmpty()) "" else "$dir/"
    }
}
