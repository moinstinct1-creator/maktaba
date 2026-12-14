package app.maktaba.reader.pdf

// The words he typed on a page, and the two rules that say where the box is: it is a record, not a
// drawing, so it carries nothing of Compose and can be reasoned about (and run) on its own.

/** Typed words on the page: a box he placed, with the size, colour and alignment he chose. */
/** A point of a page, as a fraction of its width and of its height. */
data class InkPoint(val x: Float, val y: Float)

data class InkText(
    val id: Long,
    val x: Float,
    val y: Float,
    val text: String,
    val size: Float,
    val colour: Int,
    /** The thickness of the letters: 0 light, 1 as the face has them, 2 bold. «عريض» and «سماكة»
     *  are the same thing seen from two places, so they set the one value. */
    val weight: Int = 1,
    val italic: Boolean = false,
    val underline: Boolean = false,
    /** 0 at the start of the line, 1 in the middle, 2 at its end. */
    val align: Int = 0,
    /** The face he chose: 0 is the app's own Amiri, and a box keeps the face it was written in. */
    val face: Int = 0,
    /** How far the lines after the first are pushed in, in ems. */
    val indent: Int = 0,
    /** 0 plain, 1 with a mark before each line, 2 with a number before each line. */
    val list: Int = 0,
    /** 0 follows the writing on the page, 1 is written left to right. */
    val direction: Int = 0,
    /** How far apart the lines sit, 1 being the face's own leading. */
    val spacing: Float = 1f,
    /** 0 no frame, 1 a line round the words, 2 a wash behind them. */
    val boxStyle: Int = 0,
    /** How wide the box is, as a share of the page's width; and how tall, 0 being as tall as the words. */
    val wide: Float = 0.86f,
    val high: Float = 0f,
)

/**
 * Where a box sits on the page, as fractions of it: its left, top, right and bottom. A box whose
 * height he never set is as tall as the words it holds, counted by their lines, so a tap lands on
 * the words and not on the page under them.
 */
fun InkText.rect(): FloatArray {
    val wide = this.wide.coerceIn(0.12f, 1f)
    val lines = text.lines().size.coerceAtLeast(1)
    val high = if (this.high > 0f) this.high
    else (size * 1.35f * lines + size * 0.5f).coerceAtLeast(size * 1.35f)
    return floatArrayOf(x, y, x + wide, y + high)
}

/** Whether a point of the page falls on the words of this box, within [slack] of its edge. */
fun InkText.holds(px: Float, py: Float, slack: Float = 0.008f): Boolean {
    val r = rect()
    return px >= r[0] - slack && px <= r[2] + slack && py >= r[1] - slack && py <= r[3] + slack
}

