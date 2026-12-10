package app.maktaba.reader.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlin.math.roundToInt

/**
 * His own reading colours: the page and the writing, each picked by hand out of a spectrum, and one
 * strip that moves both of them lighter or darker together. Nothing is derived for him and nothing
 * is corrected behind his back — when the two colours sit too close, the page says so and leaves
 * them as he set them.
 */
@Composable
fun CustomColoursScreen(prefs: ReaderPrefs, onBack: () -> Unit) {
    var picking by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = {}, title = "ألوان القراءة", onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(6.dp))
            PagePreview(prefs)
            Spacer(Modifier.height(16.dp))
            ColourRow("لون الصفحة", prefs.customPageColour()) { picking = "page" }
            Spacer(Modifier.height(10.dp))
            ColourRow("لون الخط", prefs.customTextColour()) { picking = "text" }
            Spacer(Modifier.height(18.dp))
            ShiftStrip(prefs)
            Spacer(Modifier.height(16.dp))
            ContrastLine(prefs)
            Spacer(Modifier.height(24.dp))
        }
    }

    val which = picking
    if (which != null) {
        ColourPickerDialog(
            title = if (which == "page") "لون الصفحة" else "لون الخط",
            initial = if (which == "page") prefs.customPage else prefs.customText,
            onPick = { argb ->
                if (which == "page") prefs.chooseCustomPage(argb) else prefs.chooseCustomText(argb)
            },
            onDismiss = { picking = null },
        )
    }
}

/** A sheet of his page with a line of writing on it, in the two colours he has chosen. */
@Composable
private fun PagePreview(prefs: ReaderPrefs) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(prefs.customPageColour()))
            .padding(horizontal = 18.dp, vertical = 20.dp),
    ) {
        Text(
            "هذا مثالٌ لما تقرأه على هذه الصفحة، بلونِ الخطِّ الذي اخترتَه.",
            color = Color(prefs.customTextColour()),
            fontSize = 18.sp,
            lineHeight = 34.sp,
        )
    }
}

@Composable
private fun ColourRow(label: String, argb: Int, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(CreamDeep.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 16.sp, color = Charcoal, modifier = Modifier.weight(1f))
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .then(Modifier),
        )
        Spacer(Modifier.width(10.dp))
        Text("‹", fontSize = 20.sp, color = Soft)
    }
}

/**
 * One strip for lightening and darkening. It is a range, not a step: the strip itself runs from his
 * page colour darkened at one end to the same colour lightened at the other, and the handle is what
 * he moves along it. Both his colours move together, each along its own lightness.
 */
@Composable
private fun ShiftStrip(prefs: ReaderPrefs) {
    var width by remember { mutableStateOf(1f) }
    val page = prefs.customPage
    val steps = (-SHIFT_LIMIT..SHIFT_LIMIT step 10).map { Color(shiftedColour(page, it)) }
    val handle = (prefs.customShift + SHIFT_LIMIT).toFloat() / (SHIFT_LIMIT * 2)

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("تفتيح وتعتيم", fontSize = 16.sp, color = Charcoal, modifier = Modifier.weight(1f))
            Text(
                when {
                    prefs.customShift > 0 -> "أفتح ${prefs.customShift}٪"
                    prefs.customShift < 0 -> "أغمق ${-prefs.customShift}٪"
                    else -> "كما هو"
                },
                fontSize = 13.sp,
                color = Soft,
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(width) {
                    fun move(x: Float) {
                        val fraction = (x / width).coerceIn(0f, 1f)
                        prefs.chooseCustomShift((fraction * (SHIFT_LIMIT * 2) - SHIFT_LIMIT).roundToInt())
                    }
                    detectDragGestures(
                        onDragStart = { offset -> move(offset.x) },
                        onDrag = { change, _ -> move(change.position.x) },
                    )
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.horizontalGradient(steps))
                val x = (handle * size.width).coerceIn(8f, size.width - 8f)
                drawCircle(Color.White, radius = 11.dp.toPx(), center = Offset(x, size.height / 2f))
                drawCircle(
                    Color(0xFF2C2620),
                    radius = 11.dp.toPx(),
                    center = Offset(x, size.height / 2f),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }
    }
}

/**
 * How far apart his writing and his page are, said plainly. Below the line where the eye starts to
 * work, the page tells him so once and leaves his colours untouched.
 */
@Composable
private fun ContrastLine(prefs: ReaderPrefs) {
    val ratio = contrastRatio(prefs.customPageColour(), prefs.customTextColour())
    val shown = String.format("%.1f", ratio)
    Column(Modifier.fillMaxWidth()) {
        Text(
            "التباين بين الخطّ والصفحة: $shown",
            fontSize = 13.sp,
            color = Soft,
        )
        if (ratio < 4.5) {
            Spacer(Modifier.height(4.dp))
            Text(
                "الخطُّ خفيفٌ على هذه الصفحة؛ غيِّر أحد اللونين إن شئت.",
                fontSize = 13.sp,
                color = Warn,
            )
        }
    }
}

/**
 * A spectrum: hue along the bottom strip, saturation and brightness in the square above it. The
 * colour is handed back on every move, so the preview on the page behind changes as he drags.
 */
@Composable
private fun ColourPickerDialog(
    title: String,
    initial: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val start = remember { FloatArray(3).also { AndroidColor.colorToHSV(initial, it) } }
    var hue by remember { mutableStateOf(start[0]) }
    var saturation by remember { mutableStateOf(start[1]) }
    var brightness by remember { mutableStateOf(start[2]) }

    fun current(): Int = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness))

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(18.dp), color = CreamDeep) {
            Column(Modifier.padding(16.dp).width(300.dp)) {
                Text(title, fontSize = 17.sp, color = Charcoal)
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .pointerInput(hue) {
                            fun move(x: Float, y: Float) {
                                saturation = (x / size.width).coerceIn(0f, 1f)
                                brightness = (1f - y / size.height).coerceIn(0f, 1f)
                                onPick(current())
                            }
                            detectDragGestures(
                                onDragStart = { offset -> move(offset.x, offset.y) },
                                onDrag = { change, _ -> move(change.position.x, change.position.y) },
                            )
                        },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawRect(
                            Brush.horizontalGradient(
                                listOf(Color.White, Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))),
                            ),
                        )
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                        drawCircle(
                            Color.White,
                            radius = 8.dp.toPx(),
                            center = Offset(saturation * size.width, (1f - brightness) * size.height),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .pointerInput(Unit) {
                            fun move(x: Float) {
                                hue = ((x / size.width) * 359f).coerceIn(0f, 359f)
                                onPick(current())
                            }
                            detectDragGestures(
                                onDragStart = { offset -> move(offset.x) },
                                onDrag = { change, _ -> move(change.position.x) },
                            )
                        },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawRect(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Red, Color.Yellow, Color.Green,
                                    Color.Cyan, Color.Blue, Color.Magenta, Color.Red,
                                ),
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(current())),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "تمّ",
                        fontSize = 16.sp,
                        color = Accent,
                        modifier = Modifier
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}
