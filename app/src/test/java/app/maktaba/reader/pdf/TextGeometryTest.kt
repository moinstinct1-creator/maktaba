package app.maktaba.reader.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The arithmetic of the box of words, checked away from the screen. */
class TextGeometryTest {

    private fun box(text: String, x: Float = 0.1f, y: Float = 0.1f) = InkText(
        id = 1L,
        x = x,
        y = y,
        text = text,
        size = 0.03f,
        colour = 0xFF000000.toInt(),
    )

    @Test
    fun aBoxIsKeptInsideTheSheetWhenItIsPlacedAtTheRightEdge() {
        val placed = TextGeometry.placement(0.95f, 0.5f)
        assertTrue("the box must not run off the right edge", placed[0] + placed[2] <= 1.0001f)
        // The clamp keeps as much of the tap as the sheet allows, so the box opens at 1 - its own
        // width: the edge it is put at is the right edge, not the left one.
        assertEquals(1f - TextGeometry.OPEN_WIDE, placed[0], 0.0001f)
    }

    @Test
    fun aBoxPlacedAtTheTopLeftStaysThere() {
        val placed = TextGeometry.placement(0f, 0f)
        assertEquals(0f, placed[0], 0.0001f)
        assertEquals(0f, placed[1], 0.0001f)
    }

    @Test
    fun aBoxPlacedBelowTheSheetIsPulledUp() {
        val placed = TextGeometry.placement(0.2f, 1.4f)
        assertTrue(placed[1] + TextGeometry.MIN_HIGH <= 1.0001f)
    }

    @Test
    fun pullingTheBottomRightCornerGrowsTheBox() {
        val start = floatArrayOf(0.2f, 0.2f, 0.4f, 0.1f)
        val after = TextGeometry.pulledCorner(1f, 1f, start, 0.1f, 0.05f)
        assertEquals(0.2f, after[0], 0.0001f)
        assertEquals(0.2f, after[1], 0.0001f)
        assertEquals(0.5f, after[2], 0.0001f)
        assertEquals(0.15f, after[3], 0.0001f)
    }

    @Test
    fun pullingTheTopLeftCornerMovesTheEdgeAndKeepsTheOther() {
        val start = floatArrayOf(0.2f, 0.2f, 0.4f, 0.2f)
        val after = TextGeometry.pulledCorner(-1f, -1f, start, -0.1f, -0.05f)
        assertEquals(0.1f, after[0], 0.0001f)
        assertEquals(0.15f, after[1], 0.0001f)
        assertEquals(0.5f, after[2], 0.0001f)
        assertEquals(0.25f, after[3], 0.0001f)
    }

    @Test
    fun aCornerNeverShrinksTheBoxPastItsFloor() {
        val start = floatArrayOf(0.2f, 0.2f, 0.3f, 0.2f)
        val after = TextGeometry.pulledCorner(1f, 1f, start, -0.9f, -0.9f)
        assertTrue(after[2] >= TextGeometry.MIN_WIDE - 0.0001f)
        assertTrue(after[3] >= TextGeometry.MIN_HIGH - 0.0001f)
    }

    @Test
    fun aCornerNeverCarriesTheBoxOffTheSheet() {
        val start = floatArrayOf(0.5f, 0.5f, 0.3f, 0.2f)
        val after = TextGeometry.pulledCorner(1f, 1f, start, 2f, 2f)
        assertTrue(after[0] + after[2] <= 1.0001f)
        assertTrue(after[1] + after[3] <= 1.0001f)
    }

    @Test
    fun theSamePullFromTheSameStartGivesTheSameBox() {
        val start = floatArrayOf(0.3f, 0.3f, 0.4f, 0.2f)
        val once = TextGeometry.pulledCorner(1f, 1f, start, 0.05f, 0.02f)
        val twice = TextGeometry.pulledCorner(1f, 1f, start, 0.05f, 0.02f)
        assertArrayEquals(once, twice)
    }

    @Test
    fun aBoxWithNoWordsIsDroppedAndOneWithWordsIsKept() {
        val empty = InkLayer("a", "الطبقة الأولى", texts = listOf(box(""), box("   ")))
        val full = InkLayer("b", "الثانية", texts = listOf(box("كلام")))
        val cleaned = TextGeometry.withoutEmpty(listOf(empty, full))
        assertEquals(0, cleaned[0].texts.size)
        assertEquals(1, cleaned[1].texts.size)
        assertTrue(TextGeometry.hasEmpty(listOf(empty)))
        assertFalse(TextGeometry.hasEmpty(listOf(full)))
    }

    @Test
    fun theSpanOfTheWordsIsTheUnionOfTheirLines() {
        // Three lines of an Arabic paragraph, right to left: the span reaches the longest and no
        // further, whatever the alignment put where.
        val span = TextGeometry.wordsSpan(
            lefts = floatArrayOf(0.66f, 0.4f, 0.26f),
            rights = floatArrayOf(0.86f, 0.7f, 0.56f),
        )
        assertEquals(0.26f, span[0], 0.0001f)
        assertEquals(0.86f, span[1], 0.0001f)
    }

    @Test
    fun aShortLineDoesNotWidenTheWords() {
        val span = TextGeometry.wordsSpan(lefts = floatArrayOf(0.66f), rights = floatArrayOf(0.86f))
        assertEquals(0.2f, span[1] - span[0], 0.0001f)
    }

    @Test
    fun aLineWrittenLeftToRightSpansFromTheLeft() {
        val span = TextGeometry.wordsSpan(lefts = floatArrayOf(0f), rights = floatArrayOf(0.2f))
        assertEquals(0f, span[0], 0.0001f)
        assertEquals(0.2f, span[1], 0.0001f)
    }

    @Test
    fun theRectOfTheWordsFollowsTheBoxWhenItMoves() {
        val held = box("كلام")
        val words = floatArrayOf(0.665f, 0.003f, 0.2f, 0.05f)
        val at = TextGeometry.wordsRect(held, words)
        assertEquals(0.765f, at[0], 0.0001f)
        assertEquals(0.103f, at[1], 0.0001f)
        assertEquals(0.965f, at[2], 0.0001f)
        assertEquals(0.153f, at[3], 0.0001f)
        // The same words on a box he has moved: the rectangle goes with it, so a tap after the move
        // lands on the words and not on where they used to be.
        val moved = TextGeometry.wordsRect(held.copy(x = 0f, y = 0.4f), words)
        assertEquals(0.665f, moved[0], 0.0001f)
        assertEquals(0.403f, moved[1], 0.0001f)
        assertEquals(0.865f, moved[2], 0.0001f)
        assertEquals(0.453f, moved[3], 0.0001f)
    }

    @Test
    fun aTapOnTheEmptyPartOfAWideBoxIsNotATapOnTheWords() {
        val held = box("كلام")
        val words = floatArrayOf(0.665f, 0.003f, 0.2f, 0.05f)
        // The words stand at the right of a wide frame, so the left of the frame is the page.
        assertFalse(TextGeometry.wordsHold(held, words, 0.2f, 0.12f))
        assertTrue(TextGeometry.wordsHold(held, words, 0.9f, 0.12f))
    }

    @Test
    fun aBoxThePageHasNotLaidOutYetFallsBackToItsFrame() {
        val held = box("كلام")
        assertTrue(TextGeometry.wordsHold(held, null, 0.12f, 0.12f))
        assertFalse(TextGeometry.wordsHold(held, null, 0.99f, 0.12f))
    }

    @Test
    fun theDirectionHeSetWinsOverTheLettersThemselves() {
        assertTrue(TextGeometry.writesRightToLeft(box("كلام")))
        assertFalse(TextGeometry.writesRightToLeft(box("كلام").copy(direction = 1)))
        assertFalse(TextGeometry.writesRightToLeft(box("words")))
    }

    @Test
    fun aLineOfWordsIsOneBandThatHoldsThemAll() {
        val words = listOf(
            floatArrayOf(0.10f, 0.10f, 0.20f, 0.14f),
            floatArrayOf(0.22f, 0.10f, 0.34f, 0.14f),
            floatArrayOf(0.36f, 0.10f, 0.48f, 0.14f),
        )
        val bands = TextGeometry.lineBands(words)
        assertEquals(1, bands.size)
        // The band runs from the first word to the last, and is lifted above the letters and
        // dropped below them, because the dots of the Arabic letters sit outside their box.
        assertEquals(0.10f, bands[0][0], 0.0001f)
        assertEquals(0.48f, bands[0][2], 0.0001f)
        assertTrue("the band must sit above the words", bands[0][1] < 0.10f)
        assertTrue("the band must drop below the words", bands[0][3] > 0.14f)
    }

    @Test
    fun twoColumnsAreTwoBandsAndNeverOneAcrossBoth() {
        val words = listOf(
            floatArrayOf(0.10f, 0.10f, 0.25f, 0.14f),
            floatArrayOf(0.60f, 0.10f, 0.75f, 0.14f),
        )
        val bands = TextGeometry.lineBands(words)
        assertEquals(2, bands.size)
        assertTrue("the first band stops at its own column", bands[0][2] <= 0.26f)
        assertTrue("the second band starts at its own column", bands[1][0] >= 0.59f)
    }

    @Test
    fun aMarkWithNoStrengthOfItsOwnTakesTheReaderSetting() {
        // 87 is the wash the pages have had all along; a mark he set himself keeps its own number.
        assertEquals(87f / 255f, TextGeometry.washOf(0, 87), 0.0001f)
        assertEquals(140f / 255f, TextGeometry.washOf(140, 87), 0.0001f)
    }

    @Test
    fun aQuoteIsReadTheWayThePageWouldReadIt() {
        // A mark keeps only its words: no box and no direction of its own, so the letters say it.
        assertTrue(TextGeometry.writesRightToLeft("كلام عربي"))
        assertFalse(TextGeometry.writesRightToLeft("a sentence in Latin"))
        // Nothing with a direction in it: the app writes Arabic, so the mark stands at the left.
        assertTrue(TextGeometry.writesRightToLeft("1234"))
    }

    @Test
    fun theNoteTagStandsAtTheEndOfTheLineAndNotOnIt() {
        // An Arabic line from 0.1 to 0.9 of the page: the writing finishes at its left, so the tag
        // stands to the left of the words and never covers them.
        val arabic = floatArrayOf(0.1f, 0.20f, 0.9f, 0.24f)
        val tag = TextGeometry.noteMarker(arabic, rightToLeft = true)
        assertTrue("the tag must sit left of the words", tag[0] + tag[2] <= 0.1f + 0.0001f)
        // The same line read the other way: the tag stands to the right of it.
        val latin = TextGeometry.noteMarker(arabic, rightToLeft = false)
        assertTrue("the tag must sit right of the words", latin[0] >= 0.9f - 0.0001f)
        // It is centred on the line it belongs to, so it reads as part of it.
        assertEquals(0.22f, tag[1] + tag[3] / 2f, 0.0001f)
        assertEquals(0.22f, latin[1] + latin[3] / 2f, 0.0001f)
    }

    @Test
    fun aNoteTagOnAPassageAtTheMarginStandsOffTheWords() {
        // A passage that runs to the edge of the sheet has no room on its own side: the tag takes
        // the other side of the words rather than covering them.
        val toTheLeft = floatArrayOf(0f, 0.20f, 0.5f, 0.24f)
        val arabic = TextGeometry.noteMarker(toTheLeft, rightToLeft = true)
        assertTrue("the tag must stand off the words", arabic[0] >= 0.5f - 0.0001f)
        val toTheRight = floatArrayOf(0.5f, 0.20f, 1f, 0.24f)
        val latin = TextGeometry.noteMarker(toTheRight, rightToLeft = false)
        assertTrue("the tag must stand off the words", latin[0] + latin[2] <= 0.5f + 0.0001f)
    }

    @Test
    fun aNoteTagNeverLeavesTheSheet() {
        // A passage that reaches the margin: the tag is held inside the paper, not drawn off it.
        val flush = floatArrayOf(0f, 0.5f, 1f, 0.55f)
        for (rightToLeft in listOf(true, false)) {
            val tag = TextGeometry.noteMarker(flush, rightToLeft)
            assertTrue(tag[0] >= 0f)
            assertTrue(tag[0] + tag[2] <= 1.0001f)
            assertTrue(tag[1] >= 0f)
            assertTrue(tag[1] + tag[3] <= 1.0001f)
        }
    }

    private fun assertArrayEquals(a: FloatArray, b: FloatArray) {
        assertEquals(a.size, b.size)
        for (i in a.indices) assertEquals(a[i], b[i], 0.0001f)
    }
}
