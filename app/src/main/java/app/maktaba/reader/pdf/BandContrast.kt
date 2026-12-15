package app.maktaba.reader.pdf

/**
 * What a highlighter band leaves of the words under it, as arithmetic.
 *
 * On the screen a band is drawn twice: a halo at a share of the strength and a little wider, then
 * the core at the strength itself (Ink.kt, drawInkStroke). Under the core both layers have landed on
 * the page, so the colour the eye gets sits at a coverage above the slider's number, and that is
 * what these functions take.
 *
 * The written file is not like this: PdfExport.drawStroke paints one path at the same strength with
 * PorterDuff MULTIPLY on the document's own paper, which keeps the words dark at any strength. So
 * nothing here is used to decide what goes into the file; it decides what is drawn on a paper where
 * a plain over would wash the words out.
 */

/** The share of the strength the halo is drawn at, as drawInkStroke draws it. */
const val BAND_HALO_SHARE = 0.35f

/** The contrast ordinary text needs before a band has taken too much of it: WCAG AA for body text. */
const val BAND_READABLE = 4.5

/** What the core of a band covers, once the halo is already on the page under it. */
fun bandCoverage(strength: Float): Float =
    strength + BAND_HALO_SHARE * strength * (1f - strength)

private fun linear(channel: Int): Double {
    val c = channel / 255.0
    return if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
}

/** WCAG relative luminance: 0 for black, 1 for white. */
fun relativeLuminance(argb: Int): Double =
    0.2126 * linear((argb shr 16) and 0xFF) +
        0.7152 * linear((argb shr 8) and 0xFF) +
        0.0722 * linear(argb and 0xFF)

/** The contrast between two colours, as WCAG measures it: 1 for the same colour. */
fun contrastRatio(first: Int, second: Int): Double {
    val a = relativeLuminance(first)
    val b = relativeLuminance(second)
    return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
}

/** A page pixel under a band: the band laid over it at [coverage], the way the screen lays it. */
fun underBand(band: Int, coverage: Float, page: Int): Int {
    fun mix(shift: Int): Int {
        val b = (band shr shift) and 0xFF
        val p = (page shr shift) and 0xFF
        return (b * coverage + p * (1f - coverage)).toInt().coerceIn(0, 255)
    }
    return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
}

/** The contrast the words keep under a band of [band] drawn at [strength] over [paper], in [ink]. */
fun contrastUnderBand(band: Int, paper: Int, ink: Int, strength: Float): Double {
    val coverage = bandCoverage(strength)
    return contrastRatio(underBand(band, coverage, paper), underBand(band, coverage, ink))
}

/**
 * The strongest strength at which the words under the band still keep [BAND_READABLE], never above
 * [ceiling]. Read by stepping down from the ceiling rather than by solving, because a band may be
 * lighter or darker than the paper and the contrast is not a straight line in the strength. When no
 * strength reaches the target — a page whose own ink and paper are already too close — it answers
 * with the strength where the words are most readable, which is the least the band can do.
 */
fun readableStrength(band: Int, paper: Int, ink: Int, ceiling: Float): Float {
    if (ceiling <= 0f) return 0f
    val steps = 256
    var best = 0f
    var bestContrast = -1.0
    for (i in 0..steps) {
        val strength = ceiling * (steps - i) / steps
        val contrast = contrastUnderBand(band, paper, ink, strength)
        if (contrast >= BAND_READABLE) return strength
        if (contrast > bestContrast) {
            bestContrast = contrast
            best = strength
        }
    }
    return best
}
