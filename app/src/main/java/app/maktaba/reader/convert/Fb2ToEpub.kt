package app.maktaba.reader.convert

import android.util.Xml
import org.xmlpull.v1.XmlPullParser

/**
 * FB2 in, EPUB out. An FB2 is one XML file with sections and pictures inside it; every top-level
 * section becomes a chapter, and the pictures are pulled out and referenced from the text.
 */
object Fb2ToEpub {

    fun isFb2(bytes: ByteArray): Boolean {
        val head = bytes.take(4096).toByteArray().toString(Charsets.UTF_8)
        return head.contains("FictionBook", ignoreCase = true)
    }

    const val KEEPS = "يبقى: النصّ، والعناوين بستة مستويات، والصور."

    const val LOSS = "يضيع: شكل الكتاب، والتشديد المائل (لا يُقرأ من FB2)."

    const val LIMIT = ""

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
                            // The depth of the section is the level of the title: FB2 nests its
                            // sections instead of numbering its headings, so the nesting carries
                            // six levels as EPUB does.
                            val level = depth.coerceIn(1, 6)
                            if (depth <= 1 && chapterTitle.isEmpty()) {
                                chapterTitle = text
                                body.append("<h").append(level).append(">")
                                    .append(EpubBuilder.escape(text))
                                    .append("</h").append(level).append(">\n")
                            } else if (text.isNotEmpty()) {
                                body.append("<h").append(level).append(">")
                                    .append(EpubBuilder.escape(text))
                                    .append("</h").append(level).append(">\n")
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
