package app.maktaba.reader.data

import app.maktaba.reader.data.Dictionaries.Match
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The forms a word is asked under. This is the whole of how an Arabic word in a book reaches an
 * entry in a dictionary ordered by root: the article comes off, then the endings a sentence puts on
 * it, then the root the pattern was built on, and only after all of those does a leading letter get
 * read as a prefix. What is checked here is that order, and that a word cast in one of the named
 * patterns reaches its root instead of stopping at a form no dictionary keeps.
 */
class DictionariesCandidatesTest {

    private fun forms(word: String): List<String> =
        Dictionaries.candidates(word).map { it.form }

    private fun matchOf(word: String, form: String): Match? =
        Dictionaries.candidates(word).firstOrNull { it.form == form }?.match

    @Test
    fun theArticleComesOffAndThenTheRootIsAsked() {
        val asked = forms("الكتاب")
        assertTrue("«كتاب» بلا أداة التعريف", asked.contains("كتاب"))
        assertTrue("«كتب» جذرًا", asked.contains("كتب"))
        assertEquals(Match.ARTICLE, matchOf("الكتاب", "كتاب"))
        assertEquals(Match.ROOT, matchOf("الكتاب", "كتب"))
        assertTrue(
            "الجذر يُسأل بعد أداة التعريف",
            asked.indexOf("كتاب") < asked.indexOf("كتب"),
        )
    }

    @Test
    fun aWordCastInThePatternOfAskingReachesItsRoot() {
        val asked = forms("استعانوا")
        assertTrue("«استعانوا» تصل «عون»، والمرشحون: $asked", asked.contains("عون"))
    }

    @Test
    fun aWordCastInThePatternOfExtractionReachesItsRoot() {
        val asked = forms("استخراج")
        assertTrue("«استخراج» تصل «خرج»، والمرشحون: $asked", asked.contains("خرج"))
    }

    @Test
    fun aWordBuiltOnAPatternReachesItsRoot() {
        assertTrue("«مكتوب» تصل «كتب»", forms("مكتوب").contains("كتب"))
        assertTrue("«معلم» تصل «علم»", forms("معلم").contains("علم"))
        assertTrue("«مدرسة» تصل «درس»", forms("مدرسة").contains("درس"))
        assertTrue("«تعليم» تصل «علم»", forms("تعليم").contains("علم"))
    }

    @Test
    fun theEndingComesOffBeforeTheRootIsRead() {
        val asked = forms("تلاوة")
        assertTrue("«تلاوة» تصل «تلو»، والمرشحون: $asked", asked.contains("تلو"))
        assertTrue(
            "«تلو» تُسأل قبل «تله»، وإلا عُرض مدخل غلط بثقة",
            asked.indexOf("تلو") < asked.indexOf("تله"),
        )
    }

    @Test
    fun aPossessiveReachesItsRoot() {
        assertTrue("«وكتبها» تصل «كتب»", forms("وكتبها").contains("كتب"))
    }

    @Test
    fun aGuessIsMarkedAsAGuessAndComesLast() {
        val asked = Dictionaries.candidates("كتاب")
        val guessed = asked.firstOrNull { it.form == "تاب" }
        assertTrue("«تاب» تُعد تخمينًا", guessed?.match == Match.GUESS)
        assertTrue(
            "التخمين يُسأل بعد الجذر",
            asked.indexOfFirst { it.form == "كتب" } < asked.indexOfFirst { it.form == "تاب" },
        )
    }

    @Test
    fun theWholeListComesOutFromTheSurestToTheLoosest() {
        // A root read off a pattern is added after the guesses are found, and it is still surer
        // than them: the list he is shown is the order of certainty, not the order of discovery.
        for (word in listOf("والكتاب", "استعانوا", "معلم", "كتابها", "books")) {
            val asked = Dictionaries.candidates(word).map { it.match.ordinal }
            assertEquals("«$word»: المرشحون مرتبون باليقين", asked.sorted(), asked)
        }
    }

    @Test
    fun theEnglishEndingsStillComeOff() {
        assertTrue("books تصل book", forms("books").contains("book"))
        assertTrue("walked تصل walk", forms("walked").contains("walk"))
    }
}
