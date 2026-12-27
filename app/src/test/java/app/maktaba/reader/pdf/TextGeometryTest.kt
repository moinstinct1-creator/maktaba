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
        assertEquals(0f, placed[0], 0.0001f)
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

    private fun assertArrayEquals(a: FloatArray, b: FloatArray) {
        assertEquals(a.size, b.size)
        for (i in a.indices) assertEquals(a[i], b[i], 0.0001f)
    }
}
