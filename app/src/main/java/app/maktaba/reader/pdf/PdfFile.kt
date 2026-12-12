package app.maktaba.reader.pdf

import java.io.File
import java.util.zip.Inflater

/**
 * A PDF file as objects and streams, read from its own bytes. Android's PdfRenderer draws pages and
 * says nothing about them, so whatever a page carries in its own text layer is read here: the
 * object table, the compressed object streams, and every stream inflated.
 */
class PdfFile private constructor(private val bytes: ByteArray) {

    private val text = String(bytes, Charsets.ISO_8859_1)

    val objects: Map<Int, String> by lazy {
        val plain = LinkedHashMap<Int, String>()
        for (match in OBJ.findAll(text)) {
            val number = match.groupValues[1].toIntOrNull() ?: continue
            val from = match.range.last + 1
            val end = text.indexOf("endobj", from).let { if (it < 0) text.length else it }
            plain[number] = text.substring(from, end)
        }
        val all = LinkedHashMap(plain)
        for ((_, body) in plain) {
            if (!body.contains("/ObjStm")) continue
            for ((number, inner) in unpackStream(body)) all[number] = inner
        }
        all
    }

    val catalog: Int? by lazy {
        objects.entries.firstOrNull { isType(it.value, "Catalog") }?.key
    }

    fun dict(number: Int): String? = objects[number]

    /** The pages in the order the page tree gives them. */
    val pageObjects: List<Int> by lazy {
        val order = ArrayList<Int>()
        val root = catalog?.let { dict(it) }?.let { refAfter(it, "Pages") }
        if (root != null) collectPages(root, order, 0)
        if (order.isEmpty()) {
            objects.entries
                .filter { isType(it.value, "Page") && !isType(it.value, "Pages") }
                .sortedBy { it.key }
                .forEach { order += it.key }
        }
        order
    }

    fun pageCount(): Int = pageObjects.size

    fun pageDict(index: Int): String? = pageObjects.getOrNull(index)?.let { dict(it) }

    /** The dictionary holding /Font: the page's own resources, inline or by reference, or the
     *  nearest one inherited from its ancestors. */
    fun resources(page: String): String? {
        var body: String? = page
        var guard = 0
        while (body != null && guard++ < 12) {
            val at = body.indexOf("/Resources")
            if (at >= 0) {
                val tail = body.substring(at + 10).trimStart()
                if (tail.startsWith("<<")) return body
                val ref = REF.find(tail.take(40))?.groupValues?.get(1)?.toIntOrNull()
                if (ref != null) return dict(ref)
                return body
            }
            val parent = refAfter(body, "Parent") ?: return null
            body = dict(parent)
        }
        return null
    }

    fun refAfter(dict: String, key: String): Int? {
        val at = dict.indexOf("/$key")
        if (at < 0) return null
        val tail = dict.substring(at + key.length + 1).trimStart()
        if (tail.startsWith("[")) {
            val close = tail.indexOf(']')
            if (close < 0) return null
            return REF.find(tail.substring(0, close))?.groupValues?.get(1)?.toIntOrNull()
        }
        return REF.find(tail.substring(0, tail.length.coerceAtMost(40)))
            ?.groupValues?.get(1)?.toIntOrNull()
    }

    fun refsAfter(dict: String, key: String): List<Int> {
        val at = dict.indexOf("/$key")
        if (at < 0) return emptyList()
        val tail = dict.substring(at + key.length + 1).trimStart()
        if (tail.startsWith("[")) {
            val close = tail.indexOf(']')
            if (close < 0) return emptyList()
            return REF.findAll(tail.substring(0, close)).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
        }
        val single = REF.find(tail.substring(0, tail.length.coerceAtMost(40)))
            ?.groupValues?.get(1)?.toIntOrNull()
        return if (single == null) emptyList() else listOf(single)
    }

    /** A stream's bytes, inflated when it is compressed. */
    fun stream(number: Int): ByteArray? {
        val body = dict(number) ?: return null
        return streamOf(body)
    }

    fun streamOf(body: String): ByteArray? {
        val at = body.indexOf("stream")
        if (at < 0) return null
        var from = at + 6
        if (from < body.length && body[from] == '\r') from++
        if (from < body.length && body[from] == '\n') from++
        val length = LENGTH.find(body.substring(0, at.coerceAtLeast(0)))
            ?.groupValues?.get(1)?.toIntOrNull()
        val end = if (length != null && from + length <= body.length) {
            from + length
        } else {
            body.indexOf("endstream", from).let { if (it < 0) body.length else it }
        }
        if (end <= from) return null
        val raw = body.substring(from, end).toByteArray(Charsets.ISO_8859_1)
        return if (body.contains("/FlateDecode")) inflate(raw) else raw
    }

    /** A page's content, all its streams joined in order. */
    fun content(index: Int): String? {
        val page = pageDict(index) ?: return null
        val parts = refsAfter(page, "Contents")
        if (parts.isEmpty()) return null
        val builder = StringBuilder()
        for (number in parts) {
            val data = stream(number) ?: continue
            builder.append(String(data, Charsets.ISO_8859_1)).append('\n')
        }
        return builder.toString()
    }

    private fun collectPages(number: Int, order: MutableList<Int>, level: Int) {
        if (level > 12 || order.size > 20000) return
        val body = dict(number) ?: return
        if (isType(body, "Page") && !isType(body, "Pages")) {
            order += number
            return
        }
        val kidsAt = body.indexOf("/Kids")
        if (kidsAt < 0) return
        val open = body.indexOf('[', kidsAt)
        val close = body.indexOf(']', kidsAt)
        if (open < 0 || close < 0) return
        for (ref in REF.findAll(body.substring(open, close))) {
            ref.groupValues[1].toIntOrNull()?.let { collectPages(it, order, level + 1) }
        }
    }

    private fun unpackStream(body: String): List<Pair<Int, String>> {
        val at = body.indexOf("/ObjStm")
        if (at < 0) return emptyList()
        val tail = body.substring(at)
        val count = INT.find(tail.substringAfter("/N", "").trimStart())
            ?.groupValues?.get(1)?.toIntOrNull() ?: return emptyList()
        val first = INT.find(tail.substringAfter("/First", "").trimStart())
            ?.groupValues?.get(1)?.toIntOrNull() ?: return emptyList()
        val data = streamOf(body) ?: return emptyList()
        val decoded = String(data, Charsets.ISO_8859_1)
        if (decoded.length < first) return emptyList()
        val numbers = INT.findAll(decoded.substring(0, first)).map { it.value.toInt() }.toList()
        if (numbers.size < count * 2) return emptyList()
        val out = ArrayList<Pair<Int, String>>(count)
        for (index in 0 until count) {
            val number = numbers[index * 2]
            val offset = numbers[index * 2 + 1]
            val next = if (index + 1 < count) numbers[(index + 1) * 2 + 1] else decoded.length - first
            val from = (first + offset).coerceIn(0, decoded.length)
            val to = (first + next).coerceIn(from, decoded.length)
            out += number to decoded.substring(from, to)
        }
        return out
    }

    companion object {
        private val OBJ = Regex("(\\d+)\\s+(\\d+)\\s+obj")
        private val REF = Regex("(\\d+)\\s+\\d+\\s+R")
        private val INT = Regex("(\\d+)")
        private val LENGTH = Regex("/Length\\s+(\\d+)")

        fun open(file: File): PdfFile? = runCatching { PdfFile(file.readBytes()) }.getOrNull()

        fun isType(body: String, name: String): Boolean =
            Regex("/Type\\s*/" + name + "(?![A-Za-z])").containsMatchIn(body)

        fun inflate(raw: ByteArray): ByteArray? {
            val inflater = Inflater()
            return try {
                inflater.setInput(raw)
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(32 * 1024)
                while (!inflater.finished()) {
                    val read = inflater.inflate(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            } catch (error: Exception) {
                null
            } finally {
                inflater.end()
            }
        }
    }
}
