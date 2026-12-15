package app.maktaba.reader.pdf

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.height
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The rule the column's ink layer stands on, measured by Compose itself with no page and no
 * renderer: an item of the column is measured with an unbounded height, so a child that asks for
 * the whole of it gets nothing, while a child that takes the paper's own size gets the paper's.
 *
 * This is the shape ScrolledPage is built in (a sheet sized by its picture, and the marks laid
 * beside it), not ScrolledPage itself: that composable is private to its file, so a test cannot
 * stand it up without changing the shipping source, which this check does not do.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class ScrollOverlayLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    private fun pageInAColumn(takeThePapersSize: Boolean) {
        compose.setContent {
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Box(Modifier.fillMaxWidth()) {
                        Box(Modifier.fillMaxWidth().aspectRatio(0.75f).testTag("paper"))
                        if (takeThePapersSize) {
                            Canvas(Modifier.matchParentSize().testTag("ink")) {}
                        } else {
                            Canvas(Modifier.fillMaxSize().testTag("ink")) {}
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun anInkLayerThatAsksForTheWholeItemGetsNoHeight() {
        pageInAColumn(takeThePapersSize = false)
        val paper = compose.onNodeWithTag("paper").getUnclippedBoundsInRoot().height
        val ink = compose.onNodeWithTag("ink").getUnclippedBoundsInRoot().height
        assertTrue("the paper has a height of its own", paper.value > 1f)
        assertEquals("the ink layer was given no height at all", 0f, ink.value, 0.01f)
    }

    @Test
    fun anInkLayerThatTakesThePapersSizeIsAsTallAsThePaper() {
        pageInAColumn(takeThePapersSize = true)
        val paper = compose.onNodeWithTag("paper").getUnclippedBoundsInRoot().height
        val ink = compose.onNodeWithTag("ink").getUnclippedBoundsInRoot().height
        assertTrue("the paper has a height of its own", paper.value > 1f)
        assertEquals(paper.value, ink.value, 0.5f)
    }
}
