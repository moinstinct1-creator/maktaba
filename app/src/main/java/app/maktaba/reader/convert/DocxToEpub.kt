package app.maktaba.reader.convert

import android.content.ContentValues
import android.content.Context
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
 * DOCX to EPUB. The book's shape is what is carried: its chapters, its paragraphs, its headings and
 * its pictures. Its look is not carried, because an EPUB does not decide the look — the reader does,
 * and this one lets him choose the face and the size himself. The screen says so before he converts.
 */
object DocxToEpub {

    private class Chapter(val title: String, val body: StringBuilder)

    fun convert(
        context: Context,
        file: File,
        title: String,
        onProgress: (Float) -> Unit = {},
    ): Result<Uri> = runCatching {
        val bytes = ZipFile(file).use { zip -> build(zip, title, onProgress) }
        val target = File(context.cacheDir, "convert-${System.nanoTime()}.epub")
        target.writeBytes(bytes)
        try {
            save(context, target, name(title))
        } finally {
            target.delete()
        }
    }

    /** For the import path: a DOCX he picks becomes an EPUB in memory, with no file in between. */
    fun toEpubBytes(docx: ByteArray, title: String): ByteArray? = runCatching {
        val temp = File.createTempFile("maktaba-docx", ".docx")
        try {
            temp.writeBytes(docx)
            ZipFile(temp).use { zip -> build(zip, title) {} }
        } finally {
            temp.delete()
        }
    }.getOrNull()

    private fun build(
        zip: ZipFile,
        title: String,
        onProgress: (Float) -> Unit = {},
    ): ByteArray {
        val chapters = ArrayList<Chapter>()
        val images = LinkedHashMap<String, ByteArray>()
        var current = Chapter(title.ifBlank { "الكتاب" }, StringBuilder())

        with(zip) {
            val documentEntry = zip.getEntry("word/document.xml")
                ?: zip.entries().asSequence().firstOrNull { it.name == "word/document.xml" }
                ?: error("ملف DOCX لا يحوي نصًّا.")
            val document = zip.getInputStream(documentEntry).use {
                it.readBytes().toString(Charsets.UTF_8)
            }

            // Where each picture lives, by the id the text refers to it with.
            val targets = HashMap<String, String>()
            val rels = zip.getEntry("word/_rels/document.xml.rels")
            if (rels != null) {
                val relsText = zip.getInputStream(rels).use { it.readBytes().toString(Charsets.UTF_8) }
                Regex("<Relationship\\b[^>]*>").findAll(relsText).forEach { match ->
                    val tag = match.value
                    val id = attr(tag, "Id") ?: return@forEach
                    val target = attr(tag, "Target") ?: return@forEach
                    targets[id] = if (target.startsWith("media/")) "word/$target" else "word/$target"
                }
            }

            val paragraphs = Regex("(?s)<w:p\\b.*?</w:p>").findAll(document).toList()
            if (paragraphs.isEmpty()) error("ملف DOCX لا يحوي نصًّا.")
            paragraphs.forEachIndexed { index, match ->
                val paragraph = match.value
                val style = Regex("w:pStyle[^>]*w:val=\"([^\"]*)\"")
                    .find(paragraph)?.groupValues?.get(1).orEmpty()
                val level = headingLevel(style)
                val text = textOf(paragraph)

                // Every first-level heading opens a chapter of its own; the first one names the
                // chapter it opens instead of sitting inside an untitled one.
                if (level == 1) {
                    if (current.body.isEmpty() && chapters.isEmpty()) {
                        current = Chapter(text.ifBlank { current.title }, StringBuilder())
                    } else {
                        chapters += current
                        current = Chapter(text.ifBlank { "فصل" }, StringBuilder())
                    }
                } else if (text.isNotEmpty()) {
                    when (level) {
                        1, 2 -> current.body.append("<h2>").append(esc(text)).append("</h2>")
                        3 -> current.body.append("<h3>").append(esc(text)).append("</h3>")
                        else -> current.body.append("<p>").append(esc(text)).append("</p>")
                    }
                }

                // Pictures inside this paragraph travel with it.
                Regex("<a:blip[^>]*r:embed=\"([^\"]*)\"").findAll(paragraph).forEach { blip ->
                    val id = blip.groupValues[1]
                    val path = targets[id] ?: return@forEach
                    if (path in images) {
                        current.body.append("<p><img src=\"images/").append(imageName(path))
                            .append("\" alt=\"\"/></p>")
                        return@forEach
                    }
                    val bytes = runCatching {
                        zip.getEntry(path)?.let { entry -> zip.getInputStream(entry).use { it.readBytes() } }
                    }.getOrNull() ?: return@forEach
                    images[path] = bytes
                    current.body.append("<p><img src=\"images/").append(imageName(path))
                        .append("\" alt=\"\"/></p>")
                }
                onProgress((index + 1).toFloat() / paragraphs.size)
            }
        }
        if (current.body.isNotEmpty()) chapters += current
        if (chapters.isEmpty()) error("ملف DOCX لا يحوي نصًّا.")

        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { out ->
            // The mimetype is the first entry and is stored, not deflated, as an EPUB requires.
            // A stored entry must carry its size and its checksum before it is written, or the
            // zip refuses it.
            val mimetype = "application/epub+zip".toByteArray(Charsets.UTF_8)
            val checksum = java.util.zip.CRC32().apply { update(mimetype) }
            out.putNextEntry(
                ZipEntry("mimetype").apply {
                    method = ZipEntry.STORED
                    size = mimetype.size.toLong()
                    compressedSize = mimetype.size.toLong()
                    crc = checksum.value
                },
            )
            out.write(mimetype)
            out.closeEntry()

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
                "META-INF/container.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                    "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">" +
                    "<rootfiles><rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/>" +
                    "</rootfiles></container>",
            )

            val manifest = StringBuilder()
            val spine = StringBuilder()
            chapters.forEachIndexed { index, chapter ->
                val name = "chapter${index + 1}.xhtml"
                manifest.append("<item id=\"c").append(index + 1)
                    .append("\" href=\"").append(name)
                    .append("\" media-type=\"application/xhtml+xml\"/>")
                spine.append("<itemref idref=\"c").append(index + 1).append("\"/>")
                put(
                    "OEBPS/$name",
                    "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                        "<html xmlns=\"http://www.w3.org/1999/xhtml\" xml:lang=\"ar\" lang=\"ar\" dir=\"rtl\">" +
                        "<head><meta charset=\"utf-8\"/><title>" + esc(chapter.title) + "</title></head>" +
                        "<body>" + chapter.body + "</body></html>",
                )
            }
            images.forEach { (path, bytes) ->
                val name = imageName(path)
                manifest.append("<item id=\"").append(name).append("\" href=\"images/")
                    .append(name).append("\" media-type=\"").append(mediaType(name)).append("\"/>")
                putBytes("OEBPS/images/$name", bytes)
            }
            manifest.append("<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\"/>")

            val nav = buildString {
                append("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
                append("<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\" ")
                append("xml:lang=\"ar\" lang=\"ar\" dir=\"rtl\"><head><meta charset=\"utf-8\"/>")
                append("<title>").append(esc(title.ifBlank { "الكتاب" })).append("</title></head><body>")
                append("<nav epub:type=\"toc\" id=\"toc\"><h1>المحتويات</h1><ol>")
                chapters.forEachIndexed { index, chapter ->
                    append("<li><a href=\"chapter").append(index + 1).append(".xhtml\">")
                        .append(esc(chapter.title)).append("</a></li>")
                }
                append("</ol></nav></body></html>")
            }
            put("OEBPS/nav.xhtml", nav)

            val opf = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                "<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"id\">" +
                "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">" +
                "<dc:identifier id=\"id\">urn:uuid:" + java.util.UUID.randomUUID() + "</dc:identifier>" +
                "<dc:title>" + esc(title.ifBlank { "الكتاب" }) + "</dc:title>" +
                "<dc:language>ar</dc:language>" +
                "<meta property=\"dcterms:modified\">" +
                java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
                    .format(java.util.Date()) +
                "</meta></metadata><manifest>" + manifest + "</manifest><spine>" + spine +
                "</spine></package>"
            put("OEBPS/content.opf", opf)
        }
        return output.toByteArray()
    }

    /** A heading style in either the English or the Arabic Word, and its level. */
    private fun headingLevel(style: String): Int {
        val text = style.lowercase()
        return when {
            text.contains("heading1") || text.contains("عنوان1") || text == "title" -> 1
            text.contains("heading2") || text.contains("عنوان2") -> 2
            text.contains("heading3") || text.contains("عنوان3") -> 3
            else -> 0
        }
    }

    private fun textOf(paragraph: String): String {
        val builder = StringBuilder()
        Regex("(?s)<w:t\\b[^>]*>(.*?)</w:t>").findAll(paragraph).forEach {
            builder.append(it.groupValues[1])
        }
        Regex("<w:tab\\b").findAll(paragraph).forEach { builder.append(' ') }
        return unescape(builder.toString()).trim()
    }

    private fun unescape(text: String): String = text
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")

    private fun esc(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun attr(tag: String, name: String): String? =
        Regex("\\b" + name + "\\s*=\\s*\"([^\"]*)\"").find(tag)?.groupValues?.get(1)

    private fun imageName(path: String): String =
        path.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")

    private fun mediaType(name: String): String = when {
        name.endsWith(".png", true) -> "image/png"
        name.endsWith(".gif", true) -> "image/gif"
        name.endsWith(".svg", true) -> "image/svg+xml"
        else -> "image/jpeg"
    }

    private fun name(title: String): String {
        val clean = title.trim().ifEmpty { "كتاب" }.replace(Regex("[/\\\\:*?\"<>|]"), " ")
        return clean.take(60) + ".epub"
    }

    private fun save(context: Context, file: File, name: String): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/epub+zip")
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
