package app.maktaba.reader.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page's size between the two strips, checked away from the screen. */
class PageFitTest {

    @Test
    fun thePageTakesTheRoomTheTwoStripsLeave() {
        // A page half as wide as it is tall, on a screen 1080 by 2000, with a title bar of 150 and a
        // strip of 120: the room is 1730, and the page is as tall as the room, not as the screen.
        val fitted = PageFit.fitted(
            pageAspect = 0.5f,
            viewWidth = 1080,
            viewHeight = 2000,
            chromeTop = 150f,
            chromeBottom = 120f,
        )
        assertEquals(1730f, fitted[1], 0.001f)
        assertEquals(865f, fitted[0], 0.001f)
    }

    @Test
    fun aWidePageStopsAtTheWidthOfTheScreen() {
        // A page wider than it is tall: the room is more than it can use, so the screen's own width
        // is what stops it, and it keeps the document's proportions.
        val fitted = PageFit.fitted(
            pageAspect = 2f,
            viewWidth = 1080,
            viewHeight = 2000,
            chromeTop = 150f,
            chromeBottom = 120f,
        )
        assertEquals(1080f * PageFit.WIDEST_SHARE, fitted[0], 0.001f)
        assertEquals(1080f * PageFit.WIDEST_SHARE / 2f, fitted[1], 0.001f)
        assertTrue("the page must not run past the screen", fitted[0] <= 1080f)
    }

    @Test
    fun thePageNeverShrinksPastItsFloor() {
        // Two strips that leave 200 of a 2000-tall screen: the page keeps 45% of the height rather
        // than disappearing under them.
        val fitted = PageFit.fitted(
            pageAspect = 0.5f,
            viewWidth = 1080,
            viewHeight = 2000,
            chromeTop = 900f,
            chromeBottom = 900f,
        )
        assertEquals(2000f * PageFit.FLOOR_SHARE, fitted[1], 0.001f)
    }

    @Test
    fun theFloorIsAShareOfTheRoomTheKeyboardLeft() {
        // 2400-tall screen with the keyboard taking 1000 of it, a title bar of 150 and a strip of 300:
        // the room left is 950, and the page is fitted to it.
        val typing = PageFit.fitted(
            pageAspect = 0.5f,
            viewWidth = 1080,
            viewHeight = 1400,
            chromeTop = 150f,
            chromeBottom = 300f,
        )
        assertEquals(950f, typing[1], 0.001f)
        // Fitted to the whole screen instead, with the strip counted from where the keyboard has
        // pushed its top edge (1300 of the 2400), the same page would have collapsed to the floor:
        // 1080 tall, and the whole sheet re-fitted and re-centred while he types.
        val pushed = PageFit.fitted(
            pageAspect = 0.5f,
            viewWidth = 1080,
            viewHeight = 2400,
            chromeTop = 150f,
            chromeBottom = 1300f,
        )
        assertEquals(2400f * PageFit.FLOOR_SHARE, pushed[1], 0.001f)
        assertTrue("the page must not be fitted to the strip's pushed edge", typing[1] < pushed[1])
    }

    @Test
    fun aPageWithNoProportionsOrNoScreenHasNoSize() {
        assertEquals(0f, PageFit.fitted(0f, 1080, 2000, 0f, 0f)[0], 0.001f)
        assertEquals(0f, PageFit.fitted(0.5f, 0, 2000, 0f, 0f)[0], 0.001f)
        assertEquals(0f, PageFit.fitted(0.5f, 1080, 0, 0f, 0f)[0], 0.001f)
    }
}
