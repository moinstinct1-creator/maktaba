package app.maktaba.reader.convert

import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/**
 * A comic in a RAR (CBR) in, EPUB out. Same shape as the CBZ path: one page per picture, in a book
 * that keeps each page at the size it was drawn.
 */
object CbrToEpub {

    private val PAGES = Regex("(?i).*\\.(jpe?g|png|webp|gif|bmp)$")

    fun convert(bytes: ByteArray): ByteArray? = runCatching {
        val pages = ArrayList<Pair<String, ByteArray>>()
        com.github.junrar.Archive(bytes.inputStream()).use { archive ->
            var header = archive.nextFileHeader()
            while (header != null) {
                val name = header.fileName
                if (!header.isDirectory && PAGES.matches(name)) {
                    val out = ByteArrayOutputStream()
                    runCatching { archive.extractFile(header, out) }
                    val data = out.toByteArray()
                    if (data.isNotEmpty()) pages += name.substringAfterLast('/') to data
                }
                header = archive.nextFileHeader()
            }
        }
        if (pages.isEmpty()) return null
        pages.sortBy { it.first.lowercase() }

        val builder = EpubBuilder(
            title = pages.first().first.substringBeforeLast('.').ifBlank { "كتاب مصور" },
            author = "",
            language = "ar",
            fixedLayout = true,
        )
        pages.forEachIndexed { index, (_, data) ->
            val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size)
            bitmap?.recycle()
            val file = "p${index + 1}.jpg"
            builder.image(file, data)
            builder.chapter(
                "p${index + 1}.xhtml",
                """<div style="margin:0;padding:0;text-align:center"><img src="../Images/$file" style="width:100%;height:auto"/></div>""",
            )
        }
        builder.build()
    }.getOrNull()
}
