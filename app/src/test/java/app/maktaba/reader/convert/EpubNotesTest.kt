package app.maktaba.reader.convert

import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The marker a book puts where its note is called: the number printed under the page has to stand
 * in the text too, so the note can be found from the word that calls it.
 */
class EpubNotesTest {

    @Test
    fun theMarkerInTheTextCarriesTheNumberOfTheNoteUnderThePage() {
        val file = File.createTempFile("epub-notes", ".zip")
        ZipOutputStream(file.outputStream()).use { it.finish() }
        try {
            val html = "<p>كلام<a epub:type=\"noteref\" href=\"#n1\">7</a></p>" +
                "<aside epub:type=\"footnote\" id=\"n1\"><p>الحاشية</p></aside>"
            val blocks = EpubToPdf.blocks(html, "", ZipFile(file), listOf("n1"))
            val para = blocks.filterIsInstance<EpubToPdf.Para>().first()

            assertTrue("الرقم في المتن", para.text.contains("1"))
            assertFalse("رقم الكتاب القديم ما بيفضلش", para.text.contains("7"))
            assertEquals(listOf("n1"), para.notes)
        } finally {
            file.delete()
        }
    }
}
