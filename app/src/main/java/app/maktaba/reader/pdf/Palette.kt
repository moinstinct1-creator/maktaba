package app.maktaba.reader.pdf

import android.graphics.Bitmap

/**
 * The sets of colours he sent, seven rows of eight, in the order his picture has them. The first
 * row opens with a hollow ring: that is a place in the set, not a colour an ink can be drawn in,
 * so it is kept here as zero and never offered as ink.
 */
val INK_SETS: List<List<Int>> = listOf(
    listOf(
        0,
        0xFF9933FF.toInt(), 0xFF1547FF.toInt(), 0xFF3396FE.toInt(), 0xFF2FEBD2.toInt(),
        0xFFF7EB00.toInt(), 0xFFFFCB31.toInt(), 0xFFFE3636.toInt(),
    ),
    listOf(
        0xFF9D9D9D.toInt(), 0xFF795547.toInt(), 0xFF2A61FA.toInt(), 0xFF00BCD5.toInt(),
        0xFFCDDC39.toInt(), 0xFFFEC107.toInt(), 0xFFFF7143.toInt(), 0xFFEA1E63.toInt(),
    ),
    listOf(
        0xFF37D366.toInt(), 0xFFFFC000.toInt(), 0xFF676767.toInt(), 0xFFDADADA.toInt(),
        0xFF7389FF.toInt(), 0xFF6CDD8F.toInt(), 0xFFF05368.toInt(), 0xFFFBE156.toInt(),
    ),
    listOf(
        0xFFCEB8A1.toInt(), 0xFFA56134.toInt(), 0xFF50479A.toInt(), 0xFF6188B1.toInt(),
        0xFF3F8881.toInt(), 0xFF123644.toInt(), 0xFFD94D3C.toInt(), 0xFFEF806C.toInt(),
    ),
    listOf(
        0xFF67B231.toInt(), 0xFF73BAC0.toInt(), 0xFF5A7C7D.toInt(), 0xFF545691.toInt(),
        0xFFB4B243.toInt(), 0xFFFDCA93.toInt(), 0xFFFF9002.toInt(), 0xFFFF5E32.toInt(),
    ),
    listOf(
        0xFFC27F65.toInt(), 0xFFC767A6.toInt(), 0xFF743AA1.toInt(), 0xFFEB7460.toInt(),
        0xFFBA9500.toInt(), 0xFFB0D29F.toInt(), 0xFF92B0E2.toInt(), 0xFF6CA9E8.toInt(),
    ),
    listOf(
        0xFF000000.toInt(), 0xFF4E4E4E.toInt(), 0xFF6A6A6A.toInt(), 0xFF919191.toInt(),
        0xFFA6A6A6.toInt(), 0xFFBFBFBF.toInt(), 0xFFD9D9D9.toInt(), 0xFFE9E9E9.toInt(),
    ),
)

/** The four sets he has turned on in his picture, as a bit for each set. */
const val INK_SETS_DEFAULT = 0b1111

/** The colours the sets he has turned on offer, in the order his picture shows them. */
fun inkColoursFor(mask: Int): List<Int> =
    INK_SETS.indices
        .filter { mask and (1 shl it) != 0 }
        .flatMap { INK_SETS[it] }
        .filter { it != 0 }
        .distinct()

/**
 * The colour the page itself carries at a point. The commonest colour in a small square around it,
 * not the single pixel under the finger, so that a touch on the edge of a letter hands back the
 * colour of the letter and not a blend of the letter and the page.
 */
fun colourAt(bitmap: Bitmap, x: Int, y: Int, radius: Int = 3): Int {
    val counts = HashMap<Int, Int>()
    for (dy in -radius..radius) {
        for (dx in -radius..radius) {
            val px = x + dx
            val py = y + dy
            if (px < 0 || py < 0 || px >= bitmap.width || py >= bitmap.height) continue
            val value = bitmap.getPixel(px, py) or (0xFF shl 24)
            counts[value] = (counts[value] ?: 0) + 1
        }
    }
    return counts.maxByOrNull { it.value }?.key ?: 0xFFFFFFFF.toInt()
}
