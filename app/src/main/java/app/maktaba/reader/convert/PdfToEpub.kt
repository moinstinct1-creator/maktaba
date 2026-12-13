package app.maktaba.reader.convert

import app.maktaba.reader.pdf.PdfFile
import app.maktaba.reader.pdf.PdfText
import java.io.File

/**
 * A PDF in, an EPUB out — the best that can be done, and no more than that is claimed. The page's
 * own text layer is read where it exists, page by page, and its lines are gathered into paragraphs;
 * a page with no text layer (a scan) is left out and counted, and the reader is told the count.
 */
object PdfToEpub {

    const val KEEPS = "يبقى: النصّ الذي في الملف مرتّبًا في فصول، والعناوين المكتشفة بحجم خطّها، " +
        "والصور المدمجة في مكانها."

    const val LOSS = "يضيع: شكل الصفحة ومقاسها، والحواشي تُدمج في النصّ."

    class Outcome(
        val bytes: ByteArray,
        val pages: Int,
        val empty: Int,
        val images: Int,
        val skipped: Int,
    )

    const val LIMIT = "وما لا تحمله الصيغة: الجدول (يُكتب نصًّا)، والرسم المتجه، وصورة JPEG2000 " +
        "(تُعدّ ولا تُستخرج)، والصفحة المصوّرة بلا طبقة نصّ (تُسقط ويُقال عددها)."

    fun convert(file: File, title: String, onProgress: (Float) -> Unit = {}): Result<Outcome> = runCatching {
        val pdf = PdfFile.open(file) ?: error("تعذّر فتح الملف")
        val pages = pdf.pageCount()
        if (pages == 0) error("لا صفحات في هذا الملف")
        val builder = EpubBuilder(title = title.ifBlank { "كتاب" }, author = "", language = "ar")
        var empty = 0
        var index = 0
        var kept = 0
        var skipped = 0
        for (page in 0 until pages) {
            val read = PdfText.read(pdf, page)
            val pictures = PdfImages.of(pdf, page)
            skipped += pictures.skipped
            onProgress((page + 1).toFloat() / pages)
            if (read == null || read.lines.isEmpty()) {
                empty++
                if (pictures.images.isNotEmpty()) {
                    // A page of pictures and no text is still a page of the book: its pictures are
                    // put in a chapter of their own rather than lost with the page.
                    index++
                    val html = StringBuilder()
                    for (picture in pictures.images) {
                        val name = "p${page + 1}-${picture.name}.${picture.extension}"
                        builder.image(name, picture.bytes)
                        html.append("<p><img src=\"../images/").append(name).append("\"/></p>\n")
                        kept++
                    }
                    builder.chapter("p$index.xhtml", html.toString(), title ?: "الصفحة ${page + 1}")
                }
                continue
            }
            val linesAt = read.lines.indices.filter { read.lines[it].isNotBlank() }
            if (linesAt.isEmpty()) {
                empty++
                continue
            }
            index++
            val html = StringBuilder()
            // A line that ends a sentence ends a paragraph; a line that breaks mid-sentence is
            // joined to the one after it, because a page's line is not a paragraph. A line drawn
            // taller than the body of the page is a heading, and keeps its level.
            val body = modeSize(linesAt.map { read.sizes.getOrNull(it) ?: 0f })
            val paragraph = StringBuilder()
            var title: String? = null
            for (i in linesAt) {
                val line = read.lines[i]
                val level = headingLevel(read.sizes.getOrNull(i) ?: 0f, body, line)
                if (level > 0) {
                    if (paragraph.isNotEmpty()) {
                        html.append("<p>").append(xmlEscape(paragraph.toString())).append("</p>\n")
                        paragraph.setLength(0)
                    }
                    html.append("<h").append(level).append(">").append(xmlEscape(line.trim()))
                        .append("</h").append(level).append(">\n")
                    if (title == null) title = line.trim()
                    continue
                }
                if (paragraph.isNotEmpty()) paragraph.append(' ')
                paragraph.append(line)
                if (line.trimEnd().lastOrNull() in ENDS) {
                    html.append("<p>").append(xmlEscape(paragraph.toString())).append("</p>\n")
                    paragraph.setLength(0)
                }
            }
            if (paragraph.isNotEmpty()) {
                html.append("<p>").append(xmlEscape(paragraph.toString())).append("</p>\n")
            }
            for (picture in pictures.images) {
                val name = "p${page + 1}-${picture.name}.${picture.extension}"
                builder.image(name, picture.bytes)
                html.append("<p><img src=\"../images/").append(name).append("\"/></p>\n")
                kept++
            }
            builder.chapter("p$index.xhtml", html.toString(), title ?: "الصفحة ${page + 1}")
        }
        if (index == 0) error("لا نصّ في هذا الملف؛ صفحاته صور، ويحتاج قراءةً بالصورة لا تحويلًا")
        Outcome(builder.build(), pages, empty, kept, skipped)
    }

    /** The size most of the page is drawn at: the body of this page. */
    private fun modeSize(sizes: List<Float>): Float {
        val counts = sizes.filter { it > 0f }.groupingBy { (it * 2).toInt() }.eachCount()
        val best = counts.maxByOrNull { it.value } ?: return 0f
        return best.key / 2f
    }

    /** A heading stands taller than the body and is short enough to be one line of a title. */
    private fun headingLevel(size: Float, body: Float, line: String): Int {
        if (body <= 0f || size <= 0f) return 0
        val ratio = size / body
        if (ratio < 1.18f || line.trim().length > 70) return 0
        return when {
            ratio >= 1.7f -> 1
            ratio >= 1.4f -> 2
            else -> 3
        }
    }

    private val ENDS = setOf('،', '.', '!', '?', ':', '؛', '…', '»', ')', ']')
}
