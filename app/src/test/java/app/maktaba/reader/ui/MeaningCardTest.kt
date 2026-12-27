package app.maktaba.reader.ui

import app.maktaba.reader.data.Dictionaries
import app.maktaba.reader.data.Dictionaries.Match
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * «معنى»'s card over a book: it stands for a meaning, for the entries that begin with the word, or
 * for the sentence that says why there is nothing — and for nothing else.
 */
class MeaningCardTest {

    private val meaning = Dictionaries.Meaning("كتاب", "كتاب", "الكتاب: مصدر كتب.", "lisan", Match.EXACT)
    private val hit = Dictionaries.Meaning("كتابة", "كتابة", "الكتابة: مصدر كتب.", "lisan", Match.EXACT)

    @Test
    fun theEntriesAloneOpenTheCard() {
        // The case that was wrong: no meaning of the word itself, but entries that begin with it.
        // The book said «لم يُعثر» while the page listed them.
        assertTrue(meaningCardOpen(null, listOf(hit, hit), null))
    }

    @Test
    fun aMeaningOpensIt() {
        assertTrue(meaningCardOpen(meaning, emptyList(), null))
    }

    @Test
    fun aSentenceOpensIt() {
        assertTrue(meaningCardOpen(null, emptyList(), "لم يُنزَّل قاموس بعد."))
    }

    @Test
    fun nothingOpensNothing() {
        assertFalse(meaningCardOpen(null, emptyList(), null))
    }
}
