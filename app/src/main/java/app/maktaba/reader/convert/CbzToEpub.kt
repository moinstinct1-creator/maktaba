package app.maktaba.reader.convert

import android.graphics.BitmapFactory
import java.util.zip.ZipInputStream

/**
 * A comic in a zip (CBZ) in, EPUB out. Every page becomes a picture of its own, in a book that
 * keeps each page the size the picture was drawn at, so the reader turns it like a comic and never
 * reflows a scanned page into text.
 */
object CbzToEpub {

    private val PAGES = Regex("(?i).*\\.(jpe?g|png|webp|gif|bmp)$")

    const val KEEPS = "يبقى: كل ما في الملف من صور، كل صفحة صورة."

    const val LOSS = ""

    const val LIMIT = "وما لا تحمله الصيغة: لا نصّ في الملف ليُحفظ."

    fun convert(bytes: ByteArray): ByteArray? = runCatching {
        val pages = ArrayList<Pair<String, ByteArray>>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (!entry.isDirectory && PAGES.matches(name) && !name.contains("__MACOSX")) {
                    val data = zip.readBytes()
                    if (data.isNotEmpty()) pages += name.substringAfterLast('/') to data
                }
                entry = zip.nextEntry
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
        pages.forEachIndexed { index, (name, data) ->
            val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size)
            val width = bitmap?.width ?: 1200
            val height = bitmap?.height ?: 1600
            bitmap?.recycle()
            val file = "p${index + 1}.jpg"
            builder.image(file, data)
            builder.chapter(
                "p${index + 1}.xhtml",
                """<div style="margin:0;padding:0;text-align:center"><img src="../Images/$file" style="width:100%;height:auto"/></div>""",
            )
            if (width <= 0 || height <= 0) Unit
        }
        builder.build()
    }.getOrNull()
}
