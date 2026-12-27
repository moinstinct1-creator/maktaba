package app.maktaba.reader.convert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where the lines go, and where a footnote goes when the foot of its own page cannot hold it.
 */
class PagerTest {

    private val pager = Pager(pageHeight = 842f, margin = 48f, noteGap = 7f)

    @Test
    fun aLineThatDoesNotFitMovesWholeToTheNextPage() {
        val slices = pager.placeParagraph(FloatArray(40) { 20f })
        // 746 points of room on the first page: thirty-seven lines fit, three go to the page after.
        assertEquals(2, slices.size)
        assertEquals(37, slices[0].count)
        assertEquals(0, slices[0].page)
        assertEquals(1, slices[1].page)
        assertEquals(3, slices[1].count)
    }

    @Test
    fun aNotePrintsAtTheFootOfThePageItsMarkerIsOn() {
        pager.placeParagraph(FloatArray(10) { 20f }, listOf("fn1" to 60f))
        assertEquals(listOf("fn1"), pager.notesOf(0))
        assertEquals(67f, pager.notesRoom(), 0.01f)
        assertFalse(pager.movedNote("fn1"))
        // The body is never given the room the note stands in.
        assertEquals(746f - 200f - 67f, pager.room(), 0.01f)
    }

    @Test
    fun aParagraphMovesToKeepItsNoteWithIt() {
        // The first page carries a long note; the paragraph that follows needs another.
        pager.placeParagraph(FloatArray(5) { 20f }, listOf("fn1" to 400f))
        val slices = pager.placeParagraph(FloatArray(5) { 20f }, listOf("fn2" to 400f))
        // The two notes cannot share the foot of one page, so the marker goes to the page its own
        // note is printed on rather than leaving it behind.
        assertEquals(1, slices[0].page)
        assertEquals(listOf("fn1"), pager.notesOf(0))
        assertEquals(listOf("fn2"), pager.notesOf(1))
        assertFalse(pager.movedNote("fn2"))
    }

    @Test
    fun aNoteTooLongForAnyFootIsCarriedAndSaysSo() {
        // Taller than the whole foot of a page: no page can hold it beside the body, so it is not
        // cut and it is not squeezed — it moves to the page after its marker, marked as moved.
        pager.placeParagraph(FloatArray(5) { 20f }, listOf("fn1" to 800f))
        assertEquals(emptyList<String>(), pager.notesOf(0))
        assertTrue(pager.movedNote("fn1"))
        assertTrue(pager.hasCarried())
        pager.newPage()
        assertEquals(listOf("fn1"), pager.notesOf(1))
        assertFalse(pager.hasCarried())
    }

    @Test
    fun theLineThatSaysANoteMovedIsCountedInTheFoot() {
        val labelled = Pager(pageHeight = 842f, margin = 48f, noteGap = 7f, noteLabel = 11f)
        // A note taller than the foot of any page: it is carried, and the page it lands on keeps
        // the room for the line that says it moved as well as the note itself.
        labelled.placeParagraph(FloatArray(5) { 20f }, listOf("fn1" to 800f))
        assertTrue(labelled.hasCarried())
        labelled.newPage()
        assertEquals(listOf("fn1"), labelled.notesOf(1))
        assertEquals(818f, labelled.notesRoom(), 0.01f)
        assertEquals("مفيش مساحة للمتن جنبها", 0f, labelled.room(), 0.01f)
        // A note that stands on its own page has no line to announce it: no room is taken for one.
        val plain = Pager(pageHeight = 842f, margin = 48f, noteGap = 7f, noteLabel = 11f)
        plain.placeParagraph(FloatArray(5) { 20f }, listOf("fn1" to 400f))
        assertEquals(407f, plain.notesRoom(), 0.01f)
    }

    @Test
    fun thePageIsTheSizeHeChose() {
        assertEquals(595 to 842, pageSize("a4"))
        assertEquals(420 to 595, pageSize("a5"))
        assertEquals("أي مقاس تاني هو A5", 420 to 595, pageSize("anything"))
    }

    @Test(expected = IllegalStateException::class)
    fun aLineTallerThanTheWholePageIsRefused() {
        // No page can hold it whole, and a cut line is worse than a refusal.
        pager.placeParagraph(floatArrayOf(900f))
    }

    @Test
    fun aChapterLineOpensAPageOfItsOwn() {
        pager.placeParagraph(FloatArray(5) { 20f })
        val slices = pager.placeParagraph(FloatArray(2) { 20f }, startsNewPage = true)
        assertEquals(1, slices[0].page)
    }
}
