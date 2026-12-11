package app.maktaba.reader.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Library
import app.maktaba.reader.ui.Accent
import app.maktaba.reader.ui.Charcoal
import app.maktaba.reader.ui.Cream
import app.maktaba.reader.ui.CreamDeep
import app.maktaba.reader.ui.CustomColoursScreen
import app.maktaba.reader.ui.FullscreenEffect
import app.maktaba.reader.ui.GoToPageDialog
import app.maktaba.reader.ui.MaktabaPalette
import app.maktaba.reader.ui.ReaderBottomBar
import app.maktaba.reader.ui.ReaderTopBar
import app.maktaba.reader.ui.ReadingKeys
import app.maktaba.reader.ui.Soft
import app.maktaba.reader.ui.Terracotta
import app.maktaba.reader.ui.ThemeControl
import app.maktaba.reader.ui.isRightToLeft
import app.maktaba.reader.ui.paperFilter
import app.maktaba.reader.ui.paperInk
import app.maktaba.reader.ui.paperPage
import app.maktaba.reader.ui.rememberReadingBars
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
    val bars = rememberReadingBars()
    val barsVisible = bars.visible
    var settingsOpen by remember { mutableStateOf(false) }
    var coloursOpen by remember { mutableStateOf(false) }
    var goToPageOpen by remember { mutableStateOf(false) }

    // How close he has brought the page, and where he has moved it inside its edges.
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    // His lock, as he described it: it holds the sideways place the page is in, nothing else.
    var lockX by remember { mutableStateOf(false) }
    var heldX by remember { mutableStateOf(0f) }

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

    // The window itself, not only this screen: the shared rule does the same here as in a book.
    FullscreenEffect(prefs.fullscreen)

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
        ReadingKeys.turn = { forward -> turn(forward) }
        onDispose { ReadingKeys.turn = null }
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

    // A page he turned to arrives centred; the size he pinned is kept when he asked for it. In
    // «تمرير» the column keeps its place, so moving sideways inside a brought-closer page is not
    // undone every time another page comes into view.
    // Entering «تمرير» puts the column at the page he was on; from then the column leads and the
    // page number follows it. A closer page starts again from its own size in the new way of moving.
    LaunchedEffect(scrolling) {
        zoom = 1f
        pan = Offset.Zero
        lockX = false
        heldX = 0f
        if (scrolling && pages > 0) listState.scrollToItem(page.coerceIn(0, pages - 1))
    }
    LaunchedEffect(scrolling) {
        if (!scrolling) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }.collect { index ->
            if (index != page) page = index
        }
    }

    // His paper, from the same choice a book uses, laid over the page as a filter: the file itself
    // is never touched, and «نهار» hands back no filter at all so a plain page stays a plain page.
    val paperPage = prefs.paperPage()
    val paperInk = prefs.paperInk()
    val ground = Color(paperPage)
    val filter = remember(paperPage, paperInk) { paperFilter(paperPage, paperInk) }

    val shown = if (!scrolling) bitmapFor(page, viewWidth, pages, ::draw) else null
    val fitted = remember(shown, viewWidth, viewHeight) {
        if (shown == null || shown.width == 0 || viewWidth == 0) Offset.Zero
        else {
            val s = min(viewWidth.toFloat() / shown.width, viewHeight.toFloat() / shown.height)
            Offset(shown.width * s, shown.height * s)
        }
    }

    // The fitted size the gesture layer reads is the one the page has now, not the one it had when
    // the layer was first put in place: the first page arrives after it.
    val fittedNow by rememberUpdatedState(fitted)

    fun roomX(at: Float): Float =
        PdfPlacement.roomX(scrolling, at, fittedNow.x, viewWidth.toFloat())

    fun roomY(at: Float): Float =
        PdfPlacement.roomY(scrolling, at, fittedNow.y, viewHeight.toFloat())

    /** A movement of his finger, answered by the rule: the lock holds, the edges stop him. */
    fun drag(dx: Float, dy: Float) {
        pan = Offset(
            PdfPlacement.movedX(pan.x, dx, roomX(zoom), lockX, heldX),
            PdfPlacement.movedY(pan.y, dy, roomY(zoom)),
        )
    }

    /** Bringing the page closer, and moving it, are one act: both happen inside his own edges. */
    fun bring(factor: Float, by: Offset) {
        val target = PdfPlacement.zoomedTo(zoom, factor)
        if (target <= PdfPlacement.OWN_SIZE) {
            // Back at its own size there is nothing to hold, so the lock lets go by itself.
            zoom = 1f
            lockX = false
            heldX = 0f
            pan = Offset.Zero
            return
        }
        zoom = target
        val room = roomX(target)
        if (lockX) heldX = heldX.coerceIn(-room, room)
        pan = Offset(
            PdfPlacement.movedX(pan.x + by.x, 0f, room, lockX, heldX),
            PdfPlacement.movedY(pan.y + by.y, 0f, roomY(target)),
        )
    }

    /** Taking hold of the lock, or letting it go. It keeps the place the page is in right now. */
    fun toggleLock() {
        if (lockX) {
            lockX = false
        } else {
            heldX = pan.x
            lockX = true
        }
    }

    LaunchedEffect(page, scrolling) {
        // A page he turns to arrives centred up and down. The sideways place he locked stays his,
        // which is what keeps the lock from letting go every time he turns a page.
        val room = PdfPlacement.roomX(scrolling, zoom, fittedNow.x, viewWidth.toFloat())
        if (lockX) heldX = heldX.coerceIn(-room, room)
        pan = Offset(PdfPlacement.movedX(0f, 0f, room, lockX, heldX), 0f)
    }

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
            }
            // One layer for the whole surface, in both ways of moving: two fingers bring the page
            // closer and move it, one finger moves a closer page, a sideways drag turns a page that
            // is at its own size, and a tap anywhere brings the bars up or puts them away. There are
            // no side zones here — he asked for them gone — so nothing on this page can turn by
            // accident when he means only to look.
            .pointerInput(pages, rtl, scrolling) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var pinching = false
                    var travelled = Offset.Zero
                    var taken = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (event.changes.any { it.isConsumed }) taken = true
                        if (pressed.size >= 2) {
                            pinching = true
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                bring(zoomChange, panChange)
                                taken = true
                            }
                            event.changes.forEach { it.consume() }
                        } else if (!pinching) {
                            val change = pressed.first()
                            val delta = change.positionChange()
                            travelled += delta
                            if (PdfPlacement.holds(zoom)) {
                                // Which way the finger is going decides who follows it. In «تمرير»
                                // the column keeps its own up and down, so a finger going that way
                                // is left to it; only the sideways way is the page's. Taking both,
                                // as this did, froze the column the moment the page was brought
                                // closer, which is the lock he felt engaging by itself.
                                val way = PdfPlacement.direction(
                                    travelled.x,
                                    travelled.y,
                                    viewConfiguration.touchSlop,
                                )
                                if (PdfPlacement.movesPage(scrolling, way)) {
                                    drag(delta.x, if (scrolling) 0f else delta.y)
                                    change.consume()
                                    taken = true
                                }
                            }
                        }
                    }
                    if (!pinching && !taken) {
                        val slop = viewConfiguration.touchSlop
                        val sideways =
                            abs(travelled.x) > 56.dp.toPx() && abs(travelled.x) > abs(travelled.y)
                        when {
                            travelled.getDistance() < slop -> bars.toggle()
                            !scrolling && zoom <= 1.01f && sideways ->
                                turn(if (rtl) travelled.x > 0 else travelled.x < 0)
                        }
                    }
                }
            },
    ) {
        val problem = failure
        if (problem != null) {
            Text(
                problem,
                color = if (paperPage == 0xFFFFFFFF.toInt()) Charcoal else Cream,
                fontSize = 15.sp,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        } else if (pages <= 0) {
            Text(
                "يفتح الملف…",
                color = if (paperPage == 0xFFFFFFFF.toInt()) Charcoal else Cream,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        } else if (scrolling) {
            // The whole document in one column: it moves as one long page, and a page is drawn only
            // when it comes into view. Brought closer, the column keeps its scrolling and the finger
            // moves it sideways; the top of the page stays where the eye left it.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = zoom,
                        scaleY = zoom,
                        translationX = pan.x,
                        transformOrigin = TransformOrigin(0.5f, 0f),
                    ),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 6.dp),
                ) {
                    items(count = pages) { index ->
                        ScrolledPage(
                            index = index,
                            width = viewWidth,
                            paper = ground,
                            filter = filter,
                            draw = { draw(index, viewWidth) },
                        )
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (shown != null && fitted.x > 0f) {
                    Image(
                        bitmap = shown.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        colorFilter = filter,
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
                            ),
                    )
                } else {
                    Text("يُصوَّر…", color = Soft, fontSize = 13.sp)
                }
            }
        }

        // The lock stays over the page while the bars are hidden, so the size he pinned is still
        // reachable without bringing the bar back.
        if (!barsVisible && (lockX || PdfPlacement.holds(zoom))) {
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .background(
                        if (lockX) Terracotta else Cream.copy(alpha = 0.92f),
                        RoundedCornerShape(20.dp),
                    )
                    .clickable { toggleLock() }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (lockX) Icons.Filled.Lock else Icons.Filled.LockOpen,
                    contentDescription = if (lockX) "الموضع مثبَّت" else "تثبيت الموضع",
                    tint = if (lockX) Cream else Charcoal,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    if (lockX) "مثبَّت" else "تثبيت",
                    fontSize = 12.sp,
                    color = if (lockX) Cream else Charcoal,
                )
            }
        }

        if (barsVisible) {
            ReaderTopBar(
                title = loaded.title,
                onBack = onClose,
                modifier = Modifier.align(Alignment.TopCenter),
                actions = {
                    if (lockX || PdfPlacement.holds(zoom)) {
                        Row(
                            Modifier
                                .background(
                                    if (lockX) Terracotta else CreamDeep,
                                    RoundedCornerShape(20.dp),
                                )
                                .clickable { toggleLock() }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (lockX) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                contentDescription = if (lockX) "الموضع مثبَّت" else "تثبيت الموضع",
                                tint = if (lockX) Cream else Charcoal,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                if (lockX) "مثبَّت" else "تثبيت",
                                fontSize = 12.sp,
                                color = if (lockX) Cream else Charcoal,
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
                },
            )

            // The bar with the page and the way to another. The line he drags is not here: he asked
            // for it gone from a document, and the counter and the percentage stay as they are.
            ReaderBottomBar(
                position = page + 1,
                total = pages,
                fraction = if (pages > 1) page.toFloat() / (pages - 1) else 0f,
                rtl = rtl,
                onTurn = { forward -> turn(forward) },
                onGoToPage = { goToPageOpen = true },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    if (goToPageOpen) {
        GoToPageDialog(
            pages = pages,
            onGo = { wanted -> page = (wanted - 1).coerceIn(0, (pages - 1).coerceAtLeast(0)) },
            onClose = { goToPageOpen = false },
        )
    }

    if (coloursOpen) {
        Dialog(
            onDismissRequest = { coloursOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(Modifier.fillMaxSize()) {
                CustomColoursScreen(prefs) { coloursOpen = false }
            }
        }
    }

    if (settingsOpen) {
        Dialog(onDismissRequest = { settingsOpen = false }) {
            Surface(shape = RoundedCornerShape(18.dp), color = CreamDeep) {
                Column(
                    Modifier
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text("إعدادات الصفحة", fontSize = 17.sp, color = Charcoal)
                    Spacer(Modifier.height(10.dp))
                    PageSettingRow(
                        title = "قفل الموضع الأفقي",
                        subtitle = "يثبّت موضع الصفحة يمينًا ويسارًا، ويُقلَّب ويُحرَّك طولًا كما هو",
                        checked = lockX,
                    ) { on ->
                        if (on) {
                            heldX = pan.x
                            lockX = true
                        } else {
                            lockX = false
                        }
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
                    Spacer(Modifier.height(10.dp))
                    // The very control a book uses for its colours, with the same rows and the same
                    // names: one idea, one place to learn it. On a document the choice is laid over
                    // the page as a filter, so his file is never rewritten.
                    Text("المظهر", fontSize = 14.sp, color = Soft)
                    ThemeControl(prefs) { }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .clickable { coloursOpen = true }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "ألوان القراءة",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Charcoal,
                            modifier = Modifier.weight(1f),
                        )
                        Text("‹", fontSize = 18.sp, color = Soft)
                    }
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

/** One page of the document inside the scrolling column, drawn when it comes into view. */
@Composable
private fun ScrolledPage(
    index: Int,
    width: Int,
    paper: Color,
    filter: androidx.compose.ui.graphics.ColorFilter?,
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
            colorFilter = filter,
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
                .background(paper),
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

@Composable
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
