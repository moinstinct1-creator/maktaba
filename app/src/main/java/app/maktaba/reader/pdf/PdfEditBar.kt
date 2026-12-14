package app.maktaba.reader.pdf

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.FormatAlignRight
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.FormatIndentIncrease
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.AutoFixNormal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.maktaba.reader.ui.Accent
import app.maktaba.reader.ui.Charcoal
import app.maktaba.reader.ui.Cream
import app.maktaba.reader.ui.CreamDeep
import app.maktaba.reader.ui.Soft
import app.maktaba.reader.ui.Terracotta
import app.maktaba.reader.ui.maktabaSliderColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The tools a page of a document carries. A note app's text tools have no place on a page that is
 *  a picture: there is no text layer here to align, indent or re-font. */
enum class EditTool(val label: String) {
    Text("كتابة"),
    Pen("قلم"),
    Highlighter("مُبرِز"),
    Eraser("ممحاة"),
    Laser("مؤشر"),
    Select("تحديد"),
    /** Not a mark: with it in his hand one finger moves the page and no ink is laid. */
    Pan("تحريك"),
}

/** How the words in a box are set: their weight, their slant, their rule and where they sit. */
data class TextSet(
    /** The thickness of the letters: 0 light, 1 as the face has them, 2 bold. */
    val weight: Int = 1,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val align: Int = 0,
    /** How far the lines after the first are pushed in, in ems. */
    val indent: Int = 0,
    /** 0 plain, 1 with a mark before each line, 2 with a number before each line. */
    val list: Int = 0,
    /** 0 follows the writing on the page, 1 is written left to right. */
    val direction: Int = 0,
    /** The face, the app's own Amiri first. */
    val face: Int = 0,
    /** How far apart the lines sit, 1 being the face's own leading. */
    val spacing: Float = 1f,
    /** 0 no frame, 1 a line round the words, 2 a wash behind them. */
    val boxStyle: Int = 0,
)

/** The panel card, as his pictures have it: a dark card over the page, with light writing on it. */
internal val EditCard = Color(0xFF2A2A2D)
internal val CardInk = Color(0xFFEDE9E2)
internal val CardSoft = Color(0xFF9A968E)
internal val CardChip = Color(0xFF3A3A3E)

/** The name at the head of each card, as his pictures name them. */
private fun cardTitle(tool: EditTool): String = when (tool) {
    EditTool.Pen -> "قلم"
    EditTool.Highlighter -> "قلم التمييز"
    EditTool.Eraser -> "ممحاة الكتابة بخط اليد"
    EditTool.Laser -> "مؤشر الليزر"
    EditTool.Select -> "وضع التحديد"
    EditTool.Text -> "نمط النص"
    EditTool.Pan -> "تحريك الصفحة"
}

/** The colours he is offered first, his own among them. */
val INK_COLOURS = listOf(
    0xFF1C1B18.toInt(),
    0xFF5B421E.toInt(),
    0xFFC0633C.toInt(),
    0xFFB3261E.toInt(),
    0xFF2F6F4F.toInt(),
    0xFF2C6E9B.toInt(),
    0xFF6A4C93.toInt(),
    0xFFC9A227.toInt(),
)

/**
 * What a tap on the bar may change, gathered so the bar can read the current one without being
 * rebuilt: the bar's rows take their callbacks from here, and the callbacks themselves never change
 * identity.
 */
@Immutable
private class BarCalls(
    val tool: EditTool,
    val panelOpen: Boolean,
    val onTool: (EditTool) -> Unit,
    val onPanel: (Boolean) -> Unit,
    val onNib: (Nib) -> Unit,
    val onColour: (Int) -> Unit,
    val onSize: (Float) -> Unit,
    val onStraighten: (Boolean) -> Unit,
    val onStrokeEraser: (Boolean) -> Unit,
    val onUndo: () -> Unit,
    val onRedo: () -> Unit,
    val onLayers: () -> Unit,
    val onDone: () -> Unit,
    val onEyedropper: () -> Unit,
    val onOpacity: (Float) -> Unit,
    val onTextWeight: (Int) -> Unit,
    val onTextWeightOn: (Boolean) -> Unit,
    val onLaserShape: (Int) -> Unit,
    val onLaserRainbow: (Boolean) -> Unit,
    val onSelectFree: (Boolean) -> Unit,
    val onSelectPartial: (Boolean) -> Unit,
    val onEraseHighlightOnly: (Boolean) -> Unit,
    val onDeleteSelection: () -> Unit,
    val onCopySelection: () -> Unit,
    val canUndo: Boolean,
    val canRedo: Boolean,
    val onEraseAll: () -> Unit,
)

/**
 * The bar under the page while he writes. The tool in his hand is the one lit; the row above it is
 * what that tool has to say — the nibs, the thickness, the colours, and the switch that straightens
 * a shaking hand.
 */
@Composable
fun PdfEditBar(
    tool: EditTool,
    onTool: (EditTool) -> Unit,
    nib: Nib,
    onNib: (Nib) -> Unit,
    colour: Int,
    onColour: (Int) -> Unit,
    size: Float,
    onSize: (Float) -> Unit,
    straighten: Boolean,
    onStraighten: (Boolean) -> Unit,
    strokeEraser: Boolean,
    onStrokeEraser: (Boolean) -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    canRedo: Boolean,
    onRedo: () -> Unit,
    onLayers: () -> Unit,
    onDone: () -> Unit,
    hasSelection: Boolean = false,
    onDeleteSelection: () -> Unit = {},
    onCopySelection: () -> Unit = {},
    /** Whether the second layer, where the current tool's settings live, is open. */
    panelOpen: Boolean = true,
    onPanel: (Boolean) -> Unit = {},
    /** The colours the sets he turned on offer, then the ones he made himself. */
    palette: List<Int> = INK_COLOURS,
    kept: List<Int> = emptyList(),
    /** Keeps a colour he made, so it is there the next time he opens the bar. */
    onKeep: (Int) -> Unit = {},
    /** Which sets of colours he has turned on, a bit for each. */
    setsMask: Int = INK_SETS_DEFAULT,
    onSets: (Int) -> Unit = {},
    /** The eyedropper is waiting for a touch on the page. */
    dropping: Boolean = false,
    onEyedropper: () -> Unit = {},
    /** How much of the page under a highlight stays visible. */
    opacity: Float = HIGHLIGHT_ALPHA,
    onOpacity: (Float) -> Unit = {},
    /** «ضبط سمك النص»: the thickness he picked, and whether the highlighter takes it. */
    textWeight: Int = 1,
    onTextWeight: (Int) -> Unit = {},
    textWeightOn: Boolean = true,
    onTextWeightOn: (Boolean) -> Unit = {},
    /** The laser's shape, and whether it walks through the hues instead of keeping one colour. */
    laserShape: Int = 0,
    onLaserShape: (Int) -> Unit = {},
    laserRainbow: Boolean = false,
    onLaserRainbow: (Boolean) -> Unit = {},
    /** «مسح قلم التحديد فقط»: the eraser lifts the bands and leaves the ink. */
    eraseHighlightOnly: Boolean = false,
    onEraseHighlightOnly: (Boolean) -> Unit = {},
    /** «تحديد حر» or «مستطيل», and whether a mark the loop only clips comes with it. */
    selectFree: Boolean = false,
    onSelectFree: (Boolean) -> Unit = {},
    selectPartial: Boolean = true,
    onSelectPartial: (Boolean) -> Unit = {},
    /** «مسح كل الكتابة بخط اليد»: every mark on this page goes, in one step to undo. */
    onEraseAll: () -> Unit = {},
    /** The magnifier of his picture, shown in place of the panel while he is selecting. */
    magnifier: (@Composable () -> Unit)? = null,
) {
    var pickingColour by remember { mutableStateOf(false) }
    var pickingSets by remember { mutableStateOf(false) }
    // The name of the control he is holding, for as long as he holds it.
    var hint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(hint) {
        if (hint != null) {
            delay(1600)
            hint = null
        }
    }
    // Everything the bar hands down to its rows is made once and kept. A row is skipped when
    // nothing it draws has changed, and a fresh lambda every tap would defeat that: the colour row
    // would be built again — thirty swatches — even when the colour had not moved.
    val current by rememberUpdatedState(
        BarCalls(
            tool = tool, panelOpen = panelOpen,
            onTool = onTool, onPanel = onPanel, onNib = onNib, onColour = onColour, onSize = onSize,
            onStraighten = onStraighten, onStrokeEraser = onStrokeEraser,
            onUndo = onUndo, onRedo = onRedo, onLayers = onLayers, onDone = onDone,
            onEyedropper = onEyedropper, onDeleteSelection = onDeleteSelection,
            onOpacity = onOpacity, onTextWeight = onTextWeight, onTextWeightOn = onTextWeightOn,
            onLaserShape = onLaserShape, onLaserRainbow = onLaserRainbow,
            onSelectFree = onSelectFree, onSelectPartial = onSelectPartial,
            onEraseHighlightOnly = onEraseHighlightOnly,
            onCopySelection = onCopySelection, canUndo = canUndo, canRedo = canRedo,
            onEraseAll = onEraseAll,
        ),
    )
    val showHint: (String) -> Unit = remember { { name -> hint = name } }
    val pickTool: (EditTool) -> Unit = remember {
        { next ->
            if (next == current.tool) current.onPanel(!current.panelOpen)
            else {
                current.onTool(next)
                current.onPanel(true)
            }
        }
    }
    val pickNib: (Nib) -> Unit = remember { { value -> current.onNib(value) } }
    val pickColour: (Int) -> Unit = remember { { value -> current.onColour(value) } }
    val pickSize: (Float) -> Unit = remember { { value -> current.onSize(value) } }
    val pickStraighten: (Boolean) -> Unit = remember { { value -> current.onStraighten(value) } }
    val pickStrokeEraser: (Boolean) -> Unit = remember { { value -> current.onStrokeEraser(value) } }
    val askEyedropper: () -> Unit = remember { { current.onEyedropper() } }
    val openColourPicker: () -> Unit = remember { { pickingColour = true } }
    val openSets: () -> Unit = remember { { pickingSets = true } }
    val undoNow: () -> Unit = remember { { if (current.canUndo) current.onUndo() } }
    val redoNow: () -> Unit = remember { { if (current.canRedo) current.onRedo() } }
    val layersNow: () -> Unit = remember { { current.onLayers() } }
    val doneNow: () -> Unit = remember { { current.onDone() } }
    val deleteNow: () -> Unit = remember { { current.onDeleteSelection() } }
    val copyNow: () -> Unit = remember { { current.onCopySelection() } }
    val eraseAllNow: () -> Unit = remember { { current.onEraseAll() } }
    val pickOpacity: (Float) -> Unit = remember { { value -> current.onOpacity(value) } }
    val pickTextWeight: (Int) -> Unit = remember { { value -> current.onTextWeight(value) } }
    val pickTextWeightOn: (Boolean) -> Unit = remember { { value -> current.onTextWeightOn(value) } }
    val pickLaserShape: (Int) -> Unit = remember { { value -> current.onLaserShape(value) } }
    val pickLaserRainbow: (Boolean) -> Unit = remember { { value -> current.onLaserRainbow(value) } }
    val pickSelectFree: (Boolean) -> Unit = remember { { value -> current.onSelectFree(value) } }
    val pickSelectPartial: (Boolean) -> Unit = remember { { value -> current.onSelectPartial(value) } }
    val pickEraseHighlightOnly: (Boolean) -> Unit =
        remember { { value -> current.onEraseHighlightOnly(value) } }

    Column(Modifier.fillMaxWidth().background(CreamDeep)) {
        hint?.let { name ->
            Text(
                name,
                fontSize = 12.sp,
                color = Cream,
                modifier = Modifier
                    .padding(start = 12.dp, top = 6.dp)
                    .background(Charcoal, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        // One line of marks, and it drags in either way he holds the phone. Nothing here is
        // weighted, so the strip can always be pulled past its own edge.
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // Only the mark of the tool he has just chosen changes here, so only that one mark is
            // built again; the rest of the row is left as it is.
            // Two tools, as he asked: the box of words and the straight band of colour. The pen,
            // the eraser, the laser, the selection and the hand that moved the page are gone from
            // the bar: a page is marked with these two, or not at all. What sits beside them is
            // what undoes a mark, the layers his old marks live in, and the way out.
            ToolButton(EditTool.Text, tool == EditTool.Text, showHint, pickTool)
            ToolButton(EditTool.Highlighter, tool == EditTool.Highlighter, showHint, pickTool)
            Spacer(Modifier.width(3.dp))
            MarkButton(Icons.AutoMirrored.Filled.Undo, "تراجع", canUndo, showHint, onClick = undoNow)
            MarkButton(Icons.AutoMirrored.Filled.Redo, "إعادة", canRedo, showHint, onClick = redoNow)
            Spacer(Modifier.width(3.dp))
            MarkButton(Icons.Filled.Check, "انتهى", true, showHint, onClick = doneNow)
        }

        if (magnifier != null) {
            // While he is drawing a selection the magnifier takes the panel's place: what is under
            // his finger, enlarged, where his eyes are already looking.
            magnifier()
        } else if (panelOpen) {
            // The panel is a card floating over the page, as it is in his pictures: its own corner
            // to close it, and the tool's own name at its head.
            Surface(
                color = EditCard,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                // The card is capped and scrolls inside itself. The cap follows the screen, not a
                // fixed 300dp: held sideways, a 300dp card leaves no page at all — the page is
                // fitted between the bars and ends up entirely behind the card, which is how a band
                // came out above his finger at the end of a page in landscape. At 40% of the height
                // the page keeps a strip he can see and touch.
                val cardMax = (LocalConfiguration.current.screenHeightDp * 0.4f).coerceIn(120f, 300f)
                Column(
                    Modifier
                        .heightIn(max = cardMax.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 6.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .combinedClickable(onClick = { current.onPanel(false) }, onLongClick = {})
                                .padding(6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "إغلاق",
                                tint = CardInk,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            if (tool == EditTool.Select && hasSelection) "تغيير الأسلوب" else cardTitle(tool),
                            fontSize = 15.sp,
                            color = CardInk,
                        )
                        Spacer(Modifier.weight(1f))
                        Spacer(Modifier.size(34.dp))
                    }
                    EditPanel(
                tool = tool,
                nib = nib,
                colour = colour,
                size = size,
                straighten = straighten,
                strokeEraser = strokeEraser,
                hasSelection = hasSelection,
                palette = palette,
                kept = kept,
                dropping = dropping,
                onHint = showHint,
                onNib = pickNib,
                onColour = pickColour,
                onSize = pickSize,
                onStraighten = pickStraighten,
                onStrokeEraser = pickStrokeEraser,
                onEyedropper = askEyedropper,
                opacity = opacity,
                textWeight = textWeight,
                textWeightOn = textWeightOn,
                laserShape = laserShape,
                laserRainbow = laserRainbow,
                onOpacity = pickOpacity,
                onTextWeight = pickTextWeight,
                onTextWeightOn = pickTextWeightOn,
                onLaserShape = pickLaserShape,
                onLaserRainbow = pickLaserRainbow,
                eraseHighlightOnly = eraseHighlightOnly,
                onEraseHighlightOnly = pickEraseHighlightOnly,
                selectFree = selectFree,
                selectPartial = selectPartial,
                onSelectFree = pickSelectFree,
                onSelectPartial = pickSelectPartial,
                onNewColour = openColourPicker,
                onSets = openSets,
                        onDeleteSelection = deleteNow,
                        onCopySelection = copyNow,
                        onEraseAll = eraseAllNow,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }

    if (pickingColour) {
        InkColourDialog(
            initial = colour,
            kept = kept,
            onKeep = onKeep,
            onPick = { onColour(it) },
            onClose = { pickingColour = false },
        )
    }
    if (pickingSets) {
        ColourSetsDialog(
            initial = setsMask,
            onApply = {
                onSets(it)
                pickingSets = false
            },
            onClose = { pickingSets = false },
        )
    }
}

/** The faces he may write in, the app's own first so a box keeps the face it was written in. */
@Composable
internal fun FaceRow(selected: Int, onPick: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        INK_FACES.forEachIndexed { index, name ->
            val active = index == selected
            Text(
                name,
                fontSize = 13.sp,
                fontFamily = faceFamily(index),
                color = if (active) Cream else Charcoal,
                modifier = Modifier
                    .clickable { onPick(index) }
                    .background(if (active) Accent else Cream, RoundedCornerShape(9.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun ShapeGlyph(
    glyph: String,
    name: String,
    active: Boolean,
    onHint: (String) -> Unit,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(36.dp)
            .background(if (active) Accent else Color.Transparent, RoundedCornerShape(9.dp))
            .combinedClickable(onClick = onClick, onLongClick = { onHint(name) }),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            glyph,
            fontSize = 18.sp,
            color = if (active) Cream else Charcoal,
        )
    }
}

@Composable
private fun ShapeButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    name: String,
    active: Boolean,
    onHint: (String) -> Unit,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(36.dp)
            .background(if (active) Accent else Color.Transparent, RoundedCornerShape(9.dp))
            .combinedClickable(onClick = onClick, onLongClick = { onHint(name) }),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = name,
            tint = if (active) Cream else Charcoal,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun MarkButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    name: String,
    enabled: Boolean,
    onHint: (String) -> Unit,
    /** Lit while it is waiting for something from him, as the eyedropper waits for a touch. */
    lit: Boolean = false,
    /** Drawn on the dark card rather than on the cream bar, so it takes the card's own inks. */
    onCard: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(36.dp)
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = { onHint(name) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = name,
            tint = when {
                !enabled -> if (onCard) CardSoft.copy(alpha = 0.5f) else Soft
                lit -> Accent
                else -> if (onCard) CardInk else Charcoal
            },
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun ToolButton(
    tool: EditTool,
    active: Boolean,
    onHint: (String) -> Unit,
    onPick: (EditTool) -> Unit,
) {
    // One mark, no words: the strip stays short, and the name comes up on a hold.
    Box(
        Modifier
            .background(if (active) Terracotta else Color.Transparent, RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = { onPick(tool) },
                onLongClick = { onHint(tool.label) },
            )
            .padding(horizontal = 7.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            when (tool) {
                EditTool.Text -> Icons.Filled.TextFields
                EditTool.Pen -> Icons.Filled.Create
                EditTool.Highlighter -> Icons.Filled.BorderColor
                EditTool.Eraser -> Icons.Outlined.AutoFixNormal
                EditTool.Laser -> Icons.Filled.PlayArrow
                EditTool.Select -> Icons.Filled.CropFree
                EditTool.Pan -> Icons.Filled.OpenWith
            },
            contentDescription = tool.label,
            tint = if (active) Cream else Charcoal,
            modifier = Modifier.size(21.dp),
        )
    }
}

/**
 * His picture's five pens, drawn as the objects they are: a fountain pen, a ballpoint, a pencil, a
 * brush and a chisel. The one in his hand is ringed in its own colour, and each shows the stroke it
 * lays down, so what separates them is seen before a line is drawn rather than read in a word.
 */
@Composable
private fun PenNibs(nib: Nib, tint: Color, onNib: (Nib) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Nib.entries.forEach { item ->
            NibCard(item, item == nib, tint, Modifier.weight(1f)) { onNib(item) }
        }
    }
}

/** One pen, drawn: the same barrel for all five, and a tip that says which pen it is. */
@Composable
private fun NibCard(
    nib: Nib,
    selected: Boolean,
    tint: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .height(96.dp)
            .background(if (selected) CardChip else Color.Transparent, RoundedCornerShape(14.dp))
            .border(1.5.dp, if (selected) tint else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val bodyW = w * 0.24f
            val shoulder = h * 0.52f
            val foot = h * 0.94f
            // The stroke this pen lays down, above its tip, as thick as the nib writes.
            drawLine(
                tint,
                Offset(cx - w * 0.24f, h * 0.15f),
                Offset(cx + w * 0.22f, h * 0.15f),
                strokeWidth = (h * 0.05f * nib.weight).coerceAtLeast(1.4f),
                cap = StrokeCap.Round,
            )
            drawRoundRect(
                Color(0xFF4A4A4E),
                topLeft = Offset(cx - bodyW / 2f, shoulder),
                size = androidx.compose.ui.geometry.Size(bodyW, foot - shoulder),
                cornerRadius = CornerRadius(bodyW * 0.3f),
            )
            drawRect(
                tint.copy(alpha = 0.85f),
                topLeft = Offset(cx - bodyW / 2f, shoulder + (foot - shoulder) * 0.2f),
                size = androidx.compose.ui.geometry.Size(bodyW, (foot - shoulder) * 0.18f),
            )
            when (nib) {
                Nib.Fountain -> {
                    drawPath(
                        Path().apply {
                            moveTo(cx - bodyW * 0.42f, shoulder)
                            lineTo(cx - bodyW * 0.10f, h * 0.26f)
                            lineTo(cx + bodyW * 0.10f, h * 0.26f)
                            lineTo(cx + bodyW * 0.42f, shoulder)
                            close()
                        },
                        Color(0xFFB9B9BE),
                    )
                    drawLine(
                        Color(0xFF2A2A2D),
                        Offset(cx, h * 0.28f),
                        Offset(cx, shoulder * 0.94f),
                        strokeWidth = 1.2f,
                    )
                }
                Nib.Ballpoint -> {
                    drawPath(
                        Path().apply {
                            moveTo(cx - bodyW * 0.34f, shoulder)
                            lineTo(cx, h * 0.27f)
                            lineTo(cx + bodyW * 0.34f, shoulder)
                            close()
                        },
                        Color(0xFF8E8E93),
                    )
                    drawCircle(tint, w * 0.05f, Offset(cx, h * 0.255f))
                }
                Nib.Pencil -> {
                    drawPath(
                        Path().apply {
                            moveTo(cx - bodyW * 0.40f, shoulder)
                            lineTo(cx, h * 0.23f)
                            lineTo(cx + bodyW * 0.40f, shoulder)
                            close()
                        },
                        Color(0xFFD9B98A),
                    )
                    drawPath(
                        Path().apply {
                            moveTo(cx - bodyW * 0.15f, h * 0.31f)
                            lineTo(cx, h * 0.23f)
                            lineTo(cx + bodyW * 0.15f, h * 0.31f)
                            close()
                        },
                        Color(0xFF3A3A3E),
                    )
                }
                Nib.Brush -> {
                    drawPath(
                        Path().apply {
                            moveTo(cx - bodyW * 0.30f, shoulder)
                            lineTo(cx - bodyW * 0.36f, h * 0.34f)
                            lineTo(cx, h * 0.21f)
                            lineTo(cx + bodyW * 0.36f, h * 0.34f)
                            lineTo(cx + bodyW * 0.30f, shoulder)
                            close()
                        },
                        tint,
                    )
                }
                Nib.Calligraphy -> {
                    drawPath(
                        Path().apply {
                            moveTo(cx - bodyW * 0.55f, shoulder)
                            lineTo(cx + bodyW * 0.12f, h * 0.25f)
                            lineTo(cx + bodyW * 0.55f, h * 0.35f)
                            lineTo(cx - bodyW * 0.12f, shoulder)
                            close()
                        },
                        Color(0xFF8E8E93),
                    )
                    drawLine(
                        tint,
                        Offset(cx - bodyW * 0.55f, shoulder),
                        Offset(cx + bodyW * 0.12f, h * 0.25f),
                        strokeWidth = 2f,
                    )
                }
            }
        }
    }
}

/** The dotted line his picture puts between the switches and the button that clears the page. */
@Composable
private fun DottedRule() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(26) {
            Box(Modifier.weight(1f).height(1.5.dp).background(CardSoft.copy(alpha = 0.5f)))
        }
    }
}

@Composable
private fun SizeRow(size: Float, onSize: (Float) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("−", fontSize = 18.sp, color = CardSoft)
        Slider(
            value = size,
            onValueChange = onSize,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            colors = maktabaSliderColors(),
        )
        Text("+", fontSize = 18.sp, color = CardSoft)
    }
}


/**
 * The second layer of the bar: what the tool in his hand has to say. It is its own piece, so a
 * change of tool composes this and nothing else — the row of marks above it is left where it is.
 */
@Composable
private fun EditPanel(
    tool: EditTool,
    nib: Nib,
    colour: Int,
    size: Float,
    straighten: Boolean,
    strokeEraser: Boolean,
    hasSelection: Boolean,
    palette: List<Int>,
    kept: List<Int>,
    dropping: Boolean,
    onHint: (String) -> Unit,
    onNib: (Nib) -> Unit,
    onColour: (Int) -> Unit,
    onSize: (Float) -> Unit,
    onStraighten: (Boolean) -> Unit,
    onStrokeEraser: (Boolean) -> Unit,
    onEyedropper: () -> Unit,
    opacity: Float,
    textWeight: Int,
    textWeightOn: Boolean,
    laserShape: Int,
    laserRainbow: Boolean,
    onOpacity: (Float) -> Unit,
    onTextWeight: (Int) -> Unit,
    onTextWeightOn: (Boolean) -> Unit,
    onLaserShape: (Int) -> Unit,
    onLaserRainbow: (Boolean) -> Unit,
    eraseHighlightOnly: Boolean,
    onEraseHighlightOnly: (Boolean) -> Unit,
    selectFree: Boolean,
    selectPartial: Boolean,
    onSelectFree: (Boolean) -> Unit,
    onSelectPartial: (Boolean) -> Unit,
    onNewColour: () -> Unit,
    onSets: () -> Unit,
    onDeleteSelection: () -> Unit,
    onCopySelection: () -> Unit,
    onEraseAll: () -> Unit,
) {
    when (tool) {
        // Writing is not drawn here: it has its own strip, the one in his picture, with the
        // keyboard under it. This card belongs to the tools that leave a mark.
        EditTool.Text -> Unit
        EditTool.Laser -> {
            // His picture: the three shapes the pointer can take, then one colour or the rainbow.
            LaserShapes(laserShape, onLaserShape, Color(colour))
            ChoiceRow("قوس قزح", selected = laserRainbow) { onLaserRainbow(true) }
            ChoiceRow("لون واحد", selected = !laserRainbow) { onLaserRainbow(false) }
            if (!laserRainbow) ColourRow(
                    colour = colour,
                    palette = palette,
                    kept = kept,
                    dropping = dropping,
                    onColour = onColour,
                    onEyedropper = onEyedropper,
                    onNew = onNewColour,
                    onSets = onSets,
                    onHint = onHint,
                )
        }
        EditTool.Select -> {
            // His picture: the two ways of drawing a selection, then whether a clipped mark counts.
            SelectGlyphRow(selectFree, onSelectFree)
            SwitchRow("تضمينُ العناصر المحددة جزئيًّا", "تأتي معه العلامة التي يمسّها التحديد ولو بعضها", selectPartial, onSelectPartial)
            if (hasSelection) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "حذف",
                        fontSize = 13.sp,
                        color = Cream,
                        modifier = Modifier
                            .clickable(onClick = onDeleteSelection)
                            .background(Terracotta, RoundedCornerShape(9.dp))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                    Text(
                        "نسخ",
                        fontSize = 13.sp,
                        color = CardInk,
                        modifier = Modifier
                            .clickable(onClick = onCopySelection)
                            .background(Cream, RoundedCornerShape(9.dp))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                    Text("اسحب ما حدّدته لتحريكه", fontSize = 11.sp, color = CardSoft)
                }
                // «تغيير الأسلوب»: the thickness of what he selected, the value on the knob as his
                // picture has it, then its colour.
                ValueSlider(size, onSize, tint = Color(colour))
                ColourRow(
                    colour = colour,
                    palette = palette,
                    kept = kept,
                    dropping = dropping,
                    onColour = onColour,
                    onEyedropper = onEyedropper,
                    onNew = onNewColour,
                    onSets = onSets,
                    onHint = onHint,
                )
            } else {
                Text(
                    "اسحب بإصبعك حول ما تريد تحديده من كتابتك",
                    fontSize = 12.sp,
                    color = CardSoft,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        EditTool.Pen -> {
            // His picture, top to bottom: the five pens drawn as the objects they are with the one
            // in his hand ringed, then its size, then the hand that straightens, then the colours.
            PenNibs(nib, Color(colour), onNib)
            SizeRow(size, onSize)
            SwitchRow("تسوية الخطوط", "تجعل الخطّ المستقيم مستقيمًا لا متعرّجًا", straighten, onStraighten)
            ColourRow(
                    colour = colour,
                    palette = palette,
                    kept = kept,
                    dropping = dropping,
                    onColour = onColour,
                    onEyedropper = onEyedropper,
                    onNew = onNewColour,
                    onSets = onSets,
                    onHint = onHint,
                )
        }
        EditTool.Highlighter -> {
            // His picture: the two tips, the thickness, how much shows through, and the thickness of
            // the text the highlighter is laid over. No «تسوية الخطوط»: the band is a straight line
            // from where the finger landed to where it is, so there is nothing left to straighten.
            HighlighterNibs(nib, onNib, Color(colour))
            ValueSlider(size, onSize, tint = Color(colour))
            ValueSlider(opacity, onOpacity, chequer = true, tint = Color(colour))
            SwitchRow("ضبط سمك النص", "يجعل عرض التظليل بقدر سُمك الكتابة", textWeightOn, onTextWeightOn)
            TextWeightButtons(textWeight, onTextWeight)
            ColourRow(
                    colour = colour,
                    palette = palette,
                    kept = kept,
                    dropping = dropping,
                    onColour = onColour,
                    onEyedropper = onEyedropper,
                    onNew = onNewColour,
                    onSets = onSets,
                    onHint = onHint,
                )
        }
        EditTool.Eraser -> {
            // His picture: the two kinds of eraser one above the other, each with its circle.
            ChoiceRow("ممحاة الخطوط", selected = strokeEraser) { onStrokeEraser(true) }
            ChoiceRow("ممحاة المنطقة", selected = !strokeEraser) { onStrokeEraser(false) }
            Spacer(Modifier.height(4.dp))
            ValueSlider(size, onSize, tint = Color(0xFF9A968E))
            SwitchRow("مسح قلم التحديد فقط", "ترفع الممحاة التظليل وتترك الحبر تحته", eraseHighlightOnly, onEraseHighlightOnly)
            Spacer(Modifier.height(4.dp))
            DottedRule()
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .background(CardChip, RoundedCornerShape(12.dp))
                    .clickable(onClick = onEraseAll)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("مسح كل الكتابة بخط اليد", fontSize = 14.sp, color = CardInk)
            }
            Spacer(Modifier.height(4.dp))
        }
        EditTool.Pan -> {
            Text(
                "اسحب بإصبعك لتحريك الصفحة، ولا يُكتب شيء.",
                fontSize = 12.sp,
                color = CardSoft,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/** One line of a choice, with the circle his pictures put at its end. */
@Composable
internal fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 14.sp, color = CardInk, modifier = Modifier.weight(1f))
        Box(
            Modifier
                .size(22.dp)
                .border(1.5.dp, if (selected) Color(0xFF4C8DFF) else CardSoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(12.dp).background(Color(0xFF4C8DFF), CircleShape))
            }
        }
    }
}

/** One swatch of ink, as a circle: the one in his hand is larger and carries a tick. */
@Composable
private fun Swatch(value: Int, active: Boolean, size: Dp, onClick: () -> Unit) {
    Box(
        Modifier
            .size(if (active) size + 5.dp else size)
            .background(Color(value), CircleShape)
            .border(
                if (active) 2.dp else 1.dp,
                if (active) Charcoal else Soft.copy(alpha = 0.45f),
                CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (active) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = if (isLightInk(value)) Charcoal else Cream,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

/** Whether a colour is pale enough that a tick on it has to be dark. */
internal fun isLightInk(argb: Int): Boolean {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    return 0.299f * r + 0.587f * g + 0.114f * b > 0.62f
}

/**
 * The colours, in one line: the eyedropper, a colour of his own making, the sets, and then the
 * swatches themselves — the sets he turned on in his picture's order, then what he made himself.
 * The line drags, so a long set never pushes the bar wider than the page.
 */
@Composable
internal fun ColourRow(
    colour: Int,
    palette: List<Int>,
    kept: List<Int>,
    dropping: Boolean,
    onColour: (Int) -> Unit,
    onEyedropper: () -> Unit,
    onNew: () -> Unit,
    onSets: () -> Unit,
    onHint: (String) -> Unit,
) {
    val offered = (listOf(colour) + palette + kept).distinct()
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MarkButton(Icons.Filled.Colorize, "قطارة", true, onHint, lit = dropping, onCard = true) { onEyedropper() }
        MarkButton(Icons.Filled.Palette, "لون جديد", true, onHint, onCard = true) { onNew() }
        MarkButton(Icons.Filled.GridView, "مجموعات الألوان", true, onHint, onCard = true) { onSets() }
        Box(Modifier.width(1.dp).height(22.dp).background(CardSoft.copy(alpha = 0.35f)))
        offered.forEach { value ->
            Swatch(value, value == colour, 23.dp) { onColour(value) }
        }
    }
}

@Composable
private fun SwitchRow(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = CardInk)
            Text(note, fontSize = 10.sp, color = CardSoft)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Cream,
                checkedTrackColor = Accent,
                uncheckedThumbColor = Cream,
                uncheckedTrackColor = Soft,
            ),
        )
    }
}

/**
 * «لون جديد»: a ring of hues to turn round, a field inside it to move in for how pure the colour is
 * and how bright, and a place to keep what he makes. Two bars cannot do this: a colour is three
 * things at once, and a bar moves one of them blind to the other two.
 */
@Composable
fun InkColourDialog(
    initial: Int,
    kept: List<Int>,
    onKeep: (Int) -> Unit,
    onPick: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val start = remember(initial) { toHsv(initial) }
    var hue by remember { mutableStateOf(start[0]) }
    var saturation by remember { mutableStateOf(start[1]) }
    var brightness by remember { mutableStateOf(if (start[2] <= 0.02f) 1f else start[2]) }
    val shown = fromHsv(hue, saturation, brightness)
    val ring = remember { (0..360 step 12).map { Color(fromHsv(it.toFloat(), 1f, 1f)) } }

    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(20.dp), color = CreamDeep) {
            Column(Modifier.width(310.dp).padding(16.dp)) {
                Text(
                    "لونٌ من عندك",
                    fontSize = 16.sp,
                    color = Charcoal,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(232.dp), contentAlignment = Alignment.Center) {
                    // The ring: the hue, all of it, and nothing else.
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                fun turn(at: Offset) {
                                    val centre = Offset(size.width / 2f, size.height / 2f)
                                    val degrees = Math.toDegrees(
                                        atan2(at.y - centre.y, at.x - centre.x).toDouble(),
                                    ).toFloat()
                                    hue = ((degrees % 360f) + 360f) % 360f
                                }
                                detectDragGestures(
                                    onDragStart = { turn(it) },
                                    onDrag = { change, _ ->
                                        turn(change.position)
                                        change.consume()
                                    },
                                )
                            }
                            .pointerInput(Unit) {
                                fun turn(at: Offset) {
                                    val centre = Offset(size.width / 2f, size.height / 2f)
                                    val degrees = Math.toDegrees(
                                        atan2(at.y - centre.y, at.x - centre.x).toDouble(),
                                    ).toFloat()
                                    hue = ((degrees % 360f) + 360f) % 360f
                                }
                                detectTapGestures(onPress = { turn(it) })
                            },
                    ) {
                        val band = 20.dp.toPx()
                        val radius = (size.minDimension - band) / 2f
                        drawCircle(
                            brush = Brush.sweepGradient(ring),
                            radius = radius,
                            center = center,
                            style = Stroke(band),
                        )
                        val angle = Math.toRadians(hue.toDouble())
                        val knob = Offset(
                            center.x + radius * cos(angle).toFloat(),
                            center.y + radius * sin(angle).toFloat(),
                        )
                        drawCircle(Cream, radius = band / 2f, center = knob, style = Stroke(2.dp.toPx()))
                    }
                    // The field: how pure the colour is across, how bright it is up and down.
                    Canvas(
                        Modifier
                            .size(150.dp)
                            .pointerInput(hue) {
                                fun moveTo(at: Offset) {
                                    saturation = (at.x / size.width).coerceIn(0f, 1f)
                                    brightness = (1f - at.y / size.height).coerceIn(0f, 1f)
                                }
                                detectDragGestures(
                                    onDragStart = { moveTo(it) },
                                    onDrag = { change, _ ->
                                        moveTo(change.position)
                                        change.consume()
                                    },
                                )
                            }
                            .pointerInput(hue) {
                                fun moveTo(at: Offset) {
                                    saturation = (at.x / size.width).coerceIn(0f, 1f)
                                    brightness = (1f - at.y / size.height).coerceIn(0f, 1f)
                                }
                                detectTapGestures(onPress = { moveTo(it) })
                            },
                    ) {
                        drawRect(Color(fromHsv(hue, 1f, 1f)))
                        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.Transparent)))
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                        val knob = Offset(saturation * size.width, (1f - brightness) * size.height)
                        drawCircle(Color.White, radius = 6.dp.toPx(), center = knob, style = Stroke(2.dp.toPx()))
                        drawCircle(
                            Color.Black.copy(alpha = 0.45f),
                            radius = 7.5.dp.toPx(),
                            center = knob,
                            style = Stroke(1.dp.toPx()),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .background(Color(shown), CircleShape)
                            .border(1.dp, Soft, CircleShape),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("اللون", fontSize = 13.sp, color = Soft, modifier = Modifier.weight(1f))
                    Box(
                        Modifier
                            .clickable {
                                onKeep(shown)
                                onPick(shown)
                            }
                            .background(Accent, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text("احفظه", fontSize = 13.sp, color = Cream)
                    }
                }
                if (kept.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("ما حفظته", fontSize = 12.sp, color = Soft)
                    Spacer(Modifier.height(5.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        kept.forEach { value ->
                            Swatch(value, value == shown, 23.dp) {
                                val there = toHsv(value)
                                hue = there[0]
                                saturation = there[1]
                                brightness = there[2]
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "إلغاء",
                        fontSize = 15.sp,
                        color = Soft,
                        modifier = Modifier.clickable(onClick = onClose).padding(horizontal = 22.dp, vertical = 8.dp),
                    )
                    Box(Modifier.width(1.dp).height(18.dp).background(Soft.copy(alpha = 0.35f)))
                    Text(
                        "انتهى",
                        fontSize = 15.sp,
                        color = Accent,
                        modifier = Modifier
                            .clickable {
                                onPick(shown)
                                onClose()
                            }
                            .padding(horizontal = 22.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/**
 * «مجموعات الألوان»: his seven sets as he sent them, each with a tick to turn it on or off. The
 * swatches run the way his picture has them — left to right, the hollow ring first in the first row
 * — and the tick sits at the end of the row, as it does there.
 */
@Composable
fun ColourSetsDialog(initial: Int, onApply: (Int) -> Unit, onClose: () -> Unit) {
    var mask by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(20.dp), color = CreamDeep) {
            Column(Modifier.width(330.dp).padding(horizontal = 14.dp, vertical = 14.dp)) {
                Text(
                    "تحديد مجموعة الألوان لإظهارها",
                    fontSize = 15.sp,
                    color = Charcoal,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                INK_SETS.forEachIndexed { index, row ->
                    val on = mask and (1 shl index) != 0
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { mask = mask xor (1 shl index) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The tick sits at the end of the row, where his picture has it, and the
                        // swatches keep the order his picture shows them in.
                        Box(
                            Modifier
                                .size(26.dp)
                                .background(
                                    if (on) Color(0xFF2E6BFF) else Color.Transparent,
                                    CircleShape,
                                )
                                .border(1.5.dp, if (on) Color(0xFF2E6BFF) else Soft.copy(alpha = 0.7f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (on) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "مجموعة مُظهَرة",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                row.forEach { value ->
                                    if (value == 0) {
                                        Box(
                                            Modifier
                                                .size(24.dp)
                                                .border(1.5.dp, Soft.copy(alpha = 0.7f), CircleShape),
                                        )
                                    } else {
                                        Box(
                                            Modifier
                                                .size(24.dp)
                                                .background(Color(value), CircleShape),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Soft.copy(alpha = 0.35f)))
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "إلغاء",
                        fontSize = 15.sp,
                        color = Soft,
                        modifier = Modifier.clickable(onClick = onClose).padding(horizontal = 26.dp, vertical = 8.dp),
                    )
                    Box(Modifier.width(1.dp).height(18.dp).background(Soft.copy(alpha = 0.35f)))
                    Text(
                        "انتهى",
                        fontSize = 15.sp,
                        color = Accent,
                        modifier = Modifier
                            .clickable { onApply(mask) }
                            .padding(horizontal = 26.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/** «الطبقات»: what he wrote, in layers he can hide, name and throw away. */
@Composable
fun LayersDialog(
    layers: List<InkLayer>,
    current: String?,
    onPick: (String) -> Unit,
    onToggle: (String) -> Unit,
    onAdd: () -> Unit,
    onDelete: (String) -> Unit,
    onClose: () -> Unit,
) {
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(18.dp), color = CreamDeep) {
            Column(Modifier.padding(16.dp).width(300.dp)) {
                Text("الطبقات", fontSize = 17.sp, color = Charcoal)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.height(240.dp).verticalScroll(rememberScrollState())) {
                    layers.forEach { layer ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(layer.id) }
                                .background(
                                    if (layer.id == current) Cream else Color.Transparent,
                                    RoundedCornerShape(10.dp),
                                )
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { onToggle(layer.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    if (layer.visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                    contentDescription = if (layer.visible) "إخفاء" else "إظهار",
                                    tint = if (layer.visible) Charcoal else Soft,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                layer.name,
                                fontSize = 14.sp,
                                color = if (layer.id == current) Accent else Charcoal,
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text("${layer.strokes.size}", fontSize = 11.sp, color = Soft)
                            IconButton(
                                onClick = { onDelete(layer.id) },
                                enabled = layers.size > 1,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "حذف الطبقة",
                                    tint = if (layers.size > 1) Soft else Soft.copy(alpha = 0.3f),
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text(
                        "طبقة جديدة",
                        fontSize = 14.sp,
                        color = Accent,
                        modifier = Modifier.clickable(onClick = onAdd).padding(8.dp),
                    )
                    Text(
                        "انتهى",
                        fontSize = 14.sp,
                        color = Charcoal,
                        modifier = Modifier.clickable(onClick = onClose).padding(8.dp),
                    )
                }
            }
        }
    }
}

/** A colour as hue, saturation and brightness, so the picker can move one of them at a time. */
fun toHsv(argb: Int): FloatArray {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val d = max - min
    val h = when {
        d == 0f -> 0f
        max == r -> 60f * (((g - b) / d) % 6f)
        max == g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }
    val s = if (max == 0f) 0f else d / max
    return floatArrayOf(if (h < 0) h + 360f else h, s, max)
}

fun fromHsv(hue: Float, saturation: Float, brightness: Float): Int {
    val c = brightness * saturation
    val x = c * (1 - abs(((hue / 60f) % 2f) - 1))
    val m = brightness - c
    val (r, g, b) = when {
        hue < 60f -> Triple(c, x, 0f)
        hue < 120f -> Triple(x, c, 0f)
        hue < 180f -> Triple(0f, c, x)
        hue < 240f -> Triple(0f, x, c)
        hue < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun channel(v: Float) = ((v + m) * 255f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
}

/** Where a touch on a slider falls, as a share from its start. The bar reads right to left, so the
 *  start of the track is its right edge. */
private fun sliderShare(px: Float, width: Float, pad: Float, rtl: Boolean): Float {
    val a = if (rtl) width - pad else pad
    val b = if (rtl) pad else width - pad
    if (abs(b - a) < 1f) return 0f
    return ((px - a) / (b - a)).coerceIn(0f, 1f)
}

/**
 * A slider of his pictures: the number rides on the knob, and the track under it is either a line of
 * dots — thickness — or a chequerboard that lets the colour's own transparency show, which is how
 * much of the page under a highlight stays visible.
 */
@Composable
internal fun ValueSlider(
    value: Float,
    onChange: (Float) -> Unit,
    chequer: Boolean = false,
    tint: Color = Color(0xFF4CD964),
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pad = with(LocalDensity.current) { 15.dp.toPx() }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .height(40.dp),
    ) {
        val knob = 30.dp
        val span = (maxWidth - knob).coerceAtLeast(1.dp)
        val f = value.coerceIn(0f, 1f)
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(rtl, pad) {
                    detectDragGestures(
                        onDragStart = { at -> onChange(sliderShare(at.x, size.width.toFloat(), pad, rtl)) },
                    ) { change, _ ->
                        onChange(sliderShare(change.position.x, size.width.toFloat(), pad, rtl))
                    }
                }
                .pointerInput(rtl, pad) {
                    detectTapGestures { at ->
                        onChange(sliderShare(at.x, size.width.toFloat(), pad, rtl))
                    }
                },
        ) {
            val cy = size.height / 2f
            val a = if (rtl) size.width - pad else pad
            val b = if (rtl) pad else size.width - pad
            val x = a + (b - a) * f
            val from = min(a, b)
            val to = max(a, b)
            if (chequer) {
                // The chequerboard is the page showing through: the ink over it is the alpha itself.
                val cell = 4.dp.toPx()
                val top = cy - 5.dp.toPx()
                var column = 0
                var cx = from
                while (cx < to) {
                    var row = 0
                    var cyy = top
                    while (cyy < top + 10.dp.toPx()) {
                        drawRect(
                            if ((column + row) % 2 == 0) Color(0xFF4A4A4E) else Color(0xFF6E6E73),
                            topLeft = Offset(cx, cyy),
                            size = androidx.compose.ui.geometry.Size(cell, cell),
                        )
                        cyy += cell
                        row++
                    }
                    cx += cell
                    column++
                }
            } else {
                val dots = 20
                for (i in 0..dots) {
                    drawCircle(
                        Color(0xFF6E6E73),
                        radius = 2.dp.toPx(),
                        center = Offset(from + (to - from) * i / dots, cy),
                    )
                }
            }
            val live = if (chequer) tint.copy(alpha = f.coerceIn(0.18f, 1f)) else tint
            drawLine(live, Offset(a, cy), Offset(x, cy), strokeWidth = 9.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(live, 13.dp.toPx(), Offset(x, cy))
            drawCircle(Color(0xFF3A3A3E), 13.dp.toPx(), Offset(x, cy), style = Stroke(1.5.dp.toPx()))
        }
        Box(
            Modifier
                .offset(x = span * f)
                .size(knob)
                .align(Alignment.CenterStart)
                .background(if (chequer) Color(0xFF3A3A3E) else tint, CircleShape)
                .border(1.5.dp, tint, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("${(f * 100).roundToInt()}", fontSize = 10.sp, color = Color.White)
        }
    }
}

/** The two highlighter tips of his picture: the broad one and the fine one, the one in his hand ringed. */
@Composable
private fun HighlighterNibs(nib: Nib, onNib: (Nib) -> Unit, tint: Color) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MarkerCard(true, nib != Nib.Pencil, tint, Modifier.weight(1f)) { onNib(Nib.Brush) }
        MarkerCard(false, nib == Nib.Pencil, tint, Modifier.weight(1f)) { onNib(Nib.Pencil) }
    }
}

/** One highlighter drawn as the pen itself, with the stroke it lays down above its tip. */
@Composable
private fun MarkerCard(
    broad: Boolean,
    selected: Boolean,
    tint: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .height(92.dp)
            .background(if (selected) CardChip else Color.Transparent, RoundedCornerShape(14.dp))
            .border(1.5.dp, if (selected) tint else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val bodyW = if (broad) w * 0.19f else w * 0.14f
            val cx = w / 2f
            val bodyTop = h * 0.46f
            drawRoundRect(
                Color(0xFF4A4A4E),
                topLeft = Offset(cx - bodyW / 2f, bodyTop),
                size = androidx.compose.ui.geometry.Size(bodyW, h * 0.46f),
                cornerRadius = CornerRadius(bodyW * 0.35f),
            )
            drawRect(
                Color(0xFF6E6E73),
                topLeft = Offset(cx - bodyW / 2f, bodyTop + h * 0.11f),
                size = androidx.compose.ui.geometry.Size(bodyW, h * 0.045f),
            )
            // The chisel: broad or fine, and always the colour in his hand.
            val tip = Path().apply {
                moveTo(cx - bodyW / 2f, bodyTop)
                lineTo(cx - bodyW / 2f - (if (broad) bodyW * 0.30f else bodyW * 0.12f), bodyTop - h * 0.15f)
                lineTo(cx + bodyW * 0.80f, bodyTop - h * 0.15f)
                lineTo(cx + bodyW / 2f, bodyTop)
                close()
            }
            drawPath(tip, tint)
            drawLine(
                tint,
                Offset(cx - w * 0.30f, h * 0.20f),
                Offset(cx + w * 0.12f, h * 0.20f),
                strokeWidth = if (broad) h * 0.075f else h * 0.032f,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** The two ways of drawing a selection: a free loop and a box, each drawn dotted as his picture has them. */
@Composable
private fun SelectGlyphRow(free: Boolean, onFree: (Boolean) -> Unit) {
    ChoiceRow("تحديد حر", selected = free) { onFree(true) }
    ChoiceRow("مستطيل", selected = !free) { onFree(false) }
}

/** «ضبط سمك النص»: three thicknesses, written as the letter they make thicker. */
@Composable
private fun TextWeightButtons(weight: Int, onWeight: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(2, 1, 0).forEach { level ->
            val active = weight == level
            Box(
                Modifier
                    .weight(1f)
                    .height(42.dp)
                    .background(if (active) CardChip else Color.Transparent, RoundedCornerShape(12.dp))
                    .border(
                        1.5.dp,
                        if (active) Color(0xFF4C8DFF) else Color(0xFF3A3A3E),
                        RoundedCornerShape(12.dp),
                    )
                    .clickable { onWeight(level) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "T",
                    fontSize = 18.sp,
                    color = CardInk,
                    fontWeight = when (level) {
                        2 -> FontWeight.Bold
                        1 -> FontWeight.Normal
                        else -> FontWeight.Light
                    },
                )
            }
        }
    }
}

/** The laser's three shapes, drawn as what they leave on the page. */
@Composable
private fun LaserShapes(shape: Int, onShape: (Int) -> Unit, tint: Color) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(0, 1, 2).forEach { index ->
            val active = shape == index
            Box(
                Modifier
                    .weight(1f)
                    .height(46.dp)
                    .background(if (active) CardChip else Color.Transparent, RoundedCornerShape(12.dp))
                    .clickable { onShape(index) },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(46.dp)) {
                    when (index) {
                        0 -> drawCircle(tint, 5.dp.toPx(), center = center)
                        1 -> drawLine(
                            tint,
                            Offset(size.width * 0.24f, size.height / 2f),
                            Offset(size.width * 0.76f, size.height / 2f),
                            strokeWidth = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        else -> drawLine(
                            tint,
                            Offset(size.width * 0.14f, size.height / 2f),
                            Offset(size.width * 0.86f, size.height / 2f),
                            strokeWidth = 7.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}
