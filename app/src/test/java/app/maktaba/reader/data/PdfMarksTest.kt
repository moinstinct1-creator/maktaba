package app.maktaba.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Where a note on a page keeps its place: the page's number and the boxes the words sat in, written
 * into the same field a book's note keeps its CFI in. What is checked here is that the record comes
 * back exactly as it went in, because everything the reader draws and reopens is read from it, and a
 * note that loses its page is a note he cannot find again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfMarksTest {

    @Test
    fun aMarkKeepsItsPageAndItsBoxesAndReadsThemBack() {
        val boxes = listOf(
            floatArrayOf(0.12f, 0.34f, 0.56f, 0.38f),
            floatArrayOf(0.60f, 0.40f, 0.88f, 0.44f),
        )
        val place = PdfMarks.cfiOf(7, boxes)

        assertEquals(7, PdfMarks.pageOf(place) ?: -1)
        val back = PdfMarks.boxesOf(place)
        assertEquals(2, back.size)
        assertEquals(0.12f, back[0][0], 0.0001f)
        assertEquals(0.38f, back[0][3], 0.0001f)
        assertEquals(0.88f, back[1][2], 0.0001f)
    }

    @Test
    fun aStoredNoteIsSaidTheWayThePageDrawsIt() {
        val place = PdfMarks.cfiOf(3, listOf(floatArrayOf(0.2f, 0.2f, 0.8f, 0.24f)))
        val mark = PdfMarks.markOf(
            id = "note-1",
            cfi = place,
            quote = "كلام محفوظ",
            note = "ما كتبه عنه",
            colour = 0xFFE8B84B.toInt(),
            createdAt = 1_700_000_000_000L,
        )
        assertNotNull(mark)
        assertEquals(3, mark!!.page)
        assertEquals("كلام محفوظ", mark.quote)
        assertEquals("ما كتبه عنه", mark.note)
        assertEquals(0.8f, mark.boxes.single()[2], 0.0001f)
    }

    @Test
    fun aMarkOnAPageWithNoWordsKeepsItsPageAndCoversNothing() {
        // A note he drew by hand on a page whose text cannot be selected: there are no word boxes,
        // and the record still has to say which page it belongs to.
        val place = PdfMarks.cfiOf(11, emptyList())
        assertEquals(11, PdfMarks.pageOf(place) ?: -1)
        assertTrue(PdfMarks.boxesOf(place).isEmpty())
        assertNotNull(PdfMarks.markOf("note-2", place, "", "ملاحظة على الصفحة", 0, 0L))
    }

    @Test
    fun aRecordThatIsNotAMarkIsNoPlaceAtAll() {
        // A book's own locator, and a field that was never written: neither is a page of a PDF, and
        // neither may be read as page zero.
        assertNull(PdfMarks.pageOf("""{"href":"ch1","locations":{"progression":0.2}}"""))
        assertNull(PdfMarks.pageOf(""))
        assertTrue(PdfMarks.boxesOf("not a record").isEmpty())
        assertNull(PdfMarks.markOf("note-3", "", "", "", 0, 0L))
    }
}
