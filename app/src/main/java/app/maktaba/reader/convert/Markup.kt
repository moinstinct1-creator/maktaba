package app.maktaba.reader.convert

/**
 * Just enough of a reader for the markup a book is made of: elements, their attributes and their
 * text, in the order they are read. XML and XHTML are close enough here that one reader serves
 * both, and a book that is not perfectly formed still reads instead of failing outright.
 */
internal class Markup(val tag: String, val attrs: Map<String, String> = emptyMap()) {
    val children = ArrayList<Markup>()
    var text: String = ""

    fun attr(name: String): String = attrs[name].orEmpty()
    val classes: String get() = attr("class").lowercase()

    fun find(name: String): Markup? {
        if (tag == name) return this
        for (child in children) child.find(name)?.let { return it }
        return null
    }

    fun findAll(name: String): List<Markup> {
        val out = ArrayList<Markup>()
        if (tag == name) out += this
        for (child in children) out += child.findAll(name)
        return out
    }

    companion object {
        private val ATTR = Regex("([\\w:.-]+)\\s*=\\s*\"([^\"]*)\"")
        private val VOID = setOf("br", "img", "hr", "meta", "link", "input", "col", "area", "base", "source")

        fun parse(source: String): Markup {
            val root = Markup("#root")
            val stack = ArrayDeque<Markup>().apply { addLast(root) }
            var index = 0
            while (index < source.length) {
                val at = source.indexOf('<', index)
                if (at < 0) {
                    addText(stack.last(), source.substring(index))
                    break
                }
                if (at > index) addText(stack.last(), source.substring(index, at))
                if (source.startsWith("<!--", at)) {
                    index = source.indexOf("-->", at).let { if (it < 0) source.length else it + 3 }
                    continue
                }
                if (source.startsWith("<!", at) || source.startsWith("<?", at)) {
                    index = source.indexOf('>', at).let { if (it < 0) source.length else it + 1 }
                    continue
                }
                val close = source.indexOf('>', at)
                if (close < 0) break
                val raw = source.substring(at + 1, close)
                index = close + 1
                if (raw.startsWith("/")) {
                    val name = raw.drop(1).trim().lowercase()
                    for (i in stack.lastIndex downTo 1) {
                        if (stack[i].tag == name) {
                            while (stack.size > i) stack.removeLast()
                            break
                        }
                    }
                    continue
                }
                val selfClosing = raw.endsWith("/")
                val body = raw.removeSuffix("/").trim()
                val name = body.takeWhile { !it.isWhitespace() }.lowercase()
                if (name.isEmpty()) continue
                val node = Markup(name, attributes(body))
                stack.last().children += node
                if (!selfClosing && name !in VOID) stack.addLast(node)
            }
            return root
        }

        private fun addText(parent: Markup, text: String) {
            if (text.isEmpty()) return
            val node = Markup("#text")
            node.text = decode(text)
            parent.children += node
        }

        private fun attributes(body: String): Map<String, String> {
            val out = HashMap<String, String>()
            for (match in ATTR.findAll(body)) {
                out[match.groupValues[1].lowercase()] = decode(match.groupValues[2])
            }
            return out
        }

        private fun decode(text: String): String = text
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
    }
}

/** The words of a node as one string, tags dropped. */
internal fun Markup.plain(): String = buildString {
    for (child in children) {
        if (child.tag == "#text") append(child.text) else append(child.plain())
    }
}.replace(Regex("\\s+"), " ").trim()

/**
 * The characters XML refuses outright. A PDF's text layer can carry them — a glyph that maps to
 * nothing, a broken string — and one of them inside an XHTML page makes the whole page unreadable
 * in the reader ("Invalid character: Char 0x0"). They are dropped here, before they are written.
 */
internal fun xmlClean(text: String): String {
    var dirty = false
    for (c in text) {
        if (c.code < 0x20 && c != '\n' || c.code == 0x7F || c.code in 0x80..0x9F ||
            c.code == 0xFFFE || c.code == 0xFFFF || c.isSurrogate()
        ) {
            dirty = true
            break
        }
    }
    if (!dirty) return text
    val out = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c == '\n' -> out.append(c)
            c == '\t' || c == '\r' -> out.append(' ')
            c.code < 0x20 -> Unit
            c.code == 0x7F || c.code in 0x80..0x9F -> Unit
            c.code == 0xFFFE || c.code == 0xFFFF -> Unit
            c.isHighSurrogate() -> {
                val next = text.getOrNull(i + 1)
                if (next != null && next.isLowSurrogate()) {
                    out.append(c).append(next)
                    i++
                }
            }
            c.isLowSurrogate() -> Unit
            else -> out.append(c)
        }
        i++
    }
    return out.toString()
}

internal fun xmlEscape(text: String): String = xmlClean(text)
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
