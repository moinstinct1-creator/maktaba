package app.maktaba.reader.pdf

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Library
import app.maktaba.reader.ui.Accent
import app.maktaba.reader.ui.Charcoal
import app.maktaba.reader.ui.Cream
import app.maktaba.reader.ui.CreamDeep
import app.maktaba.reader.ui.MaktabaPalette
import app.maktaba.reader.ui.ProgressBar
import app.maktaba.reader.ui.Soft
import app.maktaba.reader.ui.Terracotta
import app.maktaba.reader.ui.isRightToLeft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Reading a PDF. A page of a document is a fixed picture, so nothing here reflows it: the page is
 * drawn as it is, it can be brought closer and moved about inside its own edges, and the bars carry
 * the page he is on and the way to another.
 *
 * Two ways to move through it, and they are different, not two names for one thing. «صفحات» shows
 * one page at a time and turns it; «تمرير» lays the whole document in one column and moves through
 * it continuously, the way a long page moves under the eye. It is drawn by Android's own PDF
 * renderer, so the app grows by no library and by no native code.
 */
@Composable
fun PdfReaderScreen(
    bookId: String,
    library: Library,
    prefs: app.maktaba.reader.ui.ReaderPrefs,
    onClose: () -> Unit,
) {
    val rtl = isRightToLeft(prefs.direction)
    val scrolling = prefs.pdfVertical
    val scope = rememberCoroutineScope()

    var book by remember(bookId) { mutableStateOf<Book?>(null) }
    LaunchedEffect(bookId) {
        // Opening a PDF counts as opening the book: it enters «يُقرأ» like any other.
        library.touch(bookId)
        book = library.book(bookId)
    }
    val loaded = book ?: run {
        Box(
            Modifier
                .fillMaxSize()
                .background(if (MaktabaPalette.night) Cream else Color(0xFF2A2A2A))
                .safeDrawingPadding(),
        ) {
            Text(
                "يفتح الملف…",
                color = Cream,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        return
    }

    val file = remember(loaded.id) { library.bookFile(loaded) }
    var renderer by remember(loaded.id) { mutableStateOf<PdfRenderer?>(null) }
    var descriptor by remember(loaded.id) { mutableStateOf<ParcelFileDescriptor?>(null) }
    var pages by remember(loaded.id) { mutableStateOf(loaded.totalPages) }
    var page by remember(loaded.id) { mutableStateOf(loaded.page.coerceAtLeast(0)) }
    var failure by remember(loaded.id) { mutableStateOf<String?>(null) }
    var barsVisible by remember { mutableStateOf(!prefs.fullscreen) }
    var settingsOpen by remember { mutableStateOf(false) }

    // «صفحات»: how close he has brought the page, and where he has moved it inside its edges.
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var locked by remember { mutableStateOf(false) }
    var lockedZoom by remember { mutableStateOf(1f) }

    var viewWidth by remember { mutableStateOf(0) }
    var viewHeight by remember { mutableStateOf(0) }

    val listState = rememberLazyListState()
    // One renderer, one page open at a time: PdfRenderer cannot be used from two places at once.
    val renderLock = remember { Mutex() }

    suspend fun draw(index: Int, width: Int): Bitmap? = renderLock.withLock {
        val engine = renderer ?: return@withLock null
        withContext(Dispatchers.IO) {
            runCatching {
                engine.openPage(index).use { pdfPage ->
                    val scale = (width.toFloat() / pdfPage.width).coerceIn(0.1f, 4f)
                    val w = (pdfPage.width * scale).toInt().coerceAtLeast(1)
                    val h = (pdfPage.height * scale).toInt().coerceAtLeast(1)
                    val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    Canvas(image).drawColor(android.graphics.Color.WHITE)
                    pdfPage.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    image
                }
            }.getOrNull()
        }
    }

    // The window itself, not only this screen: full screen means the system bars are gone and the
    // page reaches every edge, and the ground behind it is the page's own tone.
    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(prefs.fullscreen) {
        val window = (context as? Activity)?.window ?: (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (prefs.fullscreen) {
            window?.let { WindowCompat.setDecorFitsSystemWindows(it, false) }
            controller?.let {
                it.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                it.hide(WindowInsetsCompat.Type.systemBars())
            }
        } else {
            window?.let { WindowCompat.setDecorFitsSystemWindows(it, true) }
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            window?.let { WindowCompat.setDecorFitsSystemWindows(it, true) }
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun turn(forward: Boolean) {
        val target = if (forward) (page + 1).coerceAtMost(pages - 1) else (page - 1).coerceAtLeast(0)
        if (target == page) return
        page = target
        // In «تمرير» the column is the thing that moves, so a turn is a move of the column.
        if (scrolling) scope.launch { listState.animateScrollToItem(target) }
    }

    // The volume keys turn the page here as they do in a book, on the same rule the arrows use, so
    // a button can never disagree with a swipe or a zone.
    DisposableEffect(loaded.id, pages) {
        PdfKeys.turn = { forward -> turn(forward) }
        onDispose { PdfKeys.turn = null }
    }

    DisposableEffect(loaded.id) {
        onDispose {
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
            renderer = null
            descriptor = null
            // The copy made for reading is dropped with the screen; the book itself stays in his
            // folder and nothing of it is left in the app.
            library.releaseFile(loaded)
        }
    }

    LaunchedEffect(loaded.id) {
        runCatching {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            descriptor = fd
            renderer = PdfRenderer(fd)
            pages = renderer?.pageCount ?: 0
            if (page >= pages) page = 0
        }.onFailure { error ->
            failure = "تعذّر فتح هذا الملف. قد يكون تالفًا أو مقفلًا."
            library.note("pdf open failed for ${loaded.fileName}: ${error.message}")
        }
    }

    LaunchedEffect(page, pages) {
        if (pages > 0) {
            library.saveProgress(
                loaded.id,
                cfi = "pdf:$page",
                fraction = if (pages > 1) page.toFloat() / (pages - 1) else 0f,
                page = page,
                total = pages,
            )
        }
    }

    // A page he turned to arrives centred; the size he pinned is kept when he asked for it.
    LaunchedEffect(page) {
        pan = Offset.Zero
        if (locked && lockedZoom > 1f) zoom = lockedZoom
    }

    LaunchedEffect(barsVisible) {
        if (barsVisible) {
            delay(4000)
            barsVisible = false
        }
    }

    // Entering «تمرير» puts the column at the page he was on; from then the column leads and the
    // page number follows it.
    LaunchedEffect(scrolling) {
        if (scrolling && pages > 0) listState.scrollToItem(page.coerceIn(0, pages - 1))
    }
    LaunchedEffect(scrolling) {
        if (!scrolling) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }.collect { index ->
            if (index != page) page = index
        }
    }

    val ground = if (prefs.fullscreen) Color.White else if (MaktabaPalette.night) Cream else Color(0xFF2A2A2A)

    Box(
        Modifier
            .fillMaxSize()
            .background(ground)
            // In full screen the page uses the whole screen, camera cutout and curved edges
            // included; otherwise it keeps the safe area.
            .then(if (prefs.fullscreen) Modifier else Modifier.safeDrawingPadding())
            .onSizeChanged {
                viewWidth = it.width
                viewHeight = it.height
            },
    ) {
        val problem = failure
        if (problem != null) {
            Text(
                problem,
                color = if (prefs.fullscreen) Charcoal else Cream,
                fontSize = 15.sp,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        } else if (pages <= 0) {
            Text(
                "يفتح الملف…",
                color = if (prefs.fullscreen) Charcoal else Cream,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        } else if (scrolling) {
            // The whole document in one column: it moves as one long page, and a page is drawn only
            // when it comes into view.
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 6.dp),
            ) {
                items(count = pages) { index ->
                    ScrolledPage(
                        index = index,
                        width = viewWidth,
                        draw = { draw(index, viewWidth) },
                    )
                }
            }
        } else {
            val shown = bitmapFor(page, viewWidth, pages, ::draw)
            val fitted = remember(shown, viewWidth, viewHeight) {
                if (shown == null || shown.width == 0 || viewWidth == 0) Offset.Zero
                else {
                    val s = min(viewWidth.toFloat() / shown.width, viewHeight.toFloat() / shown.height)
                    Offset(shown.width * s, shown.height * s)
                }
            }
            val fittedNow = rememberUpdatedState(fitted)
            // What decides between moving the page and turning it is what is on screen, not a rule:
            // while the page is no larger than the screen a sideways drag turns it, and once it is
            // larger the same drag moves it.
            val largerThanScreen = fitted.x * zoom > viewWidth + 1f || fitted.y * zoom > viewHeight + 1f
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(pages, rtl) {
                        detectTapGestures { offset ->
                            // In an Arabic book the page that follows lies on the left, so the left
                            // side goes forward and the right side goes back, exactly as the two
                            // buttons under the page do.
                            val leftZone = offset.x < size.width * 0.3f
                            val rightZone = offset.x > size.width * 0.7f
                            val forward = if (rtl) leftZone else rightZone
                            val backward = if (rtl) rightZone else leftZone
                            when {
                                forward -> if (page < pages - 1) page++ else barsVisible = true
                                backward -> if (page > 0) page-- else barsVisible = true
                                else -> barsVisible = !barsVisible
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (shown != null && fitted.x > 0f) {
                    Image(
                        bitmap = shown.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .size(
                                with(LocalDensity.current) { fitted.x.toDp() },
                                with(LocalDensity.current) { fitted.y.toDp() },
                            )
                            .graphicsLayer(
                                scaleX = zoom,
                                scaleY = zoom,
                                translationX = pan.x,
                                translationY = pan.y,
                            )
                            // At his own size the page pans; at its fitted size a sideways drag
                            // turns it, so the habit he has with a book keeps working here.
                            .then(
                                if (!largerThanScreen) {
                                    Modifier.pointerInput(page, pages, rtl) {
                                        var travelled = 0f
                                        detectHorizontalDragGestures(
                                            onDragStart = { travelled = 0f },
                                            onDragEnd = {
                                                if (abs(travelled) > 56.dp.toPx()) {
                                                    turn(if (rtl) travelled > 0 else travelled < 0)
                                                }
                                            },
                                        ) { _, drag -> travelled += drag }
                                    }
                                } else {
                                    Modifier
                                },
                            )
                            .pointerInput(Unit) {
                                detectTransformGestures { _, panChange, gestureZoom, _ ->
                                    val next = (zoom * gestureZoom).coerceIn(1f, 6f)
                                    if (next <= 1.01f) {
                                        zoom = 1f
                                        pan = Offset.Zero
                                    } else {
                                        zoom = next
                                        if (locked) lockedZoom = next
                                        // He moves the page where he wants it, and it stays there:
                                        // the only limit is the page's own edge, never its middle.
                                        val roomX = ((fittedNow.value.x * next - viewWidth) / 2f).coerceAtLeast(0f)
                                        val roomY = ((fittedNow.value.y * next - viewHeight) / 2f).coerceAtLeast(0f)
                                        pan = Offset(
                                            (pan.x + panChange.x).coerceIn(-roomX, roomX),
                                            (pan.y + panChange.y).coerceIn(-roomY, roomY),
                                        )
                                    }
                                }
                            },
                    )
                } else {
                    Text("يُصوَّر…", color = Soft, fontSize = 13.sp)
                }
            }
        }

        // The lock stays over the page while the bars are hidden, so the size he pinned is still
        // reachable without bringing the bar back.
        if (!barsVisible && (locked || zoom > 1f)) {
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .background(
                        if (locked) Terracotta else Cream.copy(alpha = 0.92f),
                        RoundedCornerShape(20.dp),
                    )
                    .clickable {
                        if (locked) {
                            locked = false
                            zoom = 1f
                            pan = Offset.Zero
                        } else {
                            lockedZoom = zoom
                            locked = true
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                    contentDescription = if (locked) "الحجم مثبَّت" else "تثبيت الحجم",
                    tint = if (locked) Cream else Charcoal,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    if (locked) "مثبَّت" else "تثبيت",
                    fontSize = 12.sp,
                    color = if (locked) Cream else Charcoal,
                )
            }
        }

        if (barsVisible) {
            Surface(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                color = Cream.copy(alpha = 0.97f),
            ) {
                // The arrow stands alone at one end; the gear and the lock are grouped at the
                // other, with the title between them taking what is left and shortening itself
                // rather than pushing either group off the bar.
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Charcoal,
                        )
                    }
                    Text(
                        text = loaded.title,
                        fontSize = 15.sp,
                        color = Charcoal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    )
                    if (locked || zoom > 1f) {
                        Row(
                            Modifier
                                .background(
                                    if (locked) Terracotta else CreamDeep,
                                    RoundedCornerShape(20.dp),
                                )
                                .clickable {
                                    if (locked) {
                                        locked = false
                                        zoom = 1f
                                        pan = Offset.Zero
                                    } else {
                                        lockedZoom = zoom
                                        locked = true
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                contentDescription = if (locked) "الحجم مثبَّت" else "تثبيت الحجم",
                                tint = if (locked) Cream else Charcoal,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                if (locked) "مثبَّت" else "تثبيت",
                                fontSize = 12.sp,
                                color = if (locked) Cream else Charcoal,
                            )
                        }
                        Spacer(Modifier.size(4.dp))
                    }
                    IconButton(onClick = { settingsOpen = true }) {
                        Icon(
                            Icons.Outlined.Settings,
                            contentDescription = "إعدادات الصفحة",
                            tint = Charcoal,
                        )
                    }
                }
            }

            // The same bar the book reader carries, in the same order: the page, the two ways to
            // turn, the line of progress, the percentage.
            Surface(
                modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                color = Cream.copy(alpha = 0.97f),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (pages > 0) "صفحة ${page + 1} من $pages" else "",
                        fontSize = 12.sp,
                        color = Soft,
                    )
                    IconButton(onClick = { if (rtl) turn(true) else turn(false) }) {
                        Icon(Icons.Filled.ChevronLeft, contentDescription = "الصفحة السابقة", tint = Charcoal)
                    }
                    Spacer(Modifier.size(4.dp))
                    Box(Modifier.weight(1f)) {
                        ProgressBar(
                            if (pages > 1) page.toFloat() / (pages - 1) else 0f,
                            Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Text(
                        "${((if (pages > 1) page.toFloat() / (pages - 1) else 0f) * 100).roundToInt()}%",
                        fontSize = 12.sp,
                        color = Soft,
                    )
                    IconButton(onClick = { if (rtl) turn(false) else turn(true) }) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = "الصفحة التالية", tint = Charcoal)
                    }
                }
            }
        }
    }

    if (settingsOpen) {
        Dialog(onDismissRequest = { settingsOpen = false }) {
            Surface(shape = RoundedCornerShape(18.dp), color = CreamDeep) {
                Column(Modifier.padding(16.dp)) {
                    Text("إعدادات الصفحة", fontSize = 17.sp, color = Charcoal)
                    Spacer(Modifier.height(10.dp))
                    PageSettingRow(
                        title = "قفل التكبير",
                        subtitle = "يثبّت حجم الصفحة وهي تُقلَّب",
                        checked = locked,
                    ) { on ->
                        if (on && zoom > 1f) lockedZoom = zoom
                        locked = on
                    }
                    Text("طريقة العرض", fontSize = 14.sp, color = Soft)
                    app.maktaba.reader.ui.ChoiceField(
                        label = null,
                        options = listOf("pages" to "صفحات", "scroll" to "تمرير"),
                        current = prefs.pdfViewMode,
                    ) { prefs.choosePdfViewMode(it) }
                    Spacer(Modifier.height(6.dp))
                    PageSettingRow(
                        title = "وضع ملء الشاشة",
                        subtitle = "تشغل الصفحة الشاشة كلها",
                        checked = prefs.fullscreen,
                    ) { prefs.chooseFullscreen(it) }
                    Spacer(Modifier.height(10.dp))
                    Text("اتجاه التقليب", fontSize = 14.sp, color = Soft)
                    app.maktaba.reader.ui.ChoiceField(
                        label = null,
                        options = listOf(
                            "auto" to "تلقائي",
                            "rtl" to "من اليمين",
                            "ltr" to "من اليسار",
                        ),
                        current = prefs.direction,
                    ) { prefs.chooseDirection(it) }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(
                            "تمّ",
                            fontSize = 16.sp,
                            color = Accent,
                            modifier = Modifier
                                .clickable { settingsOpen = false }
                                .padding(8.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * The volume keys, from the activity that owns the window. A PDF is not a Readium book, so nothing
 * else was turning its pages: it answers for itself while it is on screen, and stays silent once it
 * is gone.
 */
object PdfKeys {
    var turn: ((Boolean) -> Unit)? = null
}

/** One page of the document inside the scrolling column, drawn when it comes into view. */
@Composable
private fun ScrolledPage(
    index: Int,
    width: Int,
    draw: suspend () -> Bitmap?,
) {
    var image by remember(index, width) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(index, width) {
        if (width > 0) image = draw()
    }
    val shown = image
    if (shown != null && shown.width > 0) {
        Image(
            bitmap = shown.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp),
        )
    } else {
        Box(
            Modifier
                .fillMaxWidth()
                .height(360.dp)
                .padding(vertical = 3.dp)
                .background(Color.White),
        )
    }
}

/**
 * The page as it stands for «صفحات»: drawn at the width of the screen and remembered, so turning
 * back to it is instant and a turn never waits on the renderer twice.
 */
@Composable
private fun bitmapFor(
    index: Int,
    width: Int,
    pages: Int,
    draw: suspend (Int, Int) -> Bitmap?,
): Bitmap? {
    var image by remember(index, width) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(index, width) {
        if (width > 0 && index in 0 until pages) image = draw(index, width)
    }
    return image
}

@androidx.compose.runtime.Composable
private fun PageSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = Charcoal)
            Text(subtitle, fontSize = 11.sp, color = Soft)
        }
        androidx.compose.material3.Checkbox(
            checked = checked,
            onCheckedChange = onChange,
            colors = androidx.compose.material3.CheckboxDefaults.colors(
                checkedColor = Accent,
                uncheckedColor = Soft,
            ),
        )
    }
}
