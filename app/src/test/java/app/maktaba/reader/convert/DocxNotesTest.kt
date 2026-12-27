package app.maktaba.reader.convert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A Word document's footnotes: taken out of the page they were written on, kept by the id their
 * markers point at, so the note is printed on the page the marker landed on.
 */
class DocxNotesTest {

    @Test
    fun aNoteIsTakenOutOfItsPageAndKeptByTheIdItsMarkerPointsAt() {
        val into = LinkedHashMap<String, String>()
        val page = "<p>كلام في المتن <sup class=\"mk-ref\">" +
            "<a epub:type=\"noteref\" href=\"#fn1\">1</a></sup></p>" +
            "<aside epub:type=\"footnote\" id=\"fn1\" class=\"mk-note\">" +
            "<p>نصّ الحاشية كاملًا</p></aside>"

        val kept = DocxToPdf.extractNotes(page, into)

        assertEquals("نصّ الحاشية كاملًا", into["fn1"])
        assertFalse("الحاشية ما تفضلش في المتن", kept.contains("mk-note"))
        assertFalse(kept.contains("نصّ الحاشية"))
        assertTrue("علامتها في المتن تفضل مربوطة بيها", kept.contains("href=\"#fn1\""))
    }

    @Test
    fun aPageWithNoNotesIsLeftAsItIs() {
        val into = LinkedHashMap<String, String>()
        val page = "<p>كلام عادي</p>"
        assertEquals(page, DocxToPdf.extractNotes(page, into))
        assertTrue(into.isEmpty())
    }
}
