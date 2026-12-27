package app.maktaba.reader.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.text.NumberFormat
import java.util.Locale

/**
 * What both readers share, whatever the page is made of: the bar at the top, the bar at the bottom
 * with the page and the progress line he can take hold of, the way full screen is done, and the one
 * rule that decides which way a page turns. A book supplies reflowable text with type and margins;
 * a document supplies a fixed page. Neither supplies its own version of any of this.
 */

/**
 * Whether the bars are up, and for how long after he last called for them. The screen does not keep
 * this itself: a surface that owns its own bars forgets them the moment it is rewritten, which is
 * exactly what happened when the document reader was replaced.
 */
class ReadingBars internal constructor(private val state: androidx.compose.runtime.MutableState<Boolean>) {
    val visible: Boolean get() = state.value
    fun toggle() { state.value = !state.value }
    fun reveal() { state.value = true }
    fun hide() { state.value = false }
}

@Composable
fun rememberReadingBars(startVisible: Boolean = true): ReadingBars {
    val state = remember { androidx.compose.runtime.mutableStateOf(startVisible) }
    LaunchedEffect(state.value) {
        if (state.value) {
            kotlinx.coroutines.delay(4_000)
            state.value = false
        }
    }
    return remember { ReadingBars(state) }
}

/**
 * The volume keys, routed from the activity to whichever reading surface is on screen. A surface
 * registers what a turn means for it and unregisters when it goes, so the key never reaches a
 * screen that is not there.
 */
object ReadingKeys {
    var turn: ((Boolean) -> Unit)? = null
}

/** The height the ruler keeps for itself, so the page is never laid out under it. */
val RULER_HEIGHT = 30.dp

fun percent(fraction: Float): String =
    NumberFormat.getPercentInstance(Locale.US).format(fraction.coerceIn(0f, 1f).toDouble())

/**
 * Full screen is the window's, not the screen's: the system bars step aside while he reads and come
 * back when he leaves, whatever the setting says afterwards.
 */
@Composable
fun FullscreenEffect(enabled: Boolean) {
    val view = LocalView.current
    LaunchedEffect(enabled, view) {
        val window = view.context.findActivity()?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (enabled) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            WindowCompat.setDecorFitsSystemWindows(window, true)
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    androidx.compose.runtime.DisposableEffect(view) {
        onDispose {
            val window = view.context.findActivity()?.window
            if (window != null) {
                WindowCompat.setDecorFitsSystemWindows(window, true)
                WindowCompat.getInsetsController(window, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
}

/**
 * Where a tap goes on a reading page, decided once for every format: the side the page comes from
 * goes forward, the other side goes back, and the middle brings the bars up or puts them away. It
 * is a layer, not a screen's own handler, so a new reading surface cannot be built without it.
 */
@Composable
fun ReadingTapArea(
    rtl: Boolean,
    onForward: () -> Unit,
    onBackward: () -> Unit,
    onToggleBars: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val forward = rememberUpdatedState(onForward)
    val backward = rememberUpdatedState(onBackward)
    val toggle = rememberUpdatedState(onToggleBars)
    Box(
        modifier
            .fillMaxSize()
            .pointerInput(rtl) {
                detectTapGestures { offset ->
                    // In an Arabic book the page that follows lies on the left, so the left side
                    // goes forward, exactly as the arrows under the page do.
                    val leftZone = offset.x < size.width * 0.3f
                    val rightZone = offset.x > size.width * 0.7f
                    val isForward = if (rtl) leftZone else rightZone
                    val isBackward = if (rtl) rightZone else leftZone
                    when {
                        isForward -> forward.value()
                        isBackward -> backward.value()
                        else -> toggle.value()
                    }
                }
            },
        content = content,
    )
}

/** The bar at the top: the way back, the title, and whatever the format needs beside them. */
@Composable
fun ReaderTopBar(
    title: String,
    onBack: () -> Unit,
    container: Color = Cream.copy(alpha = 0.97f),
    content: Color = Charcoal,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Surface(modifier = modifier.fillMaxWidth(), color = container) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    tint = content,
                )
            }
            Text(
                text = title,
                fontSize = 15.sp,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // The title yields before the buttons do: on a narrow bar it gives up its room
                // rather than squeezing the row of buttons into each other.
                modifier = Modifier.weight(1f, fill = false).padding(horizontal = 6.dp),
            )
            Spacer(Modifier.weight(1f, fill = false))
            // The buttons keep one gap between them and never shrink: the same in either way he
            // holds the phone, and the same when the bar is read right to left.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.wrapContentWidth(),
            ) {
                actions()
            }
        }
    }
}

/**
 * The bar at the bottom: the two ways to turn and, between them, the page he is on and how far
 * through the book he is. The counter is a door to «اذهب إلى صفحة» when the reader offers it.
 */
@Composable
fun ReaderBottomBar(
    position: Int,
    total: Int,
    fraction: Float,
    rtl: Boolean,
    onTurn: (Boolean) -> Unit,
    onGoToPage: (() -> Unit)? = null,
    container: Color = Cream.copy(alpha = 0.97f),
    content: Color = Charcoal,
    quiet: Color = Soft,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxWidth(), color = container) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // The right side holds the page before this one in an Arabic book.
            IconButton(onClick = { onTurn(!rtl) }) {
                Icon(Icons.Filled.ChevronRight, contentDescription = "السابق", tint = content)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (total > 1 && position > 0) {
                    Text(
                        text = "الصفحة $position من $total",
                        fontSize = 13.sp,
                        color = content,
                        modifier = if (onGoToPage != null) {
                            Modifier.clickable(onClick = onGoToPage).padding(horizontal = 6.dp)
                        } else {
                            Modifier.padding(horizontal = 6.dp)
                        },
                    )
                }
                Text(percent(fraction), fontSize = 11.sp, color = quiet)
            }
            IconButton(onClick = { onTurn(rtl) }) {
                Icon(Icons.Filled.ChevronLeft, contentDescription = "التالي", tint = content)
            }
        }
    }
}

/**
 * His progress bar: one thin line at the bottom edge, a mark every twentieth of the way, and a bead
 * where he is. The bead is his handle — he drags it to another place and the reader follows.
 */
@Composable
fun ProgressRuler(
    fraction: Float,
    big: Boolean,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    line: Color = Charcoal,
    bead: Color = Accent,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val seek = rememberUpdatedState(onSeek)
    val shown = (dragging ?: fraction).coerceIn(0f, 1f)
    Canvas(
        modifier
            .height(RULER_HEIGHT)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val width = size.width.toFloat().takeIf { it > 0f } ?: return@detectTapGestures
                    seek.value((offset.x / width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val width = size.width.toFloat().takeIf { it > 0f } ?: 1f
                        dragging = (offset.x / width).coerceIn(0f, 1f)
                    },
                    onDrag = { change, _ ->
                        val width = size.width.toFloat().takeIf { it > 0f } ?: 1f
                        dragging = (change.position.x / width).coerceIn(0f, 1f)
                        change.consume()
                    },
                    onDragEnd = {
                        val target = dragging
                        dragging = null
                        if (target != null) seek.value(target)
                    },
                    onDragCancel = { dragging = null },
                )
            },
    ) {
        val y = size.height - 5.dp.toPx()
        val hair = 1.dp.toPx()
        drawLine(
            color = line.copy(alpha = 0.28f),
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = hair,
        )
        val marks = 20
        for (i in 0..marks) {
            val x = size.width * i / marks
            val tall = i == 0 || i == marks || i % 5 == 0
            val half = if (tall) 4.dp.toPx() else 2.dp.toPx()
            drawLine(
                color = line.copy(alpha = if (tall) 0.45f else 0.25f),
                start = Offset(x, y - half),
                end = Offset(x, y + half),
                strokeWidth = hair,
            )
        }
        val radius = when {
            dragging != null -> 8.dp.toPx()
            big -> 6.dp.toPx()
            else -> 3.5.dp.toPx()
        }
        drawCircle(color = bead, radius = radius, center = Offset(size.width * shown, y))
    }
}

/**
 * «اذهب إلى صفحة»: he types a page and lands on it. A number past the end takes him to the last
 * page rather than refusing, and anything that is not a number says so in one line.
 */
@Composable
fun GoToPageDialog(pages: Int, onGo: (Int) -> Unit, onClose: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = CreamDeep,
        title = { Text("اذهب إلى صفحة", fontSize = 17.sp, color = Charcoal) },
        text = {
            Column {
                OutlinedTextField(
                    value = typed,
                    onValueChange = {
                        typed = it.filter { ch -> ch.isDigit() }
                        note = null
                    },
                    label = { Text("رقم الصفحة") },
                    singleLine = true,
                )
                note?.let {
                    Text(it, fontSize = 12.sp, color = Warn, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val wanted = typed.toIntOrNull()
                if (wanted == null || wanted < 1) {
                    note = "اكتب رقم صفحة."
                } else {
                    onGo(wanted.coerceAtMost(pages))
                    onClose()
                }
            }) { Text("اذهب", color = Accent) }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text("إلغاء", color = Soft) }
        },
    )
}

/** The activity a view lives in, through whatever context wrappers sit between them. */
internal fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
