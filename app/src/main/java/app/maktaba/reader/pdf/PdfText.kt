package app.maktaba.reader.pdf

import java.io.File

/**
 * The text a PDF carries inside itself. Android's PdfRenderer draws a page and says nothing about
 * it, so the page's content stream is read here: its fonts, their ToUnicode maps, and where each
 * piece of text sits on the page. A page that carries no text at all — a scan — gives nothing, and
 * the reader falls back to reading the picture.
 */
object PdfText {

    data class Word(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

    data class Page(
        val lines: List<String>,
        val words: List<Word>,
        val width: Float,
        val height: Float,
        /** The size the line is drawn at, so a heading can be told from the body by its height. */
        val sizes: List<Float> = emptyList(),
    ) {
        val text: String get() = lines.joinToString("\n")
    }

    private class Font(
        val twoByte: Boolean,
        val cmap: Map<Int, String>,
        val widths: Map<Int, Float>,
        val defaultWidth: Float,
    )

    fun read(file: File, index: Int): Page? {
        val pdf = PdfFile.open(file) ?: return null
        return read(pdf, index)
    }

    fun read(pdf: PdfFile, index: Int): Page? {
        val page = pdf.pageDict(index) ?: return null
        val content = pdf.content(index) ?: return null
        if (content.isBlank()) return null
        val fonts = fonts(pdf, page)
        val size = mediaBox(pdf, page)
        val glyphs = ArrayList<Glyph>()
        Interpreter(pdf, content, fonts).run(glyphs)
        if (glyphs.isEmpty()) return null
        return layout(glyphs, size.first, size.second)
    }

    fun text(file: File, index: Int): String? = read(file, index)?.text

    /** Every glyph of a page as the page draws it, with its place: the raw material of a line. */
    fun glyphs(file: File, index: Int): List<Glyph>? {
        val pdf = PdfFile.open(file) ?: return null
        val page = pdf.pageDict(index) ?: return null
        val content = pdf.content(index) ?: return null
        val glyphs = ArrayList<Glyph>()
        Interpreter(pdf, content, fonts(pdf, page)).run(glyphs)
        return glyphs
    }

    // ---------------------------------------------------------------- layout

    data class Glyph(val text: String, val x0: Float, val x1: Float, val y: Float, val size: Float, val run: Int)

    private fun layout(glyphs: List<Glyph>, width: Float, height: Float): Page {
        val lines = ArrayList<MutableList<Glyph>>()
        for (glyph in glyphs.sortedWith(compareByDescending<Glyph> { it.y }.thenBy { it.x0 })) {
            val line = lines.lastOrNull()
            val tolerance = (glyph.size * 0.6f).coerceAtLeast(1f)
            if (line != null && kotlin.math.abs(line.first().y - glyph.y) <= tolerance) {
                line += glyph
            } else {
                lines += mutableListOf(glyph)
            }
        }
        val texts = ArrayList<String>(lines.size)
        val sizes = ArrayList<Float>(lines.size)
        val words = ArrayList<Word>()
        for (line in lines) {
            val ordered = readingOrder(line)
            val arabic = ordered.count { it.text.any { ch -> isArabic(ch) } } > ordered.size / 3
            // The line is its words, joined: the file draws a word as one piece, so the pieces are
            // what carry the spaces between words — a line built from letters alone runs together.
            val lineWords = wordsOf(ordered, arabic)
            val text = lineWords.joinToString(" ") { it.text }
            if (text.isBlank()) continue
            texts += text
            sizes += line.maxOf { it.size }
            words += lineWords
        }
        return Page(texts, words, width, height, sizes)
    }

    private fun isArabic(ch: Char): Boolean =
        ch.code in 0x0600..0x06FF || ch.code in 0xFB50..0xFEFC || ch.code in 0x0750..0x077F

    /**
     * One line as it should read. The page draws Arabic from the left in visual order — the last
     * letter of a sentence is the first glyph on the page — so the line is taken from the right.
     * A run of digits is the exception: it was written left to right and is left as it was, since
     * ١٥ is ١٥ and not ٥١. A mark sits on the letter it belongs to and never starts a word.
     */
    private fun readingOrder(line: List<Glyph>): List<Glyph> {
        val visual = line.sortedBy { it.x0 }
        val arabic = visual.count { it.text.any { ch -> isArabic(ch) } } > visual.size / 3
        if (!arabic) return visual
        // This file's own way of writing a line: the pieces are drawn one after another from the
        // right end, and the glyphs inside each piece move rightwards. So the pieces are taken in
        // the reverse of the order they were drawn, and the glyphs inside each piece are turned.
        // A run of digits is the exception: ١٥ is ١٥ and not ٥١.
        val runs = LinkedHashMap<Int, MutableList<Glyph>>()
        for (glyph in visual) runs.getOrPut(glyph.run) { ArrayList() }.add(glyph)
        val ordered = runs.values.sortedByDescending { run -> run.first().run }
        val out = ArrayList<Glyph>(line.size)
        for (run in ordered) {
            if (run.all { isDigits(it) }) {
                out.addAll(run)
            } else {
                out.addAll(run.reversed())
            }
        }
        return out
    }

    private fun isDigits(glyph: Glyph): Boolean =
        glyph.text.isNotEmpty() && glyph.text.all { it.isDigit() }

    private fun isMark(glyph: Glyph): Boolean =
        glyph.text.isNotEmpty() && glyph.text.all { it.code in 0x064B..0x0655 || it.code == 0x0670 }

    private fun attaches(glyph: Glyph): Boolean =
        glyph.text.isNotEmpty() && glyph.text.all { it in PUNCTUATION }

    /**
     * A line drawn in visual order, put back into reading order: the glyphs are taken from the
     * right, and a run of digits is left as it was written, because ١٥ is ١٥ and not ٥١.
     */
    private fun rightToLeft(line: List<Glyph>): List<Glyph> {
        val segments = ArrayList<MutableList<Glyph>>()
        for (glyph in line) {
            val digits = glyph.text.all { it.isDigit() }
            val last = segments.lastOrNull()
            val lastDigits = last?.firstOrNull()?.text?.all { it.isDigit() } ?: false
            if (last == null || digits != lastDigits) {
                segments += mutableListOf(glyph)
            } else {
                last += glyph
            }
        }
        val out = ArrayList<Glyph>(line.size)
        for (segment in segments.reversed()) {
            val digits = segment.first().text.all { it.isDigit() }
            if (digits) out.addAll(segment) else out.addAll(segment.reversed())
        }
        return out
    }

    /** The words of one line, each with the box it occupies. */
    private fun wordsOf(line: List<Glyph>, rtl: Boolean): List<Word> {
        val out = ArrayList<Word>()
        var current: MutableList<Glyph>? = null
        fun flush() {
            val run = current ?: return
            current = null
            if (run.isEmpty()) return
            val text = ArabicForms.normalise(run.joinToString("") { it.text }).trim()
            if (text.isEmpty()) return
            out += Word(
                text = text,
                left = run.minOf { it.x0 },
                right = run.maxOf { it.x1 },
                top = run.minOf { it.y - it.size * 0.8f },
                bottom = run.maxOf { it.y + it.size * 0.3f },
            )
        }
        for (glyph in line) {
            if (glyph.text.isBlank()) {
                flush()
                continue
            }
            val run = current
            val gap = if (run == null) 0f else if (rtl) {
                run.last().x0 - glyph.x1
            } else {
                glyph.x0 - run.last().x1
            }
            // The file draws a word as one piece, and the letters of an Arabic word overlap, so a
            // gap cannot tell two words apart. The piece is the word: a new piece starts a new one.
            // A word may be drawn in more than one piece, and its letters overlap, so a piece that
            // begins where the last one ended is the same word: only a real gap starts a new one.
            val split = run != null && gap > glyph.size * 0.05f && !isMark(glyph) &&
                !attaches(glyph) && !attaches(run.last())
            if (split) flush()
            if (current == null) current = ArrayList()
            current!!.add(glyph)
        }
        flush()
        return out
    }

    private fun joinLine(line: List<Glyph>, rtl: Boolean): String {
        val builder = StringBuilder()
        var previous: Glyph? = null
        for (glyph in line) {
            val last = previous
            if (last != null) {
                val gap = if (rtl) last.x0 - glyph.x1 else glyph.x0 - last.x1
                val bound = glyph.size * 0.28f
                if (gap > bound && !isMark(glyph) && !attaches(glyph) && !attaches(last)) {
                    builder.append(' ')
                }
            }
            builder.append(glyph.text)
            previous = glyph
        }
        return ArabicForms.normalise(builder.toString()).replace(Regex("\\s+"), " ").trim()
    }

    // ---------------------------------------------------------------- fonts

    private fun fonts(pdf: PdfFile, page: String): Map<String, Font> {
        val resources = pdf.resources(page) ?: return emptyMap()
        val at = resources.indexOf("/Font")
        if (at < 0) return emptyMap()
        val tail = resources.substring(at + 5).trimStart()
        if (!tail.startsWith("<<")) {
            val ref = REF.find(tail.take(40))?.groupValues?.get(1)?.toIntOrNull()
            val inline = ref?.let { pdf.dict(it) }
            if (inline == null) return emptyMap()
            return fontsIn(pdf, inline)
        }
        val open = tail.indexOf("<<")
        if (open < 0) return emptyMap()
        val close = matching(tail, open)
        if (close < 0) return emptyMap()
        val body = tail.substring(open, close)
        return fontsIn(pdf, body)
    }

    private fun fontsIn(pdf: PdfFile, body: String): Map<String, Font> {
        val out = HashMap<String, Font>()
        for (match in ENTRY.findAll(body)) {
            val name = match.groupValues[1]
            val number = match.groupValues[2].toIntOrNull() ?: continue
            val dict = pdf.dict(number) ?: continue
            out[name] = font(pdf, dict)
        }
        return out
    }

    private fun font(pdf: PdfFile, dict: String): Font {
        val twoByte = dict.contains("/Type0") || dict.contains("Identity-H")
        val cmap = pdf.refAfter(dict, "ToUnicode")?.let { pdf.stream(it) }
            ?.let { parseCMap(String(it, Charsets.ISO_8859_1)) }
            ?: emptyMap()
        val widths = HashMap<Int, Float>()
        var default = 500f
        val first = INT.find(dict.substringAfter("/FirstChar", "").trimStart())
            ?.groupValues?.get(1)?.toIntOrNull()
        val widthsAt = dict.indexOf("/Widths")
        if (widthsAt >= 0 && first != null) {
            val open = dict.indexOf('[', widthsAt)
            val close = if (open >= 0) dict.indexOf(']', open) else -1
            if (open >= 0 && close > open) {
                val numbers = NUMBER.findAll(dict.substring(open, close)).map { it.value.toFloat() }.toList()
                numbers.forEachIndexed { offset, value -> widths[first + offset] = value }
            }
        }
        if (twoByte) {
            val descendant = pdf.refAfter(dict, "DescendantFonts")?.let { pdf.dict(it) }
            val wAt = descendant?.indexOf("/W") ?: -1
            if (descendant != null && wAt >= 0) {
                val open = descendant.indexOf('[', wAt)
                val close = if (open >= 0) descendant.indexOf(']', open) else -1
                if (open >= 0 && close > open) readCidWidths(descendant.substring(open, close), widths)
            }
        }
        val descriptor = pdf.refAfter(dict, "FontDescriptor")?.let { pdf.dict(it) }
        val missing = descriptor?.let {
            INT.find(it.substringAfter("/MissingWidth", "").trimStart())
                ?.groupValues?.get(1)?.toFloatOrNull()
        }
        if (missing != null && missing > 0f) default = missing
        return Font(twoByte, cmap, widths, default)
    }

    private fun readCidWidths(body: String, into: HashMap<Int, Float>) {
        val tokens = body.split(Regex("[\\s]+")).filter { it.isNotEmpty() }
        var index = 0
        while (index < tokens.size) {
            val start = tokens[index].toIntOrNull() ?: break
            index++
            if (index < tokens.size && tokens[index] == "[") {
                index++
                var cid = start
                while (index < tokens.size && tokens[index] != "]") {
                    tokens[index].toFloatOrNull()?.let { into[cid++] = it }
                    index++
                }
                index++
            } else if (index + 1 < tokens.size) {
                val end = tokens[index].toIntOrNull() ?: break
                val value = tokens[index + 1].toFloatOrNull() ?: 0f
                index += 2
                if (end - start <= 65535) for (cid in start..end) into[cid] = value
            } else {
                break
            }
        }
    }

    private fun parseCMap(body: String): Map<Int, String> {
        val out = HashMap<Int, String>()
        for (block in BFCHAR.findAll(body)) {
            val pair = HEX.findAll(block.groupValues[1]).map { it.groupValues[1] }.toList()
            var index = 0
            while (index + 1 < pair.size) {
                val code = pair[index].toIntOrNull(16) ?: 0
                out[code] = decodeHex(pair[index + 1])
                index += 2
            }
        }
        for (block in BFRANGE.findAll(body)) {
            val parts = block.groupValues[1]
            for (range in RANGE_ARRAY.findAll(parts)) {
                val low = range.groupValues[1].toIntOrNull(16) ?: continue
                val high = range.groupValues[2].toIntOrNull(16) ?: continue
                if (high - low > 4096) continue
                val list = HEX.findAll(range.groupValues[3]).map { it.groupValues[1] }.toList()
                list.forEachIndexed { offset, hex -> out[low + offset] = decodeHex(hex) }
            }
            for (range in RANGE_PLAIN.findAll(parts)) {
                val low = range.groupValues[1].toIntOrNull(16) ?: continue
                val high = range.groupValues[2].toIntOrNull(16) ?: continue
                if (high - low > 4096) continue
                val start = decodeHex(range.groupValues[3])
                val base = if (start.isEmpty()) 0 else start.last().code
                for (code in low..high) {
                    val last = (base + (code - low)).toChar()
                    out[code] = if (start.isEmpty()) last.toString() else start.dropLast(1) + last.toString()
                }
            }
        }
        return out
    }

    private fun decodeHex(hex: String): String {
        if (hex.isEmpty()) return ""
        val padded = if (hex.length % 4 == 0) hex else hex.padStart((hex.length + 3) / 4 * 4, '0')
        val bytes = ByteArray(padded.length / 2) { index ->
            padded.substring(index * 2, index * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        return String(bytes, Charsets.UTF_16BE)
    }

    private fun mediaBox(pdf: PdfFile, page: String): Pair<Float, Float> {
        val at = page.indexOf("/MediaBox")
        if (at >= 0) {
            val open = page.indexOf('[', at)
            val close = if (open >= 0) page.indexOf(']', open) else -1
            if (open >= 0 && close > open) {
                val numbers = NUMBER.findAll(page.substring(open, close)).map { it.value.toFloat() }.toList()
                if (numbers.size >= 4) {
                    return (numbers[2] - numbers[0]) to (numbers[3] - numbers[1])
                }
            }
        }
        return 595f to 842f
    }

    private fun matching(body: String, open: Int): Int {
        var depth = 0
        var index = open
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

    // ---------------------------------------------------------------- content

    private class Interpreter(
        private val pdf: PdfFile,
        private val content: String,
        private val fonts: Map<String, Font>,
    ) {

        private var index = 0
        private val operands = ArrayList<Any>()

        private var font: Font? = null
        private var fontSize = 12f
        private var leading = 0f
        private var charSpace = 0f
        private var wordSpace = 0f
        private var scale = 1f
        private var rise = 0f

        private var a = 1f
        private var b = 0f
        private var c = 0f
        private var d = 1f
        private var e = 0f
        private var f = 0f

        private var cmA = 1f
        private var cmB = 0f
        private var cmC = 0f
        private var cmD = 1f
        private var cmE = 0f
        private var cmF = 0f
        private val stack = ArrayList<FloatArray>()

        private var lineA = 1f
        private var lineB = 0f
        private var lineC = 0f
        private var lineD = 1f
        private var lineE = 0f
        private var lineF = 0f

        fun run(out: MutableList<Glyph>) {
            while (true) {
                val token = next() ?: break
                when (token) {
                    is Operator -> apply(token.name, out)
                    else -> operands += token
                }
            }
        }

        private fun apply(name: String, out: MutableList<Glyph>) {
            when (name) {
                "q" -> stack.add(floatArrayOf(cmA, cmB, cmC, cmD, cmE, cmF))
                "Q" -> stack.removeLastOrNull()?.let {
                    cmA = it[0]; cmB = it[1]; cmC = it[2]; cmD = it[3]; cmE = it[4]; cmF = it[5]
                }
                "cm" -> {
                    if (operands.size >= 6) {
                        val na = (operands[0] as? Double)?.toFloat() ?: 1f
                        val nb = (operands[1] as? Double)?.toFloat() ?: 0f
                        val nc = (operands[2] as? Double)?.toFloat() ?: 0f
                        val nd = (operands[3] as? Double)?.toFloat() ?: 1f
                        val ne = (operands[4] as? Double)?.toFloat() ?: 0f
                        val nf = (operands[5] as? Double)?.toFloat() ?: 0f
                        val ra = cmA * na + cmC * nb
                        val rb = cmB * na + cmD * nb
                        val rc = cmA * nc + cmC * nd
                        val rd = cmB * nc + cmD * nd
                        val re = cmA * ne + cmC * nf + cmE
                        val rf = cmB * ne + cmD * nf + cmF
                        cmA = ra; cmB = rb; cmC = rc; cmD = rd; cmE = re; cmF = rf
                    }
                }
                "BT" -> {
                    a = 1f; b = 0f; c = 0f; d = 1f; e = 0f; f = 0f
                    lineA = 1f; lineB = 0f; lineC = 0f; lineD = 1f; lineE = 0f; lineF = 0f
                }
                "ET" -> Unit
                "Tf" -> {
                    val alias = operands.getOrNull(0) as? String
                    font = alias?.let { fonts[it] }
                    fontSize = (operands.getOrNull(1) as? Double)?.toFloat() ?: fontSize
                }
                "Td", "TD" -> {
                    val tx = (operands.getOrNull(0) as? Double)?.toFloat() ?: 0f
                    val ty = (operands.getOrNull(1) as? Double)?.toFloat() ?: 0f
                    if (name == "TD") leading = -ty
                    moveLine(tx, ty)
                }
                "Tm" -> {
                    if (operands.size >= 6) {
                        a = (operands[0] as? Double)?.toFloat() ?: 1f
                        b = (operands[1] as? Double)?.toFloat() ?: 0f
                        c = (operands[2] as? Double)?.toFloat() ?: 0f
                        d = (operands[3] as? Double)?.toFloat() ?: 1f
                        e = (operands[4] as? Double)?.toFloat() ?: 0f
                        f = (operands[5] as? Double)?.toFloat() ?: 0f
                        lineA = a; lineB = b; lineC = c; lineD = d; lineE = e; lineF = f
                    }
                }
                "T*" -> moveLine(0f, -leading)
                "TL" -> leading = (operands.getOrNull(0) as? Double)?.toFloat() ?: leading
                "Tc" -> charSpace = (operands.getOrNull(0) as? Double)?.toFloat() ?: charSpace
                "Tw" -> wordSpace = (operands.getOrNull(0) as? Double)?.toFloat() ?: wordSpace
                "Tz" -> scale = ((operands.getOrNull(0) as? Double)?.toFloat() ?: 100f) / 100f
                "Ts" -> rise = (operands.getOrNull(0) as? Double)?.toFloat() ?: rise
                "Tj" -> (operands.getOrNull(0) as? String)?.let { show(it, out) }
                "'" -> {
                    moveLine(0f, -leading)
                    (operands.getOrNull(0) as? String)?.let { show(it, out) }
                }
                "\"" -> {
                    wordSpace = (operands.getOrNull(0) as? Double)?.toFloat() ?: wordSpace
                    charSpace = (operands.getOrNull(1) as? Double)?.toFloat() ?: charSpace
                    moveLine(0f, -leading)
                    (operands.getOrNull(2) as? String)?.let { show(it, out) }
                }
                "TJ" -> {
                    val array = operands.getOrNull(0) as? List<*>
                    array?.forEach { item ->
                        when (item) {
                            is String -> show(item, out)
                            is Double -> e -= (item.toFloat() / 1000f) * fontSize * scale
                        }
                    }
                }
                "BI", "ID", "EI" -> Unit
            }
            operands.clear()
        }

        private fun moveLine(tx: Float, ty: Float) {
            lineE = lineA * tx + lineC * ty + lineE
            lineF = lineB * tx + lineD * ty + lineF
            e = lineE
            f = lineF
            a = lineA; b = lineB; c = lineC; d = lineD
        }

        private var run = 0

        private fun show(raw: String, out: MutableList<Glyph>) {
            val font = this.font ?: return
            run++
            val size = fontSize
            var at = 0
            while (at < raw.length) {
                val code: Int
                val used: Int
                if (font.twoByte) {
                    if (at + 1 >= raw.length) break
                    code = (raw[at].code shl 8) or raw[at + 1].code
                    used = 2
                } else {
                    code = raw[at].code
                    used = 1
                }
                val unicode = font.cmap[code] ?: fallback(code, font)
                val width = font.widths[code] ?: font.defaultWidth
                val advance = (width / 1000f) * size * scale + charSpace * scale +
                    (if (code == 32) wordSpace * scale else 0f)
                val tx = a * e + c * f
                val ty = b * e + d * f
                val x0 = cmA * tx + cmC * ty + cmE
                val y0 = cmB * tx + cmD * ty + cmF
                val x1 = x0 + advance * cmA
                // A space is kept as a space: it is the file's own word break, and dropping it
                // glued two words into one whenever the gap between them was too small to judge.
                // A space is kept as a space: it is the file's own word break, and dropping it
                // glued two words into one whenever the gap between them was too small to judge.
                val text = if (unicode.isBlank()) " " else unicode
                out += Glyph(text, x0.coerceAtMost(x1), x0.coerceAtLeast(x1), y0 + rise, size, run)
                e += advance
                at += used
            }
        }

        private fun fallback(code: Int, font: Font): String =
            if (font.twoByte) "" else code.toChar().toString()

        private fun next(): Any? {
            while (index < content.length) {
                val ch = content[index]
                when {
                    ch.isWhitespace() -> index++
                    ch == '%' -> {
                        while (index < content.length && content[index] != '\n') index++
                    }
                    ch == '(' -> return literal()
                    ch == '<' && index + 1 < content.length && content[index + 1] == '<' -> {
                        index += 2
                        return Operator("dict")
                    }
                    ch == '>' && index + 1 < content.length && content[index + 1] == '>' -> {
                        index += 2
                        return Operator("dict-end")
                    }
                    ch == '<' -> return hexString()
                    ch == '[' -> {
                        index++
                        return array()
                    }
                    ch == ']' -> {
                        index++
                        return Operator("]")
                    }
                    ch == '/' -> return name()
                    else -> {
                        val start = index
                        while (index < content.length &&
                            !content[index].isWhitespace() &&
                            content[index] !in "()<>[]{}/%"
                        ) {
                            index++
                        }
                        if (start == index) {
                            index++
                            continue
                        }
                        val word = content.substring(start, index)
                        word.toDoubleOrNull()?.let { return it }
                        return Operator(word)
                    }
                }
            }
            return null
        }

        private fun literal(): String {
            index++
            val out = StringBuilder()
            var depth = 1
            while (index < content.length && depth > 0) {
                val ch = content[index]
                when {
                    ch == '\\' -> {
                        index++
                        if (index >= content.length) break
                        when (val escaped = content[index]) {
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            '(', ')', '\\' -> out.append(escaped)
                            in '0'..'7' -> {
                                val digits = StringBuilder().append(escaped)
                                while (digits.length < 3 && index + 1 < content.length &&
                                    content[index + 1] in '0'..'7'
                                ) {
                                    index++
                                    digits.append(content[index])
                                }
                                digits.toString().toIntOrNull(8)?.let { out.append(it.toChar()) }
                            }
                            '\n' -> Unit
                            else -> out.append(escaped)
                        }
                        index++
                    }
                    ch == '(' -> {
                        depth++
                        out.append(ch)
                        index++
                    }
                    ch == ')' -> {
                        depth--
                        if (depth > 0) out.append(ch)
                        index++
                    }
                    else -> {
                        out.append(ch)
                        index++
                    }
                }
            }
            return out.toString()
        }

        private fun hexString(): String {
            index++
            val out = StringBuilder()
            while (index < content.length && content[index] != '>') {
                out.append(content[index])
                index++
            }
            index++
            val clean = out.toString().filter { it.isLetterOrDigit() }
            if (clean.isEmpty()) return ""
            val padded = if (clean.length % 2 == 0) clean else clean + "0"
            return ByteArray(padded.length / 2) { at ->
                padded.substring(at * 2, at * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
            }.toString(Charsets.ISO_8859_1)
        }

        private fun array(): List<Any> {
            val out = ArrayList<Any>()
            while (true) {
                val token = next() ?: break
                if (token is Operator && token.name == "]") break
                when (token) {
                    is Operator -> if (token.name == "dict" || token.name == "dict-end") Unit
                    else -> out += token
                }
            }
            return out
        }

        private fun name(): String {
            index++
            val start = index
            while (index < content.length &&
                !content[index].isWhitespace() &&
                content[index] !in "()<>[]{}/%"
            ) {
                index++
            }
            return content.substring(start, index)
        }
    }

    private class Operator(val name: String)

    private const val PUNCTUATION = "،؛؟!.,:»«\"()[]"
    private val ENTRY = Regex("/([A-Za-z0-9_.+-]+)\\s+(\\d+)\\s+\\d+\\s+R")
    private val REF = Regex("(\\d+)\\s+\\d+\\s+R")
    private val INT = Regex("(\\d+)")
    private val NUMBER = Regex("[-+]?\\d*\\.?\\d+")
    private val HEX = Regex("<([0-9A-Fa-f\\s]+)>")
    private val BFCHAR = Regex("beginbfchar(.*?)endbfchar", RegexOption.DOT_MATCHES_ALL)
    private val BFRANGE = Regex("beginbfrange(.*?)endbfrange", RegexOption.DOT_MATCHES_ALL)
    private val RANGE_PLAIN = Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>")
    private val RANGE_ARRAY = Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*\\[(.*?)\\]", RegexOption.DOT_MATCHES_ALL)
}
