package app.maktaba.reader.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The magnifier of his picture, while a selection is being drawn: a strip under the page that shows
 * what lies under his finger, enlarged, with the arrows that walk the selection a step either way
 * and the arrow that lets it go. Without it a selection over fine print is a guess.
 */
@Composable
fun SelectionMagnifier(
    bitmap: Bitmap?,
    filter: ColorFilter?,
    layers: List<InkLayer>,
    fittedX: Float,
    fittedY: Float,
    /** Where his finger is on the page, as a share of its width and height. */
    at: InkPoint?,
    /** The paper under his bands, so the strip shows them the way the page does. */
    under: BandUnder? = null,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReturn: () -> Unit,
) {
    Surface(
        color = EditCard,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // His picture's order, read in Arabic: the return arrow first, then the two steps,
                // and the handle that says the strip can be moved at the other end.
                Step("↩", "إرجاع", onReturn)
                Step("›", "تقدُّم", onForward)
                Step("‹", "رجوع", onBack)
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.Filled.DragHandle,
                    contentDescription = null,
                    tint = CardSoft,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(4.dp))
            }
            if (bitmap != null && fittedX > 0f && fittedY > 0f) {
                val density = LocalDensity.current
                // How much larger than the page on screen the strip draws it.
                val mag = 2.4f
                val pageW = fittedX * mag
                val pageH = fittedY * mag
                val centre = at ?: InkPoint(0.5f, 0.5f)
                val picture = remember(bitmap) { bitmap.asImageBitmap() }
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .padding(horizontal = 6.dp)
                        .clipToBounds()
                        .background(Color.White, RoundedCornerShape(10.dp)),
                ) {
                    val stripW = with(density) { maxWidth.toPx() }
                    val stripH = with(density) { maxHeight.toPx() }
                    val offX = stripW / 2f - centre.x * pageW
                    val offY = stripH / 2f - centre.y * pageH
                    Box(
                        Modifier
                            .size(
                                with(density) { pageW.toDp() },
                                with(density) { pageH.toDp() },
                            )
                            .offset(
                                x = with(density) { offX.toDp() },
                                y = with(density) { offY.toDp() },
                            ),
                    ) {
                        Image(
                            bitmap = picture,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            colorFilter = filter,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Canvas(Modifier.fillMaxSize()) {
                            layers.forEach { layer ->
                                if (layer.visible) {
                                    layer.strokes.forEach { drawInkStroke(it, size.width, size.height, under) }
                                }
                            }
                        }
                    }
                    // The point under his finger, marked so he can see exactly where he is.
                    Box(
                        Modifier
                            .align(Alignment.Center)
                            .size(width = 1.5.dp, height = 26.dp)
                            .background(Color(0xFF2E6BFF)),
                    )
                }
            }
        }
    }
}

/** One arrow of the strip. */
@Composable
private fun Step(glyph: String, name: String, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, fontSize = 20.sp, color = CardInk)
    }
}
