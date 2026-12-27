package app.maktaba.reader.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * «شدة التظليل» kept with the mark itself: the number rides in the mark's own place record, so it
 * needs no column in the notes table, and a mark written before it existed must keep reading the
 * reader's setting instead of changing colour when the app is updated.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MarkIntensityTest {

    @Test
    fun aMarkWrittenBeforeThisExistedFollowsTheReaderSetting() {
        assertEquals(0, MarkIntensity.of("""{"page":3,"boxes":[]}"""))
    }

    @Test
    fun aBookLocatorWithNoNumberFollowsTheReaderSettingToo() {
        assertEquals(0, MarkIntensity.of("""{"href":"ch1","locations":{"progression":0.2}}"""))
    }

    @Test
    fun theStrengthRidesWithTheMarkAndComesBackWithIt() {
        val boxes = listOf(floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f))
        val place = PdfMarks.cfiOf(3, boxes, 120)
        assertEquals(120, MarkIntensity.of(place))
        // Nothing else in the record moved: the page and the boxes are read back as they were.
        assertEquals(3, PdfMarks.pageOf(place))
        val box = PdfMarks.boxesOf(place).single()
        assertEquals(0.1f, box[0], 0.0001f)
        assertEquals(0.4f, box[3], 0.0001f)
    }

    @Test
    fun aMarkWithNoStrengthCarriesNoNumberAtAll() {
        val place = PdfMarks.cfiOf(1, emptyList(), 0)
        assertFalse(JSONObject(place).has("alpha"))
    }

    @Test
    fun changingTheColourOfAMarkKeepsItsOwnStrength() {
        // putMark rebuilds the place record from the page and the boxes; the number has to survive
        // that, or recolouring a highlight would quietly put it back on the reader's setting.
        val original = PdfMarks.cfiOf(2, emptyList(), 140)
        val rebuilt = PdfMarks.cfiOf(2, emptyList(), MarkIntensity.of(original))
        assertEquals(140, MarkIntensity.of(rebuilt))
    }

    @Test
    fun aBookIsHandedItsOwnLocatorAndNothingElse() {
        val locator = """{"href":"ch1","locations":{"progression":0.2}}"""
        val withStrength = MarkIntensity.with(locator, 150)
        assertEquals(150, MarkIntensity.of(withStrength))
        val back = JSONObject(MarkIntensity.without(withStrength))
        assertEquals("ch1", back.getString("href"))
        assertFalse(back.has("alpha"))
    }
}
