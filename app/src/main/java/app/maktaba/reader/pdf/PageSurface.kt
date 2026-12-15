package app.maktaba.reader.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.Alignment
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import app.maktaba.reader.R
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
    /** The box a tap has taken hold of: framed, with its corners, and not open for writing. */
    val selectedText: Long? = null,
    /** The hairline round the sheet, so a page on its own has an edge and is not the ground itself. */
    val edge: Color = Color.Transparent,
    /**
     * The part of the page drawn sharp for the zoom he is at: a picture of that slice, and the slice
     * itself as fractions of the page. Drawn over the whole sheet, so the rest of the page stays
     * visible while he moves about it.
     */
    val closeUp: Bitmap? = null,
    val closeUpCrop: FloatArray? = null,
    /** The paper under his bands: what decides the blend and how strong a band may be drawn. */
    val band: BandUnder? = null,
)

/**
 * The page and his marks as one surface: they are brought closer, moved and turned together, so a
 * mark can never drift away from the line it was drawn on.
 */
@Composable
fun PageSurface(
    state: PageSurfaceState,
    onText: (Long, String) -> Unit,
    onBox: (Long, Float, Float, Float, Float) -> Unit,
    /** Whether the writing tool is in his hand: a box only answers a finger then. */
    textActive: Boolean = false,
    onSelectText: (Long) -> Unit = {},
    onOpenText: (Long) -> Unit = {},
    onMoveText: (Long, Float, Float) -> Unit = { _, _, _ -> },
    onGrabText: (Long) -> Unit = {},
    onDropText: () -> Unit = {},
    onMeasuredText: (Long, Float, Float) -> Unit = { _, _, _ -> },
    /** Where the page stands in its box: the reader puts it in the band between the two strips. */
    modifier: Modifier = Modifier,
) {
    val shown = state.bitmap ?: return
    if (state.fittedX <= 0f) return
    val density = LocalDensity.current
    Box(
        modifier
            .size(
                with(density) { state.fittedX.toDp() },
                with(density) { state.fittedY.toDp() },
            )
            // The shadow is drawn, not clipped: clipping here would cut the page at the size it
            // rests at, so a page brought closer would lose its edges. The viewport is the only
            // thing that may cut, and only what is off the screen.
            .shadow(3.dp, RoundedCornerShape(1.dp), clip = false)
            .border(0.5.dp, state.edge, RoundedCornerShape(1.dp))
            .graphicsLayer(
                scaleX = state.zoom,
                scaleY = state.zoom,
                translationX = state.panX,
                translationY = state.panY,
                transformOrigin = TransformOrigin(0.5f, 0.5f),
            ),
    ) {
        // The wrapper around the page's picture is kept: made fresh at every rebuild, it looks like a
        // different picture to the drawing layer, which then sends the whole page to the screen
        // again. This is the weight he felt when he changed from one tool to another.
        val picture = remember(state.bitmap) { state.bitmap?.asImageBitmap() }
        Image(
            bitmap = picture!!,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = state.filter,
            modifier = Modifier.fillMaxSize(),
        )
        // Brought close, the slice he is looking at is drawn again at the pixels the screen shows,
        // laid exactly over the place it belongs, so the words stay sharp and the rest of the sheet
        // is still there to move to.
        val closeUp = state.closeUp
        val crop = state.closeUpCrop
        if (closeUp != null && crop != null && crop.size == 4) {
            val sharp = remember(closeUp) { closeUp.asImageBitmap() }
            val left = with(density) { (crop[0] * state.fittedX).toDp() }
            val top = with(density) { (crop[1] * state.fittedY).toDp() }
            val wide = with(density) { ((crop[2] - crop[0]) * state.fittedX).toDp() }
            val high = with(density) { ((crop[3] - crop[1]) * state.fittedY).toDp() }
            Image(
                bitmap = sharp,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                colorFilter = state.filter,
                modifier = Modifier
                    .offset(x = left, y = top)
                    .size(width = wide, height = high),
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            state.layers.forEach { layer ->
                if (layer.visible) {
                    layer.strokes.forEach { drawInkStroke(it, size.width, size.height, state.band) }
                }
            }
            state.live?.let { drawInkStroke(it, size.width, size.height, state.band) }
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
                    drawInkStroke(stroke.copy(colour = faded), size.width, size.height, state.band)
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
                        selected = box.id == state.selectedText,
                        active = textActive,
                        onText = { typed -> onText(box.id, typed) },
                        onBox = onBox,
                        onSelect = onSelectText,
                        onOpen = onOpenText,
                        onMove = onMoveText,
                        onGrab = onGrabText,
                        onDrop = onDropText,
                        onMeasured = onMeasuredText,
                    )
                }
            }
        }
    }
}

/** One handle of the frame he is writing in: pull it, and the box takes the size he gives it. */
@Composable
private fun BoxScope.Handle(
    where: Alignment,
    sx: Float,
    sy: Float,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPull: (Float, Float) -> Unit,
) {
    Box(
        Modifier
            .align(where)
            .offset(x = 7.dp * sx, y = 7.dp * sy)
            .size(if (sx == 0f || sy == 0f) 11.dp else 14.dp)
            .background(Color.White, RoundedCornerShape(3.dp))
            .border(1.5.dp, Color(0xFFC0633C), RoundedCornerShape(3.dp))
            .pointerInput(sx, sy) {
                detectDragGestures(
                    onDragStart = { onStart() },
                    onDragEnd = { onStop() },
                    onDragCancel = { onStop() },
                ) { change, drag ->
                    change.consume()
                    onPull(drag.x, drag.y)
                }
            },
    )
}

/** The face the app writes in unless he chooses another: it carries Arabic and its marks. */
private val AmiriFace = FontFamily(
    Font(R.font.amiri_regular, FontWeight.Normal),
    Font(R.font.amiri_bold, FontWeight.Bold),
)

/** The faces he may write a box in, the app's own first. A box keeps the face it was written in. */
val INK_FACES = listOf("أميري", "مُنسَّق", "عريض الحرف", "آلة كاتبة", "مائل")

fun faceFamily(face: Int): FontFamily = when (face) {
    1 -> FontFamily.Serif
    2 -> FontFamily.SansSerif
    3 -> FontFamily.Monospace
    4 -> FontFamily.Cursive
    else -> AmiriFace
}

/** The number a line of a numbered list carries, in the digits he reads. */
private fun arabicNumber(value: Int): String {
    val digits = "٠١٢٣٤٥٦٧٨٩"
    return value.toString().map { digits[it - '0'] }.joinToString("")
}

/**
 * Words he typed on the page: a box where he put it, in the face, size, colour, slant and shape he
 * chose. While he writes in it the box is drawn around the words the way the notes app he sent
 * draws it, so he can see what he is writing into; once he leaves it the frame goes and the words
 * stay on the page as part of it.
 */
@Composable
internal fun TextOnPage(
    box: InkText,
    pageWidth: Float,
    pageHeight: Float,
    open: Boolean,
    selected: Boolean = false,
    /** Whether the writing tool is in his hand: only then does a tap on the words mean anything. */
    active: Boolean = false,
    onText: (String) -> Unit,
    /** Where the box sits and how big it is, after a corner or an edge of it was pulled. */
    onBox: (Long, Float, Float, Float, Float) -> Unit,
    onSelect: (Long) -> Unit = {},
    onOpen: (Long) -> Unit = {},
    onMove: (Long, Float, Float) -> Unit = { _, _, _ -> },
    onGrab: (Long) -> Unit = {},
    onDrop: () -> Unit = {},
    /** The size the words are actually drawn at, so a tap in their lower half still lands on them. */
    onMeasured: (Long, Float, Float) -> Unit = { _, _, _ -> },
) {
    if (pageWidth <= 0f || pageHeight <= 0f) return
    val density = LocalDensity.current
    val sizePx = box.size * pageHeight
    val face = faceFamily(box.face)
    val style = TextStyle(
        color = Color(box.colour),
        fontSize = with(density) { sizePx.toSp() },
        fontFamily = face,
        fontWeight = when (box.weight) {
            0 -> FontWeight.Light
            2 -> FontWeight.Bold
            else -> FontWeight.Normal
        },
        // The line height is the face's own leading, opened or closed by the bar's «تباعد الأسطر».
        lineHeight = with(density) { (sizePx * 1.35f * box.spacing.coerceIn(0.7f, 2.4f)).toSp() },
        fontStyle = if (box.italic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = if (box.underline) TextDecoration.Underline else null,
        textAlign = when (box.align) {
            1 -> TextAlign.Center
            2 -> TextAlign.End
            else -> TextAlign.Start
        },
        textDirection = if (box.direction == 1) TextDirection.Ltr else TextDirection.Content,
        textIndent = TextIndent(
            firstLine = 0.sp,
            restLine = with(density) { (sizePx * box.indent).toSp() },
        ),
    )
    // A mark before each line, drawn rather than stored: the words he typed stay the words he typed.
    val shown = when (box.list) {
        1 -> box.text.lines().joinToString("\n") { "•  " + it }
        2 -> box.text.lines().mapIndexed { i, line -> arabicNumber(i + 1) + ".  " + line }
            .joinToString("\n")
        else -> box.text
    }
    val x = with(density) { (box.x * pageWidth).toDp() }
    val y = with(density) { (box.y * pageHeight).toDp() }
    // The width he set for the box, and its height if he set one; otherwise as wide as a box opens
    // and as tall as the words make it.
    val wide = with(density) { (pageWidth * box.wide.coerceIn(0.12f, 1f)).toDp() }
    var autoHigh by remember(box.id) { mutableStateOf(0f) }
    val high = if (box.high > 0f) with(density) { (box.high * pageHeight).toDp() } else null
    val focus = remember { FocusRequester() }
    LaunchedEffect(open) {
        if (open) runCatching { focus.requestFocus() }
    }
    if (open || selected) {
        // The frame he writes in, and the corners he pulls to set its size. Both only while the box
        // is his: once he leaves it the frame goes and the words stay on the page as part of it.
        // A box he has taken hold of keeps the frame and the corners without the keyboard, so he can
        // move it and size it, and only a second tap on it opens it for writing.
        Box(
            Modifier
                .offset(x = x, y = y)
                .width(wide)
                .let { base -> if (high != null) base.height(high) else base }
                .onSizeChanged { autoHigh = it.height.toFloat() }
                .background(Color.White.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
                .border(1.5.dp, Color(0xFFC0633C), RoundedCornerShape(4.dp))
                // A box he has taken hold of follows the finger, as it does in the notes app: the
                // whole frame is the handle, and the handles on its edges are for its size.
                .onSizeChanged { onMeasured(box.id, it.width.toFloat() / pageWidth, it.height.toFloat() / pageHeight) }
                .let { base ->
                    if (open) base else base
                        // A box he is already holding answers the same two taps as one he is not:
                        // a tap keeps hold of it, a second tap opens it where it stands. Without
                        // this the only way back into a held box was to let go of it first.
                        .pointerInput(box.id, pageWidth, pageHeight) {
                            detectTapGestures(
                                onTap = { onSelect(box.id) },
                                onDoubleTap = { onOpen(box.id) },
                            )
                        }
                        .pointerInput(box.id, pageWidth, pageHeight) {
                            detectDragGestures(
                                onDragStart = { onGrab(box.id) },
                                onDragEnd = { onDrop() },
                                onDragCancel = { onDrop() },
                                onDrag = { change, drag ->
                                    change.consume()
                                    onMove(box.id, drag.x / pageWidth, drag.y / pageHeight)
                                },
                            )
                        }
                },
        ) {
            if (open) BasicTextField(
                value = shown,
                onValueChange = { typed ->
                    // The marks of a list are drawn, never typed: they are taken back out here.
                    onText(typed.lines().joinToString("\n") { line ->
                        line.removePrefix("•  ").replace(Regex("^[٠-٩]+\\.\\s+"), "")
                    })
                },
                textStyle = style,
                cursorBrush = SolidColor(Color(box.colour)),
                modifier = Modifier
                    .fillMaxWidth()
                    .let { base -> if (high != null) base.height(high) else base }
                    .defaultMinSize(minHeight = with(density) { (sizePx * 1.3f).toDp() })
                    .focusRequester(focus)
                    .padding(horizontal = 4.dp, vertical = 3.dp),
            ) else Text(
                shown,
                style = style,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 3.dp),
            )
            // Eight handles, as his picture of the box has them: four corners that take both
            // directions, and four on the middle of each edge that take one. A handle on the left
            // or the top moves that edge, so the box grows the way the finger goes.
            val pull: (Float, Float, Float, Float) -> Unit = { sx, sy, dx, dy ->
                val stepX = dx / pageWidth
                val stepY = dy / pageHeight
                var nextX = box.x
                var nextY = box.y
                var nextWide = box.wide.coerceIn(0.12f, 1f)
                var nextHigh = if (box.high > 0f) box.high
                else (autoHigh / pageHeight).coerceAtLeast(0.02f)
                if (sx < 0f) { nextX += stepX; nextWide -= stepX }
                if (sx > 0f) nextWide += stepX
                if (sy < 0f) { nextY += stepY; nextHigh -= stepY }
                if (sy > 0f) nextHigh += stepY
                if (nextWide < 0.12f) { nextX -= 0.12f - nextWide; nextWide = 0.12f }
                if (nextHigh < 0.02f) { nextY -= 0.02f - nextHigh; nextHigh = 0.02f }
                // The paper is the bound, on every side: a box never leaves the sheet, and pulling
                // an edge past it stops the edge there instead of sliding the box off.
                nextX = nextX.coerceIn(0f, 1f - 0.12f)
                nextY = nextY.coerceIn(0f, 1f - 0.02f)
                nextWide = nextWide.coerceIn(0.12f, 1f - nextX)
                nextHigh = nextHigh.coerceIn(0.02f, 1f - nextY)
                onBox(box.id, nextX, nextY, nextWide, nextHigh)
            }
            val start: () -> Unit = { onGrab(box.id) }
            val stop: () -> Unit = { onDrop() }
            Handle(Alignment.TopStart, -1f, -1f, start, stop) { dx, dy -> pull(-1f, -1f, dx, dy) }
            Handle(Alignment.TopCenter, 0f, -1f, start, stop) { dx, dy -> pull(0f, -1f, dx, dy) }
            Handle(Alignment.TopEnd, 1f, -1f, start, stop) { dx, dy -> pull(1f, -1f, dx, dy) }
            Handle(Alignment.CenterStart, -1f, 0f, start, stop) { dx, dy -> pull(-1f, 0f, dx, dy) }
            Handle(Alignment.CenterEnd, 1f, 0f, start, stop) { dx, dy -> pull(1f, 0f, dx, dy) }
            Handle(Alignment.BottomStart, -1f, 1f, start, stop) { dx, dy -> pull(-1f, 1f, dx, dy) }
            Handle(Alignment.BottomCenter, 0f, 1f, start, stop) { dx, dy -> pull(0f, 1f, dx, dy) }
            Handle(Alignment.BottomEnd, 1f, 1f, start, stop) { dx, dy -> pull(1f, 1f, dx, dy) }
        }
    } else if (box.text.isNotEmpty()) {
        // «نمط الصندوق»: the words can stand alone, sit inside a line, or lie on a wash. Nothing is
        // drawn round them while he is writing in them: the writing frame already says where they are.
        val frame = Modifier
            .offset(x = x, y = y)
            .width(wide)
            .let { base ->
                when (box.boxStyle) {
                    1 -> base.border(1.dp, Color(box.colour).copy(alpha = 0.7f), RoundedCornerShape(3.dp))
                    2 -> base.background(Color(box.colour).copy(alpha = 0.10f), RoundedCornerShape(3.dp))
                    else -> base
                }
            }
            // A tap takes hold of the box and a real double tap opens it for writing, which is how
            // a box he made before is written in again. Nothing of this is armed unless the writing
            // tool is in his hand, so reading, selecting words and turning the page are untouched.
            .onSizeChanged { onMeasured(box.id, it.width.toFloat() / pageWidth, it.height.toFloat() / pageHeight) }
            .let { base ->
                if (!active) base else base
                    .pointerInput(box.id, pageWidth, pageHeight) {
                        detectTapGestures(
                            onTap = { onSelect(box.id) },
                            onDoubleTap = { onOpen(box.id) },
                        )
                    }
                    .pointerInput(box.id, pageWidth, pageHeight) {
                        detectDragGestures(
                            onDragStart = { onGrab(box.id) },
                            onDragEnd = { onDrop() },
                            onDragCancel = { onDrop() },
                            onDrag = { change, drag ->
                                change.consume()
                                onMove(box.id, drag.x / pageWidth, drag.y / pageHeight)
                            },
                        )
                    }
            }
            .padding(horizontal = 3.dp, vertical = 2.dp)
        Text(shown, style = style, modifier = frame)
    }
}
