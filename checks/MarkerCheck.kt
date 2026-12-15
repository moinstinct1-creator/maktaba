// What the highlighter's default colour does to the words under it, written down as cases and run.
//
// The band is not a flat fill: on screen it is drawn twice, a soft halo at 35% of the strength and
// a touch wider, then the core at the strength the slider holds (Ink.kt, drawInkStroke). Under the
// core both layers land on the page, so the colour the eye gets sits at a coverage above the
// slider's number. In the written file (PdfExport.drawStroke) the band is one path at that same
// strength, painted with MULTIPLY onto the document's own paper, so the words there stay words.
//
// The paper and the words come from the engine's own themes, read out of
// readium-navigator-3.4.0-api.jar (TypesKt): day #FFFFFF on #121212, night #000000 on #FEFEFE,
// sepia #FAF4E8 on #121212. A document cannot repaint itself, so the reader lays that choice over
// the page as a filter (ui/PaperColour.kt) and the band is drawn on top of the filtered page.
//
// What this file can settle: the contrast between paper and words under the band, for the colour
// the highlighter now opens with and for the palette's first colour it used to open with, at the
// default strength, at the slider's floor, and at its ceiling. What it cannot settle: how the band
// looks on a particular screen at a particular brightness, and whether a glyph edge, which is
// neither pure paper nor pure ink, reads as well as this two-colour model says.

import app.maktaba.reader.pdf.HIGHLIGHT_ALPHA
import app.maktaba.reader.pdf.MARKER_COLOUR

private var failed = 0

private fun check(name: String, ok: Boolean, detail: String = "") {
    println((if (ok) "ok   " else "FAIL ") + name + (if (detail.isEmpty()) "" else "   ($detail)"))
    if (!ok) failed++
}

private fun channels(argb: Int): Triple<Int, Int, Int> =
    Triple((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF)

private fun linear(v: Int): Double {
    val c = v / 255.0
    return if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
}

private fun luminance(c: Triple<Int, Int, Int>): Double =
    0.2126 * linear(c.first) + 0.7152 * linear(c.second) + 0.0722 * linear(c.third)

private fun contrast(a: Triple<Int, Int, Int>, b: Triple<Int, Int, Int>): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

/** SrcOver: what the band does to a pixel of the page on screen. */
private fun over(src: Triple<Int, Int, Int>, alpha: Double, dst: Triple<Int, Int, Int>) =
    Triple(
        Math.round(src.first * alpha + dst.first * (1 - alpha)).toInt(),
        Math.round(src.second * alpha + dst.second * (1 - alpha)).toInt(),
        Math.round(src.third * alpha + dst.third * (1 - alpha)).toInt(),
    )

/** PorterDuff MULTIPLY with alpha: what the band does to a pixel of the page in the written file. */
private fun multiply(src: Triple<Int, Int, Int>, alpha: Double, dst: Triple<Int, Int, Int>) =
    Triple(
        Math.round(dst.first + (dst.first * src.first / 255.0 - dst.first) * alpha).toInt(),
        Math.round(dst.second + (dst.second * src.second / 255.0 - dst.second) * alpha).toInt(),
        Math.round(dst.third + (dst.third * src.third / 255.0 - dst.third) * alpha).toInt(),
    )

/** The halo's share of the strength and its reach, as drawInkStroke draws it. */
private const val HALO_SHARE = 0.35

/** What the core actually covers, once the halo is already on the page under it. */
private fun coverage(slider: Double) = slider + HALO_SHARE * slider * (1 - slider)

private val DAY_PAPER = Triple(0xFF, 0xFF, 0xFF)
private val DAY_WORD = Triple(0x12, 0x12, 0x12)
private val SEPIA_PAPER = Triple(0xFA, 0xF4, 0xE8)
private val NIGHT_PAPER = Triple(0x00, 0x00, 0x00)
private val NIGHT_WORD = Triple(0xFE, 0xFE, 0xFE)

/** The colour the ink palette opens at (PdfEditBar.kt, INK_COLOURS.first()). */
private val PALETTE_FIRST = 0xFF1C1B18.toInt()

private fun band(colour: Triple<Int, Int, Int>, slider: Double, paper: Triple<Int, Int, Int>, word: Triple<Int, Int, Int>) =
    contrast(over(colour, coverage(slider), paper), over(colour, coverage(slider), word))

private fun written(colour: Triple<Int, Int, Int>, slider: Double, paper: Triple<Int, Int, Int>, word: Triple<Int, Int, Int>) =
    contrast(multiply(colour, slider, paper), multiply(colour, slider, word))

fun main(args: Array<String>) {
    val ceiling = args.firstOrNull()?.toDoubleOrNull() ?: 0.55
    val floor = 0.15
    val marker = channels(MARKER_COLOUR)

    check(
        "the highlighter opens as a light wash, not as ink",
        luminance(marker) > 0.5,
        "luminance %.2f, colour #%06X".format(luminance(marker), MARKER_COLOUR and 0xFFFFFF),
    )
    check(
        "and it is opaque, so the slider alone decides the strength",
        (MARKER_COLOUR ushr 24) == 0xFF,
        "alpha channel %02X".format(MARKER_COLOUR ushr 24),
    )
    check(
        "the palette's first colour, which it used to open at, is not a marker",
        luminance(channels(PALETTE_FIRST)) < 0.1,
        "luminance %.3f".format(luminance(channels(PALETTE_FIRST))),
    )

    // The default strength: words must stay words in every paper he can read on.
    val light = band(marker, HIGHLIGHT_ALPHA.toDouble(), DAY_PAPER, DAY_WORD)
    val sepia = band(marker, HIGHLIGHT_ALPHA.toDouble(), SEPIA_PAPER, DAY_WORD)
    val night = band(marker, HIGHLIGHT_ALPHA.toDouble(), NIGHT_PAPER, NIGHT_WORD)
    check(
        "at the default strength the words under the band keep 4.5:1 on the day page",
        light >= 4.5,
        "%.2f:1 at coverage %.3f".format(light, coverage(HIGHLIGHT_ALPHA.toDouble())),
    )
    check("and on the sepia page", sepia >= 4.5, "%.2f:1".format(sepia))
    check("and on the night page", night >= 4.5, "%.2f:1".format(night))

    // The written file: MULTIPLY on the document's own paper, which is white whatever he reads on.
    val writtenDefault = written(marker, HIGHLIGHT_ALPHA.toDouble(), DAY_PAPER, DAY_WORD)
    check(
        "in the written file the same band leaves the words at least 7:1",
        writtenDefault >= 7.0,
        "%.2f:1".format(writtenDefault),
    )

    // The weakest strength he can choose, and the strongest.
    val faintest = band(marker, floor, DAY_PAPER, DAY_WORD)
    check("at the slider's floor the band is still visible on the page", faintest >= 4.5, "%.2f:1".format(faintest))

    val strongest = band(marker, ceiling, DAY_PAPER, DAY_WORD)
    check(
        "at the ceiling the words are still there, but no longer at reading contrast",
        strongest >= 2.0 && strongest < 4.5,
        "%.2f:1 at %.2f, coverage %.3f".format(strongest, ceiling, coverage(ceiling)),
    )
    val writtenStrongest = written(marker, ceiling, DAY_PAPER, DAY_WORD)
    check(
        "and in the written file even the ceiling leaves them at 7:1",
        writtenStrongest >= 7.0,
        "%.2f:1".format(writtenStrongest),
    )

    println(if (failed == 0) "all cases passed" else "$failed failed")
    if (failed != 0) kotlin.system.exitProcess(1)
}
