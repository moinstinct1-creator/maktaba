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
    fun theMarkersAreNumberedAsTheNotesArePrinted() {
        val into = LinkedHashMap<String, String>()
        val page = "<p>أ<a href=\"#fn1\">7</a></p><p>ب<a href=\"#fn2\">9</a></p>" +
            "<aside id=\"fn1\" class=\"mk-note\"><p>الأولى</p></aside>" +
            "<aside id=\"fn2\" class=\"mk-note\"><p>الثانية</p></aside>"
        val kept = DocxToPdf.extractNotes(page, into)
        val numbers = LinkedHashMap<String, Int>()
        into.keys.forEachIndexed { i, id -> numbers[id] = i + 1 }
        val numbered = DocxToPdf.numberReferences(kept, numbers)

        assertEquals(1, numbers["fn1"] ?: 0)
        assertEquals(2, numbers["fn2"] ?: 0)
        // The document's own numbering is replaced: the marker and the note say the same number.
        assertTrue(numbered.contains(">1</a>"))
        assertTrue(numbered.contains(">2</a>"))
        assertFalse(numbered.contains(">7</a>"))
        assertFalse(numbered.contains(">9</a>"))
    }

    @Test
    fun anEmptyNoteLeavesNoMarkerBehind() {
        val into = LinkedHashMap<String, String>()
        val page = "<p>كلام<sup class=\"mk-ref\"><a href=\"#fn1\">1</a></sup></p>" +
            "<aside id=\"fn1\" class=\"mk-note\"><p> </p></aside>"
        val kept = DocxToPdf.extractNotes(page, into)
        assertTrue("حاشية فاضية مش حاشية", into.isEmpty())
        assertFalse("علامة يتيمة أحسن منها مفيش", kept.contains("#fn1"))
    }

    @Test
    fun aPageWithNoNotesIsLeftAsItIs() {
        val into = LinkedHashMap<String, String>()
        val page = "<p>كلام عادي</p>"
        assertEquals(page, DocxToPdf.extractNotes(page, into))
        assertTrue(into.isEmpty())
    }
}
