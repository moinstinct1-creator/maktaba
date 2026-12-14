// What a finger on a page of words does, written down as cases and run: the box he tapped, the box
// that is taller than the lines it stores, and the empty page that starts a new box.
import app.maktaba.reader.pdf.InkText
import app.maktaba.reader.pdf.holds
import app.maktaba.reader.pdf.boxAt

fun main() {
    var failed = 0
    fun check(name: String, ok: Boolean) {
        println((if (ok) "ok   " else "FAIL ") + name)
        if (!ok) failed++
    }

    // The fixture's box: one stored line of Arabic at size 0.026, 86% wide, never resized.
    val legacy = InkText(
        id = 1700000000003, x = 0.22f, y = 0.55f,
        text = "نصّ قديم يجب أن يبقى قابلًا للتعديل", size = 0.026f, colour = -16777216,
        wide = 0.86f, high = 0.06f,
    )
    // The same box as the screen draws it: the words wrap to three lines, so it is 0.105 of the
    // page tall, while the stored lines alone would say 0.048.
    val drawn = mapOf(1700000000003L to floatArrayOf(0.22f, 0.55f, 0.86f, 0.105f))

    check("a tap on the first line is on the box", boxAt(listOf(legacy), drawn, 0.30f, 0.57f)?.id == legacy.id)
    check(
        "a tap on the third wrapped line is still on the box",
        boxAt(listOf(legacy), drawn, 0.30f, 0.645f)?.id == legacy.id,
    )
    check(
        "the stored-line count alone would have missed it",
        !legacy.holds(0.30f, 0.645f),
    )
    check("a tap above the box is not on it", boxAt(listOf(legacy), drawn, 0.30f, 0.40f) == null)
    check("a tap beside the box is not on it", boxAt(listOf(legacy), drawn, 0.05f, 0.60f) == null)
    check("a tap just below the box is not on it", boxAt(listOf(legacy), drawn, 0.30f, 0.70f) == null)

    // A box that has not been drawn yet (the column before the page arrives) falls back to the
    // count of stored lines, so a tap still lands on it instead of opening a second box.
    check(
        "an undrawn box still answers by its stored lines",
        boxAt(listOf(legacy), emptyMap(), 0.30f, 0.57f)?.id == legacy.id,
    )

    // Two boxes one above the other: the last one laid is the one on top.
    val upper = legacy.copy(id = 2L, y = 0.20f)
    val lower = legacy.copy(id = 3L, y = 0.21f)
    check(
        "the box laid last is the one a tap lands on",
        boxAt(listOf(upper, lower), emptyMap(), 0.30f, 0.225f)?.id == 3L,
    )

    println(if (failed == 0) "all cases passed" else "$failed case(s) failed")
    if (failed != 0) kotlin.system.exitProcess(1)
}
