package app.maktaba.reader.convert

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * EPUB to DOCX, carrying the look he chose: the face, its size, its weight and style, the margins,
 * the line spacing, the alignment and the page size all travel into the document as Word settings,
 * so the file opens in Word or في أي محرّر بنفس الهيئة. Pictures inside the book are carried as they
 * are. The document is written by hand as OOXML: no library, and nothing added to the app.
 */
object EpubToDocx {

    private const val NS_W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val NS_WP = "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
    private const val NS_A = "http://schemas.openxmlformats.org/drawingml/2006/main"
    private const val NS_PIC = "http://schemas.openxmlformats.org/drawingml/2006/picture"

    /** The family name a face is written into the document as. */
    private fun family(face: String): String = when {
        face == "amiri" -> "Amiri"
        face == "serif" -> "Traditional Arabic"
        face == "sans" -> "Arial"
        face == "garamond" -> "EB Garamond"
        face == "inter" -> "Inter"
        face.startsWith("own:") -> face.removePrefix("own:")
        face.startsWith("sys:") -> face.removePrefix("sys:")
        else -> face
    }

    fun convert(
        context: Context,
        file: File,
        title: String,
        look: PdfLook,
        onProgress: (Float) -> Unit = {},
    ): Result<Uri> = runCatching {
        val font = family(look.font)
        val media = ArrayList<Pair<String, ByteArray>>()
        val body = StringBuilder()

        fun runProps(sizeHalfPoints: Int, bold: Boolean): String = buildString {
            append("<w:rPr>")
            append("<w:rFonts w:ascii=\"").append(esc(font)).append("\" w:hAnsi=\"")
            append(esc(font)).append("\" w:cs=\"").append(esc(font)).append("\"/>")
            if (bold) append("<w:b/><w:bCs/>")
            if (look.italic) append("<w:i/><w:iCs/>")
            append("<w:sz w:val=\"").append(sizeHalfPoints).append("\"/>")
            append("<w:szCs w:val=\"").append(sizeHalfPoints).append("\"/>")
            append("<w:rtl/>")
            append("</w:rPr>")
        }

        fun paragraph(text: String, heading: Int) {
            val base = (look.sizePt * 2).toInt().coerceAtLeast(2)
            val size = when (heading) {
                1 -> (base * 1.6f).toInt()
                2 -> (base * 1.35f).toInt()
                3 -> (base * 1.18f).toInt()
                else -> base
            }
            val bold = heading > 0 || look.bold
            val align = when {
                heading > 0 -> "both"
                look.align == "center" -> "center"
                look.align == "justify" -> "both"
                else -> "left"
            }
            val line = (240 * look.lineSpacing).toInt().coerceIn(240, 960)
            body.append("<w:p><w:pPr>")
            body.append("<w:bidi/>")
            body.append("<w:jc w:val=\"").append(align).append("\"/>")
            body.append("<w:spacing w:line=\"").append(line)
                .append("\" w:lineRule=\"auto\" w:before=\"")
                .append(if (heading > 0) 320 else 0)
                .append("\" w:after=\"").append(if (heading > 0) 160 else 120).append("\"/>")
            body.append(runProps(size, bold))
            body.append("</w:pPr>")
            body.append("<w:r>").append(runProps(size, bold))
            body.append("<w:t xml:space=\"preserve\">").append(esc(text)).append("</w:t></w:r>")
            body.append("</w:p>")
        }

        fun picture(bitmap: Bitmap) {
            val bytes = ByteArrayOutputStream().also {
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, it)
            }.toByteArray()
            if (bytes.isEmpty()) return
            val name = "image${media.size + 1}.png"
            media += name to bytes
            val index = media.size
            // The picture is drawn inside the text column, at its own proportions.
            val columnTwips = pageTwips(look.page).first - 2 * (look.marginPt * 20).toInt()
            val columnEmu = columnTwips.toLong() * 635L
            val width = bitmap.width.coerceAtLeast(1)
            val height = bitmap.height.coerceAtLeast(1)
            val cx = columnEmu.coerceAtMost(bitmap.width.toLong() * 9525L)
            val cy = (cx * height / width).coerceAtLeast(1L)
            body.append("<w:p><w:pPr><w:bidi/><w:jc w:val=\"center\"/></w:pPr><w:r><w:drawing>")
            body.append("<wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">")
            body.append("<wp:extent cx=\"").append(cx).append("\" cy=\"").append(cy).append("\"/>")
            body.append("<wp:docPr id=\"").append(index).append("\" name=\"صورة")
                .append(index).append("\"/>")
            body.append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
            body.append("<pic:pic><pic:nvPicPr><pic:cNvPr id=\"").append(index)
                .append("\" name=\"").append(name).append("\"/><pic:cNvPicPr/></pic:nvPicPr>")
            body.append("<pic:blipFill><a:blip r:embed=\"rIdImg").append(index)
                .append("\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
            body.append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(cx)
                .append("\" cy=\"").append(cy).append("\"/></a:xfrm>")
            body.append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>")
            body.append("</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>")
        }

        ZipFile(file).use { zip ->
            val parts = EpubToPdf.spine(file)
            parts.forEachIndexed { index, entry ->
                val html = runCatching {
                    zip.getEntry(entry.name)?.let { real ->
                        zip.getInputStream(real).use { it.readBytes().toString(Charsets.UTF_8) }
                    }
                }.getOrNull()
                if (html != null) {
                    val base = entry.name.substringBeforeLast('/', "")
                    EpubToPdf.blocks(html, base, zip).forEach { block ->
                        when (block) {
                            is EpubToPdf.Para -> paragraph(block.text, block.heading)
                            is EpubToPdf.Note -> Unit
                            is EpubToPdf.Pic -> picture(block.bitmap)
                        }
                    }
                }
                if (parts.isNotEmpty()) onProgress((index + 1).toFloat() / parts.size)
            }
        }

        if (body.isEmpty()) error("لا نص في هذا الكتاب ليُحوَّل.")

        val (pageW, pageH) = pageTwips(look.page)
        val margin = (look.marginPt * 20).toInt()
        val document = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<w:document xmlns:w=\"").append(NS_W)
                .append("\" xmlns:r=\"").append(NS_R)
                .append("\" xmlns:wp=\"").append(NS_WP)
                .append("\" xmlns:a=\"").append(NS_A)
                .append("\" xmlns:pic=\"").append(NS_PIC).append("\"><w:body>")
            append(body)
            append("<w:sectPr><w:pgSz w:w=\"").append(pageW).append("\" w:h=\"").append(pageH)
                .append("\"/><w:pgMar w:top=\"").append(margin)
                .append("\" w:right=\"").append(margin)
                .append("\" w:bottom=\"").append(margin)
                .append("\" w:left=\"").append(margin)
                .append("\" w:header=\"0\" w:footer=\"0\" w:gutter=\"0\"/>")
            append("<w:bidi/></w:sectPr></w:body></w:document>")
        }

        val target = File(context.cacheDir, "convert-${System.nanoTime()}.docx")
        ZipOutputStream(target.outputStream().buffered()).use { out ->
            fun put(name: String, text: String) {
                out.putNextEntry(ZipEntry(name))
                out.write(text.toByteArray(Charsets.UTF_8))
                out.closeEntry()
            }

            fun putBytes(name: String, bytes: ByteArray) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }

            put(
                "[Content_Types].xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                    "<Default Extension=\"png\" ContentType=\"image/png\"/>" +
                    "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                    "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
                    "</Types>",
            )
            put(
                "_rels/.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
                    "</Relationships>",
            )
            val rels = buildString {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
                append("<Relationship Id=\"rIdStyles\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
                media.forEachIndexed { i, (name, _) ->
                    append("<Relationship Id=\"rIdImg").append(i + 1)
                        .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/")
                        .append(name).append("\"/>")
                }
                append("</Relationships>")
            }
            put("word/_rels/document.xml.rels", rels)
            put("word/document.xml", document)
            put(
                "word/styles.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<w:styles xmlns:w=\"" + NS_W + "\"><w:docDefaults><w:rPrDefault><w:rPr>" +
                    "<w:rFonts w:ascii=\"" + esc(font) + "\" w:hAnsi=\"" + esc(font) + "\" w:cs=\"" + esc(font) + "\"/>" +
                    "<w:sz w:val=\"" + (look.sizePt * 2).toInt() + "\"/>" +
                    "<w:szCs w:val=\"" + (look.sizePt * 2).toInt() + "\"/>" +
                    "</w:rPr></w:rPrDefault></w:docDefaults></w:styles>",
            )
            media.forEach { (name, bytes) -> putBytes("word/media/$name", bytes) }
        }

        try {
            save(context, target, name(title))
        } finally {
            target.delete()
        }
    }

    private fun pageTwips(page: String): Pair<Int, Int> =
        if (page == "a4") 11906 to 16838 else 8391 to 11906

    private fun esc(text: String): String = xmlClean(text)
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun name(title: String): String {
        val clean = title.trim().ifEmpty { "كتاب" }.replace(Regex("[/\\\\:*?\"<>|]"), " ")
        return clean.take(60) + ".docx"
    }

    /** Into التنزيلات, the same way the PDF lands there. */
    private fun save(context: Context, file: File, name: String): Uri {
        val mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("تعذّر إنشاء الملف في التنزيلات")
            resolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { it.copyTo(output) }
            } ?: error("تعذّر الكتابة في التنزيلات")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "")
        dir.mkdirs()
        val out = File(dir, name)
        file.inputStream().use { input -> out.outputStream().use { input.copyTo(it) } }
        return Uri.fromFile(out)
    }
}
