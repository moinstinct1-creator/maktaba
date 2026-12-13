package app.maktaba.reader.convert

import app.maktaba.reader.pdf.PdfFile
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * The pictures a PDF page carries. Android's renderer draws a page and hands nothing back, so the
 * page's own resources are read here: every image it places is taken out with its bytes intact.
 * A JPEG is kept as it is; raw samples are wrapped into a PNG; anything that cannot be taken out
 * whole — a vector drawing, a masked or layered picture — is counted and said aloud, never dropped
 * in silence.
 */
object PdfImages {

    class Found(val name: String, val bytes: ByteArray, val extension: String)
    class Result(val images: List<Found>, val skipped: Int)

    fun of(pdf: PdfFile, page: Int): Result {
        val dict = pdf.pageDict(page) ?: return Result(emptyList(), 0)
        val resources = pdf.resources(dict) ?: return Result(emptyList(), 0)
        val images = ArrayList<Found>()
        val skipped = intArrayOf(0)
        walk(pdf, resources, images, skipped, 0)
        return Result(images, skipped[0])
    }

    /**
     * A page often holds its pictures inside a form — a block the page draws — rather than on the
     * page itself, so a form's own resources are walked too. Two levels are enough for the books
     * here, and a third would only repeat what was already taken.
     */
    private fun walk(
        pdf: PdfFile,
        resources: String,
        images: MutableList<Found>,
        skipped: IntArray,
        depth: Int,
    ) {
        if (depth > 3) return
        val at = resources.indexOf("/XObject")
        if (at < 0) return
        val tail = resources.substring(at + 8).trimStart()
        val body = if (tail.startsWith("<<")) {
            val close = matching(tail)
            if (close < 0) return
            tail.substring(0, close)
        } else {
            val ref = Regex("(\\d+)\\s+\\d+\\s+R").find(tail.take(40))?.groupValues?.get(1)?.toIntOrNull()
            ref?.let { pdf.dict(it) } ?: return
        }
        for (entry in Regex("/([A-Za-z0-9_.+-]+)\\s+(\\d+)\\s+\\d+\\s+R").findAll(body)) {
            val name = entry.groupValues[1]
            val number = entry.groupValues[2].toIntOrNull() ?: continue
            val image = pdf.dict(number) ?: continue
            if (subtype(image) == "Form") {
                val inner = formResources(pdf, image) ?: continue
                walk(pdf, inner, images, skipped, depth + 1)
                continue
            }
            if (subtype(image) != "Image") continue
            val filter = image.substringAfter("/Filter", "").take(60)
            val data = pdf.stream(number) ?: continue
            when {
                filter.contains("DCTDecode") -> images += Found(name, data, "jpg")
                filter.contains("JPXDecode") -> skipped[0]++
                filter.contains("FlateDecode") -> {
                    val png = png(image, data)
                    if (png != null) images += Found(name, png, "png") else skipped[0]++
                }
                filter.isBlank() -> {
                    val png = png(image, data)
                    if (png != null) images += Found(name, png, "png") else skipped[0]++
                }
                else -> skipped[0]++
            }
        }
    }

    /** What a dictionary says it is: a page's Type is Page, but a form is an XObject whose Subtype
     *  is Form, and a picture is an XObject whose Subtype is Image. */
    private fun subtype(body: String): String =
        Regex("/Subtype\\s*/([A-Za-z]+)").find(body)?.groupValues?.get(1).orEmpty()

    /** A form's resources, inline or by reference. */
    private fun formResources(pdf: PdfFile, form: String): String? {
        val at = form.indexOf("/Resources")
        if (at < 0) return null
        val tail = form.substring(at + 10).trimStart()
        if (tail.startsWith("<<")) {
            val close = matching(tail)
            return if (close < 0) null else tail.substring(0, close)
        }
        val ref = Regex("(\\d+)\\s+\\d+\\s+R").find(tail.take(40))
            ?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return pdf.dict(ref)
    }

    /** Raw samples into a PNG, for the pictures a PDF stores without a JPEG's own compression. */
    private fun png(dict: String, samples: ByteArray): ByteArray? {
        val width = number(dict, "Width") ?: return null
        val height = number(dict, "Height") ?: return null
        val bits = number(dict, "BitsPerComponent") ?: 8
        if (bits != 8 || width <= 0 || height <= 0) return null
        val space = dict.substringAfter("/ColorSpace", "").take(40)
        val channels = when {
            space.contains("DeviceGray") || space.contains("/G") -> 1
            space.contains("DeviceCMYK") -> 4
            space.contains("DeviceRGB") -> 3
            else -> 3
        }
        val expected = width * height * channels
        if (samples.size < expected) return null
        val colorType = when (channels) {
            1 -> 0
            4 -> 2   // CMYK is written as RGB below
            else -> 2
        }
        val raw = if (channels == 4) {
            val out = ByteArray(width * height * 3)
            for (i in 0 until width * height) {
                val c = samples[i * 4].toInt() and 0xFF
                val m = samples[i * 4 + 1].toInt() and 0xFF
                val y = samples[i * 4 + 2].toInt() and 0xFF
                val k = samples[i * 4 + 3].toInt() and 0xFF
                out[i * 3] = ((c * k) / 255).toByte()
                out[i * 3 + 1] = ((m * k) / 255).toByte()
                out[i * 3 + 2] = ((y * k) / 255).toByte()
            }
            out
        } else {
            samples.copyOf(expected)
        }
        // PNG rows carry a filter byte in front of each row.
        val stride = width * if (channels == 4) 3 else channels
        val filtered = ByteArray((stride + 1) * height)
        for (row in 0 until height) {
            filtered[row * (stride + 1)] = 0
            System.arraycopy(raw, row * stride, filtered, row * (stride + 1) + 1, stride)
        }
        return chunked(width, height, colorType, filtered)
    }

    private fun chunked(width: Int, height: Int, colorType: Int, filtered: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val header = ByteArrayOutputStream()
        header.write(intBytes(width))
        header.write(intBytes(height))
        header.write(8)
        header.write(colorType)
        header.write(0)
        header.write(0)
        header.write(0)
        chunk(out, "IHDR", header.toByteArray())
        val deflater = Deflater(Deflater.BEST_SPEED)
        deflater.setInput(filtered)
        deflater.finish()
        val compressed = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (!deflater.finished()) {
            val read = deflater.deflate(buffer)
            if (read <= 0) break
            compressed.write(buffer, 0, read)
        }
        deflater.end()
        chunk(out, "IDAT", compressed.toByteArray())
        chunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun chunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        out.write(intBytes(data.size))
        val name = type.toByteArray(Charsets.US_ASCII)
        out.write(name)
        out.write(data)
        val crc = CRC32()
        crc.update(name)
        crc.update(data)
        out.write(intBytes(crc.value.toInt()))
    }

    private fun intBytes(value: Int): ByteArray = byteArrayOf(
        (value ushr 24).toByte(),
        (value ushr 16).toByte(),
        (value ushr 8).toByte(),
        value.toByte(),
    )

    private fun number(dict: String, key: String): Int? =
        Regex("/$key\\s+(\\d+)").find(dict)?.groupValues?.get(1)?.toIntOrNull()

    private fun matching(body: String): Int {
        var depth = 0
        var index = 0
        while (index < body.length - 1) {
            if (body[index] == '<' && body[index + 1] == '<') {
                depth++
                index += 2
                continue
            }
            if (body[index] == '>' && body[index + 1] == '>') {
                depth--
                index += 2
                if (depth == 0) return index
                continue
            }
            index++
        }
        return -1
    }
}
