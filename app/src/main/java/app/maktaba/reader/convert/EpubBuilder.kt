package app.maktaba.reader.convert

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

    /** How many pictures have been added, so a caller can number the next one. */
    fun images(): Int = images.size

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
                zip.write(checked(name, text).toByteArray(Charsets.UTF_8))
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

    /**
     * A file the reader cannot open is worse than a conversion that says it failed: every XML part
     * is read back by a real parser before it goes into the zip, and a part that will not parse
     * stops the conversion with the reason and the place, instead of shipping a broken book.
     */
    private fun checked(name: String, text: String): String {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        runCatching { factory.isNamespaceAware = true }
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        try {
            factory.newDocumentBuilder().parse(org.xml.sax.InputSource(java.io.StringReader(text)))
        } catch (e: Throwable) {
            val where = (e as? org.xml.sax.SAXParseException)?.let {
                " عند السطر ${it.lineNumber}، العمود ${it.columnNumber}"
            }.orEmpty()
            throw IllegalStateException("الملف الناتج غير صالح في $name$where")
        }
        return text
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
        fun escape(text: String): String = xmlClean(text)
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

        fun escapeAttr(text: String): String = escape(text).replace("\"", "&quot;")
    }
}
