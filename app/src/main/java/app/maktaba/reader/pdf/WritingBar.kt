package app.maktaba.reader.pdf

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.FormatAlignRight
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatLineSpacing
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LineWeight
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.ui.Accent

/**
 * The writing bar of his picture: one strip under the page and over the keyboard, carrying every
 * thing a box of words can be told to do, and nothing about the pen. The mark on the far right is
 * the text's style; the one on the far left is the pen, which takes him back to drawing.
 *
 * A control that needs more than a press opens a card over the strip, the way the tool panels do,
 * so the strip itself stays one line whatever the width of the phone.
 */
private enum class WriteCard {
    None, Face, Align, Spacing, Weight, Size, Box, Colour,
}

@Composable
fun WritingBar(
    set: TextSet,
    onSet: (TextSet) -> Unit,
    size: Float,
    onSize: (Float) -> Unit,
    colour: Int,
    palette: List<Int>,
    kept: List<Int>,
    dropping: Boolean,
    onColour: (Int) -> Unit,
    onKeep: (Int) -> Unit,
    /** Which sets of colours he has turned on, a bit for each. */
    setsMask: Int,
    onSets: (Int) -> Unit,
    onEyedropper: () -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    canRedo: Boolean,
    onRedo: () -> Unit,
    /** «حذف»: the box in his hand goes, words and all. */
    onDelete: () -> Unit,
    onToPen: () -> Unit,
) {
    var card by remember { mutableStateOf(WriteCard.None) }
    var pickingColour by remember { mutableStateOf(false) }
    var pickingSets by remember { mutableStateOf(false) }
    val open: (WriteCard) -> Unit = { wanted -> card = if (card == wanted) WriteCard.None else wanted }
    val close: () -> Unit = { card = WriteCard.None }

    Column(Modifier.fillMaxWidth().background(EditCard)) {
        when (card) {
            WriteCard.None -> Unit
            WriteCard.Face -> WriteCardShell("نمط النص", close) {
                FaceRow(set.face) { chosen -> onSet(set.copy(face = chosen)) }
            }
            WriteCard.Align -> WriteCardShell("المحاذاة", close) {
                ChoiceRow("إلى اليمين", selected = set.align == 0) { onSet(set.copy(align = 0)) }
                ChoiceRow("في الوسط", selected = set.align == 1) { onSet(set.copy(align = 1)) }
                ChoiceRow("إلى اليسار", selected = set.align == 2) { onSet(set.copy(align = 2)) }
            }
            WriteCard.Spacing -> WriteCardShell("تباعد الأسطر", close) {
                // One bar from the tightest leading to the loosest, the value on the knob.
                ValueSlider(
                    value = ((set.spacing - 0.8f) / 1.4f).coerceIn(0f, 1f),
                    onChange = { onSet(set.copy(spacing = 0.8f + it * 1.4f)) },
                    tint = Accent,
                )
            }
            WriteCard.Weight -> WriteCardShell("سماكة الخط", close) {
                ChoiceRow("خفيف", selected = set.weight == 0) { onSet(set.copy(weight = 0)) }
                ChoiceRow("عادي", selected = set.weight == 1) { onSet(set.copy(weight = 1)) }
                ChoiceRow("عريض", selected = set.weight == 2) { onSet(set.copy(weight = 2)) }
            }
            WriteCard.Size -> WriteCardShell("حجم النص", close) {
                ValueSlider(value = size, onChange = onSize, tint = Accent)
            }
            WriteCard.Box -> WriteCardShell("نمط الصندوق", close) {
                ChoiceRow("بلا إطار", selected = set.boxStyle == 0) { onSet(set.copy(boxStyle = 0)) }
                ChoiceRow("إطار", selected = set.boxStyle == 1) { onSet(set.copy(boxStyle = 1)) }
                ChoiceRow("خلفية", selected = set.boxStyle == 2) { onSet(set.copy(boxStyle = 2)) }
            }
            WriteCard.Colour -> WriteCardShell("لون النص", close) {
                ColourRow(
                    colour = colour,
                    palette = palette,
                    kept = kept,
                    dropping = dropping,
                    onColour = onColour,
                    onEyedropper = onEyedropper,
                    onNew = { pickingColour = true },
                    onSets = { pickingSets = true },
                    onHint = {},
                )
            }
        }

        // One line of marks, in his picture's order, dragged either way so a narrow phone keeps
        // every one of them within reach.
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            WriteMark(Icons.Filled.TextFields, "نمط النص", card == WriteCard.Face) { open(WriteCard.Face) }
            WriteMark(Icons.Filled.FormatAlignRight, "إلى اليمين", set.align == 0) {
                onSet(set.copy(align = 0))
            }
            // His picture's second alignment mark carries a small arrow: pressing the mark aligns
            // to the left, the arrow opens the rest of the ways.
            Row(
                Modifier
                    .background(
                        if (set.align == 2) Accent.copy(alpha = 0.22f) else Color.Transparent,
                        RoundedCornerShape(10.dp),
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clickable { onSet(set.copy(align = 2)) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.FormatAlignLeft,
                        contentDescription = "إلى اليسار",
                        tint = if (set.align == 2) Accent else CardInk,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Box(
                    Modifier
                        .size(18.dp)
                        .clickable { open(WriteCard.Align) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = "بقية المحاذاة",
                        tint = CardSoft,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            WriteMark(Icons.Filled.FormatListBulleted, "قائمة نقطية", set.list == 1) {
                onSet(set.copy(list = if (set.list == 1) 0 else 1))
            }
            WriteMark(Icons.Filled.FormatListNumbered, "قائمة مرقمة", set.list == 2) {
                onSet(set.copy(list = if (set.list == 2) 0 else 2))
            }
            WriteMark(Icons.Filled.FormatLineSpacing, "تباعد الأسطر", card == WriteCard.Spacing) {
                open(WriteCard.Spacing)
            }
            WriteMark(Icons.Filled.FormatUnderlined, "تسطير", set.underline) {
                onSet(set.copy(underline = !set.underline))
            }
            WriteMark(Icons.Filled.FormatItalic, "مائل", set.italic) {
                onSet(set.copy(italic = !set.italic))
            }
            WriteMark(Icons.Filled.FormatBold, "عريض", set.weight == 2) {
                onSet(set.copy(weight = if (set.weight == 2) 1 else 2))
            }
            Spacer(Modifier.width(3.dp))
            WriteMark(Icons.AutoMirrored.Filled.Undo, "تراجع", false, canUndo, onUndo)
            WriteMark(Icons.AutoMirrored.Filled.Redo, "إعادة", false, canRedo, onRedo)
            Spacer(Modifier.width(3.dp))
            WriteMarkCaret(Icons.Filled.LineWeight, "سماكة الخط", card == WriteCard.Weight) {
                open(WriteCard.Weight)
            }
            WriteMarkCaret(Icons.Filled.FormatSize, "حجم النص", card == WriteCard.Size) {
                open(WriteCard.Size)
            }
            // His picture's box: a T standing in a frame of its own.
            Box(
                Modifier
                    .size(38.dp)
                    .clickable { open(WriteCard.Box) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width = 20.dp, height = 20.dp)
                        .border(
                            1.5.dp,
                            if (card == WriteCard.Box) Accent else CardInk,
                            RoundedCornerShape(3.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "T",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (card == WriteCard.Box) Accent else CardInk,
                    )
                }
            }
            WriteMark(Icons.Filled.FormatColorText, "لون النص", card == WriteCard.Colour) {
                open(WriteCard.Colour)
            }
            Spacer(Modifier.width(3.dp))
            WriteMark(Icons.Filled.DeleteOutline, "حذف المربع", false, true, onDelete)
            Spacer(Modifier.width(3.dp))
            // The pen, in a circle, as his picture ends the strip: it takes him back to drawing.
            Box(
                Modifier
                    .size(40.dp)
                    .border(1.5.dp, CardSoft.copy(alpha = 0.6f), CircleShape)
                    .clickable(onClick = onToPen),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Create,
                    contentDescription = "إلى الرسم",
                    tint = CardInk,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }

    WritingColourDialogs(
        pickingColour = pickingColour,
        pickingSets = pickingSets,
        colour = colour,
        kept = kept,
        onKeep = onKeep,
        onColour = onColour,
        setsMask = setsMask,
        onSets = onSets,
        onCloseColour = { pickingColour = false },
        onCloseSets = { pickingSets = false },
    )
}

@Composable
private fun WritingColourDialogs(
    pickingColour: Boolean,
    pickingSets: Boolean,
    colour: Int,
    kept: List<Int>,
    onKeep: (Int) -> Unit,
    onColour: (Int) -> Unit,
    setsMask: Int,
    onSets: (Int) -> Unit,
    onCloseColour: () -> Unit,
    onCloseSets: () -> Unit,
) {
    if (pickingColour) {
        InkColourDialog(
            initial = colour,
            kept = kept,
            onKeep = onKeep,
            onPick = onColour,
            onClose = onCloseColour,
        )
    }
    if (pickingSets) {
        ColourSetsDialog(
            initial = setsMask,
            onApply = {
                onSets(it)
                onCloseSets()
            },
            onClose = onCloseSets,
        )
    }
}

/** One mark of the strip, lit while what it does is in force. */
@Composable
private fun WriteMark(
    icon: ImageVector,
    name: String,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(38.dp)
            .background(
                if (active) Accent.copy(alpha = 0.22f) else Color.Transparent,
                RoundedCornerShape(10.dp),
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = name,
            tint = when {
                !enabled -> CardSoft.copy(alpha = 0.45f)
                active -> Accent
                else -> CardInk
            },
            modifier = Modifier.size(21.dp),
        )
    }
}

/** A mark that opens a card of its own: the mark and the small arrow his picture draws beside it. */
@Composable
private fun WriteMarkCaret(
    icon: ImageVector,
    name: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .background(
                if (active) Accent.copy(alpha = 0.22f) else Color.Transparent,
                RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = name,
            tint = if (active) Accent else CardInk,
            modifier = Modifier.size(21.dp),
        )
        Icon(
            Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = CardSoft,
            modifier = Modifier.size(15.dp),
        )
    }
}

/** The card a mark opens: its name, a corner to close it, and the control itself. */
@Composable
private fun WriteCardShell(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = CardChip,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Column(Modifier.padding(bottom = 6.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(32.dp).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "إغلاق",
                        tint = CardInk,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(title, fontSize = 14.sp, color = CardInk)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(32.dp))
            }
            content()
        }
    }
}
