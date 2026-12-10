package app.maktaba.reader.convert

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Builds an EPUB 3 file out of parts. The reader only knows EPUB, so every other format the
 * library accepts is turned into one at import and read exactly like a bought book.
 */
class EpubBuilder(
    private val title: String,
    private val author: String,
    private val language: String,
    /** True for a book of pictures: the pages keep the size the pictures were drawn at. */
    private val fixedLayout: Boolean = false,
) {
    private class Chapter(val name: String, val html: String, val title: String?)

    private val chapters = ArrayList<Chapter>()
    private val images = LinkedHashMap<String, ByteArray>()

    fun chapter(name: String, html: String, title: String? = null) {
        chapters += Chapter(name, html, title)
    }

    fun image(name: String, bytes: ByteArray) {
        images[name] = bytes
    }

    fun build(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            // The mimetype entry has to come first and uncompressed: that is how an EPUB says
            // what it is, and a reader that does not find it first refuses the file.
            val mime = "application/epub+zip".toByteArray(Charsets.UTF_8)
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mime.size.toLong()
                compressedSize = mime.size.toLong()
                crc = CRC32().apply { update(mime) }.value
            }
            zip.putNextEntry(mimeEntry)
            zip.write(mime)
            zip.closeEntry()

            fun write(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            write(
                "META-INF/container.xml",
                """<?xml version="1.0" encoding="utf-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
</container>""",
            )

            chapters.forEachIndexed { index, chapter ->
                write("OEBPS/text/${chapter.name}", page(chapter.html))
                if (index == 0) Unit
            }

            images.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry("OEBPS/Images/$name"))
                zip.write(bytes)
                zip.closeEntry()
            }

            write("OEBPS/content.opf", opf())
            write("OEBPS/nav.xhtml", nav())
            write("OEBPS/toc.ncx", ncx())
        }
        return out.toByteArray()
    }

    private fun page(body: String): String = """<?xml version="1.0" encoding="utf-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="$language" xml:lang="$language">
<head><meta charset="utf-8"/><title>${escape(title)}</title>
<style>html,body{margin:0;padding:0} body{font-size:1em} h1{font-size:1.4em;margin:1em 0 .6em} p{margin:0 0 .55em;text-align:justify} img{max-width:100%;height:auto;display:block;margin:.6em auto}</style>
</head><body>$body</body></html>"""

    private fun opf(): String {
        val manifest = StringBuilder()
        val spine = StringBuilder()
        chapters.forEachIndexed { index, chapter ->
            manifest.append("""<item id="c$index" href="text/${chapter.name}" media-type="application/xhtml+xml"/>\n""")
            spine.append("""<itemref idref="c$index"/>\n""")
        }
        images.forEach { (name, _) ->
            val type = when (name.substringAfterLast('.', "").lowercase()) {
                "png" -> "image/png"
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                "svg" -> "image/svg+xml"
                else -> "image/jpeg"
            }
            manifest.append("""<item id="i-${escapeAttr(name)}" href="Images/$name" media-type="$type"/>\n""")
        }
        val fixedMeta = if (fixedLayout) {
            """<meta property="rendition:layout">pre-paginated</meta><meta property="rendition:spread">none</meta>"""
        } else {
            ""
        }
        return """<?xml version="1.0" encoding="utf-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="bookid">urn:uuid:${java.util.UUID.randomUUID()}</dc:identifier>
    <dc:title>${escape(title)}</dc:title>
    <dc:creator>${escape(author)}</dc:creator>
    <dc:language>$language</dc:language>
    <meta property="dcterms:modified">${stamp()}</meta>
    $fixedMeta
  </metadata>
  <manifest>
    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
$manifest  </manifest>
  <spine toc="ncx">
$spine  </spine>
</package>"""
    }

    private fun nav(): String {
        val items = chapters.mapIndexed { index, chapter ->
            """<li><a href="text/${chapter.name}">${escape(titleFor(index))}</a></li>"""
        }.joinToString("\n")
        return """<?xml version="1.0" encoding="utf-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="$language">
<head><title>${escape(title)}</title></head>
<body><nav epub:type="toc" id="toc"><h1>${escape(title)}</h1><ol>
$items
</ol></nav></body></html>"""
    }

    private fun ncx(): String {
        val points = chapters.mapIndexed { index, chapter ->
            """<navPoint id="n$index" playOrder="${index + 1}"><navLabel><text>${escape(titleFor(index))}</text></navLabel><content src="text/${chapter.name}"/></navPoint>"""
        }.joinToString("\n")
        return """<?xml version="1.0" encoding="utf-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
<head><meta name="dtb:uid" content="urn:uuid:${java.util.UUID.randomUUID()}"/></head>
<docTitle><text>${escape(title)}</text></docTitle>
<navMap>
$points
</navMap></ncx>"""
    }

    private fun titleFor(index: Int): String =
        chapters.getOrNull(index)?.title?.takeIf { it.isNotBlank() } ?: "الفصل ${index + 1}"

    private fun stamp(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
            .format(java.util.Date())

    companion object {
        fun escape(text: String): String = text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

        fun escapeAttr(text: String): String = escape(text).replace("\"", "&quot;")
    }
}

/**
 * FB2 in, EPUB out. An FB2 is one XML file with sections and pictures inside it; every top-level
 * section becomes a chapter, and the pictures are pulled out and referenced from the text.
 */
object Fb2ToEpub {

    fun isFb2(bytes: ByteArray): Boolean {
        val head = bytes.take(4096).toByteArray().toString(Charsets.UTF_8)
        return head.contains("FictionBook", ignoreCase = true)
    }

    fun convert(bytes: ByteArray): ByteArray? = runCatching {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(bytes.inputStream(), null)

        var title = ""
        var author = ""
        val binaries = LinkedHashMap<String, ByteArray>()
        val chapters = ArrayList<Pair<String, String>>()

        val body = StringBuilder()
        var depth = 0
        var inBody = false
        var inBinary = false
        var binaryId = ""
        var binaryData = StringBuilder()
        var chapterTitle = ""
        var currentTitle = StringBuilder()
        var inTitle = false
        var firstName = ""
        var lastName = ""
        var inAuthor = false

        fun closeChapter() {
            if (body.isNotBlank()) {
                chapters += (chapterTitle.ifEmpty { "الفصل ${chapters.size + 1}" }) to body.toString()
            }
            body.setLength(0)
            chapterTitle = ""
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.lowercase()
                    when {
                        name == "body" -> inBody = true
                        name == "binary" -> {
                            inBinary = true
                            binaryId = parser.getAttributeValue(null, "id") ?: ""
                            binaryData = StringBuilder()
                        }
                        name == "author" -> inAuthor = true
                        name == "first-name" && inAuthor -> firstName = parser.nextText()
                        name == "last-name" && inAuthor -> lastName = parser.nextText()
                        name == "book-title" -> if (title.isEmpty()) title = parser.nextText()
                        name == "section" && inBody -> {
                            depth++
                            if (depth == 1) closeChapter()
                        }
                        name == "title" && inBody -> {
                            inTitle = true
                            currentTitle = StringBuilder()
                        }
                        name == "p" && inBody -> {
                            if (inTitle) {
                                val text = parser.nextText()
                                if (currentTitle.isNotEmpty()) currentTitle.append(' ')
                                currentTitle.append(text)
                            } else {
                                body.append("<p>").append(EpubBuilder.escape(parser.nextText())).append("</p>\n")
                            }
                        }
                        name == "image" && inBody -> {
                            val href = parser.getAttributeValue(null, "href")
                                ?: parser.getAttributeValue("http://www.w3.org/1999/xlink", "href")
                            if (href != null) {
                                val id = href.removePrefix("#")
                                body.append("<img src=\"#").append(EpubBuilder.escapeAttr(id)).append("\"/>\n")
                            }
                        }
                        name == "empty-line" && inBody -> body.append("<p>&#160;</p>\n")
                    }
                }
                XmlPullParser.TEXT -> if (inBinary) binaryData.append(parser.text)
                XmlPullParser.END_TAG -> {
                    val name = parser.name.lowercase()
                    when {
                        name == "binary" -> {
                            inBinary = false
                            if (binaryId.isNotEmpty()) {
                                runCatching {
                                    android.util.Base64.decode(binaryData.toString(), android.util.Base64.DEFAULT)
                                }.getOrNull()?.let { binaries[binaryId] = it }
                            }
                        }
                        name == "author" -> inAuthor = false
                        name == "title" && inBody -> {
                            inTitle = false
                            val text = currentTitle.toString().trim()
                            if (depth <= 1 && chapterTitle.isEmpty()) {
                                chapterTitle = text
                                body.append("<h1>").append(EpubBuilder.escape(text)).append("</h1>\n")
                            } else if (text.isNotEmpty()) {
                                body.append("<h2>").append(EpubBuilder.escape(text)).append("</h2>\n")
                            }
                        }
                        name == "section" && inBody -> depth--
                        name == "body" -> {
                            closeChapter()
                            inBody = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        closeChapter()

        if (chapters.isEmpty()) return null
        val authorName = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")
        val builder = EpubBuilder(
            title = title.ifBlank { "بلا عنوان" },
            author = authorName,
            language = "ar",
        )
        chapters.forEachIndexed { index, (chapterTitleText, html) ->
            val name = "ch${index + 1}.xhtml"
            // Pictures are addressed by their binary id; they become files and keep their id as
            // the name so the references in the text still find them.
            val rewritten = Regex("src=\"#([^\"]+)\"").replace(html) { match ->
                val id = match.groupValues[1]
                val bytes = binaries[id]
                if (bytes == null) {
                    "src=\"\""
                } else {
                    val file = safeName(id)
                    builder.image(file, bytes)
                    "src=\"../Images/$file\""
                }
            }
            val lead = if (rewritten.trimStart().startsWith("<h1>")) {
                ""
            } else {
                "<h1>${EpubBuilder.escape(chapterTitleText)}</h1>\n"
            }
            builder.chapter(name, lead + rewritten, chapterTitleText)
        }
        builder.build()
    }.getOrNull()

    private fun safeName(id: String): String {
        val base = id.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (base.contains('.')) base else "$base.jpg"
    }
}
