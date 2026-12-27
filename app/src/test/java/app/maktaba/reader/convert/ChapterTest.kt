package app.maktaba.reader.convert

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * «فصل» و«باب»: which line opens a page of its own in a converted PDF.
 */
class ChapterTest {

    @Test
    fun aDeclaredHeadingOpensAChapter() {
        assertTrue(Chapter.starts(1, "أي كلام"))
        assertTrue(Chapter.starts(3, "أي كلام"))
        assertFalse("صفر يعني ما أعلنش عنوانًا", Chapter.starts(0, "كلام عادي"))
    }

    @Test
    fun aShortLineThatNamesAChapterOpensOne() {
        assertTrue(Chapter.starts(0, "الباب الأول"))
        assertTrue(Chapter.starts(0, "الفصل الثاني: في الصبر"))
        assertTrue(Chapter.starts(0, "مقدمة"))
        assertTrue(Chapter.starts(0, "الخاتمة"))
        assertTrue(Chapter.starts(0, "تمهيد"))
    }

    @Test
    fun aSentenceAboutAChapterDoesNot() {
        // The line talks about a chapter: it ends in the punctuation of a sentence.
        assertFalse(Chapter.starts(0, "الفصل الأول يتحدث عن الصبر والرضا:"))
        assertFalse(Chapter.starts(0, "الباب الثاني، وهو أطول أبواب الكتاب،"))
        // Too long to be a title.
        assertFalse(Chapter.starts(0, "الفصل الأول " + "طويل ".repeat(12)))
    }

    @Test
    fun aLineThatEndsLikeASentenceOpensNothing() {
        // Every way an Arabic sentence ends: a full stop, a question, an exclamation, an ellipsis.
        assertFalse(Chapter.starts(0, "الباب الأول."))
        assertFalse(Chapter.starts(0, "الفصل الثاني؟"))
        assertFalse(Chapter.starts(0, "مقدمة!"))
        assertFalse(Chapter.starts(0, "تمهيد…"))
        assertFalse(Chapter.starts(0, "الخاتمة؛"))
    }

    @Test
    fun theDiacriticsAReaderSkipsDoNotStopTheMatch() {
        // «الفَصْل» is «الفصل»: the marks over the letters are not letters.
        assertTrue(Chapter.starts(0, "الفَصْل الأوَّل"))
        assertTrue(Chapter.starts(0, "البَابُ الثَّاني"))
        assertFalse(Chapter.starts(0, "الفَصْل الأوَّل."))
    }

    @Test
    fun theStretchingLetterIsSkippedToo() {
        // «البـاب» is «الباب» with a line filled out, and it opens a chapter just the same.
        assertTrue(Chapter.starts(0, "البـاب الأول"))
        assertTrue(Chapter.starts(0, "الفـصـل الثاني"))
    }

    @Test
    fun aWordThatOnlyBeginsLikeAChapterDoesNot() {
        assertFalse("«البابا» ليست «الباب»", Chapter.starts(0, "البابا"))
        assertFalse("ولا كلمة تبدأ بالحروف نفسها", Chapter.starts(0, "البحث"))
        assertFalse(Chapter.starts(0, "فصلة"))
    }

    @Test
    fun anOrdinaryLineOpensNothing() {
        assertFalse(Chapter.starts(0, "وقال المؤلف رحمه الله"))
        assertFalse(Chapter.starts(0, ""))
    }
}
