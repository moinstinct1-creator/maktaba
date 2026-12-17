package app.maktaba.reader.pdf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The layer a note is drawn on has to take the drag before the page does. The page in «تمرير» is a
 * list that scrolls under the finger, and this is the case that was broken: the hint appeared, the
 * finger moved, and the column took the gesture and the note was never drawn.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteDragLayerTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun aDragOverAScrollingPageReachesTheArmedLayerAndThePageStaysStill() {
        var drawn: FloatArray? = null
        var drawnOn = -1
        var scrolled = -1

        rule.setContent {
            val scroll = rememberScrollState()
            scrolled = scroll.value
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Box(Modifier.fillMaxWidth().height(3000.dp))
                }
                NoteDragLayer(
                    armed = true,
                    least = 0.005f,
                    pageAt = { at ->
                        noteSpotAt(listOf(0 to Rect(0f, 0f, 1000f, 3000f)), at)
                    },
                    onStart = { spot -> drawnOn = spot.page },
                    onBox = {},
                    onDrawn = { _, box -> drawn = box },
                    onTooSmall = {},
                    onNowhere = {},
                    modifier = Modifier.testTag("note-layer"),
                )
            }
        }

        rule.onNodeWithTag("note-layer").performTouchInput {
            swipe(start = Offset(100f, 100f), end = Offset(400f, 500f), durationMillis = 300)
        }
        rule.waitForIdle()

        assertNotNull("the armed layer must receive the drag the page's scroll would have taken", drawn)
        assertEquals(0, drawnOn)
        assertEquals("the column must not scroll while a note is being drawn", 0, scrolled)
    }
}
