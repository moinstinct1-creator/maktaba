package app.maktaba.reader.ui

import app.maktaba.reader.data.Dictionaries
import app.maktaba.reader.data.Dictionaries.Match
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * «الجذر» in the cards: the one the app reached the entry through, and the one he writes himself —
 * one word, cleaned the way every lookup cleans a word.
 */
class RootFieldTest {

    private fun meaning(match: Match, looked: String) =
        Dictionaries.Meaning("مدخل", looked, "نصّ", "lisan", match)

    @Test
    fun theRootIsShownOnlyWhenTheEntryWasReachedThroughIt() {
        assertEquals("عون", shownRoot(meaning(Match.ROOT, "عون")))
        assertNull("مدخل وجد كما هو ليس له جذر معروض", shownRoot(meaning(Match.EXACT, "كتاب")))
        assertNull("ولا التخمين", shownRoot(meaning(Match.GUESS, "تاب")))
        assertNull(shownRoot(null))
    }

    @Test
    fun aRootHeWritesIsOneWord() {
        assertEquals("عون", Dictionaries.oneWord("عون كتاب"))
        assertEquals("عون", Dictionaries.oneWord("  عون  "))
        assertEquals("عون", Dictionaries.oneWord("عون\tكتاب"))
    }

    @Test
    fun lettersWrittenOneByOneAreOneRoot() {
        // A root he is sounding out is written with spaces between its letters; it is one root.
        assertEquals("عون", Dictionaries.oneWord("ع و ن"))
        assertEquals("عون", Dictionaries.oneWord("  ع   و   ن  "))
        // Two words that are not single letters are still one word: the first.
        assertEquals("عون", Dictionaries.oneWord("عون كتاب"))
    }

    @Test
    fun aRootHeWritesIsCleanedLikeEveryOtherWord() {
        // Diacritics, the tatweel and the hamza forms go, exactly as they go in a word he selects.
        assertEquals("كتاب", Dictionaries.oneWord("كِتَاب"))
        assertEquals("كتاب", Dictionaries.oneWord("كتاب"))
        assertEquals("امتحان", Dictionaries.oneWord("إمتحان"))
        assertEquals("", Dictionaries.oneWord("   "))
    }
}
