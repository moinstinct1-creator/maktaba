package app.maktaba.reader.pdf

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What an ink file had to say.
 *
 * The three answers are kept apart on purpose. "There is no file" and "there is a file this build
 * cannot read" look the same to a caller that only wants a map, and treating them the same is what
 * would let a save put an empty file over marks nobody has read. Nothing here moves or rewrites the
 * file: a read has no side effects at all.
 */
sealed class LoadedInk {
    /** No file for this book yet: nothing to lose, and saving is free. */
    object Absent : LoadedInk()

    /** The file was read whole, and this is what it held. */
    data class Read(val pages: Map<Int, List<InkLayer>>) : LoadedInk()

    /** A file is there but it is not something this build can read: leave it exactly as it is. */
    object Unreadable : LoadedInk()
}

/** His marks on one document, page by page, layer by layer, kept beside the app and not in the file. */
class InkStore(private val dir: File) {

    constructor(context: Context) : this(File(context.applicationContext.filesDir, "ink"))

    init {
        dir.mkdirs()
    }

    /** The pages of a book, or none. Never writes, never moves a file. */
    fun load(bookId: String): Map<Int, List<InkLayer>> =
        (read(bookId) as? LoadedInk.Read)?.pages ?: emptyMap()

    /**
     * The same read, saying which of the three things it found. An absent file and a file that
     * cannot be parsed are told apart here, and the caller decides whether it may write.
     */
    fun read(bookId: String): LoadedInk {
        val file = File(dir, "$bookId.json")
        if (!file.exists()) return LoadedInk.Absent
        val pages = runCatching {
            val root = JSONObject(file.readText())
            // A file from a newer build may hold fields this one would drop on the way back out.
            // Reading it as far as it goes and then writing it back would quietly lose them, so a
            // version this build does not write is not read at all: the file is left as it is.
            val version = if (root.has("version")) root.optInt("version", -1) else LEGACY_VERSION
            if (version !in 1..FILE_VERSION) return@runCatching null
            // A field this build does not know would be dropped on the way back out, so a file
            // carrying one is left alone rather than rewritten without it.
            val top = root.keys()
            while (top.hasNext()) {
                if (top.next() !in KNOWN_TOP) return@runCatching null
            }
            val held = root.optJSONObject("pages") ?: return@runCatching null
            val out = LinkedHashMap<Int, List<InkLayer>>()
            val keys = held.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                // A key that is not a page number is a shape this build does not know: the file is
                // left alone rather than half-read and then written back without it.
                val index = key.toIntOrNull() ?: return@runCatching null
                out[index] = readLayers(held.getJSONArray(key))
            }
            out
        }.getOrNull() ?: return LoadedInk.Unreadable
        return LoadedInk.Read(pages)
    }

    /**
     * Writes the marks whole or not at all: the file is built beside the old one, flushed, and only
     * then put in its place. A kill in the middle leaves the previous file untouched, instead of a
     * half-written one that the next read would have to call unreadable.
     */
    fun save(bookId: String, pages: Map<Int, List<InkLayer>>): Boolean {
        if (!writable(pages)) return false
        val file = File(dir, "$bookId.json")
        val next = File(dir, "$bookId.json.next")
        val wrote = runCatching {
            val root = JSONObject()
            val pagesJson = JSONObject()
            pages.forEach { (index, layers) ->
                if (layers.any { it.strokes.isNotEmpty() || it.texts.isNotEmpty() }) {
                    pagesJson.put(index.toString(), writeLayers(layers))
                }
            }
            root.put("version", FILE_VERSION)
            root.put("pages", pagesJson)
            next.writeText(root.toString())
            true
        }.getOrDefault(false)
        if (!wrote) {
            runCatching { next.delete() }
            return false
        }
        val placed = runCatching { next.renameTo(file) }.getOrDefault(false)
        if (!placed) runCatching { next.delete() }
        return placed
    }

    companion object {
        /** The shape this build writes. A file without a version is the shape written before it. */
        const val FILE_VERSION = 1

        /** What a file with no version at all is: the first shape, which is still read. */
        private const val LEGACY_VERSION = 1

        /** The only two things a file of this shape may hold at its top level. */
        private val KNOWN_TOP = setOf("version", "pages")

        /** The fields of a layer, a stroke and a box, as this build writes them. */
        private val LAYER_FIELDS = setOf("id", "name", "visible", "strokes", "texts")
        private val STROKE_FIELDS =
            setOf("id", "nib", "colour", "width", "highlighter", "alpha", "points")
        /** «bold» is what a box carried before the thickness had three steps, and is still read. */
        private val TEXT_FIELDS = setOf(
            "id", "x", "y", "text", "size", "colour", "weight", "bold", "italic", "underline",
            "align", "face", "indent", "list", "direction", "spacing", "boxStyle", "wide", "high",
        )

        /**
         * Whether what is in memory is a shape worth writing at all. A page index that is negative,
         * a stroke with no points or a non-finite number, a box with no id: any of these would be
         * written over a good file and read back as nonsense, so none of them is written.
         */
        fun writable(pages: Map<Int, List<InkLayer>>): Boolean {
            for ((index, layers) in pages) {
                if (index < 0) return false
                for (layer in layers) {
                    if (layer.id.isBlank()) return false
                    for (stroke in layer.strokes) {
                        if (stroke.points.isEmpty()) return false
                        if (!stroke.width.isFinite() || stroke.width <= 0f) return false
                        if (stroke.points.any { !it.x.isFinite() || !it.y.isFinite() }) return false
                    }
                    for (box in layer.texts) {
                        if (!box.x.isFinite() || !box.y.isFinite()) return false
                        if (!box.size.isFinite() || box.size <= 0f) return false
                        if (!box.wide.isFinite() || box.wide <= 0f) return false
                    }
                }
            }
            return true
        }
    }

    /**
     * Every field this build writes, per kind of record, plus the ones earlier builds wrote. A file
     * carrying anything else is not read: reading it and writing it back would drop what this build
     * does not know, which is a loss no later step can undo. A field that is merely missing is fine
     * — that is what an older file looks like.
     */
    private fun onlyKnown(obj: JSONObject, known: Set<String>) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key !in known) throw IllegalStateException("unknown field: $key")
        }
    }

    private fun readLayers(array: JSONArray): List<InkLayer> {
        val out = ArrayList<InkLayer>()
        for (i in 0 until array.length()) {
            val layer = array.getJSONObject(i)
            onlyKnown(layer, LAYER_FIELDS)
            val strokesJson = layer.optJSONArray("strokes") ?: JSONArray()
            val strokes = ArrayList<InkStroke>()
            for (s in 0 until strokesJson.length()) {
                val stroke = strokesJson.getJSONObject(s)
                onlyKnown(stroke, STROKE_FIELDS)
                val pointsJson = stroke.getJSONArray("points")
                val points = ArrayList<InkPoint>(pointsJson.length() / 2)
                var p = 0
                while (p + 1 < pointsJson.length()) {
                    points.add(
                        InkPoint(
                            pointsJson.getDouble(p).toFloat(),
                            pointsJson.getDouble(p + 1).toFloat(),
                        ),
                    )
                    p += 2
                }
                strokes.add(
                    InkStroke(
                        id = stroke.optLong("id"),
                        nib = runCatching { Nib.valueOf(stroke.optString("nib")) }
                            .getOrDefault(Nib.Fountain),
                        colour = stroke.optInt("colour"),
                        width = stroke.optDouble("width", 0.004).toFloat(),
                        points = points,
                        highlighter = stroke.optBoolean("highlighter"),
                        alpha = stroke.optDouble("alpha", HIGHLIGHT_ALPHA.toDouble()).toFloat(),
                    ),
                )
            }
            val textsJson = layer.optJSONArray("texts") ?: JSONArray()
            val texts = ArrayList<InkText>()
            for (t in 0 until textsJson.length()) {
                val text = textsJson.getJSONObject(t)
                onlyKnown(text, TEXT_FIELDS)
                texts.add(
                    InkText(
                        id = text.optLong("id"),
                        x = text.optDouble("x").toFloat(),
                        y = text.optDouble("y").toFloat(),
                        text = text.optString("text"),
                        size = text.optDouble("size", 0.03).toFloat(),
                        colour = text.optInt("colour"),
                        // Files written before the thickness had three steps stored a plain flag.
                        weight = text.optInt("weight", if (text.optBoolean("bold")) 2 else 1),
                        italic = text.optBoolean("italic"),
                        underline = text.optBoolean("underline"),
                        align = text.optInt("align"),
                        face = text.optInt("face"),
                        indent = text.optInt("indent"),
                        list = text.optInt("list"),
                        direction = text.optInt("direction"),
                        spacing = text.optDouble("spacing", 1.0).toFloat(),
                        boxStyle = text.optInt("boxStyle"),
                        wide = text.optDouble("wide", 0.86).toFloat(),
                        high = text.optDouble("high", 0.0).toFloat(),
                    ),
                )
            }
            out.add(
                InkLayer(
                    id = layer.optString("id"),
                    name = layer.optString("name"),
                    visible = layer.optBoolean("visible", true),
                    strokes = strokes,
                    texts = texts,
                ),
            )
        }
        return out
    }

    private fun writeLayers(layers: List<InkLayer>): JSONArray {
        val out = JSONArray()
        layers.forEach { layer ->
            val strokesJson = JSONArray()
            layer.strokes.forEach { stroke ->
                val pointsJson = JSONArray()
                stroke.points.forEach {
                    pointsJson.put(it.x.toDouble())
                    pointsJson.put(it.y.toDouble())
                }
                strokesJson.put(
                    JSONObject()
                        .put("id", stroke.id)
                        .put("nib", stroke.nib.name)
                        .put("colour", stroke.colour)
                        .put("width", stroke.width.toDouble())
                        .put("highlighter", stroke.highlighter)
                        .put("alpha", stroke.alpha.toDouble())
                        .put("points", pointsJson),
                )
            }
            val textsJson = JSONArray()
            layer.texts.forEach { text ->
                textsJson.put(
                    JSONObject()
                        .put("id", text.id)
                        .put("x", text.x.toDouble())
                        .put("y", text.y.toDouble())
                        .put("text", text.text)
                        .put("size", text.size.toDouble())
                        .put("colour", text.colour)
                        .put("weight", text.weight)
                        .put("italic", text.italic)
                        .put("underline", text.underline)
                        .put("align", text.align)
                        .put("face", text.face)
                        .put("indent", text.indent)
                        .put("list", text.list)
                        .put("direction", text.direction)
                        .put("spacing", text.spacing.toDouble())
                        .put("boxStyle", text.boxStyle)
                        .put("wide", text.wide.toDouble())
                        .put("high", text.high.toDouble()),
                )
            }
            out.put(
                JSONObject()
                    .put("id", layer.id)
                    .put("name", layer.name)
                    .put("visible", layer.visible)
                    .put("strokes", strokesJson)
                    .put("texts", textsJson),
            )
        }
        return out
    }
}
