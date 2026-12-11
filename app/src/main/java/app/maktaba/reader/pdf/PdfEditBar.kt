package app.maktaba.reader.pdf

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Layers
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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

/** The tools a page of a document carries. A note app's text tools have no place on a page that is
 *  a picture: there is no text layer here to align, indent or re-font. */
enum class EditTool(val label: String) {
    Text("كتابة"),
    Pen("قلم"),
    Highlighter("مُبرِز"),
    Eraser("ممحاة"),
    Laser("مؤشر"),
    Select("تحديد"),
}

/** How the words in a box are set: their weight, their slant, their rule and where they sit. */
data class TextSet(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val align: Int = 0,
)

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
    textSet: TextSet = TextSet(),
    onTextSet: (TextSet) -> Unit = {},
    hasSelection: Boolean = false,
    onDeleteSelection: () -> Unit = {},
    onCopySelection: () -> Unit = {},
) {
    var pickingColour by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().background(CreamDeep)) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ToolButton(EditTool.Text, tool == EditTool.Text) { onTool(EditTool.Text) }
            ToolButton(EditTool.Pen, tool == EditTool.Pen) { onTool(EditTool.Pen) }
            ToolButton(EditTool.Highlighter, tool == EditTool.Highlighter) { onTool(EditTool.Highlighter) }
            ToolButton(EditTool.Eraser, tool == EditTool.Eraser) { onTool(EditTool.Eraser) }
            ToolButton(EditTool.Laser, tool == EditTool.Laser) { onTool(EditTool.Laser) }
            ToolButton(EditTool.Select, tool == EditTool.Select) { onTool(EditTool.Select) }
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onUndo, enabled = canUndo) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "تراجع",
                    tint = if (canUndo) Charcoal else Soft,
                )
            }
            IconButton(onClick = onRedo, enabled = canRedo) {
                Icon(
                    Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "إعادة",
                    tint = if (canRedo) Charcoal else Soft,
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onLayers) {
                Icon(Icons.Filled.Layers, contentDescription = "الطبقات", tint = Charcoal)
            }
            Text(
                "تمّ",
                fontSize = 15.sp,
                color = Accent,
                modifier = Modifier
                    .clickable(onClick = onDone)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }

        when (tool) {
            EditTool.Text -> {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SetButton("غ", textSet.bold, bold = true) { onTextSet(textSet.copy(bold = !textSet.bold)) }
                    SetButton("م", textSet.italic, italic = true) { onTextSet(textSet.copy(italic = !textSet.italic)) }
                    SetButton("ت", textSet.underline, underline = true) { onTextSet(textSet.copy(underline = !textSet.underline)) }
                    Spacer(Modifier.width(10.dp))
                    listOf("بداية" to 0, "وسط" to 1, "نهاية" to 2).forEach { (label, value) ->
                        Text(
                            label,
                            fontSize = 12.sp,
                            color = if (textSet.align == value) Cream else Charcoal,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onTextSet(textSet.copy(align = value)) }
                                .background(
                                    if (textSet.align == value) Accent else Cream,
                                    RoundedCornerShape(9.dp),
                                )
                                .padding(vertical = 7.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
                SizeRow(size, onSize)
                ColourRow(colour, onColour) { pickingColour = true }
            }
            EditTool.Laser -> {
                SizeRow(size, onSize)
                ColourRow(colour, onColour) { pickingColour = true }
            }
            EditTool.Select -> {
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
                            color = Charcoal,
                            modifier = Modifier
                                .clickable(onClick = onCopySelection)
                                .background(Cream, RoundedCornerShape(9.dp))
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                        Text("اسحب ما حدّدته لتحريكه", fontSize = 11.sp, color = Soft)
                    }
                    SizeRow(size, onSize)
                    ColourRow(colour, onColour) { pickingColour = true }
                } else {
                    Text(
                        "اسحب بإصبعك حول ما تريد تحديده من كتابتك",
                        fontSize = 12.sp,
                        color = Soft,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            EditTool.Pen -> {
                NibRow(nib, onNib)
                SizeRow(size, onSize)
                ColourRow(colour, onColour) { pickingColour = true }
                SwitchRow("تسوية الخطوط", "تجعل الخطّ المستقيم مستقيمًا لا متعرّجًا", straighten, onStraighten)
            }
            EditTool.Highlighter -> {
                SizeRow(size, onSize)
                ColourRow(colour, onColour) { pickingColour = true }
                SwitchRow("تسوية الخطوط", "تجعل الخطّ المستقيم مستقيمًا لا متعرّجًا", straighten, onStraighten)
            }
            EditTool.Eraser -> {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("ممحاة الخطوط", fontSize = 13.sp, color = Charcoal, modifier = Modifier.weight(1f))
                    Switch(
                        checked = !strokeEraser,
                        onCheckedChange = { onStrokeEraser(!it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Cream,
                            checkedTrackColor = Accent,
                            uncheckedThumbColor = Cream,
                            uncheckedTrackColor = Soft,
                        ),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (strokeEraser) "بالخط" else "بالمنطقة",
                        fontSize = 13.sp,
                        color = Soft,
                    )
                }
                SizeRow(size, onSize)
            }
        }
        Spacer(Modifier.height(4.dp))
    }

    if (pickingColour) {
        ColourDialog(colour, onPick = { onColour(it) }, onClose = { pickingColour = false })
    }
}

/** One letter that says what it does: غ for bold, م for italic, ت for underlined. */
@Composable
private fun SetButton(
    label: String,
    active: Boolean,
    bold: Boolean = false,
    italic: Boolean = false,
    underline: Boolean = false,
    onClick: () -> Unit,
) {
    val style = androidx.compose.ui.text.TextStyle(
        fontWeight = if (bold) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal,
        fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
        textDecoration = if (underline) androidx.compose.ui.text.style.TextDecoration.Underline else null,
        fontSize = 15.sp,
    )
    Text(
        label,
        style = style,
        color = if (active) Cream else Charcoal,
        modifier = Modifier
            .clickable(onClick = onClick)
            .background(if (active) Accent else Cream, RoundedCornerShape(9.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun ToolButton(tool: EditTool, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .background(if (active) Terracotta else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when (tool) {
                EditTool.Text -> Icons.Filled.TextFields
                EditTool.Pen -> Icons.Filled.Create
                EditTool.Highlighter -> Icons.Filled.BorderColor
                EditTool.Eraser -> Icons.Outlined.AutoFixNormal
                EditTool.Laser -> Icons.Filled.PlayArrow
                EditTool.Select -> Icons.Filled.CropFree
            },
            contentDescription = tool.label,
            tint = if (active) Cream else Charcoal,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            tool.label,
            fontSize = 13.sp,
            color = if (active) Cream else Charcoal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NibRow(nib: Nib, onNib: (Nib) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Nib.entries.forEach { item ->
            val active = item == nib
            Text(
                item.label,
                fontSize = 12.sp,
                color = if (active) Cream else Charcoal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onNib(item) }
                    .background(if (active) Accent else Cream, RoundedCornerShape(9.dp))
                    .padding(vertical = 7.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SizeRow(size: Float, onSize: (Float) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("−", fontSize = 18.sp, color = Soft)
        Slider(
            value = size,
            onValueChange = onSize,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            colors = maktabaSliderColors(),
        )
        Text("+", fontSize = 18.sp, color = Soft)
    }
}

@Composable
private fun ColourRow(colour: Int, onColour: (Int) -> Unit, onCustom: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        INK_COLOURS.forEach { value ->
            val active = value == colour
            Box(
                Modifier
                    .size(if (active) 26.dp else 22.dp)
                    .background(Color(value), CircleShape)
                    .border(
                        if (active) 2.dp else 1.dp,
                        if (active) Charcoal else Soft.copy(alpha = 0.5f),
                        CircleShape,
                    )
                    .clickable { onColour(value) },
                contentAlignment = Alignment.Center,
            ) {
                if (active) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = if (value == 0xFF1C1B18.toInt()) Cream else Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Box(
            Modifier
                .size(22.dp)
                .background(Color(colour), CircleShape)
                .border(1.dp, Accent, CircleShape)
                .clickable(onClick = onCustom),
        )
    }
}

@Composable
private fun SwitchRow(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = Charcoal)
            Text(note, fontSize = 10.sp, color = Soft)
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

/** «لوني»: a hue and a brightness, and the colour he lands on is his. */
@Composable
fun ColourDialog(initial: Int, onPick: (Int) -> Unit, onClose: () -> Unit) {
    val start = remember(initial) { toHsv(initial) }
    var hue by remember { mutableStateOf(start[0]) }
    var brightness by remember { mutableStateOf(start[2]) }
    val shown = fromHsv(hue, 0.85f, brightness)
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(18.dp), color = CreamDeep) {
            Column(Modifier.padding(16.dp)) {
                Text("لونٌ من عندك", fontSize = 17.sp, color = Charcoal)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .background(Color(shown), CircleShape)
                            .border(1.dp, Soft, CircleShape),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("اللون", fontSize = 13.sp, color = Soft)
                }
                Spacer(Modifier.height(8.dp))
                Text("الدرجة", fontSize = 12.sp, color = Soft)
                Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f, colors = maktabaSliderColors())
                Text("السطوع", fontSize = 12.sp, color = Soft)
                Slider(value = brightness, onValueChange = { brightness = it }, colors = maktabaSliderColors())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text(
                        "إلغاء",
                        fontSize = 15.sp,
                        color = Soft,
                        modifier = Modifier.clickable(onClick = onClose).padding(8.dp),
                    )
                    Text(
                        "اختيار",
                        fontSize = 15.sp,
                        color = Accent,
                        modifier = Modifier
                            .clickable {
                                onPick(shown)
                                onClose()
                            }
                            .padding(8.dp),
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
                        "تمّ",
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
