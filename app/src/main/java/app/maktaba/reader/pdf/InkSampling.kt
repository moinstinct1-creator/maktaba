package app.maktaba.reader.pdf

/** Where a fraction of the way across a picture lands, in that picture's own pixels. */
fun pixelFor(fraction: Float, size: Int): Int {
    if (size <= 0) return 0
    return (fraction * size).toInt().coerceIn(0, size - 1)
}

/**
 * The colour that covers most of the square around a point, and nothing blended: a touch on the
 * edge of a letter would otherwise hand back a mix of the letter and the page, which is a colour
 * that is on neither. Ground nearer the finger counts for more, and where two colours cover the
 * same ground the one directly under the finger decides — so the same touch always gives the same
 * colour, and it gives the colour he pointed at.
 */
fun commonestColour(pixels: IntArray, width: Int, height: Int, x: Int, y: Int, radius: Int = 3): Int {
    if (width <= 0 || height <= 0) return 0xFFFFFFFF.toInt()
    val weights = HashMap<Int, Int>()
    var underTheFinger: Int? = null
    for (dy in -radius..radius) {
        for (dx in -radius..radius) {
            val px = x + dx
            val py = y + dy
            if (px < 0 || py < 0 || px >= width || py >= height) continue
            val index = py * width + px
            if (index < 0 || index >= pixels.size) continue
            val value = pixels[index] or (0xFF shl 24)
            val weight = radius + 1 - maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
            weights[value] = (weights[value] ?: 0) + weight
            if (dx == 0 && dy == 0) underTheFinger = value
        }
    }
    if (weights.isEmpty()) return 0xFFFFFFFF.toInt()
    val most = weights.values.max()
    val tied = weights.filterValues { it == most }.keys
    if (tied.size == 1) return tied.first()
    return underTheFinger?.takeIf { it in tied } ?: tied.minOrNull()!!
}
