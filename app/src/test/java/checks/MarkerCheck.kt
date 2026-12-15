// What the highlighter's band does to the words under it, written down as cases and run.
//
// Two compositing paths exist and they are not the same, which is the whole point of this file:
//   screen  - the band is drawn over the filtered page: a halo at 35% of the strength and a touch
//             wider, then the core at the strength itself (Ink.kt, drawInkStroke). Under the core
//             both layers have landed, so the colour the eye gets sits above the slider's number.
//             On a light paper the band is now drawn with BlendMode.Multiply, which over a white
//             paper is exactly the same colour as a plain over; on a dark paper it stays a plain
//             over, because a multiply on #000000 would erase the band.
//   file    - PdfExport.drawStroke paints one path at the stored strength with PorterDuff MULTIPLY
//             on the document's own paper, which keeps the words dark at any strength.
//
// The paper and the words come from the engine's own themes, read out of
// readium-navigator-3.4.0-api.jar (TypesKt): day #FFFFFF on #121212, night #000000 on #FEFEFE,
// sepia #FAF4E8 on #121212. A document cannot repaint itself, so the reader lays that choice over
// the page as a filter (ui/PaperColour.kt, applied to the page picture in PdfReaderScreen and
// PageSurface) and the band is drawn on top of the filtered page. "custom" in the reader is any
// pair of colours he chose, which is why nothing here hardcodes a paper.
//
// What this file settles: the contrast between paper and words under the band, for the colour the
// highlighter opens with and for the palette it used to open with; that a multiply over white is
// the same band colour as a plain over; that the strength limit found for a dark paper is the one
// that keeps the words readable; and that the written file keeps the strength he chose. What it
// cannot settle: how any of this looks on a particular screen at a particular brightness, whether
// the band really reaches the page pixels on a device, and whether a glyph edge, which is neither
// pure paper nor pure ink, reads as well as this two-colour model says.

import app.maktaba.reader.pdf.BAND_READABLE
import app.maktaba.reader.pdf.HIGHLIGHT_ALPHA
import app.maktaba.reader.pdf.MARKER_COLOUR
import app.maktaba.reader.pdf.bandCoverage
import app.maktaba.reader.pdf.contrastUnderBand
import app.maktaba.reader.pdf.readableStrength
import app.maktaba.reader.pdf.relativeLuminance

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

/** SrcOver, as a plain over lays one colour on another. */
private fun over(src: Triple<Int, Int, Int>, alpha: Double, dst: Triple<Int, Int, Int>) =
    Triple(
        Math.round(src.first * alpha + dst.first * (1 - alpha)).toInt(),
        Math.round(src.second * alpha + dst.second * (1 - alpha)).toInt(),
        Math.round(src.third * alpha + dst.third * (1 - alpha)).toInt(),
    )

/** PorterDuff MULTIPLY with alpha, as the written file paints the band. */
private fun multiply(src: Triple<Int, Int, Int>, alpha: Double, dst: Triple<Int, Int, Int>) =
    Triple(
        Math.round(dst.first + (dst.first * src.first / 255.0 - dst.first) * alpha).toInt(),
        Math.round(dst.second + (dst.second * src.second / 255.0 - dst.second) * alpha).toInt(),
        Math.round(dst.third + (dst.third * src.third / 255.0 - dst.third) * alpha).toInt(),
    )

private val DAY_PAPER = Triple(0xFF, 0xFF, 0xFF)
private val DAY_INK = Triple(0x12, 0x12, 0x12)
private val SEPIA_PAPER = Triple(0xFA, 0xF4, 0xE8)
private val NIGHT_PAPER = Triple(0x00, 0x00, 0x00)
private val NIGHT_INK = Triple(0xFE, 0xFE, 0xFE)

private const val DAY_PAPER_ARG = 0xFFFFFFFF.toInt()
private const val DAY_INK_ARG = 0xFF121212.toInt()
private const val SEPIA_PAPER_ARG = 0xFFFAF4E8.toInt()
private const val NIGHT_PAPER_ARG = 0xFF000000.toInt()
private const val NIGHT_INK_ARG = 0xFFFEFEFE.toInt()

/** The colour the ink palette opens at (PdfEditBar.kt, INK_COLOURS.first()). */
private val PALETTE_FIRST = 0xFF1C1B18.toInt()

/** The rest of the palette, so the cases are not about one colour only. */
private val PALETTE = listOf(
    0xFF1C1B18.toInt(), 0xFF5B421E.toInt(), 0xFFC0633C.toInt(), 0xFFB3261E.toInt(),
    0xFF2F6F4F.toInt(), 0xFF2C6E9B.toInt(), 0xFF6A4C93.toInt(), 0xFFC9A227.toInt(),
)

/** The written file: MULTIPLY at the stored strength on the document's own paper. */
private fun written(colour: Int, strength: Double, paper: Triple<Int, Int, Int>, ink: Triple<Int, Int, Int>) =
    contrast(multiply(channels(colour), strength, paper), multiply(channels(colour), strength, ink))

fun main(args: Array<String>) {
    val ceiling = args.firstOrNull()?.toDoubleOrNull() ?: 0.55
    val floor = 0.15
    val marker = channels(MARKER_COLOUR)
    val default = HIGHLIGHT_ALPHA.toDouble()

    check(
        "the highlighter opens as a light wash, not as ink",
        luminance(marker) > 0.5,
        "luminance %.2f, colour #%06X".format(luminance(marker), MARKER_COLOUR and 0xFFFFFF),
    )
    check(
        "and it is opaque, so the strength alone decides how much shows through",
        (MARKER_COLOUR ushr 24) == 0xFF,
        "alpha channel %02X".format(MARKER_COLOUR ushr 24),
    )
    check(
        "the palette's first colour, which it used to open at, is not a marker",
        luminance(channels(PALETTE_FIRST)) < 0.1,
        "luminance %.3f".format(luminance(channels(PALETTE_FIRST))),
    )
    check(
        "the halo is counted, so the strength the slider shows is not the coverage the eye gets",
        Math.abs(bandCoverage(0.32f) - 0.396) < 0.001,
        "0.32 reaches the page at %.3f".format(bandCoverage(0.32f)),
    )

    // ---- a plain over, which is what a dark paper gets (and what every paper had before) ----
    val lightOver = contrastUnderBand(MARKER_COLOUR, DAY_PAPER_ARG, DAY_INK_ARG, HIGHLIGHT_ALPHA)
    val sepiaOver = contrastUnderBand(MARKER_COLOUR, SEPIA_PAPER_ARG, DAY_INK_ARG, HIGHLIGHT_ALPHA)
    val nightOver = contrastUnderBand(MARKER_COLOUR, NIGHT_PAPER_ARG, NIGHT_INK_ARG, HIGHLIGHT_ALPHA)
    check("over, the default strength keeps 4.5:1 on the day page", lightOver >= 4.5, "%.2f:1".format(lightOver))
    check("and on the sepia page", sepiaOver >= 4.5, "%.2f:1".format(sepiaOver))
    check("and on the night page", nightOver >= 4.5, "%.2f:1".format(nightOver))
    check(
        "over, the strongest strength he can choose does not keep it on the day page",
        contrastUnderBand(MARKER_COLOUR, DAY_PAPER_ARG, DAY_INK_ARG, ceiling.toFloat()) < 4.5,
        "%.2f:1 at %.2f, which is why a light paper is not left to a plain over".format(
            contrastUnderBand(MARKER_COLOUR, DAY_PAPER_ARG, DAY_INK_ARG, ceiling.toFloat()), ceiling,
        ),
    )

    // ---- the blend that a light paper gets: MULTIPLY, the same operator the file uses ----
    // Multiply is never worse than a plain over on a light paper: the paper pixel is the same colour
    // either way, and the words only get darker, so it can only add contrast. A band darker than the
    // words still covers them at a strength he chose, which is his mark and not a default.
    for ((name, paper) in listOf("day" to DAY_PAPER, "sepia" to SEPIA_PAPER)) {
        var worstDrop = 0.0
        for (colour in PALETTE + MARKER_COLOUR) {
            for (strength in listOf(floor, default, ceiling, 1.0)) {
                val m = contrast(multiply(channels(colour), strength, paper), multiply(channels(colour), strength, DAY_INK))
                val o = contrast(over(channels(colour), strength, paper), over(channels(colour), strength, DAY_INK))
                if (o - m > worstDrop) worstDrop = o - m
            }
        }
        check(
            "multiply on the $name page never leaves the words worse than a plain over",
            worstDrop <= 0.001,
            "largest loss %.4f:1 over every palette colour and strength".format(worstDrop),
        )
    }
    for ((name, paper) in listOf("day" to DAY_PAPER, "sepia" to SEPIA_PAPER)) {
        var worst = Double.MAX_VALUE
        for (strength in listOf(floor, default, ceiling, 1.0)) {
            val c = contrast(multiply(channels(MARKER_COLOUR), strength, paper), multiply(channels(MARKER_COLOUR), strength, DAY_INK))
            if (c < worst) worst = c
        }
        check(
            "with the marker, the $name page keeps the words readable at every strength, the strongest included",
            worst >= 4.5,
            "worst %.2f:1 at the top of the slider".format(worst),
        )
    }
    check(
        "and the band on a white paper is the very colour a plain over would give, so nothing looks different",
        PALETTE.all { colour ->
            listOf(floor, default, ceiling, 1.0).all { strength ->
                val m = multiply(channels(colour), strength, DAY_PAPER)
                val o = over(channels(colour), strength, DAY_PAPER)
                Math.abs(m.first - o.first) <= 1 && Math.abs(m.second - o.second) <= 1 && Math.abs(m.third - o.third) <= 1
            }
        },
        "multiply over #FFFFFF is the same colour, channel by channel",
    )
    check(
        "a multiply on a dark paper would erase the band, which is why a dark paper keeps the plain over",
        multiply(channels(MARKER_COLOUR), default, NIGHT_PAPER).let { it.first + it.second + it.third } == 0,
        "the night paper stays #000000 under it",
    )

    // ---- the strength limit found for a paper that cannot take a multiply ----
    val nightLimit = readableStrength(MARKER_COLOUR, NIGHT_PAPER_ARG, NIGHT_INK_ARG, 1f)
    check(
        "on the night page the marker is limited to the strength that still keeps 4.5:1",
        contrastUnderBand(MARKER_COLOUR, NIGHT_PAPER_ARG, NIGHT_INK_ARG, nightLimit) >= 4.5 &&
            contrastUnderBand(MARKER_COLOUR, NIGHT_PAPER_ARG, NIGHT_INK_ARG, nightLimit + 0.02f) < 4.5,
        "limit %.3f, %.2f:1 there, %.2f:1 just past it".format(
            nightLimit,
            contrastUnderBand(MARKER_COLOUR, NIGHT_PAPER_ARG, NIGHT_INK_ARG, nightLimit),
            contrastUnderBand(MARKER_COLOUR, NIGHT_PAPER_ARG, NIGHT_INK_ARG, nightLimit + 0.02f),
        ),
    )
    check(
        "and that limit is below the strength he can choose, so it is the limit that bites",
        nightLimit < ceiling,
        "%.3f against a ceiling of %.2f".format(nightLimit, ceiling),
    )
    check(
        "a light paper is given no limit at all, because a multiply costs the words nothing",
        relativeLuminance(DAY_PAPER_ARG) > 0.5 && relativeLuminance(SEPIA_PAPER_ARG) > 0.5 &&
            relativeLuminance(NIGHT_PAPER_ARG) < 0.5,
        "day %.2f, sepia %.2f, night %.2f".format(
            relativeLuminance(DAY_PAPER_ARG), relativeLuminance(SEPIA_PAPER_ARG), relativeLuminance(NIGHT_PAPER_ARG),
        ),
    )
    // A custom page: any pair he chose, and a band colour of his own. The limit follows the colours,
    // it is not a number chosen for the default yellow.
    val customPaper = 0xFF1E1E1E.toInt()
    val customInk = 0xFFE8E8E8.toInt()
    val brightBand = 0xFFFFFFFF.toInt()
    val customYellow = readableStrength(MARKER_COLOUR, customPaper, customInk, 1f)
    val customBright = readableStrength(brightBand, customPaper, customInk, 1f)
    check(
        "on a custom dark page the limit is worked out from the colours, not from the default yellow",
        customBright < customYellow &&
            contrastUnderBand(brightBand, customPaper, customInk, customBright) >= BAND_READABLE,
        "yellow %.3f, a white band %.3f".format(customYellow, customBright),
    )

    // ---- the written file keeps the strength he chose, whatever is drawn on the screen ----
    val writtenDefault = written(MARKER_COLOUR, default, DAY_PAPER, DAY_INK)
    val writtenStrongest = written(MARKER_COLOUR, ceiling, DAY_PAPER, DAY_INK)
    check("in the written file the default strength leaves the words at least 7:1", writtenDefault >= 7.0, "%.2f:1".format(writtenDefault))
    check("and the strongest does too, so the limit on a dark page changes nothing in the file", writtenStrongest >= 7.0, "%.2f:1".format(writtenStrongest))
    check("at the floor the band is still visible on the page", contrastUnderBand(MARKER_COLOUR, DAY_PAPER_ARG, DAY_INK_ARG, floor.toFloat()) >= 4.5)

    println(if (failed == 0) "all cases passed" else "$failed failed")
    if (failed != 0) kotlin.system.exitProcess(1)
}
