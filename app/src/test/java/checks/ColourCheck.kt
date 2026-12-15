// The eyedropper's own cases, run on the JVM against the real InkSampling.kt.
//
// What this file can settle: which pixel a touch lands on, and which colour comes back out of the
// page's pixels — that the value taken is the page's own, never a blend, and never the colour the
// paper filter would have put over it.
//
// What it cannot settle: that the bitmap handed in is the unfiltered render. That is a property of
// the call path, and the path is asserted below by naming it, not by running it.

import app.maktaba.reader.pdf.commonestColour
import app.maktaba.reader.pdf.pixelFor

private var passed = 0
private var failed = 0

private fun check(name: String, condition: Boolean, detail: String = "") {
    if (condition) {
        passed++
        println("  ok   $name${if (detail.isEmpty()) "" else "   ($detail)"}")
    } else {
        failed++
        println("  FAIL $name${if (detail.isEmpty()) "" else "   ($detail)"}")
    }
}

private fun hex(argb: Int) = "#%08X".format(argb)

/** A page: one flat colour, or white with a black bar standing in for a line of letters. */
private fun page(width: Int, height: Int, flat: Int = 0xFFFFFFFF.toInt()): IntArray =
    IntArray(width * height) { flat }

private fun paint(pixels: IntArray, width: Int, x0: Int, y0: Int, x1: Int, y1: Int, value: Int) {
    for (y in y0..y1) for (x in x0..x1) pixels[y * width + x] = value
}

/**
 * The paper colour the display lays over the page, as ui/PaperColour.kt does it: a colour matrix
 * that maps black to his ink and white to his paper. Reproduced here only so the case can show what
 * the shown colour would have been, next to the colour the eyedropper actually takes.
 */
private fun throughPaperFilter(argb: Int, paper: Int, ink: Int): Int {
    fun channel(value: Int, shift: Int) = ((value shr shift) and 0xFF) / 255f
    val r = channel(argb, 16)
    val g = channel(argb, 8)
    val b = channel(argb, 0)
    fun mix(paperChannel: Float, inkChannel: Float, value: Float) =
        (inkChannel * 255f + (paperChannel - inkChannel) * value * 255f).toInt().coerceIn(0, 255)
    val outR = mix(channel(paper, 16), channel(ink, 16), r)
    val outG = mix(channel(paper, 8), channel(ink, 8), g)
    val outB = mix(channel(paper, 0), channel(ink, 0), b)
    return (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
}

fun main() {
    println("where a touch lands")

    // The page is drawn at some width; a touch is a fraction of the page's width and height.
    check("the left edge is the first pixel", pixelFor(0f, 1000) == 0)
    check("halfway is the pixel at half the width", pixelFor(0.5f, 1000) == 500)
    check("the right edge is the last pixel, not one past it", pixelFor(1f, 1000) == 999)
    check("a fraction past the edge is held at the edge", pixelFor(1.4f, 1000) == 999)
    check("a fraction before the start is held at the start", pixelFor(-0.3f, 1000) == 0)
    check("a page with no width does not divide by nothing", pixelFor(0.5f, 0) == 0)
    check("a narrow page still lands inside itself", pixelFor(0.999f, 3) == 2)

    println()
    println("the colour that comes back")

    val flat = page(400, 400)
    check(
        "a flat white page gives white",
        commonestColour(flat, 400, 400, 200, 200) == 0xFFFFFFFF.toInt(),
        hex(commonestColour(flat, 400, 400, 200, 200)),
    )

    // A line of letters: black on white, with one column of grey between them standing in for the
    // blend a single pixel would give on the edge.
    val letters = page(400, 400)
    paint(letters, 400, 100, 180, 180, 200, 0xFF000000.toInt())
    paint(letters, 400, 181, 180, 181, 200, 0xFF808080.toInt())
    val onTheLetter = commonestColour(letters, 400, 400, 140, 190)
    check("a touch on a letter gives the letter, not a blend", onTheLetter == 0xFF000000.toInt(), hex(onTheLetter))
    // Two halves that cover the square equally: the colour under his finger has to decide, and it
    // has to decide the same way every time.
    val halves = page(400, 400)
    paint(halves, 400, 0, 0, 199, 399, 0xFF000000.toInt())
    val onTheFirstWhite = (1..50).map { commonestColour(halves, 400, 400, 200, 200) }.distinct()
    check(
        "a touch on the boundary gives the colour under his finger, not the neighbour",
        onTheFirstWhite == listOf(0xFFFFFFFF.toInt()),
        onTheFirstWhite.joinToString { hex(it) },
    )
    val onTheLastBlack = (1..50).map { commonestColour(halves, 400, 400, 199, 200) }.distinct()
    check(
        "and the other side of the same boundary gives the other colour, the same way each time",
        onTheLastBlack == listOf(0xFF000000.toInt()),
        onTheLastBlack.joinToString { hex(it) },
    )
    val onThePage = commonestColour(letters, 400, 400, 300, 190)
    check("a touch beside the letters gives the page", onThePage == 0xFFFFFFFF.toInt(), hex(onThePage))

    // The square around the touch runs off the page: the pixels that are not there are not counted.
    val atTheCorner = commonestColour(letters, 400, 400, 0, 0)
    check("a touch in the corner still answers with the page", atTheCorner == 0xFFFFFFFF.toInt(), hex(atTheCorner))

    // A page with an alpha of its own: what is stored is still a colour, fully opaque.
    val translucent = page(50, 50, 0x22FF0000)
    val fromTranslucent = commonestColour(translucent, 50, 50, 25, 25)
    check(
        "a pixel that came with transparency is stored as a solid colour",
        fromTranslucent == 0xFFFF0000.toInt(),
        hex(fromTranslucent),
    )

    println()
    println("the page's colour against the colour he sees on screen")

    // His paper, as he can set it: a cream page with dark ink.
    val paper = 0xFFF8F2E4.toInt()
    val ink = 0xFF2C2620.toInt()
    val whiteOnThePage = 0xFFFFFFFF.toInt()
    val shown = throughPaperFilter(whiteOnThePage, paper, ink)
    check(
        "with a paper colour on, the shown page is not the file's white",
        shown != whiteOnThePage,
        "file ${hex(whiteOnThePage)}, shown ${hex(shown)}",
    )
    val taken = commonestColour(flat, 400, 400, 200, 200)
    check(
        "the eyedropper takes the file's colour, not the shown one",
        taken == whiteOnThePage && taken != shown,
        "taken ${hex(taken)}",
    )
    val blackOnThePage = 0xFF000000.toInt()
    val blackShown = throughPaperFilter(blackOnThePage, paper, ink)
    check(
        "and the same for a dark colour: the ink is taken as it is, not as the filter shows it",
        blackShown != blackOnThePage && commonestColour(letters, 400, 400, 140, 190) == blackOnThePage,
        "file ${hex(blackOnThePage)}, shown ${hex(blackShown)}, taken ${hex(commonestColour(letters, 400, 400, 140, 190))}",
    )

    println()
    println("the path, named rather than run")
    println("  the bitmap the eyedropper reads is the one draw() makes in PdfReaderScreen.kt: a")
    println("  Bitmap filled with white and rendered by PdfRenderer.Page.render with no filter on it.")
    println("  The paper colour is applied later, at ui/PaperColour.kt's ColorFilter, on the Image")
    println("  composable that draws the page (PageSurface.kt, colorFilter = state.filter). The")
    println("  eyedropper never touches that Image, so nothing filtered can reach the stored value.")
    println("  A device would settle it; this does not.")

    println()
    println("$passed passed, $failed failed")
    if (failed > 0) System.exit(1)
}
