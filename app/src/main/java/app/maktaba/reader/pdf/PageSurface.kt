package app.maktaba.reader.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

/**
 * Everything the page of a document is drawn from, gathered into one value so the page can be left
 * alone when nothing about it has changed.
 *
 * This is what makes a change of pen or of tool cheap: the tool lives in the bar, and the bar
 * changing does not touch any of these, so the surface is skipped instead of being rebuilt and
 * redrawn from the first stroke.
 */
/** The marks of one page, wrapped so a page in the column can be skipped when they do not change. */
@Immutable
data class Marks(val layers: List<InkLayer>)

@Immutable
data class PageSurfaceState(
    val bitmap: Bitmap?,
    val filter: ColorFilter?,
    val zoom: Float,
    val panX: Float,
    val panY: Float,
    val fittedX: Float,
    val fittedY: Float,
    val layers: List<InkLayer>,
    val live: InkStroke?,
    val marquee: FloatArray?,
    val selection: FloatArray?,
    val laser: List<Pair<Long, InkStroke>>,
    val laserNow: Long,
    val openText: Long?,
)

/**
 * The page and his marks as one surface: they are brought closer, moved and turned together, so a
 * mark can never drift away from the line it was drawn on.
 */
@Composable
fun PageSurface(state: PageSurfaceState, onText: (Long, String) -> Unit) {
    val shown = state.bitmap ?: return
    if (state.fittedX <= 0f) return
    val density = LocalDensity.current
    Box(
        Modifier
            .size(
                with(density) { state.fittedX.toDp() },
                with(density) { state.fittedY.toDp() },
            )
            .graphicsLayer(
                scaleX = state.zoom,
                scaleY = state.zoom,
                translationX = state.panX,
                translationY = state.panY,
                transformOrigin = TransformOrigin(0.5f, 0.5f),
            ),
    ) {
        Image(
            bitmap = shown.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = state.filter,
            modifier = Modifier.fillMaxSize(),
        )
        Canvas(Modifier.fillMaxSize()) {
            state.layers.forEach { layer ->
                if (layer.visible) {
                    layer.strokes.forEach { drawInkStroke(it, size.width, size.height) }
                }
            }
            state.live?.let { drawInkStroke(it, size.width, size.height) }
            state.marquee?.let { box ->
                val x0 = box[0] * size.width
                val y0 = box[1] * size.height
                val x1 = box[2] * size.width
                val y1 = box[3] * size.height
                drawRect(
                    color = Color(0x33C0633C),
                    topLeft = Offset(x0, y0),
                    size = androidx.compose.ui.geometry.Size(x1 - x0, y1 - y0),
                )
                drawRect(
                    color = Color(0xFFC0633C),
                    topLeft = Offset(x0, y0),
                    size = androidx.compose.ui.geometry.Size(x1 - x0, y1 - y0),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f),
                )
            }
            state.selection?.let { box ->
                val x0 = box[0] * size.width
                val y0 = box[1] * size.height
                val x1 = box[2] * size.width
                val y1 = box[3] * size.height
                drawRect(
                    color = Color(0xFFC0633C),
                    topLeft = Offset(x0, y0),
                    size = androidx.compose.ui.geometry.Size(x1 - x0, y1 - y0),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f),
                )
            }
            val now = state.laserNow
            state.laser.forEach { (at, stroke) ->
                val life = 1f - (now - at) / 1400f
                if (life > 0f) {
                    val faded = (stroke.colour and 0x00FFFFFF) or
                        ((life.coerceIn(0f, 1f) * 255).toInt() shl 24)
                    drawInkStroke(stroke.copy(colour = faded), size.width, size.height)
                }
            }
        }
        state.layers.forEach { layer ->
            if (layer.visible) {
                layer.texts.forEach { box ->
                    TextOnPage(
                        box = box,
                        pageWidth = state.fittedX,
                        pageHeight = state.fittedY,
                        open = box.id == state.openText,
                        onText = { typed -> onText(box.id, typed) },
                    )
                }
            }
        }
    }
}

/** Words he typed on the page: a box where he put it, in the size, colour and slant he chose. */
@Composable
internal fun TextOnPage(
    box: InkText,
    pageWidth: Float,
    pageHeight: Float,
    open: Boolean,
    onText: (String) -> Unit,
) {
    if (pageWidth <= 0f || pageHeight <= 0f) return
    val density = LocalDensity.current
    val style = TextStyle(
        color = Color(box.colour),
        fontSize = with(density) { (box.size * pageHeight).toSp() },
        fontWeight = if (box.bold) FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (box.italic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = if (box.underline) TextDecoration.Underline else null,
        textAlign = when (box.align) {
            1 -> TextAlign.Center
            2 -> TextAlign.End
            else -> TextAlign.Start
        },
    )
    val x = with(density) { (box.x * pageWidth).toDp() }
    val y = with(density) { (box.y * pageHeight).toDp() }
    val wide = with(density) { (pageWidth * 0.86f).toDp() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(open) {
        if (open) runCatching { focus.requestFocus() }
    }
    if (open) {
        BasicTextField(
            value = box.text,
            onValueChange = onText,
            textStyle = style,
            cursorBrush = SolidColor(Color(box.colour)),
            modifier = Modifier
                .offset(x = x, y = y)
                .width(wide)
                .focusRequester(focus),
        )
    } else if (box.text.isNotEmpty()) {
        Text(box.text, style = style, modifier = Modifier.offset(x = x, y = y).width(wide))
    }
}
