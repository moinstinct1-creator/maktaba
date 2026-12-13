import app.maktaba.reader.convert.Pager
import java.io.File
import kotlin.math.abs

fun main() {
    val pageH = 842f; val margin = 56f; val noteGap = 7f
    val out = StringBuilder()
    var ok = true
    fun check(name: String, cond: Boolean, detail: String = "") {
        if (!cond) ok = false
        out.append(if (cond) "PASS " else "FAIL ").append(name).append(if (detail.isEmpty()) "" else " :: $detail").append('\n')
    }

    // A book of full pages and many notes: 60 paragraphs, 1..14 lines each, one note each.
    val pager = Pager(pageH, margin, noteGap)
    var totalLines = 0
    var placedLines = 0
    var worstOverflow = 0f
    val noteH = 26f
    val linesPerPage = HashMap<Int, Int>()
    val notesPerPage = HashMap<Int, Int>()
    for (p in 0 until 60) {
        val n = 1 + (p * 7) % 14
        val heights = FloatArray(n) { 17.6f }
        totalLines += n
        val slices = pager.placeParagraph(heights, listOf("n$p" to noteH), startsNewPage = p % 9 == 0)
        var covered = 0
        for (s in slices) {
            covered += s.count
            placedLines += s.count
            linesPerPage[s.page] = (linesPerPage[s.page] ?: 0) + s.count
            val notesRoom = (notesPerPage[s.page] ?: 0) * (noteH + noteGap)
            val bottom = s.top + s.height
            val limit = pageH - margin - notesRoom
            if (bottom - limit > worstOverflow) worstOverflow = bottom - limit
        }
        check("paragraph $p lines covered", covered == n, "covered=$covered of $n")
        pager.advance(4.9f)
    }
    // The notes reserved on a page are those of the paragraphs that started there.
    for ((pg, ids) in (0..pager.page).map { it to pager.notesOf(it) }) notesPerPage[pg] = ids.size
    check("no line lost", placedLines == totalLines, "placed=$placedLines total=$totalLines")
    check("no line cut at a page edge", worstOverflow <= 0.01f, "worst overflow=$worstOverflow pt")
    out.append("pages=").append(pager.page + 1).append(" lines=").append(placedLines).append('\n')

    // Many notes on one page: the note room is taken from the body before the line is measured.
    val tight = Pager(pageH, margin, noteGap)
    val many = (0 until 8).map { "m$it" to 60f }
    val s1 = tight.placeParagraph(FloatArray(30) { 17.6f }, many)
    var worst = 0f
    for (s in s1) {
        val limit = pageH - margin - tight.notesOf(s.page).size * (60f + noteGap)
        worst = maxOf(worst, s.top + s.height - limit)
    }
    check("heavy notes do not eat the last line", worst <= 0.01f, "worst=$worst")

    // A line taller than the whole page is refused instead of cut.
    val tall = Pager(pageH, margin, noteGap)
    val refused = try {
        tall.placeParagraph(FloatArray(3) { 800f }); false
    } catch (e: Throwable) { e.message?.contains("أطول من الصفحة") == true }
    check("taller than the page is refused", refused)

    // A line that fits only on a fresh page moves whole, and the notes stay where their marker is.
    val move = Pager(pageH, margin, noteGap)
    val a = move.placeParagraph(FloatArray(40) { 17.6f })
    val firstPage = a.last().page
    val b = move.placeParagraph(FloatArray(2) { 17.6f }, listOf("z" to 40f))
    check("continuation opens a new page", b.first().page > firstPage, "pages ${b.first().page} vs $firstPage")
    check("note stays on the page of its marker", move.notesOf(b.first().page).contains("z"))

    File("/tmp/pager.txt").writeText(out.toString(), Charsets.UTF_8)
    println(if (ok) "ALL PASS" else "SOME FAIL")
}
