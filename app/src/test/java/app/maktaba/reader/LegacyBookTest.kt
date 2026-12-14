package app.maktaba.reader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.maktaba.reader.data.OcrText
import app.maktaba.reader.ocr.OcrExport
import app.maktaba.reader.pdf.InkStore
import app.maktaba.reader.pdf.InkText
import app.maktaba.reader.pdf.holds
import app.maktaba.reader.pdf.rect
import app.maktaba.reader.ui.HIGHLIGHT_ALPHA_DEFAULT
import app.maktaba.reader.ui.HIGHLIGHT_ALPHA_MAX
import app.maktaba.reader.ui.HIGHLIGHT_ALPHA_MIN
import app.maktaba.reader.ui.ReaderPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * What he already has on disk, read and written again by the app's own code, with no phone: the
 * marks of an old PDF (text boxes, strokes, a hidden layer), the box a tap lands on, the wash a
 * highlight is drawn with, and a page's text exported to a file.
 *
 * The book it works on is a copy of a legacy one written for this test and thrown away with it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LegacyBookTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val fixture = File("src/test/fixtures/legacy-book.json")
    private val bookId = "legacy-book"

    /** The legacy file put where the app keeps its ink, as the old build left it. */
    private fun seedLegacyInk() {
        val dir = File(context.filesDir, "ink").apply { mkdirs() }
        assertTrue("the fixture is in the tree", fixture.isFile)
        fixture.copyTo(File(dir, "$bookId.json"), overwrite = true)
    }

    @Test
    fun anOldBookIsReadWithItsArabicItsLayersAndItsStrokesWhole() {
        seedLegacyInk()
        val pages = InkStore(context).load(bookId)
        assertEquals("one page", 1, pages.size)
        val layers = pages.getValue(0)
        assertEquals("two layers", 2, layers.size)

        val ink = layers[0]
        assertEquals("layer-ink", ink.id)
        assertEquals("الطبقة ١", ink.name)
        assertTrue("the first layer shows", ink.visible)
        assertEquals("two strokes", 2, ink.strokes.size)

        val pen = ink.strokes[0]
        assertEquals(1700000000001L, pen.id)
        assertEquals("Fountain", pen.nib.name)
        assertEquals(-16777216, pen.colour)
        assertEquals(0.004f, pen.width, 0.0001f)
        assertFalse("a pen stroke is not a highlight", pen.highlighter)
        assertEquals(0.34f, pen.alpha, 0.0001f)
        assertEquals("five points", 5, pen.points.size)
        assertEquals(0.2f, pen.points[0].x, 0.0001f)
        assertEquals(0.308f, pen.points[4].y, 0.0001f)

        val band = ink.strokes[1]
        assertTrue("the second stroke is a highlight", band.highlighter)
        assertEquals(-360334, band.colour)

        assertEquals("one text box", 1, ink.texts.size)
        val words = ink.texts[0]
        assertEquals(1700000000003L, words.id)
        assertEquals("نصّ قديم يجب أن يبقى قابلًا للتعديل", words.text)
        assertEquals(0.22f, words.x, 0.0001f)
        assertEquals(0.55f, words.y, 0.0001f)
        assertEquals(0.026f, words.size, 0.0001f)
        assertEquals(0.86f, words.wide, 0.0001f)
        assertEquals(0.06f, words.high, 0.0001f)

        val hidden = layers[1]
        assertEquals("layer-hidden", hidden.id)
        assertFalse("the second layer stays hidden", hidden.visible)
        assertEquals("its stroke is still there", 1, hidden.strokes.size)
        assertEquals(-65536, hidden.strokes[0].colour)
    }

    @Test
    fun anOldBookWrittenAgainReadsBackTheSame() {
        seedLegacyInk()
        val store = InkStore(context)
        val before = store.load(bookId)
        store.save(bookId, before)
        val after = store.load(bookId)

        assertEquals("the same pages", before.keys, after.keys)
        val was = before.getValue(0)
        val now = after.getValue(0)
        assertEquals("the same layers", was.size, now.size)
        for (i in was.indices) {
            assertEquals("layer ${i}'s name", was[i].name, now[i].name)
            assertEquals("layer ${i}'s visibility", was[i].visible, now[i].visible)
            assertEquals("layer ${i}'s strokes", was[i].strokes.size, now[i].strokes.size)
            assertEquals("layer ${i}'s boxes", was[i].texts.size, now[i].texts.size)
            for (j in was[i].strokes.indices) {
                assertEquals(was[i].strokes[j].points.size, now[i].strokes[j].points.size)
                assertEquals(was[i].strokes[j].colour, now[i].strokes[j].colour)
                assertEquals(was[i].strokes[j].highlighter, now[i].strokes[j].highlighter)
            }
            for (j in was[i].texts.indices) {
                assertEquals("the words come back as written", was[i].texts[j].text, now[i].texts[j].text)
                assertEquals(was[i].texts[j].x, now[i].texts[j].x, 0.0001f)
                assertEquals(was[i].texts[j].wide, now[i].texts[j].wide, 0.0001f)
            }
        }
        // and the file itself still holds the Arabic as Arabic
        val raw = File(File(context.filesDir, "ink"), "$bookId.json").readText()
        assertTrue("the Arabic is in the file", raw.contains("نصّ قديم يجب أن يبقى قابلًا للتعديل"))
    }

    @Test
    fun anOldBoxIsTouchedWhereItsWordsAre() {
        seedLegacyInk()
        val box = InkStore(context).load(bookId).getValue(0)[0].texts[0]
        val r = box.rect()
        assertEquals("its left", 0.22f, r[0], 0.0001f)
        assertEquals("its top", 0.55f, r[1], 0.0001f)
        assertEquals("its right", 0.22f + 0.86f, r[2], 0.0001f)
        assertEquals("its bottom", 0.55f + 0.06f, r[3], 0.0001f)
        assertTrue("a touch on the words lands on them", box.holds(0.5f, 0.58f))
        assertFalse("a touch below them is the page's", box.holds(0.5f, 0.8f))
        assertFalse("a touch far to the side is the page's", box.holds(0.05f, 0.58f))
    }

    @Test
    fun aBoxWithNoHeightIsAsTallAsItsLines() {
        val one = InkText(1L, 0.1f, 0.1f, "سطر", 0.02f, -16777216)
        val two = one.copy(text = "سطر\nسطر آخر")
        val a = one.rect()
        val b = two.rect()
        assertEquals("a line's height", 0.02f * 1.35f * 1 + 0.02f * 0.5f, a[3] - a[1], 0.0001f)
        assertTrue("two lines are taller", (b[3] - b[1]) > (a[3] - a[1]))
        assertTrue("the words of the second line are in it", two.holds(0.5f, b[1] + (b[3] - b[1]) * 0.8f))
    }

    @Test
    fun theWashStartsAsThePagesHadItAndStaysBetweenItsEnds() {
        val prefs = ReaderPrefs(context)
        assertEquals("the wash he starts with", HIGHLIGHT_ALPHA_DEFAULT, prefs.highlightAlpha)
        assertEquals("what the pages had until now", 87, HIGHLIGHT_ALPHA_DEFAULT)

        prefs.chooseHighlightAlpha(1000)
        assertEquals("no stronger than the end", HIGHLIGHT_ALPHA_MAX, prefs.highlightAlpha)
        prefs.chooseHighlightAlpha(0)
        assertEquals("no fainter than the start", HIGHLIGHT_ALPHA_MIN, prefs.highlightAlpha)

        prefs.chooseHighlightAlpha(120)
        assertEquals("kept for the next time", 120, ReaderPrefs(context).highlightAlpha)
    }

    @Test
    @Config(sdk = [28])
    fun aPageIsExportedToAFileWithItsArabicWhole() {
        // a page as the recogniser gives it: two lines of Arabic, the second mixed with a number
        val words = listOf(
            OcrText.Word("العربية", 0.80f, 0.10f, 0.95f, 0.14f),
            OcrText.Word("لغة", 0.60f, 0.10f, 0.78f, 0.14f),
            OcrText.Word("قديمة", 0.40f, 0.10f, 0.58f, 0.14f),
            OcrText.Word("٢٠٢٦", 0.80f, 0.30f, 0.95f, 0.34f),
            OcrText.Word("سطر", 0.55f, 0.30f, 0.78f, 0.34f),
        )
        val uri = OcrExport.exportPage(context, "كتاب قديم", 0, words).getOrThrow()
        val file = File(requireNotNull(uri.path))
        assertTrue("a file was written", file.isFile)
        val written = file.readText(Charsets.UTF_8)
        assertEquals("what the page says, whole", OcrExport.pageText(words), written)
        assertTrue("the first line reads right to left", written.lines()[0].startsWith("العربية"))
        assertTrue("the number is kept", written.contains("٢٠٢٦"))
        assertTrue("the name is the book and the page: " + file.name, file.name == "كتاب قديم — الصفحة 1.txt")
    }
}
