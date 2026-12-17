package app.maktaba.reader.pdf

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The arithmetic a note is drawn with: which sheet the finger is on, and the box it draws, held to
 * the paper it began on.
 */
class NoteSpotTest {

    // A sheet that does not start at the top of the screen: the column puts one sheet under another,
    // and «صفحات» centres the sheet, so nothing may assume a page begins at zero.
    private val sheet = Rect(left = 0f, top = 100f, right = 400f, bottom = 900f)

    @Test
    fun thePointBelongsToThePageItWasDrawnOn() {
        val first = Rect(0f, 0f, 400f, 100f)
        val spot = noteSpotAt(listOf(0 to first, 1 to sheet), Offset(200f, 500f))
        assertEquals(1, spot!!.page)
        assertEquals(0.5f, spot.x, 0.001f)
        assertEquals(0.5f, spot.y, 0.001f)
    }

    @Test
    fun aFingerInTheMarginBelongsToNoPage() {
        assertNull(noteSpotAt(listOf(1 to sheet), Offset(900f, 500f)))
        assertNull(noteSpotAt(listOf(1 to sheet), Offset(200f, 5000f)))
    }

    @Test
    fun aBoxDraggedPastTheEdgeStopsAtThePaper() {
        val spot = NoteSpot(page = 1, area = sheet, x = 0.5f, y = 0.5f)
        val box = noteBoxOn(spot, Offset(5000f, -5000f))
        assertEquals(0.5f, box[0], 0.001f)
        assertEquals(0f, box[1], 0.001f)
        assertEquals(1f, box[2], 0.001f)
        assertEquals(0.5f, box[3], 0.001f)
    }

    @Test
    fun aBoxDrawnUpwardsIsStillABox() {
        val spot = NoteSpot(page = 1, area = sheet, x = 0.8f, y = 0.9f)
        val box = noteBoxOn(spot, Offset(40f, 100f))
        assertTrue(box[0] < box[2] && box[1] < box[3])
        assertEquals(0.1f, box[0], 0.001f)
        assertEquals(0f, box[1], 0.001f)
        assertEquals(0.8f, box[2], 0.001f)
        assertEquals(0.9f, box[3], 0.001f)
    }
}
