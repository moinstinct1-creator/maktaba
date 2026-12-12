package app.maktaba.reader.pdf

import java.io.File
import java.util.zip.Inflater

/**
 * The index a PDF carries in itself. Android's PdfRenderer opens pages only, so the outline is read
 * from the file's own structure: the catalog's /Outlines tree, each item's title, and the page its
 * destination points at. Compressed object streams (PDF 1.5 and later) are opened as well, because
 * most outlines written today live inside one.
 *
 * Nothing here reads a page: this is the file talking about itself.
 */
object PdfOutline {

    data class Entry(val title: String, val page: Int, val depth: Int)

    private val OBJ = Regex("(\\d+)\\s+(\\d+)\\s+obj")
    private val REF = Regex("(\\d+)\\s+\\d+\\s+R")
    private val INT = Regex("(\\d+)")

    fun read(file: File): List<Entry> {
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return emptyList()
        if (bytes.isEmpty()) return emptyList()
        val doc = Document(bytes)
        val catalog = doc.objects.entries.firstOrNull { isType(it.value, "Catalog") }?.key
            ?: return emptyList()
        val outlines = doc.refAfter(doc.dict(catalog) ?: return emptyList(), "Outlines")
            ?: return emptyList()
        val pages = doc.pageIndex()
        val entries = ArrayList<Entry>()
        walk(doc, outlines, 0, pages, entries, 0)
        return entries
    }

    /** `/Type /Catalog` and `/Type/Catalog` are the same thing; a PDF may write either. */
    private fun isType(body: String, name: String): Boolean =
        Regex("/Type\\s*/" + name + "(?![A-Za-z])").containsMatchIn(body)

    private fun walk(
        doc: Document,
        number: Int,
        depth: Int,
        pages: Map<Int, Int>,
        out: MutableList<Entry>,
        level: Int,
    ) {
        if (level > 6) return
        var current: Int? = number
        var guard = 0
        while (current != null && guard++ < 4000) {
            val dict = doc.dict(current) ?: return
            val title = doc.title(dict)
            val page = doc.destinationPage(dict, pages)
            if (!title.isNullOrBlank() && page != null) {
                out += Entry(title.trim(), page, depth)
            }
            val first = doc.refAfter(dict, "First")
            if (first != null) walk(doc, first, depth + 1, pages, out, level + 1)
            current = doc.refAfter(dict, "Next")
        }
    }

    /** The file as objects: every `N 0 obj` body, and every object held in a compressed stream. */
    private class Document(bytes: ByteArray) {

        val objects: Map<Int, String>

        private val text = String(bytes, Charsets.ISO_8859_1)

        init {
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
            objects = all
        }

        fun dict(number: Int): String? = objects[number]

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

        fun title(dict: String): String? {
            val at = dict.indexOf("/Title")
            if (at < 0) return null
            val tail = dict.substring(at + 6).trimStart()
            if (tail.startsWith("(")) return literal(tail)
            if (tail.startsWith("<")) {
                val close = tail.indexOf('>')
                if (close < 0) return null
                return hex(tail.substring(1, close))
            }
            if (tail.startsWith("/")) return null
            val ref = REF.find(tail.substring(0, tail.length.coerceAtMost(40))) ?: return null
            val body = dict(ref.groupValues[1].toIntOrNull() ?: return null) ?: return null
            return title(body)
        }

        /** The page an item points at: /Dest, or a /GoTo action's /D, by number or by name. */
        fun destinationPage(dict: String, pages: Map<Int, Int>): Int? {
            destArrayPage(dict, "Dest", pages)?.let { return it }
            val action = refAfter(dict, "A")?.let { dict(it) } ?: dict
            return destArrayPage(action, "D", pages)
        }

        private fun destArrayPage(dict: String, key: String, pages: Map<Int, Int>): Int? {
            val at = dict.indexOf("/$key")
            if (at < 0) return null
            val tail = dict.substring(at + key.length + 1).trimStart()
            if (tail.startsWith("[")) {
                val close = tail.indexOf(']')
                if (close < 0) return null
                val ref = REF.find(tail.substring(0, close))?.groupValues?.get(1)?.toIntOrNull()
                return ref?.let { pages[it] }
            }
            if (tail.startsWith("/")) {
                // A named destination: looked up in the catalog's /Dests or its /Names tree.
                val name = tail.substring(1).takeWhile { !it.isWhitespace() && it !in "/[]<>()" }
                return namedPage(name, pages)
            }
            val ref = REF.find(tail.substring(0, tail.length.coerceAtMost(40)))
                ?.groupValues?.get(1)?.toIntOrNull() ?: return null
            if (pages.containsKey(ref)) return pages[ref]
            val array = dict(ref) ?: return null
            return destArrayPage("[$key" + array.trimStart().removePrefix("["), key, pages)
        }

        private fun namedPage(name: String, pages: Map<Int, Int>): Int? {
            val needle = "/$name"
            for ((_, body) in objects) {
                val at = body.indexOf(needle)
                if (at < 0) continue
                val tail = body.substring(at + needle.length).trimStart()
                if (tail.startsWith("[")) {
                    val close = tail.indexOf(']')
                    if (close < 0) continue
                    val ref = REF.find(tail.substring(0, close))?.groupValues?.get(1)?.toIntOrNull()
                    if (ref != null) return pages[ref]
                }
            }
            return null
        }

        /** Every page object, in the order the page tree gives them. */
        fun pageIndex(): Map<Int, Int> {
            val order = ArrayList<Int>()
            val catalog = objects.entries.firstOrNull { isType(it.value, "Catalog") }?.key
            val root = catalog?.let { dict(it) }?.let { refAfter(it, "Pages") }
            if (root != null) collect(root, order, 0)
            if (order.isEmpty()) {
                objects.entries
                    .filter { isType(it.value, "Page") && !isType(it.value, "Pages") }
                    .sortedBy { it.key }
                    .forEach { order += it.key }
            }
            return order.withIndex().associate { (index, number) -> number to index }
        }

        private fun collect(number: Int, order: MutableList<Int>, level: Int) {
            if (level > 12 || order.size > 20000) return
            val dict = dict(number) ?: return
            if (isType(dict, "Page") && !isType(dict, "Pages")) {
                order += number
                return
            }
            val kidsAt = dict.indexOf("/Kids")
            if (kidsAt < 0) return
            val open = dict.indexOf('[', kidsAt)
            val close = dict.indexOf(']', kidsAt)
            if (open < 0 || close < 0) return
            for (ref in REF.findAll(dict.substring(open, close))) {
                ref.groupValues[1].toIntOrNull()?.let { collect(it, order, level + 1) }
            }
        }

        private fun literal(tail: String): String {
            val out = StringBuilder()
            var depth = 1
            var index = 1
            while (index < tail.length && depth > 0) {
                val ch = tail[index]
                when {
                    ch == '\\' -> {
                        index++
                        if (index >= tail.length) break
                        val next = tail[index]
                        when (next) {
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            '(', ')', '\\' -> out.append(next)
                            in '0'..'7' -> {
                                val digits = StringBuilder().append(next)
                                while (digits.length < 3 && index + 1 < tail.length &&
                                    tail[index + 1] in '0'..'7'
                                ) {
                                    index++
                                    digits.append(tail[index])
                                }
                                digits.toString().toIntOrNull(8)?.let { out.append(it.toChar()) }
                            }
                            else -> out.append(next)
                        }
                    }
                    ch == '(' -> {
                        depth++
                        out.append(ch)
                    }
                    ch == ')' -> {
                        depth--
                        if (depth > 0) out.append(ch)
                    }
                    else -> out.append(ch)
                }
                index++
            }
            return pdfText(out.toString())
        }

        private fun hex(body: String): String {
            val clean = body.filter { it.isLetterOrDigit() }
            if (clean.isEmpty()) return ""
            val padded = if (clean.length % 2 == 0) clean else clean + "0"
            val bytes = ByteArray(padded.length / 2) { index ->
                padded.substring(index * 2, index * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
            }
            return decodeText(bytes)
        }

        /** A title stored as UTF-16BE (with its BOM) or as plain bytes. */
        private fun decodeText(bytes: ByteArray): String {
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
            return String(bytes, Charsets.ISO_8859_1)
        }

        /** PDFDocEncoding's Arabic is not defined, so bytes above ASCII are read as UTF-8 when they
         *  form it, and left as they are otherwise. */
        private fun pdfText(raw: String): String {
            if (raw.all { it.code < 128 }) return raw
            val bytes = raw.toByteArray(Charsets.ISO_8859_1)
            val utf8 = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull()
            return if (utf8 != null && !utf8.contains('\uFFFD')) utf8 else raw
        }

        /** The objects held inside a compressed object stream. */
        private fun unpackStream(body: String): List<Pair<Int, String>> {
            val at = body.indexOf("/ObjStm")
            if (at < 0) return emptyList()
            val count = INT.find(body.substring(at).substringAfter("/N", "").trimStart())
                ?.groupValues?.get(1)?.toIntOrNull() ?: return emptyList()
            val first = body.substring(at).substringAfter("/First", "").trimStart()
                .let { INT.find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: return emptyList()
            val data = streamBytes(body) ?: return emptyList()
            val decoded = String(data, Charsets.ISO_8859_1)
            if (decoded.length < first) return emptyList()
            val header = decoded.substring(0, first).trim()
            val numbers = INT.findAll(header).map { it.value.toInt() }.toList()
            if (numbers.size < count * 2) return emptyList()
            val out = ArrayList<Pair<Int, String>>(count)
            for (index in 0 until count) {
                val number = numbers[index * 2]
                val offset = numbers[index * 2 + 1]
                val nextOffset = if (index + 1 < count) numbers[(index + 1) * 2 + 1] else decoded.length - first
                val from = (first + offset).coerceIn(0, decoded.length)
                val to = (first + nextOffset).coerceIn(from, decoded.length)
                out += number to decoded.substring(from, to)
            }
            return out
        }

        private fun streamBytes(body: String): ByteArray? {
            val at = body.indexOf("stream")
            if (at < 0) return null
            var from = at + 6
            if (from < body.length && body[from] == '\r') from++
            if (from < body.length && body[from] == '\n') from++
            val end = body.indexOf("endstream", from).let { if (it < 0) body.length else it }
            if (end <= from) return null
            val raw = body.substring(from, end).toByteArray(Charsets.ISO_8859_1)
            if (!body.contains("/FlateDecode")) return raw
            val inflater = Inflater()
            return runCatching {
                inflater.setInput(raw)
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (!inflater.finished()) {
                    val read = inflater.inflate(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }.getOrNull().also { inflater.end() }
        }
    }
}
