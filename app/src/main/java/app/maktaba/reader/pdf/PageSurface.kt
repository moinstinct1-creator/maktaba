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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.input.pointer.positionChange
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
    /** The words of a box as the page laid them out: left, top, width and height, as shares of it. */
    onWords: (Long, Float, Float, Float, Float) -> Unit = { _, _, _, _, _ -> },
) {
    val shown = state.bitmap ?: return
    if (state.fittedX <= 0f) return
    val density = LocalDensity.current
    Box(
        Modifier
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
                        selected = box.id == state.selectedText,
                        active = textActive,
                        onText = { typed -> onText(box.id, typed) },
                        onBox = onBox,
                        onSelect = onSelectText,
                        onOpen = onOpenText,
                        onMove = onMoveText,
                        onGrab = onGrabText,
                        onDrop = onDropText,
                        onWords = onWords,
                    )
                }
            }
        }
    }
}

/**
 * One owner of the touch on a box: a tap selects it, a second tap opens it for writing, and a drag
 * moves it. Two detectors on one node used to race, and the race is what made the box feel wrong.
 */
private fun Modifier.boxTouch(
    id: Long,
    pageWidth: Float,
    pageHeight: Float,
    onSelect: ((Long) -> Unit)?,
    onOpen: ((Long) -> Unit)?,
    onGrab: (Long) -> Unit,
    onMove: (Long, Float, Float) -> Unit,
    onDrop: () -> Unit,
    /** The part of this node the words fill, in its own pixels: a finger there is a finger on them. */
    wordsIn: FloatArray? = null,
): Modifier = this.pointerInput(id, pageWidth, pageHeight) {
    var lastTap = 0L
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        // A closed box answers a finger on its words only: the empty part of a wide frame is the
        // page under it, and the page keeps that touch.
        if (wordsIn != null && wordsIn[2] > 0f) {
            val slack = 2.dp.toPx()
            val at = down.position
            val outside = at.x < wordsIn[0] - slack || at.x > wordsIn[0] + wordsIn[2] + slack ||
                at.y < wordsIn[1] - slack || at.y > wordsIn[1] + wordsIn[3] + slack
            if (outside) return@awaitEachGesture
        }
        var total = Offset.Zero
        var dragged = false
        var lifted = false
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) {
                lifted = true
                break
            }
            val step = change.positionChange()
            total += step
            if (!dragged && total.getDistance() > viewConfiguration.touchSlop) {
                dragged = true
                onGrab(id)
            }
            if (dragged) {
                change.consume()
                onMove(id, step.x / pageWidth, step.y / pageHeight)
            }
        }
        if (dragged) {
            onDrop()
        } else if (lifted) {
            val now = System.currentTimeMillis()
            if (now - lastTap < 320L && onOpen != null) {
                onOpen(id)
                lastTap = 0L
            } else {
                onSelect?.invoke(id)
                lastTap = now
            }
        }
    }
}

/**
 * A corner of the frame. The touch area is a finger wide and the dot is small, so a corner can be
 * taken hold of without covering the words. The new size is counted from the size the box had when
 * the finger took it, so a fast pull never computes from a stale value and never snaps back.
 */
@Composable
private fun BoxScope.Corner(
    where: Alignment,
    sx: Float,
    sy: Float,
    box: InkText,
    pageWidth: Float,
    pageHeight: Float,
    startHigh: Float,
    onBox: (Long, Float, Float, Float, Float) -> Unit,
    onGrab: (Long) -> Unit = {},
) {
    var from by remember(box.id) { mutableStateOf<FloatArray?>(null) }
    var moved by remember(box.id) { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .align(where)
            .offset(x = 11.dp * sx, y = 11.dp * sy)
            .size(28.dp)
            .pointerInput(box.id, pageWidth, pageHeight) {
                detectDragGestures(
                    onDragStart = {
                        // One step in «تراجع» for the whole pull, taken when he takes hold.
                        onGrab(box.id)
                        from = floatArrayOf(box.x, box.y, box.wide.coerceIn(0.12f, 1f), startHigh)
                        moved = Offset.Zero
                    },
                    onDragEnd = { from = null; moved = Offset.Zero },
                    onDragCancel = { from = null; moved = Offset.Zero },
                    onDrag = { change, drag ->
                        change.consume()
                        val from0 = from ?: floatArrayOf(
                            box.x,
                            box.y,
                            box.wide.coerceIn(TextGeometry.MIN_WIDE, 1f),
                            startHigh,
                        )
                        from = from0
                        moved += drag
                        // The size is counted from the box as it was when the finger took it, by the
                        // arithmetic that is tested on its own in TextGeometry.
                        val after = TextGeometry.pulledCorner(
                            sx = sx,
                            sy = sy,
                            start = from0,
                            dx = moved.x / pageWidth,
                            dy = moved.y / pageHeight,
                        )
                        onBox(box.id, after[0], after[1], after[2], after[3])
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(13.dp)
                .background(Color.White, RoundedCornerShape(3.dp))
                .border(1.5.dp, Color(0xFFC0633C), RoundedCornerShape(3.dp)),
        )
    }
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
    /** The words of the box as this page lays them out: left, top, width and height, as shares of it. */
    onWords: (Long, Float, Float, Float, Float) -> Unit = { _, _, _, _, _ -> },
) {
    if (pageWidth <= 0f || pageHeight <= 0f) return
    val density = LocalDensity.current
    // The page's padding round the words, as a share of the page: the same two steps the file
    // keeps, so the words stand in the exported file where they stand on the page.
    val padX = with(density) { TextGeometry.PAD_X_DP.dp.toPx() } / pageWidth
    val padY = with(density) { TextGeometry.PAD_Y_DP.dp.toPx() } / pageHeight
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
    // The height the box has right now, whether he set it or the words make it: a corner starts
    // from this, never from zero.
    val startHigh = if (box.high > 0f) box.high else (autoHigh / pageHeight).coerceAtLeast(0.02f)
    val high = if (box.high > 0f) with(density) { (box.high * pageHeight).toDp() } else null
    val focus = remember { FocusRequester() }
    LaunchedEffect(open) {
        if (open) runCatching { focus.requestFocus() }
    }
    if (open || selected) {
        // The frame he writes in. One owner of the touch: a tap selects, a drag moves, a pull on a
        // corner sizes it. A grip across the top moves the box even while the keyboard is up, so
        // moving it never means leaving it first.
        val shape = RoundedCornerShape(4.dp)
        Box(Modifier.offset(x = x, y = y)) {
            Box(
                Modifier
                    .width(wide)
                    // His height is a floor, not a lid: the box grows with the words he types, so
                    // they never spill out of a frame that stopped growing.
                    .let { base -> if (high != null) base.heightIn(min = high) else base }
                    .onSizeChanged { autoHigh = it.height.toFloat() }
                    .background(Color.White.copy(alpha = 0.55f), shape)
                    .border(1.5.dp, Color(0xFFC0633C), shape)
                    // A closed box follows the finger from anywhere on it; while it is open the
                    // words take the touch and the grip above them does the moving.
                    .let { base ->
                        if (open) base else base.boxTouch(box.id, pageWidth, pageHeight, onSelect, onOpen, onGrab, onMove, onDrop)
                    },
            ) {
                if (open) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(20.dp)
                            .background(Color(0x22C0633C), RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .boxTouch(box.id, pageWidth, pageHeight, null, null, onGrab, onMove, onDrop),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            Modifier
                                .width(26.dp)
                                .height(3.dp)
                                .background(Color(0xFFC0633C), RoundedCornerShape(2.dp)),
                        )
                    }
                }
                Box(Modifier.padding(horizontal = 4.dp, vertical = 3.dp)) {
                    if (open) BasicTextField(
                        value = shown,
                        onValueChange = { typed ->
                            // The marks of a list are drawn, never typed: they are taken back out
                            // here, and the field is handed the same decorated string it shows, so
                            // the cursor never jumps while he writes.
                            onText(typed.lines().joinToString("\n") { line ->
                                line.removePrefix("•  ").replace(Regex("^[٠-٩]+\\.\\s+"), "")
                            })
                        },
                        textStyle = style,
                        cursorBrush = SolidColor(Color(box.colour)),
                        onTextLayout = { laid ->
                            val span = TextGeometry.wordsSpan(
                                lines = FloatArray(laid.lineCount) { laid.getLineWidth(it) },
                                nodeWide = laid.size.width.toFloat(),
                                side = TextGeometry.wordsSide(box),
                            )
                            onWords(
                                box.id,
                                padX + span[0] / pageWidth,
                                padY,
                                (span[1] - span[0]) / pageWidth,
                                laid.size.height / pageHeight,
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = with(density) { (sizePx * 1.3f).toDp() })
                            .focusRequester(focus),
                    ) else Text(shown, style = style, modifier = Modifier.fillMaxWidth())
                }
            }
            // Four corners, each with a touch area wide enough for a finger: pull one and the box
            // takes the size he gives it, counted from the size it had when he took hold of it, so a
            // quick pull never snaps back.
            Corner(Alignment.TopStart, -1f, -1f, box, pageWidth, pageHeight, startHigh, onBox, onGrab)
            Corner(Alignment.TopEnd, 1f, -1f, box, pageWidth, pageHeight, startHigh, onBox, onGrab)
            Corner(Alignment.BottomStart, -1f, 1f, box, pageWidth, pageHeight, startHigh, onBox, onGrab)
            Corner(Alignment.BottomEnd, 1f, 1f, box, pageWidth, pageHeight, startHigh, onBox, onGrab)
        }
    } else if (box.text.isNotEmpty()) {
        // «نمط الصندوق»: the words can stand alone, sit inside a line, or lie on a wash. Nothing is
        // drawn round them while he is writing in them: the writing frame already says where they
        // are. The words keep the width of the box, so the alignment and the direction he set have
        // the room to work; what answers a finger is the part of that width the words fill.
        val wordsIn = remember(box.id) { floatArrayOf(0f, 0f, 0f, 0f) }
        Box(
            Modifier
                .offset(x = x, y = y)
                .width(wide)
                .let { base ->
                    when (box.boxStyle) {
                        1 -> base.border(1.dp, Color(box.colour).copy(alpha = 0.7f), RoundedCornerShape(3.dp))
                        2 -> base.background(Color(box.colour).copy(alpha = 0.10f), RoundedCornerShape(3.dp))
                        else -> base
                    }
                },
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TextGeometry.PAD_X_DP.dp, vertical = TextGeometry.PAD_Y_DP.dp),
            ) {
                Text(
                    shown,
                    style = style,
                    modifier = Modifier
                        .fillMaxWidth()
                        .let { base ->
                            if (!active) base
                            else base.boxTouch(
                                box.id,
                                pageWidth,
                                pageHeight,
                                onSelect,
                                onOpen,
                                onGrab,
                                onMove,
                                onDrop,
                                wordsIn,
                            )
                        },
                    onTextLayout = { laid ->
                        val span = TextGeometry.wordsSpan(
                            lines = FloatArray(laid.lineCount) { laid.getLineWidth(it) },
                            nodeWide = laid.size.width.toFloat(),
                            side = TextGeometry.wordsSide(box),
                        )
                        wordsIn[0] = span[0]
                        wordsIn[1] = 0f
                        wordsIn[2] = span[1] - span[0]
                        wordsIn[3] = laid.size.height.toFloat()
                        onWords(
                            box.id,
                            padX + span[0] / pageWidth,
                            padY,
                            (span[1] - span[0]) / pageWidth,
                            laid.size.height / pageHeight,
                        )
                    },
                )
            }
        }
    }
}
