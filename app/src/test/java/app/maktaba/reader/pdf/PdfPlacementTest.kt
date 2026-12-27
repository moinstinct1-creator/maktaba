package app.maktaba.reader.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bringing a box into sight in the column, checked away from the screen. */
class PdfPlacementTest {

    private val margin = 20f
    private val viewHeight = 1000f
    private val strip = 300f

    private fun move(top: Float, high: Float) =
        PdfPlacement.toShowBox(
            top = top,
            high = high,
            viewHeight = viewHeight,
            bottomRoom = strip,
            margin = margin,
        )

    @Test
    fun aBoxAlreadyInSightDoesNotMoveTheColumn() {
        // The column shows 1000, the strip covers the last 300, and the box stands between 200 and
        // 300: it is in sight, so the column stays where it is.
        assertEquals(0f, move(top = 200f, high = 100f), 0.001f)
    }

    @Test
    fun aBoxPastTheFootComesUpToIt() {
        // A box that ends at the very bottom of the screen is 320 below the foot of the room.
        assertEquals(320f, move(top = 900f, high = 100f), 0.001f)
    }

    @Test
    fun aBoxAboveTheHeadComesDownToIt() {
        assertEquals(-10f, move(top = 10f, high = 50f), 0.001f)
    }

    @Test
    fun aBoxTallerThanTheRoomShowsItsFirstLine() {
        // 900 of box in a room of 660: no place shows all of it, so its head is put at the head of
        // the room rather than its foot at the foot of it.
        assertEquals(480f, move(top = 500f, high = 900f), 0.001f)
    }

    @Test
    fun aStripThatLeavesNoRoomStillGivesANumber() {
        // The strip covering more than the column shows: nothing can be brought into sight, and the
        // answer is still a plain number rather than a broken one.
        val move = PdfPlacement.toShowBox(
            top = 100f,
            high = 40f,
            viewHeight = 200f,
            bottomRoom = 300f,
            margin = margin,
        )
        assertTrue("the column must not be asked to move by a broken distance", move.isFinite())
        assertEquals(80f, move, 0.001f)
    }
}
