package app.maktaba.reader.pdf

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.ui.window.Dialog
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Library
import app.maktaba.reader.ui.Accent
import app.maktaba.reader.ui.Charcoal
import app.maktaba.reader.ui.Cream
import app.maktaba.reader.ui.CreamDeep
import app.maktaba.reader.ui.MaktabaPalette
import app.maktaba.reader.ui.Soft
import app.maktaba.reader.ui.Terracotta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Reading a PDF. A PDF is a fixed page, so nothing here reflows it: the page is drawn as it is,
 * he can pinch to look closer, and the bars carry the page he is on and the way to another.
 * It is drawn by Android's own PDF renderer, so the app grows by no library and by no native code.
 */
@Composable
fun PdfReaderScreen(
    bookId: String,
    library: Library,
    prefs: app.maktaba.reader.ui.ReaderPrefs,
    onClose: () -> Unit,
) {
    // A page of a document has no face, no size and no line spacing to set, so this screen carries
    // only what a page image can obey: the direction pages turn, whether they turn with movement,
    // the size lock, and the full screen. It reads the same saved values the book reader does.
    val rtl = app.maktaba.reader.ui.isRightToLeft(prefs.direction)
    val vertical = prefs.pdfVertical
    val scope = rememberCoroutineScope()
    var book by remember(bookId) { mutableStateOf<Book?>(null) }
    LaunchedEffect(bookId) {
        // Opening a PDF counts as opening the book: it enters «يُقرأ» like any other.
        library.touch(bookId)
        book = library.book(bookId)
    }
    val loaded = book
    if (loaded == null) {
        // The book is read from the library first; until it arrives the screen says so instead of
        // staying empty.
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
    var bitmap by remember(loaded.id) { mutableStateOf<Bitmap?>(null) }
    var failure by remember(loaded.id) { mutableStateOf<String?>(null) }
    var barsVisible by remember { mutableStateOf(!prefs.fullscreen) }
    var settingsOpen by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(1f) }
    var panX by remember { mutableStateOf(0f) }
    var panY by remember { mutableStateOf(0f) }
    // The lock holds the size he chose while the pages turn under it. The scale is what is held,
    // not the framing: each page is centred afresh at that same size, so the letters stay the size
    // he picked even when the next page has different margins, and nothing is left showing blank.
    var locked by remember { mutableStateOf(false) }
    var lockedZoom by remember { mutableStateOf(1f) }
    // «تمرير»: the page moves under his finger inside the screen, and a pull past its end turns it.
    // scrollY is how far it has moved from its top.
    var scrollY by remember { mutableStateOf(0f) }
    var landAtBottom by remember { mutableStateOf(false) }

    var viewWidth by remember { mutableStateOf(0) }
    var viewHeight by remember { mutableStateOf(0) }

    // A page of a document arrives whole. When he asks for movement it slides in from the side the
    // page comes from, and when he does not it simply appears.
    val entry = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(page) {
        if (prefs.animatedTurns) {
            entry.snapTo(if (rtl) 1f else -1f)
            entry.animateTo(0f, androidx.compose.animation.core.tween(durationMillis = 170))
        } else {
            entry.snapTo(0f)
        }
    }

    fun turn(forward: Boolean) {
        if (forward) {
            if (page < pages - 1) page++
        } else {
            if (page > 0) page--
        }
    }

    fun clampPan() {
        val limitX = ((zoom - 1f) * viewWidth / 2f).coerceAtLeast(0f)
        val limitY = ((zoom - 1f) * viewHeight / 2f).coerceAtLeast(0f)
        panX = panX.coerceIn(-limitX, limitX)
        panY = panY.coerceIn(-limitY, limitY)
    }

    fun render(index: Int) {
        val engine = renderer ?: return
        if (index < 0 || index >= engine.pageCount) return
        scope.launch {
            val drawn = withContext(Dispatchers.IO) {
                runCatching {
                    engine.openPage(index).use { pdfPage ->
                        // Drawn a little larger than the screen so a closer look stays sharp,
                        // but never so large that his phone runs out of memory for one page.
                        val width = viewWidth.takeIf { it > 0 } ?: 1080
                        val scale = (width.toFloat() / pdfPage.width).coerceAtMost(3f)
                        val w = (pdfPage.width * scale).toInt().coerceAtLeast(1)
                        val h = (pdfPage.height * scale).toInt().coerceAtLeast(1)
                        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        val canvas = android.graphics.Canvas(image)
                        canvas.drawColor(android.graphics.Color.WHITE)
                        canvas.drawBitmap(
                            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                                pdfPage.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            },
                            null,
                            android.graphics.Rect(0, 0, w, h),
                            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
                        )
                        image
                    }
                }.getOrNull()
            }
            bitmap?.recycle()
            bitmap = drawn
        }
    }

    DisposableEffect(loaded.id) {
        onDispose {
            bitmap?.recycle()
            bitmap = null
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
            renderer = null
            descriptor = null
            // The copy made for reading is dropped with the screen; the book itself stays in his
            // folder and nothing of it is left in the app.
            library.releaseFile(loaded)
        }
    }

    LaunchedEffect(loaded.id, viewWidth) {
        if (viewWidth <= 0 || renderer != null) return@LaunchedEffect
        runCatching {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            descriptor = fd
            renderer = PdfRenderer(fd)
            pages = renderer?.pageCount ?: 0
            if (page >= pages) page = 0
            render(page)
        }.onFailure { error ->
            failure = "تعذّر فتح هذا الملف. قد يكون تالفًا أو مقفلًا."
            library.note("pdf open failed for ${loaded.fileName}: ${error.message}")
        }
    }

    LaunchedEffect(page) {
        // A page turn under the lock keeps the size he is reading at and centres the new page. The
        // size is never re-applied by a re-measure: that is what threw the page back to fitted
        // whenever the bars came and went.
        if (locked && lockedZoom > 1f) zoom = lockedZoom
        panX = 0f
        panY = 0f
        if (!vertical) scrollY = 0f
    }

    LaunchedEffect(page, viewWidth) {
        if (renderer != null) render(page)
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

    LaunchedEffect(barsVisible) {
        if (barsVisible) {
            delay(4000)
            barsVisible = false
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
                        // The size held is the one he is looking at when the lock is switched on; if
                        // the page is still fitted, the first pinch decides it.
                        if (on && zoom > 1f) lockedZoom = zoom
                        locked = on
                    }
                    PageSettingRow(
                        title = "تقليب متحرك",
                        subtitle = "تنتقل الصفحة بحركة لا فجأة",
                        checked = prefs.animatedTurns,
                    ) { prefs.chooseAnimatedTurns(it) }
                    // One way to say it: a page turns, or it scrolls. The vertical switch that used
                    // to sit here is gone; its saved value became «تمرير».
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

    Box(
        Modifier
            .fillMaxSize()
            .background(if (MaktabaPalette.night) Cream else Color(0xFF2A2A2A))
            // In full screen the page uses the whole screen, camera cutout and curved edges
            // included; otherwise it keeps the safe area.
            .then(if (prefs.fullscreen) Modifier else Modifier.safeDrawingPadding())
            // The size of the page area is measured here, on the screen itself. It used to be read
            // from the image, and the image only exists after the first page is drawn, so the
            // renderer waited for a width that could never arrive and the file never opened.
            .onSizeChanged {
                viewWidth = it.width
                viewHeight = it.height
            },
    ) {
        val shown = bitmap
        if (failure != null) {
            Text(
                failure.orEmpty(),
                color = Cream,
                fontSize = 15.sp,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        } else if (shown != null) {
            // In «تمرير» the page keeps its own height at the width of the screen, so it can be
            // longer than the screen and move inside it; in «صفحات» it is fitted whole, as before.
            val pageHeight = if (vertical && shown.width > 0) {
                viewWidth.toFloat() * shown.height / shown.width
            } else {
                viewHeight.toFloat()
            }
            val contentHeight = pageHeight * zoom
            val maxScroll = (contentHeight - viewHeight).coerceAtLeast(0f)
            val maxScrollNow = rememberUpdatedState(maxScroll)
            // Where the drawn page sits once it is scaled about its own middle and moved by his
            // finger: at the top of the screen when he is at its top, and further up as he reads.
            val scrollOffset = ((contentHeight - pageHeight) / 2f) +
                ((viewHeight - contentHeight).coerceAtLeast(0f) / 2f) - scrollY
            LaunchedEffect(page, shown, vertical) {
                // A page he turned into arrives at its top; a page he turned back to, at its end.
                scrollY = if (landAtBottom) maxScroll else 0f
                landAtBottom = false
            }
            Image(
                bitmap = shown.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .then(
                        if (vertical) {
                            Modifier
                                .fillMaxWidth()
                                .height(with(LocalDensity.current) { pageHeight.toDp() })
                        } else {
                            Modifier.fillMaxSize()
                        },
                    )
                    .graphicsLayer(
                        scaleX = zoom,
                        scaleY = zoom,
                        translationX = panX + if (vertical) 0f else entry.value * viewWidth * 0.3f,
                        translationY = if (vertical) scrollOffset + entry.value * viewHeight * 0.1f else panY,
                        alpha = 1f - kotlin.math.abs(entry.value) * 0.6f,
                    )
                    .pointerInput(zoom) {
                        if (zoom > 1f) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                val next = (zoom * gestureZoom).coerceIn(1f, 4f)
                                if (next <= 1.02f) {
                                    zoom = 1f
                                    panX = 0f
                                    panY = 0f
                                } else {
                                    zoom = next
                                    if (locked) lockedZoom = next
                                    panX += pan.x
                                    panY += pan.y
                                }
                            }
                        }
                    }
                    .pointerInput(zoom, rtl) {
                        detectTapGestures { offset ->
                            // In an Arabic book the page that follows lies on the left, so the left
                            // side goes forward and the right side goes back, exactly as the two
                            // buttons under the page do.
                            val leftZone = offset.x < size.width * 0.3f
                            val rightZone = offset.x > size.width * 0.7f
                            val forward = if (rtl) leftZone else rightZone
                            val backward = if (rtl) rightZone else leftZone
                            when {
                                // Free and zoomed: a tap puts the page back in the frame.
                                zoom > 1f && !locked -> {
                                    zoom = 1f
                                    panX = 0f
                                    panY = 0f
                                }
                                forward -> {
                                    if (page < pages - 1) page++ else barsVisible = true
                                }
                                backward -> {
                                    if (page > 0) page-- else barsVisible = true
                                }
                                else -> barsVisible = !barsVisible
                            }
                        }
                    }
                    // One finger: it moves the page while it is larger than the screen, and turns
                    // it when it is not. Under the lock the size is kept, so a sideways drag still
                    // turns and an up-and-down drag still scrolls the page he is looking at.
                    .pointerInput(zoom, rtl, locked, vertical, page, viewHeight) {
                        var travelledX = 0f
                        var travelledY = 0f
                        var past = 0f
                        detectDragGestures(
                            onDragStart = {
                                travelledX = 0f
                                travelledY = 0f
                                past = 0f
                            },
                            onDragEnd = {
                                val threshold = 56.dp.toPx()
                                val sideways = kotlin.math.abs(travelledX) > threshold &&
                                    kotlin.math.abs(travelledX) > kotlin.math.abs(travelledY)
                                val upright = kotlin.math.abs(travelledY) > threshold &&
                                    kotlin.math.abs(travelledY) > kotlin.math.abs(travelledX)
                                if (vertical) {
                                    // The page has moved under his finger for the whole drag; a pull
                                    // past its end is what turns it. The next page arrives at its
                                    // top, the one behind at its end, so he carries on the same way.
                                    when {
                                        past > threshold -> {
                                            if (page < pages - 1) {
                                                landAtBottom = false
                                                page++
                                            } else {
                                                barsVisible = true
                                            }
                                        }
                                        past < -threshold -> {
                                            if (page > 0) {
                                                landAtBottom = true
                                                page--
                                            } else {
                                                barsVisible = true
                                            }
                                        }
                                        // A sideways drag still turns, so his old habit works here too.
                                        sideways && (locked || zoom <= 1f) -> {
                                            turn(if (rtl) travelledX > 0 else travelledX < 0)
                                        }
                                    }
                                } else if (sideways && (locked || zoom <= 1f)) {
                                    turn(if (rtl) travelledX > 0 else travelledX < 0)
                                }
                            },
                        ) { change, dragAmount ->
                            travelledX += dragAmount.x
                            travelledY += dragAmount.y
                            if (vertical) {
                                // The page moves with his finger, and stops at its own top and end.
                                // What is left over is the pull that will turn it.
                                val wanted = scrollY - dragAmount.y
                                val clamped = wanted.coerceIn(0f, maxScrollNow.value)
                                past += wanted - clamped
                                scrollY = clamped
                                if (zoom > 1f) {
                                    val limitX = ((zoom - 1f) * viewWidth / 2f).coerceAtLeast(0f)
                                    panX = (panX + dragAmount.x).coerceIn(-limitX, limitX)
                                }
                            } else if (zoom > 1f) {
                                panX += dragAmount.x
                                panY += dragAmount.y
                                clampPan()
                            }
                            change.consume()
                        }
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, _, gestureZoom, _ ->
                            zoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                        }
                    },
            )
        } else {
            Text(
                "يفتح الملف…",
                color = Cream,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // With the bars hidden the lock still has to be reachable, so it stays over the page as a
        // small pill until the bar comes back and carries it.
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
                            panX = 0f
                            panY = 0f
                            scrollY = 0f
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
                        // The size he pinned, reachable while he is looking closely: its face says
                        // which state it is in, and one tap lets the page go.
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
                                        panX = 0f
                                        panY = 0f
                                        scrollY = 0f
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

            Surface(
                modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                color = Cream.copy(alpha = 0.97f),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = {
                            if (rtl) turn(false) else turn(true)
                        },
                    ) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = "السابق", tint = Charcoal)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (pages > 0) "الصفحة ${page + 1} من $pages" else "",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Charcoal,
                        )
                        Text(
                            text = if (pages > 0) {
                                java.text.NumberFormat.getPercentInstance(java.util.Locale.US)
                                    .format(if (pages > 1) page.toDouble() / (pages - 1) else 0.0)
                            } else {
                                ""
                            },
                            fontSize = 11.sp,
                            color = Accent,
                        )
                    }
                    IconButton(
                        onClick = {
                            if (rtl) turn(true) else turn(false)
                        },
                    ) {
                        Icon(Icons.Filled.ChevronLeft, contentDescription = "التالي", tint = Charcoal)
                    }
                }
            }
        }
    }
}

/**
 * One setting of a page of a document. Only what acts on a page image is offered here: a face, a
 * size or a line height would be promises this screen cannot keep.
 */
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
            Text(title, fontSize = 15.sp, color = Charcoal)
            Text(subtitle, fontSize = 12.sp, color = Soft)
        }
        androidx.compose.material3.Checkbox(
            checked = checked,
            onCheckedChange = onChange,
            colors = androidx.compose.material3.CheckboxDefaults.colors(
                checkedColor = Terracotta,
                uncheckedColor = Soft,
                checkmarkColor = Cream,
            ),
        )
    }
}
