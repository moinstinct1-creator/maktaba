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
    fun theWordsStandAtThePagesRightWhenTheBoxIsArabic() {
        // The page lays the words out at a fifth of the page, inside a frame that ends at 0.96.
        val rect = TextGeometry.wordsRect(box("كلام"), 0.2f, 0.05f, 0.005f, 0.003f)
        assertEquals(0.955f, rect[2], 0.0001f)
        assertEquals(0.755f, rect[0], 0.0001f)
        assertEquals(0.103f, rect[1], 0.0001f)
        assertEquals(0.153f, rect[3], 0.0001f)
    }

    @Test
    fun theWordsStandAtThePagesLeftWhenTheyAreWrittenLeftToRight() {
        val rect = TextGeometry.wordsRect(box("words").copy(direction = 1), 0.2f, 0.05f, 0.005f, 0.003f)
        assertEquals(0.105f, rect[0], 0.0001f)
        assertEquals(0.305f, rect[2], 0.0001f)
    }

    @Test
    fun centredWordsSitInTheMiddleOfTheirFrame() {
        val rect = TextGeometry.wordsRect(box("كلام").copy(align = 1), 0.2f, 0.05f, 0.005f, 0.003f)
        assertEquals(0.1f + (0.86f - 0.2f) / 2f, rect[0], 0.0001f)
    }

    @Test
    fun aTapOnTheEmptyPartOfAWideBoxIsNotATapOnTheWords() {
        val held = box("كلام")
        val rect = TextGeometry.wordsRect(held, 0.2f, 0.05f, 0.005f, 0.003f)
        // The words stand at the right of a wide frame, so the left of the frame is the page.
        assertFalse(TextGeometry.wordsHold(held, rect, 0.2f, 0.12f))
        assertTrue(TextGeometry.wordsHold(held, rect, 0.9f, 0.12f))
    }

    @Test
    fun aBoxThePageHasNotLaidOutYetFallsBackToItsFrame() {
        val held = box("كلام")
        assertTrue(TextGeometry.wordsHold(held, null, 0.12f, 0.12f))
        assertFalse(TextGeometry.wordsHold(held, null, 0.99f, 0.12f))
    }

    @Test
    fun theWordsNeverWidenTheBoxTheyStandIn() {
        val rect = TextGeometry.wordsRect(box("كلام"), 1.5f, 0.05f, 0.005f, 0.003f)
        assertTrue(rect[2] - rect[0] <= 0.86f - 2f * 0.005f + 0.0001f)
    }

    @Test
    fun theSideOfTheWordsFollowsTheAlignmentAndTheWriting() {
        assertEquals(2, TextGeometry.wordsSide(box("كلام")))
        assertEquals(0, TextGeometry.wordsSide(box("words")))
        assertEquals(1, TextGeometry.wordsSide(box("كلام").copy(align = 1)))
        assertEquals(0, TextGeometry.wordsSide(box("كلام").copy(align = 2)))
        assertEquals(2, TextGeometry.wordsSide(box("words").copy(align = 2)))
    }

    @Test
    fun theDirectionHeSetWinsOverTheLettersThemselves() {
        assertTrue(TextGeometry.writesRightToLeft(box("كلام")))
        assertFalse(TextGeometry.writesRightToLeft(box("كلام").copy(direction = 1)))
        assertFalse(TextGeometry.writesRightToLeft(box("words")))
    }

    private fun assertArrayEquals(a: FloatArray, b: FloatArray) {
        assertEquals(a.size, b.size)
        for (i in a.indices) assertEquals(a[i], b[i], 0.0001f)
    }
}
