package app.maktaba.reader.convert

/** The page he chose, in points: A4 for a document meant for print, A5 for a book. */
internal fun pageSize(page: String): Pair<Int, Int> = when (page) {
    "a4" -> 595 to 842
    else -> 420 to 595
}

/**
 * Where every line of the book goes, worked out before anything is drawn. Pagination is
 * arithmetic: a line is placed whole on one page or moved whole to the next, and the room the
 * footnotes of a page take is subtracted before the line is measured, never after. Nothing here
 * touches a canvas, so the rule can be tested line by line.
 */
internal class Pager(
    private val pageHeight: Float,
    private val margin: Float,
    private val noteGap: Float,
    /** The line that says a note moved: the foot it stands in has to hold it too. */
    private val noteLabel: Float = 0f,
) {
    /** A run of whole lines of one paragraph, drawn at [top] on [page]. */
    class Slice(val page: Int, val top: Float, val first: Int, val count: Int, val height: Float)

    private val notesOnPage = LinkedHashMap<Int, MutableList<String>>()
    /** The notes that would not fit the foot of their own page and stand on the next one. */
    private val movedNotes = LinkedHashSet<String>()
    /** Notes called for on a page whose foot is full: they are carried to the page that follows. */
    private val carried = ArrayList<Pair<String, Float>>()

    var page = 0
        private set
    var y = margin
        private set
    private var notesHeight = 0f

    fun notesOf(which: Int): List<String> = notesOnPage[which].orEmpty()

    /**
     * Whether this note was moved off the page its marker is on: it did not fit at the foot, and a
     * note is never cut, so it stands at the foot of the next page and says that it moved.
     */
    fun movedNote(id: String): Boolean = id in movedNotes

    /** The room the notes of the page being filled take at its foot. */
    fun notesRoom(): Float = notesHeight

    /** The room left for the body on the page being filled. */
    fun room(): Float = (pageHeight - margin - y - notesHeight).coerceAtLeast(0f)

    /** Whether a note was carried off the page it was called on and is still waiting to print. */
    fun hasCarried(): Boolean = carried.isNotEmpty()

    fun newPage() {
        page++
        y = margin
        notesHeight = 0f
        // What did not fit the page before stands at the foot of this one.
        val carry = carried.toList()
        carried.clear()
        for ((id, height) in carry) {
            // It stands at the foot of this page whatever its length: it was carried because no
            // page could hold it beside the body, and there is no page further to carry it to.
            notesOnPage.getOrPut(page) { ArrayList() } += id
            // The line that says it moved stands above it, and is counted before the body is
            // measured — otherwise the body's last line and the note would share a place.
            notesHeight += height + noteGap + noteLabel
        }
    }

    fun advance(by: Float) {
        y += by
    }

    private fun reserve(id: String, height: Float) {
        val list = notesOnPage.getOrPut(page) { ArrayList() }
        if (list.contains(id) || carried.any { it.first == id }) return
        val foot = pageHeight - 2 * margin
        if (notesHeight + height + noteGap > foot + 0.01f) {
            // The foot of this page cannot hold it, and a note is never cut and never squeezed: it
            // is carried to the page that follows and marked as moved, so that page can say so.
            movedNotes += id
            carried += id to height
            return
        }
        list += id
        notesHeight += height + noteGap
    }

    /**
     * Places one paragraph, line by line. A line is never split: a line that does not fit moves
     * whole to the next page. Only a line taller than an empty page is refused, because no page
     * can hold it whole and a cut line is worse than a refusal.
     */
    fun placeParagraph(
        lineHeights: FloatArray,
        blockNotes: List<Pair<String, Float>> = emptyList(),
        startsNewPage: Boolean = false,
    ): List<Slice> {
        val out = ArrayList<Slice>()
        if (startsNewPage && y > margin + 0.5f) newPage()
        if (lineHeights.isEmpty()) return out
        // A note is printed on the page its marker is on, so the paragraph and the room its notes
        // need begin on the same page: if both do not fit here, both move to the next one. A note
        // too long for any page's foot is not waited for — the paragraph stays and the note is
        // carried to the page after it, marked as moved.
        val already = notesOnPage[page].orEmpty()
        val foot = pageHeight - 2 * margin
        var needed = 0f
        for ((id, height) in blockNotes) {
            if (id in already) continue
            if (height + noteGap <= foot + 0.01f) needed += height + noteGap
        }
        if (y > margin + 0.5f && lineHeights[0] + needed > room()) newPage()
        for ((id, height) in blockNotes) reserve(id, height)
        var line = 0
        while (line < lineHeights.size) {
            var fit = 0
            var taken = 0f
            while (line + fit < lineHeights.size) {
                val next = taken + lineHeights[line + fit]
                if (next <= room() + 0.01f) {
                    taken = next
                    fit++
                } else {
                    break
                }
            }
            if (fit == 0) {
                if (y > margin + 0.5f) {
                    newPage()
                    continue
                }
                val only = lineHeights[line]
                if (only > pageHeight - 2 * margin + 0.01f) {
                    throw IllegalStateException(
                        "سطر واحد أطول من الصفحة: ${only.toInt()} نقطة في صفحة تسع " +
                            "${(pageHeight - 2 * margin).toInt()} نقطة",
                    )
                }
                // A fresh page that still cannot hold it: the line keeps the page whole.
                taken = only
                fit = 1
            }
            out += Slice(page, y, line, fit, taken)
            y += taken
            line += fit
            if (line < lineHeights.size) newPage()
        }
        return out
    }

    /** Places a picture: it moves to a new page whole rather than hang over the edge. */
    fun placePicture(height: Float): Float {
        if (y > margin + 0.5f && y + height > pageHeight - margin - notesHeight) newPage()
        val top = y
        y += height
        return top
    }
}
