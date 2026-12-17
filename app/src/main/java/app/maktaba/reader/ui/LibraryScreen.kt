package app.maktaba.reader.ui

import androidx.compose.ui.graphics.ColorFilter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.R
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Library
import app.maktaba.reader.data.libraryMaintenanceDone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** A file that did not make it in, with the sentence that says why. */
private data class Rejected(val name: String, val reason: String)

@Composable
fun LibraryScreen(
    library: Library,
    prefs: ReaderPrefs,
    onOpen: (String) -> Unit,
    onMenu: () -> Unit,
    outsideFailure: String? = null,
    onDismissOutsideFailure: () -> Unit = {},
) {
    val listView = prefs.libraryView == "list"
    val scope = rememberCoroutineScope()
    // «يُقرأ» lists what he opened, not what he imported: importing is not reading.
    val books by library.started.collectAsState(initial = emptyList())
    val everything by library.books.collectAsState(initial = emptyList())
    val continueReading by library.continueReading.collectAsState(initial = null)
    var message by remember { mutableStateOf<String?>(null) }
    var rejected by remember { mutableStateOf<List<Rejected>>(emptyList()) }
    var menuFor by remember { mutableStateOf<Book?>(null) }
    // A selection he makes in the list: a long press starts it, taps add and remove, and
    // «إزالة من القائمة» applies to exactly those books and to no others.
    // A PDF added before the covers change gets its first page drawn once, the first time the
    // library is seen. Books that already have a cover cost nothing.
    //
    // Both passes are heavy on the storage and one of them deletes files, so they wait for the
    // first answer from the database — the list is never emptied while they run — and they happen
    // once per run of the app, not on every coming back to the library.
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { library.books.first() }
        loaded = true
        if (libraryMaintenanceDone) return@LaunchedEffect
        libraryMaintenanceDone = true
        runCatching { library.fillMissingPdfCovers() }
        // An older build copied every book it scanned into the app. Those copies are given back
        // once, on the first look at the library, so an install that grew to gigabytes comes down.
        runCatching { library.freeRedundantCopies() }
    }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var removed by remember { mutableStateOf<List<String>>(emptyList()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNullOrEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            var done = 0
            val bad = ArrayList<Rejected>()
            for (uri in uris) {
                val name = library.displayName(uri).ifBlank { "ملف" }
                val result = library.import(uri)
                if (result.isSuccess) {
                    done++
                } else {
                    bad += Rejected(name, result.exceptionOrNull()?.message ?: "تعذّرت الإضافة.")
                }
            }
            message = when {
                done == 1 && bad.isEmpty() -> "أُضيف الكتاب"
                done > 1 && bad.isEmpty() -> "أُضيف $done كتب"
                done == 1 -> "أُضيف كتاب، وتعذّر فتح ملف"
                done > 1 -> "أُضيف $done كتب، وتعذّر فتح ملفات"
                else -> null
            }
            rejected = bad
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        if (selection.isEmpty()) {
            TopBar(
                onMenu = onMenu,
                title = "يُقرأ",
                onAdd = { picker.launch(arrayOf("*/*")) },
                // The way between the two views sits beside the add button, and the choice is kept
                // in the app's own settings, so it is the same view the next time he opens it.
                trailing = { LayoutToggle(prefs) },
            )
        } else {
            // While he is choosing, the bar carries the choice: how many, all of them, the action
            // itself, and a way out that loses nothing.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${selection.size} محدَّد",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Charcoal,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "تحديد الكل",
                    fontSize = 13.sp,
                    color = Accent,
                    modifier = Modifier
                        .clickable { selection = books.map { it.id }.toSet() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
                Text(
                    "إزالة من القائمة",
                    fontSize = 13.sp,
                    color = Cream,
                    modifier = Modifier
                        .background(Terracotta, RoundedCornerShape(10.dp))
                        .clickable {
                            val ids = selection.toList()
                            scope.launch {
                                library.leaveReadingList(ids)
                                removed = ids
                                selection = emptySet()
                                message = "أُزيل ${ids.size} من «يُقرأ»."
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
                Text(
                    "إلغاء",
                    fontSize = 13.sp,
                    color = Soft,
                    modifier = Modifier
                        .clickable { selection = emptySet() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }

        message?.let {
            Text(
                it,
                Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = Soft,
            )
        }

        // The removal is undoable rather than guarded by a question: nothing fires by accident
        // that cannot be put back in one tap.
        if (removed.isNotEmpty()) {
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "تراجع",
                    fontSize = 13.sp,
                    color = Accent,
                    modifier = Modifier
                        .clickable {
                            val ids = removed
                            removed = emptyList()
                            message = "أُعيدت إلى «يُقرأ»."
                            scope.launch { library.restoreReadingList(ids) }
                        }
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                )
            }
        }

        if (rejected.isNotEmpty() || outsideFailure != null) {
            ImportProblems(
                rejected = rejected,
                outside = outsideFailure,
                onDismiss = {
                    rejected = emptyList()
                    onDismissOutsideFailure()
                },
            )
        }

        if (books.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.lockup),
                        colorFilter = if (MaktabaPalette.night) ColorFilter.tint(MarkInk) else null,
                        contentDescription = "المكتبة",
                        modifier = Modifier.width(150.dp),
                    )
                    Spacer(Modifier.height(20.dp))
                    Text(
                        when {
                            // (the first answer from the database has not come yet: it is reading,
                            // not empty, and saying "no books" first made books look lost)
                            !loaded -> "يُقرأ…"
                            everything.isEmpty() -> "لا كتب في المكتبة بعد"
                            else -> "لا كتب في «يُقرأ» بعد"
                        },
                        fontSize = 17.sp,
                        color = Charcoal,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("اضغط + واختر ملف EPUB من هاتفك", color = Soft)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "أو من مدير الملفات: اضغط الكتاب واختر «فتح باستخدام» ← المكتبة",
                        color = Soft,
                        fontSize = 13.sp,
                    )
                }
            }
        } else if (listView) {
            // One book a row, with what the book says about itself beside it.
            Column(Modifier.fillMaxSize()) {
            if (continueReading != null) {
                ContinueCard(continueReading!!, onOpen) { menuFor = continueReading }
                Spacer(Modifier.height(6.dp))
            }
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                listItems(books, key = { it.id }) { book ->
                    BookRow(
                        book = book,
                        selected = book.id in selection,
                        onOpen = {
                            if (selection.isEmpty()) {
                                onOpen(book.id)
                            } else {
                                selection = if (book.id in selection) {
                                    selection - book.id
                                } else {
                                    selection + book.id
                                }
                            }
                        },
                        onLongPress = {
                            if (selection.isEmpty()) selection = setOf(book.id) else menuFor = book
                        },
                        onMenu = { menuFor = book },
                    )
                }
            }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
            // The book he was last in takes the whole width and stands above the shelf, so the
            // books scroll under it instead of carrying it away.
            if (continueReading != null) {
                ContinueCard(continueReading!!, onOpen) { menuFor = continueReading }
                Spacer(Modifier.height(6.dp))
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(books, key = { it.id }) { book ->
                    BookCell(
                        book = book,
                        selected = book.id in selection,
                        onOpen = {
                            if (selection.isEmpty()) {
                                onOpen(book.id)
                            } else {
                                selection = if (book.id in selection) {
                                    selection - book.id
                                } else {
                                    selection + book.id
                                }
                            }
                        },
                        onLongPress = {
                            // A long press starts the selection; once it is running, a long press
                            // still opens that book's own menu.
                            if (selection.isEmpty()) selection = setOf(book.id) else menuFor = book
                        },
                        onMenu = { menuFor = book },
                    )
                }
            }
            }
        }
    }

    // A long press on a book opens its menu: what the file says about it, its marks, its
    // collections, and the way to remove it.
    BookMenuHost(library, menuFor, selection) { menuFor = null }
}

@Composable
internal fun TopBar(
    onMenu: () -> Unit,
    title: String,
    onAdd: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "رجوع",
                tint = Charcoal,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onBack)
                    .padding(8.dp)
                    .size(22.dp),
            )
        } else {
            Icon(
                Icons.Filled.Menu,
                contentDescription = "القائمة",
                tint = Charcoal,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onMenu)
                    .padding(8.dp)
                    .size(22.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        // «المكتبة» set in the lettering of his own wordmark, not in a UI typeface.
        Image(
            painter = painterResource(R.drawable.wordmark),
            colorFilter = if (MaktabaPalette.night) ColorFilter.tint(MarkInk) else null,
            contentDescription = "المكتبة",
            modifier = Modifier.height(26.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(title, fontSize = 15.sp, color = Accent)
        Spacer(Modifier.weight(1f))
        if (onAdd != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .size(38.dp)
                    .background(CreamDeep, CircleShape)
                    .clickable(onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = "أضف كتابًا",
                    tint = Charcoal,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            trailing()
        }
    }
}

/**
 * What did not come in, file by file, in Arabic, and it stays until he closes it.
 * A bare count tells him nothing about which file or why.
 */
@Composable
private fun ImportProblems(
    rejected: List<Rejected>,
    outside: String?,
    onDismiss: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .background(CreamDeep, RoundedCornerShape(14.dp))
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
    ) {
        if (outside != null) {
            Text(outside, fontSize = 13.sp, color = Charcoal)
            Spacer(Modifier.height(8.dp))
        }
        for (item in rejected) {
            Text(
                "«${item.name}»",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Charcoal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(item.reason, fontSize = 12.sp, color = Soft)
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("حسنًا", color = Accent) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueCard(book: Book, onOpen: (String) -> Unit, onMenu: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(CreamDeep, RoundedCornerShape(18.dp))
            .combinedClickable(onClick = { onOpen(book.id) }, onLongClick = onMenu)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("متابعة القراءة", fontSize = 13.sp, color = Soft)
            Spacer(Modifier.height(2.dp))
            Text(
                book.title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Charcoal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${(book.fraction * 100).roundToInt()}%",
                    fontSize = 15.sp,
                    color = Charcoal,
                )
                Spacer(Modifier.width(10.dp))
                ProgressLine(book.fraction, Modifier.weight(1f), track = Cream)
            }
        }
        Spacer(Modifier.width(14.dp))
        Cover(
            path = book.coverFile,
            title = book.title,
            author = book.author,
            modifier = Modifier
                .width(66.dp)
                .aspectRatio(2f / 3f)
                .shadow(6.dp, RoundedCornerShape(8.dp))
                .clip(RoundedCornerShape(8.dp)),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
/**
 * One book as a row: its cover small at the side, and beside it the book's own facts — the title,
 * the author, how far he has read, where he stopped, and what the file is.
 */
@Composable
internal fun BookRow(
    book: Book,
    selected: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onMenu: () -> Unit = onLongPress,
) {
    val percent = (book.fraction.coerceIn(0f, 1f) * 100f).toInt()
    val where = when {
        book.finished -> "بُلِغ آخرُه"
        book.totalPages > 0 -> "الصفحة ${(book.page + 1).coerceAtMost(book.totalPages)} من ${book.totalPages}"
        book.fraction > 0f -> "$percent٪"
        else -> "في أوّله"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                if (selected) terracottaWash(0.16f) else Panel,
                RoundedCornerShape(14.dp),
            )
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // One tap to this book's own actions. It is drawn here, at the edge of the row, so it is
        // found without a gesture he has to guess at.
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .clickable(onClick = onMenu),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = "أفعال الكتاب",
                tint = Charcoal,
                modifier = Modifier.size(20.dp),
            )
        }
        Box {
            Cover(
                path = book.coverFile,
                title = book.title,
                author = book.author,
                modifier = Modifier
                    .width(58.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(8.dp)),
            )
            if (selected) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(terracottaWash(0.28f), RoundedCornerShape(8.dp)),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                book.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Charcoal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (book.author.isNotEmpty()) {
                Text(
                    book.author,
                    fontSize = 12.sp,
                    color = Soft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(7.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(CreamDeep, RoundedCornerShape(2.dp)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(book.fraction.coerceIn(0f, 1f))
                        .height(4.dp)
                        .background(Terracotta, RoundedCornerShape(2.dp)),
                )
            }
            Spacer(Modifier.height(5.dp))
            Text(
                listOf(where, "$percent٪", book.format).filter { it.isNotBlank() }.joinToString(" · "),
                fontSize = 11.sp,
                color = Soft,
            )
        }
        if (book.favorite) {
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Filled.Star,
                contentDescription = "في المفضلة",
                tint = Accent,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
internal fun BookCell(
    book: Book,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onMenu: () -> Unit = onLongPress,
    selected: Boolean = false,
) {
    Column {
        Box {
            Cover(
                path = book.coverFile,
                title = book.title,
                author = book.author,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .shadow(7.dp, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .combinedClickable(onClick = onOpen, onLongClick = onLongPress),
            )
            // One tap to the book's own actions, on every book. A long press still starts a
            // selection; this is for the actions he was looking for and could not find.
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .size(30.dp)
                    .background(Cream.copy(alpha = 0.92f), CircleShape)
                    .clickable(onClick = onMenu),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = "أفعال الكتاب",
                    tint = Charcoal,
                    modifier = Modifier.size(18.dp),
                )
            }
            // His favourite mark, on the book itself, so he sees it from the shelf without opening
            // anything.
            if (book.favorite) {
                Box(
                    Modifier
                        .padding(6.dp)
                        .size(26.dp)
                        .background(Cream.copy(alpha = 0.92f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = "في المفضلة",
                        tint = Accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            // While he is choosing, a chosen book says so on its own cover.
            if (selected) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(terracottaWash(0.28f), RoundedCornerShape(10.dp)),
                )
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                        .background(Terracotta, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "محدَّد",
                        tint = Cream,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            book.title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = Charcoal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (book.author.isNotEmpty()) {
            Text(
                book.author,
                fontSize = 12.sp,
                color = Soft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        ProgressLine(book.fraction, Modifier.fillMaxWidth())
    }
}

/**
 * His progress bar, as he drew it: a thin capsule of pale cream, and the read part a capsule of the
 * same weight at the reading start, so the bar reads as one piece and not as a line with a bead on
 * it. The shelf sits on cream and the «متابعة القراءة» card on a deeper cream, so the track is the
 * lighter of the two in each place.
 */
@Composable
private fun ProgressLine(
    fraction: Float,
    modifier: Modifier = Modifier,
    track: Color = CreamDeep,
) {
    val safe = fraction.coerceIn(0f, 1f)
    Canvas(modifier.height(BAR_HEIGHT)) {
        val height = size.height
        val radius = height / 2f
        drawRoundRect(
            color = track,
            size = Size(size.width, height),
            cornerRadius = CornerRadius(radius, radius),
        )
        if (safe > 0f) {
            // Never thinner than its own height: a page read is a mark, not a sliver.
            val filled = (size.width * safe).coerceAtLeast(height)
            drawRoundRect(
                color = BookProgress,
                topLeft = Offset(size.width - filled, 0f),
                size = Size(filled, height),
                cornerRadius = CornerRadius(radius, radius),
            )
        }
    }
}

private val BAR_HEIGHT = 4.dp

/**
 * The page a window opens. A window he made carries the name he typed in the top bar and the words
 * he wrote about what it is for; nothing else is put there. A built-in window he has not described
 * yet carries its name and its symbol, and no sentence of ours.
 */
@Composable
fun WindowPage(
    window: Window,
    onMenu: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = onMenu, title = window.label)
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(72.dp)
                    .background(CreamDeep, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    WindowIcons.of(window.icon),
                    contentDescription = null,
                    tint = Accent,
                    modifier = Modifier.size(34.dp),
                )
            }
            if (window.description.isNotBlank()) {
                Spacer(Modifier.height(18.dp))
                Text(
                    window.description,
                    fontSize = 16.sp,
                    color = Charcoal,
                    textAlign = TextAlign.Center,
                    lineHeight = 26.sp,
                )
            }
        }
    }
}
