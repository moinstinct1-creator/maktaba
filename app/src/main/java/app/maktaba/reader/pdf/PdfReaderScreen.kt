package app.maktaba.reader.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Edit
import app.maktaba.reader.R
import app.maktaba.reader.ui.AMIRI_REGULAR
import app.maktaba.reader.data.Bookmark
import app.maktaba.reader.data.Bookmarks
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.window.Popup
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import app.maktaba.reader.data.Dictionaries
import app.maktaba.reader.ui.RootLine
import app.maktaba.reader.ui.shownRoot
import app.maktaba.reader.data.OcrLog
import app.maktaba.reader.data.OcrModels
import app.maktaba.reader.data.OcrText
import app.maktaba.reader.data.PdfMarks
import app.maktaba.reader.ocr.OcrEngine
import app.maktaba.reader.ocr.OcrExport
import app.maktaba.reader.ocr.PageOcr
import app.maktaba.reader.ocr.WaraqaEngine
import app.maktaba.reader.pdf.PdfFile
import app.maktaba.reader.pdf.PdfOutline
import app.maktaba.reader.pdf.PdfTextPage
import app.maktaba.reader.ocr.TextReader
import app.maktaba.reader.ui.NotesState
import app.maktaba.reader.ui.NotesSheet
import app.maktaba.reader.ui.ComposeNoteDialog
import app.maktaba.reader.ui.OpenedNoteDialog
import app.maktaba.reader.data.Note
import app.maktaba.reader.ui.OcrOverlay
import app.maktaba.reader.ui.rangeOfBoxes
import app.maktaba.reader.ui.SelectionActions
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Library
import app.maktaba.reader.ui.Accent
import app.maktaba.reader.ui.HIGHLIGHT_ALPHA_MAX
import app.maktaba.reader.ui.HIGHLIGHT_ALPHA_MIN
import app.maktaba.reader.ui.Charcoal
import app.maktaba.reader.ui.Cream
import app.maktaba.reader.ui.CreamDeep
import java.io.File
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.ui.draw.shadow
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** The most pixels one page may be drawn at: past this the picture costs more than the phone has. */
private const val MAX_PAGE_PIXELS = 8_000_000

/** The width the page is read at: about three hundred pixels to the inch, where letters are clear. */
private const val OCR_WIDTH = 2480

/** The memory a page may cost while it is being read, which is more than it costs to be shown. */
private const val OCR_CAP = 12_000_000

/** The colours of what he marks: a wash he can read through, and a fainter one for a note. */
private const val HIGHLIGHT_COLOUR = 0x66F2C94C.toInt()
private const val NOTE_COLOUR = 0x333F6E9B

/** The smallest box, as a share of the page, a note is taken on: a fingertip's worth, not a fifth. */
private const val NOTE_LEAST = 0.005f

/** «نسخ» و«معنى» و«تظليل» و«ملاحظة» over the passage he picked out, and «حذف» when he opens a mark. */
@Composable
private fun PickedBars(
    picked: String,
    open: Boolean,
    onHighlight: () -> Unit,
    onNote: () -> Unit,
    /** «نسخ»: the words he selected, put on the clipboard. */
    onCopy: (() -> Unit)? = null,
    onMeaning: () -> Unit,
    onDelete: () -> Unit,
    onEraseHighlight: () -> Unit = {},
    onEdit: () -> Unit = {},
    onClose: () -> Unit,
    colours: List<Int> = emptyList(),
    onColour: (Int) -> Unit = {},
    /** The strength of the mark he opened, and the way to set it for that mark alone. */
    intensity: Int = 0,
    settingIntensity: Int = 0,
    onIntensity: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (open) {
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
            shadowElevation = 3.dp,
            shape = RoundedCornerShape(14.dp),
            modifier = modifier,
        ) {
            Column(
                Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // The buttons first and always in sight: a panel of colours that pushes «حذف» off
                // the edge is a panel with no way out.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDelete) {
                        Text("حذف", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                    }
                    if (onCopy != null) {
                        val copy = onCopy
                        TextButton(onClick = copy) { Text("نسخ") }
                    }
                    TextButton(onClick = onEdit) { Text("تعديل") }
                    TextButton(onClick = onEraseHighlight) {
                        Text("مسح التظليل", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = onClose) { Text("إلغاء") }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Its colour can be changed without making it again.
                    colours.forEach { value ->
                        Box(
                            Modifier
                                .padding(end = 6.dp)
                                .size(26.dp)
                                .background(Color(value), CircleShape)
                                .border(1.dp, Soft, CircleShape)
                                .clickable { onColour(value) },
                        )
                    }
                }
                // «شدة التظليل»: this mark's own wash, kept with the mark. It starts where the mark
                // stands — its own number if he gave it one, the reader's setting if not — so the
                // slider never shows a strength the page is not drawing.
                var strength by remember(picked, intensity, settingIntensity) {
                    mutableStateOf(if (intensity > 0) intensity else settingIntensity)
                }
                Row(
                    Modifier.width(280.dp).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("شدة التظليل", fontSize = 11.sp, color = Soft)
                    Text("أخفّ", fontSize = 11.sp, color = Soft)
                    Slider(
                        value = strength.toFloat(),
                        onValueChange = { strength = it.toInt() },
                        onValueChangeFinished = { onIntensity(strength) },
                        valueRange = HIGHLIGHT_ALPHA_MIN.toFloat()..HIGHLIGHT_ALPHA_MAX.toFloat(),
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    )
                    Text("أقوى", fontSize = 11.sp, color = Soft)
                }
            }
        }
    } else if (picked.isNotBlank()) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            SelectionActions(
                onHighlight = onHighlight,
                onNote = onNote,
                onMeaning = onMeaning,
                onCopy = onCopy,
            )
            Spacer(Modifier.height(6.dp))
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                shadowElevation = 2.dp,
                shape = RoundedCornerShape(14.dp),
            ) {
                TextButton(onClick = onClose) { Text("إلغاء", color = Soft) }
            }
        }
    }
}

/** The boxes of the words he picked, as fractions of the page, ready to be kept with the mark. */
private fun pickedBoxes(
    words: List<OcrText.Word>?,
    range: Pair<Int, Int>?,
): List<FloatArray> {
    if (words.isNullOrEmpty() || range == null) return emptyList()
    val from = range.first.coerceIn(0, words.lastIndex)
    val to = range.second.coerceIn(0, words.lastIndex)
    val out = ArrayList<FloatArray>(to - from + 1)
    for (index in from..to) {
        val word = words[index]
        out += floatArrayOf(word.left, word.top, word.right, word.bottom)
    }
    return out
}

/** A page in the column is one of several on the screen at once, so each one gets a smaller share. */
private const val COLUMN_PAGE_PIXELS = 3_000_000

/**
 * What a page in the column may cost in pixels at the zoom it is drawn at. A fixed budget was the
 * reason the words went soft when he brought a page close: three million pixels over an A4 page is
 * about 2.4 pixels per point whatever the zoom, while the screen asks for 5.4 at three times. The
 * budget now grows with the zoom, up to a ceiling the phone can carry, so the page is drawn at the
 * pixels the display shows for as far as the memory allows.
 */
private fun columnPixels(zoom: Float, focused: Boolean): Int =
    if (focused) {
        // The page his eye is on is drawn at the pixels the zoom asks for, up to a ceiling the
        // phone carries: 14 million is 56 MB for that one page, and it is exact to about 3.2×.
        (COLUMN_PAGE_PIXELS * zoom * zoom).toInt().coerceIn(COLUMN_PAGE_PIXELS, 14_000_000)
    } else {
        // The pages above and below it are slivers at the edge of the screen: they stay at the
        // resting budget, so a pinch re-renders one page rather than every page in view, and the
        // pictures the screen carries each frame stay small.
        COLUMN_PAGE_PIXELS
    }

/** What the sharp slice under his eye may cost: it is a screenful, not a sheet, so it can be rich. */
/**
 * What a page brought closer may cost: the page is drawn again, whole, at the size he is looking
 * at, and this is the memory that size may take. It is larger than the resting budget because a
 * magnified page read from a small picture is the blur he complained of.
 */
private const val CLOSE_UP_PIXELS = 10_000_000

/**
 * A picture of part of a page: the bitmap, and the slice of the page it stands for as fractions
 * (left, top, right, bottom). A whole sheet is 0, 0, 1, 1.
 */
private class PagePicture(
    val bitmap: Bitmap,
    val crop: FloatArray,
    val pageWidth: Int = 0,
    val pageHeight: Int = 0,
)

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
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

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
    // The file's own text layer, read once: a page that carries text is never read as a picture.
    // Opened after the repair below: a file put back from its copy has to be read as it is now,
    // not as it was when the page was first drawn.
    var pdfText by remember(loaded.id) { mutableStateOf<PdfFile?>(null) }
    // «Opened and empty» is an answer; «not opened yet» is not. Until the file has been tried, a
    // page is not read as a picture, or the words it already carries would be cached over.
    var textLayerTried by remember(loaded.id) { mutableStateOf(false) }
    var renderer by remember(loaded.id) { mutableStateOf<PdfRenderer?>(null) }
    var descriptor by remember(loaded.id) { mutableStateOf<ParcelFileDescriptor?>(null) }
    var pages by remember(loaded.id) { mutableStateOf(loaded.totalPages) }
    var page by remember(loaded.id) { mutableStateOf(loaded.page.coerceAtLeast(0)) }
    var failure by remember(loaded.id) { mutableStateOf<String?>(null) }
    val bars = rememberReadingBars()
    val barsVisible = bars.visible
    var settingsOpen by remember { mutableStateOf(false) }
    // «حفظ»: the marks leave the app either as a copy of the file or written onto the file itself.
    var saveOpen by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveNote by remember { mutableStateOf<String?>(null) }
    var coloursOpen by remember { mutableStateOf(false) }
    var goToPageOpen by remember { mutableStateOf(false) }

    // Writing on the page. His marks are their own record, kept by page and by layer; the file he
    // opened is never written to.
    val context = LocalContext.current
    // The face the app writes in, loaded for the export: a box keeps the face it was written in,
    // in the file as on the page.
    val inkFaces = remember(context) {
        listOf(
            runCatching { Typeface.createFromAsset(context.assets, AMIRI_REGULAR) }
                .getOrNull() ?: Typeface.SERIF,
            Typeface.SERIF,
            Typeface.SANS_SERIF,
            Typeface.MONOSPACE,
            Typeface.create("cursive", Typeface.NORMAL),
        )
    }
    val inkStore = remember { InkStore(context.applicationContext) }
    val density = LocalDensity.current
    // The page as it stands on the screen, in dp across. The padding round a box's words is a fixed
    // number of dp, and the file can only keep it if it knows how wide the page was.
    var pageWideDp by remember { mutableStateOf(0f) }
    // The words of every box as the page laid them out, by box: their left, top, width and height
    // as shares of the page. A finger on the words is a finger on the box, and the empty part of a
    // wide frame is the page.
    val wordsOn = remember { HashMap<Long, FloatArray>() }
    /** Goes up when the page has laid out the words of the open box, so the column looks again. */
    var wordsStamp by remember { mutableStateOf(0) }
    /**
     * Whether the column owes the open box a look. Only two things ask for one: a box opening, and
     * the keyboard changing the room. A measure of the words finishes a look that is already owed,
     * and never asks for a new one.
     */
    var revealOwed by remember { mutableStateOf(false) }
    /** Where the page stood when the reveal took hold of it, or nothing while it holds nothing. */
    var panBeforeReveal by remember { mutableStateOf<Float?>(null) }
    /**
     * Whether a hand has moved the page in «صفحات» since the box opened. From then the page is his:
     * the reveal does not move it again for that box, and it does not put it back when the box goes.
     */
    var userMoved by remember { mutableStateOf(false) }
    /** The place he moved the page to by hand, kept for when the box goes and the page is let go. */
    var panChosen by remember { mutableStateOf<Float?>(null) }

    /**
     * The words a page has laid out in a box, kept for the finger that lands on them. Says whether
     * they have really changed, so a pass of the layout that says the same thing costs nothing, and
     * the caller decides whether that change is the open box's business.
     */
    fun keepWords(id: Long, l: Float, t: Float, r: Float, b: Float): Boolean {
        val after = floatArrayOf(l, t, r, b)
        val before = wordsOn[id]
        if (before != null && before.contentEquals(after)) return false
        wordsOn[id] = after
        return true
    }
    var editing by remember { mutableStateOf(false) }
    var pagesInk by remember(loaded.id) { mutableStateOf<Map<Int, List<InkLayer>>>(emptyMap()) }
    var layerId by remember { mutableStateOf(FIRST_LAYER) }
    // Two tools, and the page is marked with them: a box of words, and a straight band of colour.
    var tool by remember { mutableStateOf(EditTool.Highlighter) }
    /** The box a tap has taken hold of: framed, with its corners, but not open for writing. */
    var selectedText by remember { mutableStateOf<Long?>(null) }
    /** The box a finger is carrying, so the column holds still while he moves it. */
    var movingText by remember { mutableStateOf<Long?>(null) }
    var nib by remember { mutableStateOf(Nib.Fountain) }
    var inkColour by remember { mutableStateOf(INK_COLOURS.first()) }
    var inkSize by remember { mutableStateOf(0.4f) }
    var straightenOn by remember { mutableStateOf(false) }
    var strokeEraser by remember { mutableStateOf(true) }
    var layersOpen by remember { mutableStateOf(false) }
    var textSet by remember { mutableStateOf(TextSet()) }
    // The second layer of the bar, where the current tool's settings live: open when he asks for
    // them, and out of the way the moment he starts marking the page.
    var panelOpen by remember { mutableStateOf(true) }
    // The colours he is offered: the sets he turned on, then the ones he made himself.
    val offeredColours = remember(prefs.inkSets) { inkColoursFor(prefs.inkSets) }
    // The colours a note may take are the note colours he keeps in a book, not the pen's.
    // The eyedropper, waiting for him to touch the page.
    var dropping by remember { mutableStateOf(false) }
    var openText by remember { mutableStateOf<Long?>(null) }
    // «وضع التعديل» turned off while a page is open ends the editing there and then, so no tool
    // is left standing over a document he has made read-only.
    LaunchedEffect(prefs.pdfEditing) {
        if (!prefs.pdfEditing) {
            editing = false
            openText = null
            selectedText = null
            movingText = null
        }
    }

    var laser by remember { mutableStateOf<List<Pair<Long, InkStroke>>>(emptyList()) }
    var laserNow by remember { mutableStateOf(0L) }
    var marquee by remember { mutableStateOf<FloatArray?>(null) }
    /** The page a stroke began on: a mark belongs to the page it was drawn on, not to whichever
     *  page the reader has moved to by the time his finger lifts. */
    var strokePage by remember { mutableStateOf(0) }
    // A note made by hand on a page whose text cannot be selected: he arms it, drags a rectangle
    // over the picture, and types what he wants to say. Nothing happens until he arms it.
    var noteArmed by remember { mutableStateOf(false) }
    /** «مربع نص»: the top-bar button arms one placement, and it disarms the moment the box is made. */
    var textPlace by remember { mutableStateOf(false) }
    /** The page the open box stands on: what he types follows the box, not whatever page the reader has. */
    var openTextPage by remember { mutableStateOf<Int?>(null) }
    // Which sheet the box he is drawing belongs to, and where every sheet of the column stands on
    // the screen: in «تمرير» the note must land on the page under his finger, not on the page the
    // reader happens to be standing at.
    var noteSpot by remember { mutableStateOf<NoteSpot?>(null) }
    val columnBounds = remember { mutableStateMapOf<Int, Rect>() }
    var layerOrigin by remember { mutableStateOf(Offset.Zero) }
    // (what the page says back: a box too small for a note, rather than nothing at all)
    var pageHint by remember { mutableStateOf<String?>(null) }
    var marqueeStart by remember { mutableStateOf<InkPoint?>(null) }
    /** The last place his finger was while he drew a selection, which the magnifier enlarges. */
    var selectAt by remember { mutableStateOf<InkPoint?>(null) }
    /** Where the eraser stood at the previous touch, so the ground between two touches is swept too. */
    var eraseFrom by remember { mutableStateOf<InkPoint?>(null) }
    /** The loop his finger draws in «تحديد حر». */
    var loop by remember { mutableStateOf<List<InkPoint>>(emptyList()) }
    var grabbingStroke by remember { mutableStateOf<Pair<Offset, InkPoint>?>(null) }
    var selection by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var selectionBox by remember { mutableStateOf<FloatArray?>(null) }
    var live by remember { mutableStateOf<InkStroke?>(null) }
    /** The band being drawn on a page of the column: which page, and the stroke as it stands. */
    var liveColumn by remember { mutableStateOf<Pair<Int, InkStroke>?>(null) }
    val undoStack = remember { androidx.compose.runtime.mutableStateListOf<Map<Int, List<InkLayer>>>() }
    val redoStack = remember { androidx.compose.runtime.mutableStateListOf<Map<Int, List<InkLayer>>>() }
    var strokeSeq by remember { mutableStateOf(1L) }

    // How close he has brought the page, and where he has moved it inside its edges.
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    // His lock, as he described it: it holds the sideways place the page is in, nothing else.
    var lockX by remember { mutableStateOf(false) }
    var heldX by remember { mutableStateOf(0f) }
    /** True while two fingers are on the page: the column must not read that as a scroll. */
    var pinchingNow by remember { mutableStateOf(false) }

    var viewWidth by remember { mutableStateOf(0) }
    var viewHeight by remember { mutableStateOf(0) }
    /** Why the page would not be drawn, as the renderer said it, and when to say so. */
    var renderError by remember { mutableStateOf<String?>(null) }
    var showRenderError by remember { mutableStateOf(false) }
    // The zoom the page is drawn at: where the pinch came to rest, not every frame of it. The page
    // is rendered again at the size it fills the screen once his fingers stop, and the picture he
    // already has stays up until the new one arrives, so bringing the page closer never blinks.
    var renderZoom by remember { mutableStateOf(1f) }
    LaunchedEffect(zoom) {
        if (kotlin.math.abs(zoom - renderZoom) < 0.02f) return@LaunchedEffect
        delay(250)
        renderZoom = zoom
    }
    // The same for the place he has moved to: the sharp slice is drawn again once his finger
    // settles, not on every frame of the move.
    var renderPan by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(pan) {
        if (pan == renderPan) return@LaunchedEffect
        delay(200)
        renderPan = pan
    }
    // Where the bars are on the screen. A touch that starts on one of them belongs to it: the
    // gesture layer below was taking that touch too — it asks for the first finger without
    // requiring it to be unconsumed — so a sideways pull on the strip became a drag of the page,
    // and in editing it became a stroke, while the strip itself stood still.
    var barTop by remember { mutableStateOf(Float.MAX_VALUE) }
    var topBarBottom by remember { mutableStateOf(0f) }
    /** The bottom strip's own height: the keyboard moves the strip up, it never changes its size. */
    var barHeight by remember { mutableStateOf(0f) }

    val listState = rememberLazyListState()
    // One renderer, one page open at a time: PdfRenderer cannot be used from two places at once.
    val renderLock = remember { Mutex() }

    /**
     * The page as a picture, drawn at the pixels he is actually looking at. Brought closer, the page
     * is rendered again at [sharp] times the size it rests at, instead of one resting picture being
     * blown up until the words break into squares. [cap] is the memory a page may cost.
     */
    suspend fun draw(
        index: Int,
        width: Int,
        sharp: Float = 1f,
        cap: Int = MAX_PAGE_PIXELS,
        crop: FloatArray? = null,
        print: Boolean = false,
        screen: Boolean = false,
    ): PagePicture? = renderLock.withLock {
        val engine = renderer ?: return@withLock null
        withContext(Dispatchers.IO) {
            runCatching {
                engine.openPage(index).use { pdfPage ->
                    val resting = (width.toFloat() / pdfPage.width).coerceIn(0.1f, 4f)
                    val whole = crop == null || crop.size != 4
                    // The pixels the slice actually needs: the sheet is no longer drawn at the
                    // size of the zoom, only the part of it that fills the screen is.
                    val spanX = if (whole) 1f else (crop!![2] - crop[0]).coerceAtLeast(0.01f)
                    val spanY = if (whole) 1f else (crop!![3] - crop[1]).coerceAtLeast(0.01f)
                    val area = pdfPage.width.toDouble() * spanX * pdfPage.height * spanY
                    // How many pixels of the page each point of it becomes. This used to stop at
                    // six, whatever the screen: a page 595 points wide on a 1080 pixel screen rests
                    // at 1.8, so from a zoom of about three and a half upward the slice was asked
                    // for fewer pixels than the display was showing and the words came out soft.
                    // The ceiling is now far above any screen, and the pixel budget below is what
                    // actually limits it.
                    var scale = (resting * sharp.coerceAtLeast(1f)).coerceIn(0.1f, 24f)
                    if (area > 0.0) {
                        val most = kotlin.math.sqrt(cap / area).toFloat()
                        if (scale > most) scale = most
                    }
                    if (scale < resting) scale = resting
                    val w = (pdfPage.width * spanX * scale).toInt().coerceAtLeast(1)
                    val h = (pdfPage.height * spanY * scale).toInt().coerceAtLeast(1)
                    val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    Canvas(image).drawColor(android.graphics.Color.WHITE)
                    // Close up, the page is drawn for paper rather than for a screen: that is the
                    // sharper of the two, and it is what he is looking at when the words fill the
                    // display.
                    val mode = if (!screen && (print || scale > resting * 1.05f)) {
                        PdfRenderer.Page.RENDER_MODE_FOR_PRINT
                    } else {
                        PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                    }
                    if (whole) {
                        pdfPage.render(image, null, null, mode)
                        PagePicture(image, floatArrayOf(0f, 0f, 1f, 1f), pdfPage.width, pdfPage.height)
                    } else {
                        // Only the slice: the page is asked for that rectangle of itself, at the
                        // size it fills the screen.
                        val matrix = android.graphics.Matrix()
                        matrix.setScale(scale, scale)
                        matrix.postTranslate(
                            -crop!![0] * pdfPage.width * scale,
                            -crop[1] * pdfPage.height * scale,
                        )
                        pdfPage.render(image, null, matrix, mode)
                        PagePicture(image, crop, pdfPage.width, pdfPage.height)
                    }
                }
            }.onFailure { error ->
                // A page that will not draw is a fact with a reason, not a spinner that never ends.
                val reason = error.message ?: error.javaClass.simpleName
                renderError = reason
                OcrLog.append(context, "تعذّر تصيير الصفحة $index: $reason")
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

    /** The layers of the page he is on, with one there for him to write in from the first stroke. */
    fun layersOf(index: Int): List<InkLayer> =
        pagesInk[index] ?: listOf(InkLayer(FIRST_LAYER, "الطبقة الأولى"))

    fun withLayers(index: Int, layers: List<InkLayer>) {
        pagesInk = pagesInk.toMutableMap().also { it[index] = layers }
    }

    /**
     * Writes his marks into a PDF and puts it where he chose: a copy beside the book in the
     * library, or onto the book's own file, which is written whole before it takes the old one's
     * place and never leaves him without a copy of what was there.
     */
    fun startSave(onto: Boolean) {
        if (saving) return
        saving = true
        saveNote = null
        scope.launch {
            // Counted where the marks are read, said after the file is written.
            var pageMissing = 0
            val written = withContext(Dispatchers.IO) {
                val draft = File(context.cacheDir, "maktaba-${System.currentTimeMillis()}.pdf")
                // The faces a box may carry, so the exported file keeps the one he wrote in, and
                // the page's width in dp, so the file keeps the padding the page puts round it.
                // The words he marked go in too, at the strength each mark carries, so the file
                // shows the highlights the page shows. They are read from the table as it stands
                // now, not from whatever the screen was last drawing.
                val everyNote = library.notesFor(loaded.id)
                // A note whose record carries no page cannot be drawn on a page: it is counted and
                // said out loud, because a highlight that leaves without a word is a lie about the
                // file he is keeping.
                pageMissing = everyNote.count { PdfMarks.pageOf(it.cfi) == null }
                val marked = everyNote
                    .mapNotNull { note ->
                        PdfMarks.markOf(
                            note.id,
                            note.cfi,
                            note.quote,
                            note.note,
                            note.colour,
                            note.createdAt,
                        )
                    }
                    .groupBy { it.page }
                PdfExport.write(
                    file,
                    pagesInk,
                    draft,
                    inkFaces,
                    pageWideDp,
                    marked,
                    prefs.highlightAlpha / 255f,
                )
            }
            if (written == null) {
                saveNote = "تعذّر تجهيز الملف."
                saving = false
                return@launch
            }
            val unplaced = if (pageMissing > 0) {
                " ولم يُرسم تظليل $pageMissing ملاحظة، لأنها بلا صفحة معروفة."
            } else {
                ""
            }
            if (onto) {
                val result = library.saveOntoOriginal(loaded, written.file)
                written.file.delete()
                saveNote = result.fold(
                    onSuccess = { "حُفظ على الملف نفسه، ونسخة مما كان محفوظة.$unplaced" },
                    onFailure = { it.message ?: "تعذّر إتمام الحفظ؛ الملف كما كان." },
                )
            } else {
                val copy = library.addExportedPdf(
                    written.file,
                    "${loaded.title} - نسخة",
                    written.pages,
                )
                saveNote = "حُفظت نسخة في المكتبة: ${copy.title}$unplaced"
            }
            saving = false
        }
    }

    // The volume keys turn the page here as they do in a book, on the same rule the arrows use, so
    // a button can never disagree with a swipe or a zone.
    DisposableEffect(loaded.id, pages) {
        ReadingKeys.turn = { forward -> turn(forward) }
        onDispose { ReadingKeys.turn = null }
    }

    // One engine for the book: the model is loaded once, and every page after it pays for the
    // reading alone.
    val engine = remember(loaded.id) { OcrEngine(context) }
    // «وارقة»: the second engine, opened only when a page asks for it and closed with the screen.
    val waraqa = remember(loaded.id) { WaraqaEngine(context) }
    DisposableEffect(loaded.id) {
        onDispose {
            engine.close()
            waraqa.close()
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
        // A book whose file will not open is put back from the copy kept before its last save —
        // here, off the drawing thread, and only after the file itself says it is not a PDF.
        withContext(Dispatchers.IO) { library.repairFromBackup(loaded) }
        pdfText = withContext(Dispatchers.IO) { runCatching { PdfFile.open(file) }.getOrNull() }
        textLayerTried = true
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

    LaunchedEffect(loaded.id) {
        // Boxes older versions stored with no words are dropped as the file is read, so a book
        // marked before this fix is cleaned too, not only the ones made now.
        val stored = inkStore.load(loaded.id)
        pagesInk = if (stored.values.any { TextGeometry.hasEmpty(it) }) {
            stored.mapValues { (_, layers) -> TextGeometry.withoutEmpty(layers) }
        } else {
            stored
        }
    }
    LaunchedEffect(pagesInk) {
        inkStore.save(loaded.id, pagesInk)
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

    // A page he turns to comes back to its own size. Left standing at a pinch from an earlier page,
    // the next page arrived magnified and cut, and there was no way back to seeing it whole.
    LaunchedEffect(page) {
        if (!scrolling) {
            zoom = 1f
            pan = Offset.Zero
        }
    }
    LaunchedEffect(scrolling) {
        if (!scrolling) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }.collect { index ->
            if (index != page) page = index
        }
    }

    // A laser stroke burns for a moment and goes; while any is alight the screen keeps drawing.
    LaunchedEffect(laser.isEmpty()) {
        while (laser.isNotEmpty()) {
            laserNow = System.currentTimeMillis()
            delay(60)
            laser = laser.filter { laserNow - it.first < 1400 }
        }
    }

    // His paper, from the same choice a book uses, laid over the page as a filter: the file itself
    // is never touched, and «نهار» hands back no filter at all so a plain page stays a plain page.
    val paperPage = prefs.paperPage()
    val paperInk = prefs.paperInk()
    val ground = Color(paperPage)
    val filter = remember(paperPage, paperInk) { paperFilter(paperPage, paperInk) }
    // Where one page ends and the next begins: a hairline round the sheet, and its number in the
    // gap under it. On light paper the line is a shade of ink, on dark paper a shade of light.
    val lightPaper = android.graphics.Color.luminance(paperPage) > 0.5f
    val sheetEdge = if (lightPaper) Color(0x33000000) else Color(0x40FFFFFF)

    // «النصّاص»: the words of the page on the screen, what he has marked on it, and the passage he
    // has picked out. It lives here, above both ways of moving, because reading works in both.
    var words by remember(loaded.id) { mutableStateOf<Map<Int, List<OcrText.Word>>>(emptyMap()) }
    var reading by remember { mutableStateOf(false) }
    var readNote by remember { mutableStateOf<String?>(null) }
    var pick by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // The marks of this file are the notes of this file: the same table a book writes to, so the
    // same list, the same dialog and the same export serve both.
    val notes = remember(loaded.id) { NotesState(library, loaded.id, scope, prefs) }
    val marks = remember(notes.notes) {
        notes.notes.mapNotNull { note ->
            PdfMarks.markOf(note.id, note.cfi, note.quote, note.note, note.colour, note.createdAt)
        }
    }
    var openMark by remember { mutableStateOf<String?>(null) }
    // The card at the foot belongs to the page it was opened on: turning the page closes it, so it
    // never stands over a page it does not belong to while the edit still lands on the right one.
    // The page the note being opened belongs to: a jump to that page is how it is opened, so it
    // must survive it. Any other page change closes the card.
    var openMarkPage by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(page) {
        val wanted = openMarkPage
        if (openMark != null && wanted != null && page == wanted) return@LaunchedEffect
        openMark = null
        openMarkPage = null
    }
    /**
     * The mark whose selection is still owed to him: a note opened from the list before its page has
     * been read has no words to stand on yet, and they arrive after it does.
     */
    var pickWhenWords by remember { mutableStateOf<String?>(null) }
    // The note he just deleted, kept in hand until the line goes: a note is not worth losing to a
    // finger that landed a little to the left. «تراجع» puts it back with its page and its words.
    var undoNote by remember(loaded.id) { mutableStateOf<Note?>(null) }
    LaunchedEffect(undoNote?.id) {
        if (undoNote == null) return@LaunchedEffect
        delay(6000)
        undoNote = null
    }
    var meaning by remember { mutableStateOf<Dictionaries.Meaning?>(null) }
    var meaningHits by remember { mutableStateOf<List<Dictionaries.Meaning>>(emptyList()) }
    var meaningNote by remember { mutableStateOf<String?>(null) }
    var meaningAsk by remember { mutableStateOf<String?>(null) }
    var meaningOpen by remember { mutableStateOf(false) }
    var meaningTyped by remember { mutableStateOf("") }
    /** «فحص النصّاص»: the reading path run on demand, with its numbers on the screen. */
    var testOpen by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testReport by remember { mutableStateOf("") }
    // The places he marked in this file: the same record a book keeps, with the page for a place.
    val bookmarks = remember(loaded.id) { Bookmarks(context) }
    var bookmarkList by remember(loaded.id) { mutableStateOf<List<Bookmark>>(emptyList()) }
    var marksOpen by remember { mutableStateOf(false) }
    // The word a search led him to, and the page it is on: lit until he touches the page.
    var found by remember(loaded.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    var foundPage by remember { mutableStateOf(-1) }
    var tocOpen by remember { mutableStateOf(false) }
    var tocEntries by remember(loaded.id) { mutableStateOf<List<PdfOutline.Entry>>(emptyList()) }
    var tocLoading by remember { mutableStateOf(false) }
    LaunchedEffect(tocOpen) {
        if (!tocOpen || tocLoading || tocEntries.isNotEmpty()) return@LaunchedEffect
        tocLoading = true
        val found = withContext(Dispatchers.IO) {
            val outline = runCatching { PdfTextPage.outline(file) }.getOrDefault(emptyList())
            if (outline.isNotEmpty()) {
                outline
            } else {
                pdfText?.let { PdfTextPage.contents(it, pages) }.orEmpty()
            }
        }
        tocEntries = found
        tocLoading = false
    }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    val searchHits = remember(searchQuery, words) { PdfSearch.find(words, searchQuery) }

    LaunchedEffect(loaded.id) {
        // Marks written by an earlier build live in a file of their own: they are carried into the
        // notes table once, and the file is set aside. Once is once: the flag is what says so, not
        // the file being gone.
        if (withContext(Dispatchers.IO) { PdfMarks.migrated(context, loaded.id) }) {
            return@LaunchedEffect
        }
        val old = withContext(Dispatchers.IO) { PdfMarks.all(context, loaded.id) }
        if (old.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                for (mark in old) {
                    library.putNote(
                        Note(
                            id = mark.id,
                            bookId = loaded.id,
                            cfi = PdfMarks.cfiOf(mark.page, mark.boxes),
                            place = "الصفحة ${mark.page + 1}",
                            quote = mark.quote,
                            note = mark.note,
                            colour = mark.colour,
                            createdAt = mark.createdAt,
                        ),
                    )
                }
            }
            PdfMarks.markMigrated(context, loaded.id)
        }
        notes.load()
        bookmarkList = bookmarks.list(loaded.id)
    }

    // «تمرير»: three pages are read — the one in the middle of the screen, and the one before it
    // and the one after. The middle first, one page at a time, and a page already kept costs
    // nothing: the column is never held up by a reading it did not ask for.
    LaunchedEffect(scrolling, page, loaded.id) {
        if (!scrolling) return@LaunchedEffect
        delay(400)
        val info = listState.layoutInfo
        val middle = info.viewportStartOffset +
            (info.viewportEndOffset - info.viewportStartOffset) / 2
        val centre = info.visibleItemsInfo.firstOrNull { item ->
            middle >= item.offset && middle < item.offset + item.size
        }?.index ?: page
        val wanted = listOf(centre, centre - 1, centre + 1)
            .filter { it in 0 until pages }
            .distinct()
        for (index in wanted) {
            if (words.containsKey(index)) continue
            val kept = withContext(Dispatchers.IO) { OcrText.words(context, loaded.id, index) }
            if (!kept.isNullOrEmpty()) {
                words = words + (index to kept)
                continue
            }
            val layer = withContext(Dispatchers.IO) { pdfText?.let { PdfTextPage.words(it, index) } }
            if (!layer.isNullOrEmpty()) {
                withContext(Dispatchers.IO) { OcrText.save(context, loaded.id, index, layer) }
                words = words + (index to layer)
                continue
            }
            val language = withContext(Dispatchers.IO) { OcrModels.installedLanguages(context) }
            // «النصّاص» needs a model; «وارقة» brings its own, so a page is still read when only
            // the second engine is installed.
            if (language.isEmpty() && !waraqa.ready()) return@LaunchedEffect
            val picture = withContext(Dispatchers.IO) {
                draw(index, OCR_WIDTH, 1f, OCR_CAP, null, screen = true)
            } ?: continue
            OcrLog.append(context, "التمرير: قراءة الصفحة $index")
            val outcome = PageOcr.read(context, engine, waraqa, picture.bitmap, language)
            if (outcome is TextReader.Outcome.Read) {
                withContext(Dispatchers.IO) { OcrText.save(context, loaded.id, index, outcome.words) }
                words = words + (index to outcome.words)
                OcrLog.append(context, "التمرير: قُرئت الصفحة $index — ${outcome.words.size} كلمة")
            } else if (outcome is TextReader.Outcome.Empty && outcome.diagnosis.dark == 0) {
                OcrLog.append(context, "التمرير: التصيير رجع فاضي للصفحة $index")
            } else {
                OcrLog.append(context, "التمرير: تعذّرت قراءة الصفحة $index")
            }
            // The screen breathes between two pages, so a reading never stands in the way of a drag.
            delay(60)
        }
    }

                LaunchedEffect(meaningAsk) {
                    val word = meaningAsk?.trim().orEmpty()
                    if (word.isEmpty()) return@LaunchedEffect
                    // The same answer the book gives: one question, asked of every pack at once.
                    val answer = withContext(Dispatchers.IO) { Dictionaries.lookUp(context, word) }
                    meaningAsk = null
                    if (answer == null) {
                        meaning = null
                        meaningHits = emptyList()
                        meaningNote = "لم يُنزَّل قاموس بعد. تجده في الإعدادات › القواميس، وحجمه يُعرض قبل التنزيل."
                    } else {
                        meaning = answer.first
                        meaningHits = answer.second
                        meaningNote = if (answer.first == null && answer.second.isEmpty()) {
                            "لم يُعثر على «$word» في القواميس المثبَّتة."
                        } else {
                            null
                        }
                    }
                }


    /** The words of a page, whole if it was read whole, strip by strip if it was read scrolling. */
    fun wordsOf(index: Int): List<OcrText.Word>? = words[index]

    fun markRange(id: String): Pair<Int, Int>? {
        val mark = marks.firstOrNull { it.id == id } ?: return null
        return rangeOfBoxes(wordsOf(mark.page).orEmpty(), mark.boxes)
    }

    // A note opened from the list is selected as soon as its page has been read: the words are what
    // a selection is made of, and on a page the app has not read yet there are none, so waiting for
    // them is the difference between a note that shows where it stands and one that shows nothing.
    LaunchedEffect(pickWhenWords, words) {
        val id = pickWhenWords ?: return@LaunchedEffect
        if (openMark != id) {
            pickWhenWords = null
            return@LaunchedEffect
        }
        val range = markRange(id) ?: return@LaunchedEffect
        pick = range
        pickWhenWords = null
    }

    /** «فحص النصّاص»: the reading path run once on the page in front of him, and its numbers. */
    fun runReadingTest() {
        if (testing) return
        testing = true
        val index = page
        // What the page costs in memory as well as in time: the process's own measure, taken before
        // and after, so one run on the phone answers both questions at once.
        fun memoryNow(): Int {
            val info = android.os.Debug.MemoryInfo()
            android.os.Debug.getMemoryInfo(info)
            return info.totalPss / 1024
        }
        val memoryBefore = memoryNow()
        scope.launch {
            val lines = ArrayList<String>()
            lines += "الوضع: " + (if (scrolling) "تمرير" else "صفحات") + " — الصفحة ${index + 1} من $pages"
            val language = withContext(Dispatchers.IO) { OcrModels.installedLanguages(context) }
            lines += "اللغة المطلوبة: " + language.ifBlank { "لا نموذج على الجهاز" }
            val picture = withContext(Dispatchers.IO) {
                draw(index, OCR_WIDTH, 1f, OCR_CAP, null, screen = true)
            }
            if (picture == null) {
                lines += "التصيير: أخفق" + (renderError?.let { " — $it" } ?: "")
            } else {
                lines += "التصيير: نجح — ${picture.bitmap.width}×${picture.bitmap.height}"
                val outcome = PageOcr.read(context, engine, waraqa, picture.bitmap, language)
                when (outcome) {
                    is TextReader.Outcome.Read -> {
                        lines += "الحبر في الصورة: ${outcome.diagnosis.dark} من ${outcome.diagnosis.samples} عيّنة"
                        lines += "المحرك: ${outcome.words.size} كلمة في ${outcome.millis} م.ث (${outcome.pass})"
                        withContext(Dispatchers.IO) {
                            OcrText.save(context, loaded.id, index, outcome.words)
                        }
                        val kept = withContext(Dispatchers.IO) {
                            OcrText.words(context, loaded.id, index)?.size ?: 0
                        }
                        lines += "المحفوظ للصفحة: $kept كلمة"
                        words = words + (index to outcome.words)
                    }
                    is TextReader.Outcome.Empty -> {
                        lines += "الحبر في الصورة: ${outcome.diagnosis.dark} من ${outcome.diagnosis.samples} عيّنة"
                        lines += if (outcome.diagnosis.dark == 0) {
                            "المحرك: صفر كلمة — والصورة فاضية، فالعيب في التصيير لا في المحرك"
                        } else {
                            "المحرك: صفر كلمة — والصورة فيها حبر"
                        }
                    }
                    is TextReader.Outcome.NoModel -> lines += "لا نموذج مثبَّت"
                    is TextReader.Outcome.NotLoaded -> lines += "النموذج لم يُحمَّل من ${outcome.path}"
                    is TextReader.Outcome.Failed -> lines += "خطأ من المحرك: ${outcome.reason}"
                }
            }
            val memoryAfter = memoryNow()
            lines += "الذاكرة: زادت ${(memoryAfter - memoryBefore).coerceAtLeast(0)} ميجا، " +
                "والتطبيق بعد القراءة ${memoryAfter} ميجا (قياس النظام للتطبيق كله)"
            OcrLog.append(context, "فحص: " + lines.joinToString(" | "))
            testReport = lines.joinToString("\n")
            testing = false
        }
    }

    /** A mark from the passage he has picked out: a highlight, or a note with its words. */
    /** Writes a mark into the notes table, replacing the one it is given when it has an id. */
    fun putMark(
        id: String?,
        atPage: Int,
        boxes: List<FloatArray>,
        quote: String,
        text: String,
        colour: Int,
    ) {
        val kept = marks.firstOrNull { it.id == id }
        val note = Note(
            id = id ?: java.util.UUID.randomUUID().toString(),
            bookId = loaded.id,
            // The mark keeps its own strength when it had one: changing its colour or erasing its
            // light must never quietly put it back on the reader's setting.
            cfi = PdfMarks.cfiOf(atPage, boxes, kept?.alpha ?: 0),
            place = "الصفحة ${atPage + 1}",
            quote = quote,
            note = text,
            colour = colour,
            createdAt = kept?.createdAt ?: System.currentTimeMillis(),
        )
        scope.launch {
            withContext(Dispatchers.IO) { library.putNote(note) }
            notes.load()
        }
    }

    fun saveMark(text: String, colour: Int) {
        val range = pick ?: return
        val pageWordsNow = wordsOf(page).orEmpty()
        if (pageWordsNow.isEmpty()) return
        val from = range.first.coerceIn(0, pageWordsNow.lastIndex)
        val to = range.second.coerceIn(0, pageWordsNow.lastIndex)
        val quote = pageWordsNow.subList(from, to + 1).joinToString(" ") { it.text }
        if (quote.isBlank()) return
        val replacing = openMark
        putMark(replacing, page, pickedBoxes(pageWordsNow, range), quote, text, colour)
        openMark = null
        pick = null
    }

    /** Deletes a note and keeps it in hand: the line at the foot of the page offers it back. */
    fun deleteMark(id: String) {
        val gone = notes.notes.firstOrNull { it.id == id }
        openMark = null
        pick = null
        undoNote = gone
        scope.launch {
            withContext(Dispatchers.IO) { library.deleteNote(id) }
            notes.load()
        }
    }

    /** «شدة التظليل» for the mark he opened: its own number, kept with the mark and drawn at once. */
    fun setIntensity(id: String, alpha: Int) {
        val note = notes.notes.firstOrNull { it.id == id } ?: return
        notes.setIntensity(note, alpha)
    }

    /** «تراجع»: the note goes back as it was, page, words, colour and all. */
    fun restoreMark(note: Note) {
        undoNote = null
        scope.launch {
            withContext(Dispatchers.IO) { library.putNote(note) }
            notes.load()
        }
    }

    // «حذف» من القائمة أو من بطاقة الملاحظة يمرّ من هنا، فيبقى المنذوف في اليد ويُعرض «تراجع».
    // والكتاب لا يضبط هذا، فيحذف ملاحظاته كما كانت تحذف.
    SideEffect { notes.deleter = { gone -> deleteMark(gone.id) } }
    DisposableEffect(notes) {
        // The undo of a deleted note belongs to this page: leaving takes the hook with it, so a
        // list opened later deletes as it always did instead of reaching into a screen that is gone.
        onDispose { notes.releaseDeleter() }
    }

    /** The light goes, the words stay: a highlight with nothing written on it goes with the light. */
    fun eraseHighlight(id: String) {
        val mark = marks.firstOrNull { it.id == id } ?: return
        if (mark.note.isBlank()) {
            deleteMark(id)
        } else {
            putMark(id, mark.page, mark.boxes, mark.quote, mark.note, 0)
        }
    }

    // The sheet as a whole, at the size it rests at: it keeps the page complete while the sharp
    // slice over it is being drawn again, so moving about never shows a blank edge.
    val sheet = if (!scrolling) {
        pictureFor(listOf(page, viewWidth)) { draw(page, viewWidth, 1f, MAX_PAGE_PIXELS, null) }
    } else {
        null
    }
    // A page that has not arrived after four seconds is not on its way: it says why, in the
    // renderer's own words, and the reason is in the log too.
    LaunchedEffect(page, viewWidth, scrolling) {
        if (scrolling || viewWidth == 0) return@LaunchedEffect
        showRenderError = false
        delay(4000)
        if (sheet == null) showRenderError = true
    }
    LaunchedEffect(sheet) {
        if (sheet != null) showRenderError = false
    }
    var pageAspect by remember(loaded.id) { mutableStateOf(0f) }
    LaunchedEffect(sheet) {
        val held = sheet ?: return@LaunchedEffect
        // The document's own proportions. Taken from the rendered picture only when the document
        // does not give them, because the picture is cut to the screen's pixels and the screen is
        // not the page.
        pageAspect = if (held.pageWidth > 0 && held.pageHeight > 0) {
            held.pageWidth.toFloat() / held.pageHeight
        } else if (held.bitmap.height > 0) {
            held.bitmap.width.toFloat() / held.bitmap.height
        } else {
            0f
        }
    }
    // The two strips stand over the page rather than beside it. A sheet fitted to the whole screen
    // therefore loses its title under the top one and its last lines under the bottom one; it is
    // fitted to what is left between them, so the page he sees is the page in the file, whole.
    val chromeTop = if (topBarBottom > 0f) topBarBottom else 0f
    // The bottom strip's own height, and not the place its top edge has been pushed to: the keyboard
    // lifts that edge, and a page fitted to it was fitted again, and moved under his finger, every
    // time the keyboard changed height while he wrote in a box. The column takes the keyboard's own
    // room off the surface below (imePadding) so its sheet counts it once, and «صفحات» keeps the
    // whole height and reads the keyboard's height for itself (imeHeight), so the strip counts only
    // itself in both.
    val chromeBottom = barHeight
    val fitted = remember(pageAspect, viewWidth, viewHeight, chromeTop, chromeBottom) {
        val size = PageFit.fitted(pageAspect, viewWidth, viewHeight, chromeTop, chromeBottom)
        Offset(size[0], size[1])
    }
    // The keyboard's height, read from the window rather than taken off the surface: «صفحات» does
    // not take the inset, so the page keeps the fit and the anchor it has with the keyboard closed,
    // and the keyboard only covers the bottom of it. Closed, this is 0.
    val imeBottom = WindowInsets.ime.getBottom(density).toFloat()
    val imeHeight = if (scrolling) 0f else imeBottom
    // The page's width in dp, kept for the file he exports: in «صفحات» it is the fitted page, and in
    // «تمرير» the sheet in the column says it (see onBounds below).
    LaunchedEffect(fitted, zoom) {
        val wide = fitted.x * zoom
        if (wide > 0f) {
            val next = wide / density.density
            if (abs(pageWideDp - next) > 0.5f) pageWideDp = next
        }
    }
    // Brought closer, the page is drawn again whole, at the new size, inside the memory one page
    // may cost — never a piece of it. What the screen does not show is clipped by the viewport as
    // he moves about, which is a matter of what is in sight, not of what was drawn.
    // The page is drawn again at the size he is looking at, in quarter steps: a pinch that moves a
    // tenth does not cost a new picture, and the one on the screen is kept until a real change.
    val sharpStep = (renderZoom * 4f).roundToInt()
    val closeUp = if (renderZoom > 1.02f) {
        pictureFor(listOf(page, viewWidth, sharpStep)) {
            draw(page, viewWidth, sharpStep / 4f, CLOSE_UP_PIXELS, null)
        }
    } else {
        null
    }
    val renderCrop = if (closeUp != null) floatArrayOf(0f, 0f, 1f, 1f) else null

    /** Whether this session of writing in a box has taken its step in «تراجع» yet. */
    var typingStep by remember { mutableStateOf(false) }
    /** The run of style changes the last step belongs to, so the next change joins it. */
    var styleRun by remember { mutableStateOf<String?>(null) }

    /** The state of the page before a change, so «تراجع» can put it back. */
    fun keepUndo() {
        undoStack.add(pagesInk)
        if (undoStack.size > 40) undoStack.removeAt(0)
        redoStack.clear()
        // A step of its own ends whatever run of style changes came before it.
        styleRun = null
    }

    /**
     * A change of the box's style. The first of a run takes the step in «تراجع»; the ones after it
     * join that same step, so a minute of trying colours and sizes is one step to come back from,
     * not thirty that push everything else out of the log.
     */
    fun keepStyle(run: String) {
        if (styleRun == run) return
        keepUndo()
        styleRun = run
    }

    /** A touch on the page, said in the page's own terms: a fraction of its width and its height. */
    fun onPage(at: Offset): InkPoint? {
        if (fitted.x <= 0f || zoom <= 0f) return null
        val localX = (at.x - viewWidth / 2f + fitted.x * zoom / 2f - pan.x) / zoom
        val localY = (at.y - viewHeight / 2f + fitted.y * zoom / 2f - pan.y) / zoom
        val nx = localX / fitted.x
        val ny = localY / fitted.y
        if (nx < -0.02f || nx > 1.02f || ny < -0.02f || ny > 1.02f) return null
        return InkPoint(nx.coerceIn(0f, 1f), ny.coerceIn(0f, 1f))
    }

    /**
     * The page under a finger and the point on it, in both ways of moving: in «تمرير» the page is
     * the one the column has under the finger, so a box opens on the sheet he touched and not on
     * the page the reader happens to be standing at.
     */
    fun pageSpot(at: Offset): Pair<Int, InkPoint>? =
        if (scrolling) {
            noteSpotAt(columnBounds.map { it.key to it.value }, layerOrigin + at)
                ?.let { it.page to InkPoint(it.x, it.y) }
        } else {
            onPage(at)?.let { page to it }
        }

    /**
     * Where the sheet stands on the screen in «صفحات», with the small margin a finger is allowed to
     * begin in: a note drawn from just off the paper still lands on it.
     */
    fun paperArea(): Rect {
        val wide = fitted.x * zoom
        val high = fitted.y * zoom
        val left = viewWidth / 2f - wide / 2f + pan.x
        val top = viewHeight / 2f - high / 2f + pan.y
        val slackX = wide * 0.02f
        val slackY = high * 0.02f
        return Rect(left - slackX, top - slackY, left + wide + slackX, top + high + slackY)
    }

    fun addPoint(point: InkPoint) {
        val current = live ?: return
        // «قلم التظليل المستقيم»: the band is a line from where he put his finger down to where it
        // is now, so it is already straight while he is still moving it. Two points are a straight
        // stroke everywhere else in the app too — on the page, in the saved file, and in the PDF
        // he exports — so nothing new is stored for it.
        if (tool == EditTool.Highlighter) {
            val start = current.points.firstOrNull() ?: point
            live = current.copy(points = listOf(start, point))
            return
        }
        live = current.copy(points = current.points + point)
    }

    fun finishStroke() {
        val stroke = live ?: return
        live = null
        if (stroke.points.isEmpty()) return
        if (tool == EditTool.Laser) {
            // A laser leaves nothing: it burns for a moment and goes.
            laser = laser + (System.currentTimeMillis() to stroke)
            return
        }
        val points = if (straightenOn) straighten(stroke.points) else stroke.points
        keepUndo()
        val onPage = strokePage
        val current = layersOf(onPage)
        // A stroke must never be stored into a layer he cannot see: it would be saved and then
        // vanish from the page, which reads as the highlight disappearing. The layer he chose wins
        // while it is visible; otherwise the first visible one takes it.
        val chosen = current.firstOrNull { it.id == layerId && it.visible }
        val target = chosen?.id
            ?: current.firstOrNull { it.visible }?.id
            ?: current.firstOrNull()?.id
            ?: FIRST_LAYER
        if (target != layerId) layerId = target
        val layers = current.map { layer ->
            if (layer.id == target) layer.copy(strokes = layer.strokes + stroke.copy(points = points))
            else layer
        }
        withLayers(onPage, layers)
        strokeSeq += 1
    }

    /** How tall the words in a box are, as a share of the page's height. */
    fun textHeight(): Float = 0.018f + inkSize * 0.05f

    /** A new box opens where he tapped, on the page he tapped it on. */
    fun placeText(on: Int, spot: InkPoint) {
        keepUndo()
        val id = System.currentTimeMillis()
        // The box opens where he tapped and stays on the sheet: the clamp takes its width into
        // account, so a box placed at the right edge no longer runs off the page.
        val at = TextGeometry.placement(spot.x, spot.y)
        val wide = at[2]
        val fresh = InkText(
            id = id,
            x = at[0],
            y = at[1],
            text = "",
            size = textHeight(),
            colour = inkColour,
            weight = textSet.weight,
            italic = textSet.italic,
            underline = textSet.underline,
            align = textSet.align,
            indent = textSet.indent,
            list = textSet.list,
            direction = textSet.direction,
            face = textSet.face,
            spacing = textSet.spacing,
            boxStyle = textSet.boxStyle,
            wide = wide,
            high = 0f,
        )
        // A box of words is a mark like any other: it goes into the layer he chose only while that
        // layer is showing, and otherwise into the first one that is. A box written into a hidden
        // layer is a box he never sees again, which is the same fault the highlight had.
        val target = layersOf(on).firstOrNull { it.id == layerId && it.visible }?.id
            ?: layersOf(on).firstOrNull { it.visible }?.id
            ?: layersOf(on).firstOrNull()?.id
            ?: FIRST_LAYER
        withLayers(
            on,
            layersOf(on).map { layer ->
                if (layer.id == target) layer.copy(texts = layer.texts + fresh) else layer
            },
        )
        openText = id
        selectedText = id
        openTextPage = on
        // A box placed by a tap opens a new one, in the same gesture that may have closed the last:
        // the reveal starts over for it, with nothing kept from the box before it.
        revealOwed = true
        panBeforeReveal = null
        userMoved = false
        panChosen = null
        textPlace = false
        // The step just taken is the box and the words it will hold: the first letter does not
        // take a second one.
        typingStep = true
    }

    /** A box he leaves without writing a word in is taken away: an empty box is nothing on the page. */
    fun dropEmptyText() {
        val id = openText ?: return
        val empty = TextGeometry.isEmpty(
            layersOf(openTextPage ?: page).flatMap { it.texts }.firstOrNull { it.id == id }
                ?: return,
        )
        if (empty) {
            val on = openTextPage ?: page
            withLayers(on, layersOf(on).map { layer ->
                layer.copy(texts = layer.texts.filterNot { it.id == id })
            })
        }
        openText = null
        openTextPage = null
        if (selectedText == id) selectedText = null
    }

    /** «حذف»: the box in his hand goes, words and all, in one step that «تراجع» puts back. */
    fun deleteOpenText() {
        val id = openText ?: selectedText ?: return
        val on = openTextPage ?: page
        keepUndo()
        withLayers(on, layersOf(on).map { layer ->
            layer.copy(texts = layer.texts.filterNot { it.id == id })
        })
        openText = null
        openTextPage = null
        if (selectedText == id) selectedText = null
    }

    /**
     * The box under a finger on the page it is drawn on: the last one laid, because that is the one
     * drawn on top, and the words themselves rather than the width of the frame round them.
     */
    fun textBoxAt(on: Int, spot: InkPoint): InkText? =
        layersOf(on).filter { it.visible }.flatMap { it.texts }
            .lastOrNull { box ->
                box.text.isNotBlank() && TextGeometry.wordsHold(box, wordsOn[box.id], spot.x, spot.y)
            }

    /** His words in a box, ready to be typed in again: the box keeps the way it was set. */
    fun openBox(box: InkText) {
        // A session of writing begins here, and its first letter takes the step in «تراجع».
        typingStep = false
        textSet = TextSet(
            weight = box.weight,
            italic = box.italic,
            underline = box.underline,
            align = box.align,
            indent = box.indent,
            list = box.list,
            direction = box.direction,
            face = box.face,
            spacing = box.spacing,
            boxStyle = box.boxStyle,
        )
        inkColour = box.colour
        selectedText = box.id
        openText = box.id
    }

    /** Opening a box for writing puts the writing strip on it, in the mode he is reading in. */
    fun openTextFor(id: Long) {
        val box = layersOf(page).flatMap { it.texts }.firstOrNull { it.id == id } ?: return
        openBox(box)
        openTextPage = page
        revealOwed = true
        panBeforeReveal = null
        userMoved = false
        panChosen = null
    }

    /**
     * The same three things on a page of the column. «تمرير» is how he reads, so a box there is
     * written in, moved and sized through the same records the single page uses, keyed by the page
     * the box stands on rather than by the page the screen has in hand.
     */
    fun changeTextOn(index: Int, id: Long, change: (InkText) -> InkText) {
        withLayers(
            index,
            layersOf(index).map { layer ->
                if (layer.texts.any { it.id == id }) {
                    layer.copy(texts = layer.texts.map { if (it.id == id) change(it) else it })
                } else {
                    layer
                }
            },
        )
    }

    fun moveTextOn(index: Int, id: Long, dx: Float, dy: Float) {
        changeTextOn(index, id) {
            it.copy(
                x = (it.x + dx).coerceIn(0f, 1f - it.wide.coerceIn(0.12f, 1f)),
                y = (it.y + dy).coerceIn(0f, 0.95f),
            )
        }
    }

    fun openTextOn(index: Int, id: Long) {
        val box = layersOf(index).flatMap { it.texts }.firstOrNull { it.id == id } ?: return
        openBox(box)
        // The reader stays where he is: the box remembers the page it stands on instead.
        openTextPage = index
        revealOwed = true
        panBeforeReveal = null
        userMoved = false
        panChosen = null
    }

    // The keyboard changes the room he reads in, and a new height is the other time the box is
    // brought into sight. Read as its own effect so the change is seen as a change, and not as the
    // first frame.
    var lastRoom by remember { mutableStateOf(viewHeight) }
    LaunchedEffect(viewHeight) {
        if (viewHeight != lastRoom) {
            lastRoom = viewHeight
            revealOwed = true
        }
    }

    /**
     * A box opened in «تمرير» comes into sight. The column now ends above the keyboard, so a box in
     * the lower half of a page is no longer written in under it — but it can still be open and out
     * of view, which is the same complaint. The column moves by the rule in [PdfPlacement.toShowBox].
     *
     * The sheet is not in the column's layout on the frame the box opens, and the words the page lays
     * out in a new box arrive after it, so the effect waits for the sheet to be there instead of
     * giving up on the first pass, and the first measure of the words finishes the look it started.
     *
     * A later measure starts nothing: the page lays its words out again whenever the column moves,
     * and a reader who scrolled away from the open box is not pulled back to it for that.
     */
    LaunchedEffect(scrolling, openText, openTextPage, wordsStamp, viewHeight, barHeight) {
        if (!scrolling) return@LaunchedEffect
        if (!revealOwed) return@LaunchedEffect
        val id = openText ?: return@LaunchedEffect
        val on = openTextPage ?: return@LaunchedEffect
        val box = layersOf(on).flatMap { it.texts }.firstOrNull { it.id == id } ?: return@LaunchedEffect
        // The sheet arrives in the layout a frame or more after the box opens: wait for it.
        val sheet = snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == on }
        }.filterNotNull().first()
        // The box may have been closed while the effect waited for the sheet: then nothing is moved.
        if (openText != id) return@LaunchedEffect
        // LazyListItemInfo.size is the item's height in pixels, not a Size.
        val tall = sheet.size.toFloat()
        // A box with no height of its own is as tall as the words the page laid out in it.
        val words = wordsOn[id]
        val highShare = if (box.high > 0f) box.high else (words?.get(3) ?: box.y) - box.y
        val move = PdfPlacement.toShowBox(
            top = sheet.offset + box.y * tall,
            high = highShare.coerceAtLeast(0f) * tall,
            viewHeight = viewHeight.toFloat(),
            bottomRoom = barHeight,
            margin = 24f * density.density,
        )
        if (move != 0f) listState.scrollBy(move)
        // A box with a height of its own is in sight now. One that is as tall as its words is not,
        // until the page has laid them out, so the look stays owed until that measure comes.
        if (box.high > 0f || words != null) revealOwed = false
    }

    // In «صفحات» the room does not change with the keyboard any more, so the keyboard's own height is
    // what says a look is owed: it is the other time the box is brought into sight. A page he has
    // moved by hand is not looked at again for that box, so this asks for nothing once it is his.
    var lastIme by remember { mutableStateOf(imeHeight) }
    LaunchedEffect(imeHeight) {
        if (imeHeight != lastIme) {
            lastIme = imeHeight
            if (imeHeight > 0f && !userMoved) revealOwed = true
        }
    }

    /**
     * A box opened in «صفحات» comes in front of him. The page keeps the fit and the anchor it has with
     * the keyboard closed, which is what stops it shrinking and re-centring under his finger, so the
     * keyboard covers the bottom of the page instead. The viewport moves by the smallest distance that
     * puts the box in the band still in sight, by [PdfPlacement.toShowBox], and by nothing else: no
     * change of scale, and no change of the page's place in the layout.
     *
     * The keyboard's height is the other time the box is brought into sight, and the first measure of
     * the words finishes a look that started before they arrived. A later measure starts nothing, and
     * a page he has moved by hand is never moved again for the same box.
     */
    LaunchedEffect(scrolling, openText, imeHeight, wordsStamp, revealOwed) {
        if (scrolling) return@LaunchedEffect
        if (!revealOwed || userMoved) return@LaunchedEffect
        val id = openText ?: return@LaunchedEffect
        val box = layersOf(page).flatMap { it.texts }.firstOrNull { it.id == id } ?: return@LaunchedEffect
        if (fitted.y <= 0f || zoom <= 0f) return@LaunchedEffect
        val words = wordsOn[id]
        val highShare = if (box.high > 0f) box.high else ((words?.get(3) ?: box.y) - box.y)
        // Where the box stands on the screen: the page is centred at the size he has brought it to, and
        // pan is the place he has moved it to.
        val tall = fitted.y * zoom
        val top = (viewHeight - tall) / 2f + box.y * tall + pan.y
        val move = PdfPlacement.toShowBox(
            top = top,
            high = highShare.coerceAtLeast(0f) * tall,
            viewHeight = viewHeight - imeHeight,
            bottomRoom = barHeight,
            margin = 24f * density.density,
        )
        if (move != 0f) {
            if (panBeforeReveal == null) panBeforeReveal = pan.y
            // toShowBox says how far the page must go up; a growing pan takes it down.
            pan = pan.copy(y = pan.y - move)
        }
        if (box.high > 0f || words != null) revealOwed = false
    }

    // The box has gone, or the keyboard: the page goes back where it stood before the reveal, whole,
    // unless a hand has moved it since — then his place is the one that stays, kept inside the room
    // the page has now.
    LaunchedEffect(scrolling, openText, imeHeight) {
        if (scrolling) return@LaunchedEffect
        if (openText == null || imeHeight == 0f) {
            // The room the page has once the keyboard and the strip lend it nothing: the ordinary
            // edges, not the wider ones the reveal was given. Worked out before either branch, so a
            // page he moved is kept inside them even when no reveal ever moved it.
            val room = PdfPlacement.roomY(false, zoom, fitted.y, viewHeight.toFloat())
            val before = panBeforeReveal
            if (userMoved) {
                pan = pan.copy(y = (panChosen ?: pan.y).coerceIn(-room, room))
            } else if (before != null) {
                pan = pan.copy(y = before.coerceIn(-room, room))
            }
            panBeforeReveal = null
            panChosen = null
            // The hand that moved the page belongs to the box he moved it in: a new box starts again,
            // the same box with the keyboard back does not.
            if (openText == null) userMoved = false
        }
    }

    /** A box he has hold of follows his finger. */
    fun moveText(id: Long, dx: Float, dy: Float) {
        withLayers(
            page,
            layersOf(page).map { layer ->
                if (layer.texts.any { it.id == id }) {
                    layer.copy(texts = layer.texts.map {
                        if (it.id != id) it else it.copy(
                            x = (it.x + dx).coerceIn(0f, 1f - it.wide.coerceIn(0.12f, 1f)),
                            y = (it.y + dy).coerceIn(0f, 0.95f),
                        )
                    })
                } else {
                    layer
                }
            },
        )
    }

    /** The words he types, and the way he set them, put back into the record of the page. */
    fun changeText(id: Long, change: (InkText) -> InkText) {
        // The box carries its own page: typing in a box in «تمرير» writes to that page without
        // moving the reader to it.
        val on = openTextPage ?: page
        withLayers(
            on,
            layersOf(on).map { layer ->
                if (layer.texts.any { it.id == id }) {
                    layer.copy(texts = layer.texts.map { if (it.id == id) change(it) else it })
                } else {
                    layer
                }
            },
        )
    }

    /** What the writing strip changes, put on the box he is in and kept for the next box. */
    fun applyTextSet(updated: TextSet) {
        if (updated != textSet && openText != null) keepStyle("box:$openText")
        textSet = updated
        openText?.let { id ->
            changeText(id) {
                it.copy(
                    weight = updated.weight,
                    italic = updated.italic,
                    underline = updated.underline,
                    align = updated.align,
                    indent = updated.indent,
                    list = updated.list,
                    direction = updated.direction,
                    face = updated.face,
                    spacing = updated.spacing,
                    boxStyle = updated.boxStyle,
                )
            }
        }
    }

    /** Every stroke he has selected, wherever it sits on the page. */
    /** One callback for the page surface, remembered so a tool change never hands it a new one. */
    val textEdited = remember {
        { id: Long, typed: String ->
            // One step for the whole session of writing in a box, taken at the first letter, so a
            // paragraph comes back in one go and the log is not filled with single letters.
            if (!typingStep) {
                keepUndo()
                typingStep = true
            }
            changeText(id) { it.copy(text = typed) }
        }
    }

    fun selectedStrokes(): List<InkStroke> =
        layersOf(page).flatMap { it.strokes }.filter { it.id in selection }

    /** What a rectangle caught: every stroke whose own bounds it touches, or lies wholly in it. */
    fun selectIn(box: FloatArray) {
        val caught = layersOf(page).flatMap { it.strokes }
            .filter { if (prefs.selectionPartial) it.inside(box) else it.whollyInside(box) }
        selection = caught.map { it.id }.toSet()
        selectionBox = caught.takeIf { it.isNotEmpty() }?.let { strokes ->
            floatArrayOf(
                strokes.minOf { it.bounds()[0] },
                strokes.minOf { it.bounds()[1] },
                strokes.maxOf { it.bounds()[2] },
                strokes.maxOf { it.bounds()[3] },
            )
        }
    }

    /** What a free loop caught, by the same rule as the box. */
    fun selectInLoop(drawn: List<InkPoint>) {
        val caught = layersOf(page).flatMap { it.strokes }
            .filter { if (prefs.selectionPartial) it.anyInsideLoop(drawn) else it.allInsideLoop(drawn) }
        selection = caught.map { it.id }.toSet()
        selectionBox = caught.takeIf { it.isNotEmpty() }?.let { strokes ->
            floatArrayOf(
                strokes.minOf { it.bounds()[0] },
                strokes.minOf { it.bounds()[1] },
                strokes.maxOf { it.bounds()[2] },
                strokes.maxOf { it.bounds()[3] },
            )
        }
    }

    fun clearSelection() {
        selection = emptySet()
        selectionBox = null
        marquee = null
        loop = emptyList()
    }

    /** Changing the colour or the thickness of what he selected, without redrawing it. */
    fun restyleSelection(colour: Int? = null, width: Float? = null) {
        if (selection.isEmpty()) return
        keepStyle("selection")
        withLayers(
            page,
            layersOf(page).map { layer ->
                layer.copy(
                    strokes = layer.strokes.map { stroke ->
                        if (stroke.id in selection) stroke.with(colour = colour ?: stroke.colour, width = width ?: stroke.width)
                        else stroke
                    },
                )
            },
        )
    }

    /** The colour he chose, wherever it came from: a swatch, his own picker, or the page itself. */
    fun useColour(picked: Int) {
        inkColour = picked
        if (tool == EditTool.Select) {
            restyleSelection(colour = picked)
        } else {
            openText?.let { id ->
                keepStyle("box:$id")
                changeText(id) { it.copy(colour = picked) }
            }
        }
    }

    /**
     * «قطارة»: the colour the page carries under his finger, taken as it is. The page is read at its
     * own colours, before any paper colour the app lays over it, so what goes into his file is
     * exactly what he touched and the mark on the page is drawn in that same value.
     */
    fun takeColourFromPage(at: Offset) {
        val spot = onPage(at) ?: return
        val width = maxOf(viewWidth, 720)
        scope.launch {
            val image = draw(page, width, 1f, MAX_PAGE_PIXELS, null)?.bitmap ?: return@launch
            val x = pixelFor(spot.x, image.width)
            val y = pixelFor(spot.y, image.height)
            val picked = colourAt(image, x, y)
            image.recycle()
            useColour(picked)
            dropping = false
        }
    }

    fun moveSelection(dx: Float, dy: Float) {
        if (selection.isEmpty()) return
        withLayers(
            page,
            layersOf(page).map { layer ->
                layer.copy(
                    strokes = layer.strokes.map { stroke ->
                        if (stroke.id in selection) {
                            stroke.copy(points = stroke.points.map { InkPoint(it.x + dx, it.y + dy) })
                        } else {
                            stroke
                        }
                    },
                )
            },
        )
        selectionBox = selectionBox?.let { floatArrayOf(it[0] + dx, it[1] + dy, it[2] + dx, it[3] + dy) }
    }

    fun deleteSelection() {
        if (selection.isEmpty()) return
        keepUndo()
        withLayers(
            page,
            layersOf(page).map { layer ->
                layer.copy(strokes = layer.strokes.filterNot { it.id in selection })
            },
        )
        clearSelection()
    }

    fun copySelection() {
        val caught = selectedStrokes()
        if (caught.isEmpty()) return
        keepUndo()
        val copies = caught.mapIndexed { i, stroke ->
            stroke.copy(
                id = System.currentTimeMillis() + i,
                points = stroke.points.map { InkPoint(it.x + 0.02f, it.y + 0.02f) },
            )
        }
        withLayers(
            page,
            layersOf(page).map { layer ->
                if (layer.id == layerId) layer.copy(strokes = layer.strokes + copies) else layer
            },
        )
        selection = copies.map { it.id }.toSet()
        selectionBox = selectionBox?.let { floatArrayOf(it[0] + 0.02f, it[1] + 0.02f, it[2] + 0.02f, it[3] + 0.02f) }
    }

    /** The thickness a stroke is drawn at, as a share of the page's width. */
    fun strokeWidth(): Float = 0.0015f + inkSize * 0.012f

    /** The highlighter in «تمرير»: the band is laid on the page under the finger, in its own
     *  fractions, so a mark made in the column and one made on the single page are the same mark. */
    fun startColumnStroke(index: Int, fx: Float, fy: Float) {
        val thick = if (prefs.textWeightOn) TEXT_WEIGHTS[prefs.textWeight.coerceIn(0, 2)] else 1f
        liveColumn = index to InkStroke(
            id = strokeSeq,
            nib = nib,
            colour = inkColour,
            width = strokeWidth() * thick,
            points = listOf(InkPoint(fx, fy)),
            highlighter = true,
            alpha = prefs.highAlpha,
        )
    }

    fun moveColumnStroke(fx: Float, fy: Float) {
        val (index, stroke) = liveColumn ?: return
        // Straight while the finger is still moving, as on the single page: two points, not a trail.
        val start = stroke.points.firstOrNull() ?: InkPoint(fx, fy)
        liveColumn = index to stroke.copy(points = listOf(start, InkPoint(fx, fy)))
    }

    fun endColumnStroke() {
        val (index, stroke) = liveColumn ?: return
        liveColumn = null
        if (stroke.points.isEmpty()) return
        keepUndo()
        val target = layersOf(index).firstOrNull { it.id == layerId }?.id
            ?: layersOf(index).firstOrNull()?.id
            ?: FIRST_LAYER
        withLayers(
            index,
            layersOf(index).map {
                if (it.id == target) it.copy(strokes = it.strokes + stroke) else it
            },
        )
        strokeSeq += 1
    }

    fun eraseAt(at: Offset) {
        val point = onPage(at) ?: return
        // The eraser is as wide as the pen is thick; the area eraser takes a wider bite than the
        // stroke eraser, which lifts one line at a time.
        val radius = strokeWidth() * (if (strokeEraser) 1.6f else 3.4f)
        val from = eraseFrom ?: point
        // His finger can travel further between two touch events than the eraser is wide. Without
        // the steps in between, everything it passed over is never tested, and the marks it jumped
        // over stay on the page as dots that a second quick pass jumps over again.
        val far = kotlin.math.hypot(point.x - from.x, point.y - from.y)
        val steps = if (radius <= 0f) 1 else (far / (radius * 0.4f)).toInt().coerceIn(1, 96)
        var layers = layersOf(page)
        var changed = false
        for (step in 1..steps) {
            val cx = from.x + (point.x - from.x) * step / steps
            val cy = from.y + (point.y - from.y) * step / steps
            layers = layers.map { layer ->
                val kept = ArrayList<InkStroke>(layer.strokes.size)
                layer.strokes.forEach { stroke ->
                    if (prefs.eraseHighlightOnly && !stroke.highlighter) {
                        kept.add(stroke)
                        return@forEach
                    }
                    if (strokeEraser) {
                        // The line eraser: the whole stroke it touches goes, ends and all.
                        if (stroke.touchedBy(cx, cy, radius)) changed = true else kept.add(stroke)
                    } else {
                        // The area eraser: only what falls inside its circle goes. A stroke that runs
                        // into the circle and out again comes back as the parts outside it, so the
                        // far ends of a line he only clipped stay where they were.
                        val parts = stroke.splitOutside(cx, cy, radius)
                        if (parts.size == 1 && parts[0].size == stroke.points.size) {
                            kept.add(stroke)
                        } else {
                            changed = true
                            parts.forEach { run -> kept.add(stroke.copy(id = strokeSeq++, points = run)) }
                        }
                    }
                }
                layer.copy(strokes = kept)
            }
        }
        eraseFrom = point
        if (changed) {
            keepUndo()
            withLayers(page, layers)
        }
    }

    // The fitted size the gesture layer reads is the one the page has now, not the one it had when
    // the layer was first put in place: the first page arrives after it.
    val fittedNow by rememberUpdatedState(fitted)

    fun roomX(at: Float): Float =
        PdfPlacement.roomX(scrolling, at, fittedNow.x, viewWidth.toFloat())

    // While a box is open in «صفحات» the page may be moved as far as the keyboard and the strip
    // cover it: the reveal puts it there, and a drag has to be able to move it without being snapped
    // back. The two heights are exactly what covers the foot of the page then — the keyboard, which
    // «صفحات» no longer takes off the surface, and the strip of tools standing over it — so the last
    // line of the page can be brought into the band that is left. Closing the box takes the room away
    // again, and the page is cut back to the ordinary edges.
    val revealRoom = if (scrolling || openText == null) 0f else imeHeight + barHeight

    fun roomY(at: Float): Float =
        PdfPlacement.roomY(scrolling, at, fittedNow.y, viewHeight.toFloat()) + revealRoom

    /** A movement of his finger, answered by the rule: the lock holds, the edges stop him. */
    fun drag(dx: Float, dy: Float) {
        val wasY = pan.y
        pan = Offset(
            PdfPlacement.movedX(pan.x, dx, roomX(zoom), lockX, heldX),
            PdfPlacement.movedY(pan.y, dy, roomY(zoom)),
        )
        // His hand on the page in «صفحات» takes it out of the reveal's keeping: where he moved to is
        // his, and the page is not moved again nor put back under him. A finger that moves no further
        // than the edge allows has not moved it: the place is compared with the one it left.
        // A movement of the reveal is not a hand on the page: it writes pan itself, never through here.
        if (pan.y != wasY) {
            userMoved = true
            panChosen = pan.y
        }
    }

    /** Bringing the page closer, and moving it, are one act: both happen inside his own edges. */
    fun bring(factor: Float, by: Offset) {
        // Neither view shrinks past the width of the screen: once the page fits, the pinch stops.
        val floor = PdfPlacement.MIN_COLUMN
        val target = PdfPlacement.zoomedTo(zoom, factor, floor)
        // The room the page will have at the size it is going to, worked out before either branch
        // takes it there, and the ordinary one: the reveal's extra room is not his to keep.
        val roomHere = PdfPlacement.roomY(scrolling, target, fittedNow.y, viewHeight.toFloat())
        val wasY = pan.y
        if (!scrolling && target <= PdfPlacement.OWN_SIZE) {
            // Back at its own size there is nothing to hold, so the lock lets go by itself.
            zoom = 1f
            lockX = false
            heldX = 0f
            pan = Offset.Zero
            // Coming back to its own size is a movement of his, and the page stays where it landed:
            // the reveal must not bring back a place he held while the page was still closer.
            if (pan.y != wasY) {
                userMoved = true
                panChosen = pan.y.coerceIn(-roomHere, roomHere)
            }
            return
        }
        // A column narrower than the screen has nothing to move sideways, so the lock lets go.
        if (scrolling && target <= PdfPlacement.OWN_SIZE && lockX) {
            lockX = false
            heldX = 0f
        }
        zoom = target
        val room = roomX(target)
        if (lockX) heldX = heldX.coerceIn(-room, room)
        pan = Offset(
            PdfPlacement.movedX(pan.x + by.x, 0f, room, lockX, heldX),
            PdfPlacement.movedY(pan.y + by.y, 0f, roomY(target)),
        )
        // A pinch that moves the page is his hand on it too, judged by the place it left as well: a
        // pinch held at the edge changes nothing, and the reveal keeps the page.
        if (pan.y != wasY) {
            userMoved = true
            panChosen = pan.y.coerceIn(-roomHere, roomHere)
        }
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
            // The keyboard is a part of the screen the column cannot use: taken off here, the
            // column ends above the keyboard and scrolls, so a box in the lower half of a page is
            // not written in under it. «صفحات» keeps the whole height instead — the page is fitted
            // and centred as if the keyboard were closed, and the keyboard only covers its foot.
            .then(if (scrolling) Modifier.imePadding() else Modifier)
            .onSizeChanged {
                viewWidth = it.width
                viewHeight = it.height
            }
            // Where this surface stands in the window, from the first frame on: the sheets of the
            // column are measured in the window's own terms, and a box placed by a finger needs the
            // same origin whether a note has been drawn yet or not.
            .onGloballyPositioned { layerOrigin = it.localToWindow(Offset.Zero) }
            // One layer for the whole surface, in both ways of moving: two fingers bring the page
            // closer and move it, one finger moves a closer page, a sideways drag turns a page that
            // is at its own size, and a tap anywhere brings the bars up or puts them away. There are
            // no side zones here — he asked for them gone — so nothing on this page can turn by
            // accident when he means only to look.
            .pointerInput(pages, rtl, scrolling, noteArmed) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // A bar is open: the page stands still under it, so a finger that slides along
                    // a row of colours does not drag the page along with it.
                    // A note being drawn is the page's own business: while the note layer stands over
                    // it, the page must not move, turn or take the finger for a stroke.
                    if (noteArmed || pick != null || openMark != null || notes.composing != null ||
                        notes.opened != null || notes.sheetOpen || marksOpen || meaningOpen || testOpen
                    ) {
                        return@awaitEachGesture
                    }
                    val slack = 2.dp.toPx()
                    if (down.position.y >= barTop - slack || down.position.y <= topBarBottom + slack) {
                        // On the bar, or on the title bar: it is theirs, and the page keeps out.
                        return@awaitEachGesture
                    }
                    marqueeStart = onPage(down.position)
                    grabbingStroke = null
                    var pinching = false
                    var travelled = Offset.Zero
                    var taken = false
                    try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (event.changes.any { it.isConsumed }) taken = true
                        if (pressed.size >= 2) {
                            pinching = true
                            // Two fingers belong to the zoom: the column stops following them, so a
                            // pinch cannot arrive as a fling that carries the page somewhere else.
                            pinchingNow = true
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                bring(zoomChange, panChange)
                                taken = true
                            }
                            event.changes.forEach { it.consume() }
                        } else if (!pinching) {
                            val change = pressed.first()
                            if (editing && tool == EditTool.Select) {
                                val spot = onPage(change.position)
                                if (spot != null) {
                                    val box = selectionBox
                                    val grabbing = box != null &&
                                        spot.x >= box[0] && spot.x <= box[2] &&
                                        spot.y >= box[1] && spot.y <= box[3]
                                    val held = grabbingStroke
                                    if (held != null) {
                                        // He took hold of what he selected: it follows his finger.
                                        val last = held.second
                                        moveSelection(spot.x - last.x, spot.y - last.y)
                                        grabbingStroke = change.position to spot
                                    } else if (grabbing) {
                                        // One step to undo for the whole move, not one per finger.
                                        keepUndo()
                                        grabbingStroke = change.position to spot
                                    } else {
                                        val start = marqueeStart
                                        selectAt = spot
                                        if (start != null) {
                                            marquee = floatArrayOf(
                                                minOf(start.x, spot.x), minOf(start.y, spot.y),
                                                maxOf(start.x, spot.x), maxOf(start.y, spot.y),
                                            )
                                            if (prefs.selectionFree) {
                                                val last = loop.lastOrNull()
                                                if (last == null ||
                                                    abs(last.x - spot.x) > 0.004f ||
                                                    abs(last.y - spot.y) > 0.004f
                                                ) {
                                                    loop = loop + spot
                                                }
                                            }
                                        }
                                    }
                                }
                                change.consume()
                                taken = true
                            } else if (editing && tool == EditTool.Text) {
                                // The box under the finger takes it: it is held, moved and sized by
                                // its own frame, in this mode and in the column alike.
                            } else if (editing && !dropping && tool != EditTool.Pan) {
                                // A finger on the page writes; two fingers still bring it closer.
                                when (tool) {
                                    EditTool.Eraser -> eraseAt(change.position)
                                    else -> {
                                        val spot = onPage(change.position)
                                        if (spot != null) {
                                            val open = live
                                            if (open == null) {
                                                // He has started marking the page: the settings
                                                // layer goes, and the page has the room.
                                                panelOpen = false
                                                val thick = when {
                                                    tool == EditTool.Laser ->
                                                        LASER_WIDTHS[prefs.laserShape.coerceIn(0, 2)]
                                                    tool == EditTool.Highlighter && prefs.textWeightOn ->
                                                        TEXT_WEIGHTS[prefs.textWeight.coerceIn(0, 2)]
                                                    else -> 1f
                                                }
                                                strokePage = page
                                                live = InkStroke(
                                                    id = strokeSeq,
                                                    nib = nib,
                                                    colour = inkColour,
                                                    width = strokeWidth() * thick,
                                                    points = listOf(spot),
                                                    highlighter = tool == EditTool.Highlighter,
                                                    alpha = prefs.highAlpha,
                                                    rainbow = tool == EditTool.Laser && prefs.laserRainbow,
                                                )
                                            } else {
                                                addPoint(spot)
                                            }
                                        }
                                    }
                                }
                                change.consume()
                                taken = true
                            } else {
                                val delta = change.positionChange()
                                travelled += delta
                                if (PdfPlacement.holds(zoom)) {
                                    // Which way the finger is going decides who follows it. In
                                    // «تمرير» the column keeps its own up and down, so a finger
                                    // going that way is left to it; only the sideways way is the
                                    // page's. Taking both, as this did, froze the column the moment
                                    // the page was brought closer, which is the lock he felt
                                    // engaging by itself.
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
                    }
                    if (tool == EditTool.Eraser) eraseFrom = null
                    movingText = null
                    if (editing && tool == EditTool.Select) {
                        val box = marquee
                        when {
                            grabbingStroke != null -> Unit
                            prefs.selectionFree && loop.size > 2 -> selectInLoop(loop)
                            box != null -> selectIn(box)
                            else -> clearSelection()
                        }
                        marquee = null
                        marqueeStart = null
                        loop = emptyList()
                        grabbingStroke = null
                    }
                    if (editing && tool != EditTool.Pan) {
                        if (dropping) {
                            if (!pinching && travelled.getDistance() < viewConfiguration.touchSlop) {
                                takeColourFromPage(down.position)
                            }
                            taken = true
                        } else if (tool == EditTool.Text) {
                            // One placement per arm of the button: a tap on the page makes a box
                            // only when he asked for one, and a tap anywhere else lets the box go
                            // instead of making another.
                            if (!pinching && travelled.getDistance() < viewConfiguration.touchSlop) {
                                val hit = pageSpot(down.position)
                                if (textPlace && hit != null && textBoxAt(hit.first, hit.second) == null) {
                                    selectedText = null
                                    openText = null
                                    placeText(hit.first, hit.second)
                                    // The tap has made a box; it is not the tap that puts the bars away.
                                    taken = true
                                } else {
                                    textPlace = false
                                    dropEmptyText()
                                    selectedText = null
                                }
                            }
                        } else {
                            finishStroke()
                        }
                    }
                    } finally {
                        pinchingNow = false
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
        pageHint?.let { said ->
            androidx.compose.runtime.LaunchedEffect(said) {
                kotlinx.coroutines.delay(2500)
                pageHint = null
            }
            Text(
                said,
                fontSize = 12.sp,
                color = Cream,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 100.dp)
                    .background(Charcoal.copy(alpha = 0.92f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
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
                    // While he is picking words out of a page the column holds still: the finger
                    // belongs to the selection then, not to the scroll.
                    userScrollEnabled = pick == null && !pinchingNow && movingText == null &&
                        !noteArmed && !(editing && tool == EditTool.Highlighter),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 6.dp),
                ) {
                    items(count = pages) { index ->
                        ScrolledPage(
                            index = index,
                            width = viewWidth,
                            paper = ground,
                            filter = filter,
                            marks = Marks(layersOf(index)),
                            washAlpha = prefs.highlightAlpha / 255f,
                            edge = sheetEdge,
                            sharp = renderZoom,
                            words = wordsOf(index),
                            pageMarks = marks.filter { it.page == index },
                            selected = if (index == page) pick else null,
                            reading = reading,
                            found = if (foundPage == index) found else null,
                            onPick = { range ->
                                if (range != null && pick == null) {
                                    OcrLog.append(context, "تحديد: بدأ في التمرير — الصفحة $index")
                                }
                                pick = range
                                pickWhenWords = null
                                if (range == null) openMark = null
                            },
                            onTapMark = { id ->
                                openMark = id
                                pick = markRange(id)
                            },
                            onClear = {
                                openMark = null
                                pick = null
                                pickWhenWords = null
                            },
                            onEdgeScroll = { delta ->
                                scope.launch { listState.scrollBy(delta) }
                            },
                            drawActive = editing && tool == EditTool.Highlighter,
                            liveInk = liveColumn?.takeIf { it.first == index }?.second,
                            onInkStart = { fx, fy -> startColumnStroke(index, fx, fy) },
                            onInkMove = { fx, fy -> moveColumnStroke(fx, fy) },
                            onInkEnd = { endColumnStroke() },
                            textActive = editing && tool == EditTool.Text,
                            openBoxId = openText,
                            selectedBoxId = selectedText,
                            onText = { id, typed -> changeTextOn(index, id) { it.copy(text = typed) } },
                            onBoxShape = { id, x, y, wide, high ->
                                changeTextOn(index, id) {
                                    it.copy(
                                        x = x.coerceIn(0f, 0.98f),
                                        y = y.coerceIn(0f, 0.98f),
                                        wide = wide.coerceIn(0.12f, 1f),
                                        high = high.coerceIn(0.02f, 1f),
                                    )
                                }
                            },
                            onSelectBox = { id ->
                                if (openText != id) dropEmptyText()
                                selectedText = id
                                openText = null
                            },
                            onOpenBox = { id -> dropEmptyText(); openTextOn(index, id) },
                            onMoveBox = { id, dx, dy -> moveTextOn(index, id, dx, dy) },
                            onGrabBox = { id -> keepUndo(); movingText = id },
                            onDropBox = { movingText = null },
                            // Only the open box's own measure moves the column: a box on another
                            // page is measured as that page comes into view, and must not pull the
                            // reader back to a box he has scrolled away from.
                            onWords = { id, l, t, r, b ->
                                if (keepWords(id, l, t, r, b) && id == openText) wordsStamp++
                            },
                            onBounds = { area ->
                                columnBounds[index] = area
                                // In «تمرير» the sheet in the column is the page, and its width is
                                // what the file needs to keep the padding round the words.
                                if (area.width > 0f) {
                                    val next = area.width / density.density
                                    if (abs(pageWideDp - next) > 0.5f) pageWideDp = next
                                }
                            },
                            onGone = { columnBounds.remove(index) },
                            marquee = if (noteSpot?.page == index) marquee else null,
                            draw = {
                                draw(
                                    index,
                                    viewWidth,
                                    renderZoom,
                                    columnPixels(renderZoom, index == listState.firstVisibleItemIndex),
                                    null,
                                )?.bitmap
                            },
                        )
                    }
                }
                // The same words, the same bars: what he picks out in the column is marked the way
                // it is marked on a single page.
                val scrollWords = wordsOf(page)
                val scrollRange = pick
                val pickedScroll = remember(scrollRange, scrollWords) {
                    if (scrollRange == null || scrollWords.isNullOrEmpty()) {
                        ""
                    } else {
                        val from = scrollRange.first.coerceIn(0, scrollWords.lastIndex)
                        val to = scrollRange.second.coerceIn(0, scrollWords.lastIndex)
                        scrollWords.subList(from, to + 1).joinToString(" ") { it.text }
                    }
                }
                PickedBars(
                    picked = pickedScroll,
                    open = openMark != null,
                    intensity = openMark?.let { id -> marks.firstOrNull { it.id == id }?.alpha ?: 0 } ?: 0,
                    settingIntensity = prefs.highlightAlpha,
                    onIntensity = { value -> openMark?.let { setIntensity(it, value) } },
                    onHighlight = { saveMark("", notes.colours.firstOrNull() ?: HIGHLIGHT_COLOUR) },
                    onCopy = {
                        if (pickedScroll.isNotBlank()) {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(pickedScroll))
                        }
                    },
                    onNote = {
                        notes.startNote(
                            PdfMarks.cfiOf(page, pickedBoxes(wordsOf(page), pick)),
                            pickedScroll,
                            "الصفحة ${page + 1}",
                        )
                    },
                    onMeaning = {
                        meaningTyped = pickedScroll
                        meaningHits = emptyList()
                        meaning = null
                        meaningNote = null
                        meaningOpen = true
                        meaningAsk = pickedScroll
                    },
                    onDelete = { openMark?.let { deleteMark(it) } },
                    onEraseHighlight = { openMark?.let { eraseHighlight(it) } },
                    onEdit = {
                        openMark?.let { id ->
                            notes.opened = notes.notes.firstOrNull { it.id == id }
                        }
                    },
                    colours = notes.colours,
                    onColour = { colour ->
                        openMark?.let { id ->
                            marks.firstOrNull { it.id == id }?.let { mark ->
                                putMark(id, mark.page, mark.boxes, mark.quote, mark.note, colour)
                            }
                        }
                    },
                    onClose = {
                        openMark = null
                        pick = null
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 96.dp),
                )
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (sheet != null && fitted.x > 0f) {
                    // The page is handed everything it draws from as one value, so a change of pen
                    // or of tool leaves it untouched instead of rebuilding it and redrawing every
                    // stroke he has made.
                    PageSurface(
                        state = PageSurfaceState(
                            bitmap = sheet.bitmap,
                            closeUp = closeUp?.bitmap,
                            closeUpCrop = closeUp?.crop,
                            filter = filter,
                            zoom = zoom,
                            panX = pan.x,
                            panY = pan.y,
                            fittedX = fitted.x,
                            fittedY = fitted.y,
                            // No line round a page that stands alone: the edge is for telling one
                            // sheet from the next in the column, and here there is nothing to tell.
                            edge = Color.Transparent,
                            layers = layersOf(page),
                            live = live,
                            marquee = marquee,
                            selection = selectionBox,
                            laser = laser,
                            laserNow = laserNow,
                            openText = openText,
                            selectedText = selectedText,
                        ),
                        onText = textEdited,
                        onBox = { id, x, y, wide, high ->
                            changeText(id) {
                                it.copy(
                                    x = x.coerceIn(0f, 0.98f),
                                    y = y.coerceIn(0f, 0.98f),
                                    wide = wide.coerceIn(0.12f, 1f),
                                    high = high.coerceIn(0.02f, 1f),
                                )
                            }
                        },
                        textActive = editing && tool == EditTool.Text,
                        onSelectText = { id ->
                            if (openText != id) dropEmptyText()
                            selectedText = id
                            openText = null
                        },
                        onOpenText = { id -> dropEmptyText(); openTextFor(id) },
                        onMoveText = { id, dx, dy -> moveText(id, dx, dy) },
                        onGrabText = { id -> keepUndo(); movingText = id },
                        onDropText = { movingText = null },
                        onWords = { id, l, t, r, b ->
                            if (keepWords(id, l, t, r, b) && id == openText) wordsStamp++
                        },
                    )
                } else if (showRenderError) {
                    Text(
                        "تعذّر عرض الصفحة" + (renderError?.let { ": $it" } ?: ""),
                        color = Charcoal,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(24.dp),
                    )
                } else {
                    Text("يُصوَّر…", color = Soft, fontSize = 13.sp)
                }

                // «النصّاص»: the page stays the picture it was, drawn exactly as before. Its words
                // are found in the background as soon as it rests on the screen, and kept beside the
                // book, so selection works here as it does in an EPUB — in reading as in writing. A
                // page read once costs nothing the second time.
                LaunchedEffect(editing, page, scrolling, textLayerTried) {
                    pick = null
                    // In «تمرير» every page passes under his eye, and reading each one is waste: the
                    // page is read in «صفحات», where it rests and where the selection is used.
                    if (scrolling) return@LaunchedEffect
                    if (words.containsKey(page) || reading) return@LaunchedEffect
                    // The layer is still being opened: waiting is what keeps the page's own words.
                    if (!textLayerTried) return@LaunchedEffect
                    val startedPage = page
                    reading = true
                    readNote = null
                    OcrLog.append(context, "الصفحة $startedPage — بدأت القراءة")
                    // Whatever happens below — an answer, a failure, or this whole effect being
                    // cancelled because he turned the page — the flag comes down. Left standing, it
                    // would stop every reading after it, silently, which is what he saw.
                    try {
                    val kept = withContext(Dispatchers.IO) { OcrText.words(context, loaded.id, page) }
                    if (!kept.isNullOrEmpty()) {
                        words = words + (page to kept)
                        reading = false
                        return@LaunchedEffect
                    }
                    val layer = withContext(Dispatchers.IO) { pdfText?.let { PdfTextPage.words(it, page) } }
                    if (!layer.isNullOrEmpty()) {
                        withContext(Dispatchers.IO) { OcrText.save(context, loaded.id, page, layer) }
                        words = words + (page to layer)
                        val inside = layer.count {
                            it.left in 0f..1f && it.right in 0f..1f &&
                                it.top in 0f..1f && it.bottom in 0f..1f && it.top < it.bottom
                        }
                        OcrLog.append(
                            context,
                            "الطبقة: الصفحة $page — ${layer.size} كلمة، سليمة $inside",
                        )
                        reading = false
                        return@LaunchedEffect
                    }
                    val language = withContext(Dispatchers.IO) { OcrModels.installedLanguages(context) }
                    // Drawn the way the screen draws it: the print render he was given came back
                    // blank on his phone — a white page of forty thousand samples, none of them ink.
                    val picture = withContext(Dispatchers.IO) {
                        draw(page, OCR_WIDTH, 1f, OCR_CAP, null, screen = true)
                    }
                    if (picture == null) {
                        reading = false
                        readNote = "تعذّر تجهيز صورة الصفحة للقراءة"
                        OcrLog.append(context, "الصفحة $page — تعذّر تصيير الصورة")
                        return@LaunchedEffect
                    }
                    var outcome = PageOcr.read(context, engine, waraqa, picture.bitmap, language)
                    var drawn = picture
                    // A page that arrives with no ink at all is a render that failed, not a page
                    // without words: it is drawn again the other way once before it is called empty.
                    if (outcome is TextReader.Outcome.Empty && outcome.diagnosis.dark == 0) {
                        val again = withContext(Dispatchers.IO) {
                            draw(page, OCR_WIDTH, 1f, OCR_CAP, null, screen = true)
                        }
                        if (again != null) {
                            drawn = again
                            outcome = PageOcr.read(context, engine, waraqa, again.bitmap, language)
                        }
                    }
                    reading = false
                    val where = "صفحة المستند: ${drawn.pageWidth}×${drawn.pageHeight} نقطة، " +
                        "صُيّرت ${drawn.bitmap.width}×${drawn.bitmap.height}، " +
                        "الشاشة ${viewWidth}×${viewHeight}، الصفحة المعروضة " +
                        "${fitted.x.toInt()}×${fitted.y.toInt()}، التكبير $zoom"
                    fun note(cause: String, detail: String? = null) {
                        val lines = ArrayList<String>()
                        lines += "الصفحة $page — $cause"
                        lines += where
                        if (detail != null) lines += detail
                        OcrLog.append(context, lines.joinToString("\n"))
                    }
                    when (outcome) {
                        is TextReader.Outcome.Read -> {
                            OcrText.save(context, loaded.id, page, outcome.words)
                            words = words + (page to outcome.words)
                            readNote = null
                            note(
                                "قُرئت: ${outcome.words.size} كلمة في ${outcome.millis} م.ث",
                                TextReader.describe(outcome.diagnosis),
                            )
                        }
                        is TextReader.Outcome.Empty -> {
                            if (outcome.diagnosis.dark == 0) {
                                readNote = "تعذّر تجهيز صورة الصفحة للقراءة"
                                note(
                                    "لم يُنتج التصيير شيئًا في ${outcome.millis} م.ث",
                                    TextReader.describe(outcome.diagnosis),
                                )
                            } else {
                                readNote = "تعذّر التعرّف على النصّ"
                                note(
                                    "لم يُرجع المحرّك نصًّا في ${outcome.millis} م.ث",
                                    TextReader.describe(outcome.diagnosis),
                                )
                            }
                        }
                        is TextReader.Outcome.NoModel -> {
                            readNote = "لا نموذج للقراءة على الجهاز. تجده في الإعدادات › النصّاص."
                            note("لا نموذج مثبَّت")
                        }
                        is TextReader.Outcome.NotLoaded -> {
                            readNote = "النموذج على الجهاز لكن لم يُقرأ. أعد تثبيته من الإعدادات › النصّاص."
                            note("لم يُحمَّل النموذج من ${outcome.path}")
                        }
                        is TextReader.Outcome.Failed -> {
                            readNote = "عجزت عن التعرف على النص"
                            note("خطأ من المحرك: ${outcome.reason}")
                        }
                    }
                    } finally {
                        reading = false
                    }
                }

                val pageWords = words[page]
                val picked = remember(pick, pageWords) {
                    val range = pick
                    if (range == null || pageWords.isNullOrEmpty()) {
                        ""
                    } else {
                        val from = range.first.coerceIn(0, pageWords.lastIndex)
                        val to = range.second.coerceIn(0, pageWords.lastIndex)
                        pageWords.subList(from, to + 1).joinToString(" ") { it.text }
                    }
                }

                if (sheet != null && fitted.x > 0f) {
                    OcrOverlay(
                        washAlpha = prefs.highlightAlpha / 255f,
                        words = pageWords,
                        marks = marks.filter { it.page == page },
                        selected = pick,
                        found = if (foundPage == page) found else null,
                        enabled = !reading,
                        viewWidth = viewWidth,
                        viewHeight = viewHeight,
                        fitted = fitted,
                        zoom = zoom,
                        pan = pan,
                        onPick = { range ->
                            found = null
                            pick = range
                            pickWhenWords = null
                            if (range == null) openMark = null
                            // A record of what was taken and where it lies, so a selection that
                            // lands on the wrong word can be read from the log rather than guessed.
                            if (range != null) {
                                val held = words[page].orEmpty()
                                val first = held.getOrNull(range.first)
                                val last = held.getOrNull(range.second)
                                if (first != null && last != null) {
                                    OcrLog.append(
                                        context,
                                        "تحديد: ${range.first}..${range.second} " +
                                            "«${first.text.take(12)}»..«${last.text.take(12)}» " +
                                            "صندوق ${"%.3f".format(first.left)},${"%.3f".format(first.top)}" +
                                            "—${"%.3f".format(first.right)},${"%.3f".format(first.bottom)}",
                                    )
                                } else {
                                    OcrLog.append(context, "تحديد: نطاق ${range.first}..${range.second} بلا كلمات")
                                }
                            }
                        },
                        onTapMark = { id ->
                            openMark = id
                            pick = markRange(id)
                        },
                        onClear = {
                            openMark = null
                            pick = null
                            pickWhenWords = null
                        },
                    )
                }

                if ((reading && editing) || readNote != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(12.dp),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp),
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            // The card is his to put away: a tap on its words closes it, and it never
                            // stays over the page once there is nothing left to say.
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (reading) "يُقرأ النصّ…" else readNote.orEmpty(),
                                    fontSize = 12.sp,
                                    color = Charcoal,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (!reading) {
                                    Text(
                                        "إغلاق",
                                        fontSize = 12.sp,
                                        color = Accent,
                                        modifier = Modifier
                                            .clickable { readNote = null }
                                            .padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
                                    )
                                }
                            }
                            // What the read page can become once it has words: a note on the page
                            // itself, and a text file he keeps. Both come from the same words the
                            // selection already uses, so nothing new is read to make them.
                            if (!reading) {
                                val pageWordsNow = wordsOf(page).orEmpty()
                                if (pageWordsNow.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        Text(
                                            "اجعله ملاحظة",
                                            fontSize = 12.sp,
                                            color = Accent,
                                            modifier = Modifier
                                                .clickable {
                                                    // The note is anchored to the block the words
                                                    // fill, not to a box drawn by hand; and it is
                                                    // not written at all when the page has no
                                                    // usable text or no usable geometry.
                                                    val box = OcrExport.blockBox(pageWordsNow)
                                                    val quote = OcrExport.pageText(pageWordsNow)
                                                    readNote = if (box == null || quote.isBlank()) {
                                                        "لا نصّ صالحًا في هذه الصفحة ليُجعل ملاحظة."
                                                    } else {
                                                        putMark(
                                                            id = null,
                                                            atPage = page,
                                                            boxes = listOf(box),
                                                            quote = quote,
                                                            text = "",
                                                            colour = notes.colours.firstOrNull()
                                                                ?: HIGHLIGHT_COLOUR,
                                                        )
                                                        "صُنعت ملاحظة على الصفحة ${page + 1}."
                                                    }
                                                }
                                                .padding(vertical = 4.dp),
                                        )
                                        Text(
                                            "صدّر النصّ ملفًّا",
                                            fontSize = 12.sp,
                                            color = Accent,
                                            modifier = Modifier
                                                .clickable {
                                                    scope.launch {
                                                        val done = withContext(Dispatchers.IO) {
                                                            OcrExport.exportPage(
                                                                context, loaded.title, page, pageWordsNow,
                                                            )
                                                        }
                                                        readNote = done.fold(
                                                            onSuccess = { "صُدِّر النصّ إلى التنزيلات." },
                                                            onFailure = { "تعذّر التصدير: ${it.message}" },
                                                        )
                                                    }
                                                }
                                                .padding(vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                PickedBars(
                    picked = picked,
                    open = openMark != null,
                    intensity = openMark?.let { id -> marks.firstOrNull { it.id == id }?.alpha ?: 0 } ?: 0,
                    settingIntensity = prefs.highlightAlpha,
                    onIntensity = { value -> openMark?.let { setIntensity(it, value) } },
                    onHighlight = { saveMark("", notes.colours.firstOrNull() ?: HIGHLIGHT_COLOUR) },
                    onCopy = {
                        if (picked.isNotBlank()) {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(picked))
                        }
                    },
                    onNote = {
                        notes.startNote(
                            PdfMarks.cfiOf(page, pickedBoxes(pageWords, pick)),
                            picked,
                            "الصفحة ${page + 1}",
                        )
                    },
                    onMeaning = {
                        meaningTyped = picked
                        meaningHits = emptyList()
                        meaning = null
                        meaningNote = null
                        meaningOpen = true
                        meaningAsk = picked
                    },
                    onDelete = { openMark?.let { deleteMark(it) } },
                    onEraseHighlight = { openMark?.let { eraseHighlight(it) } },
                    onEdit = {
                        openMark?.let { id ->
                            notes.opened = notes.notes.firstOrNull { it.id == id }
                        }
                    },
                    colours = notes.colours,
                    onColour = { colour ->
                        openMark?.let { id ->
                            marks.firstOrNull { it.id == id }?.let { mark ->
                                putMark(id, mark.page, mark.boxes, mark.quote, mark.note, colour)
                            }
                        }
                    },
                    onClose = {
                        openMark = null
                        pick = null
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 96.dp),
                )

            }
        }

                notes.composing?.let { draft ->
                    ComposeNoteDialog(notes, draft) { notes.composing = null }
                }
                notes.opened?.let { note ->
                    // «حذف» هنا يمرّ من حذف الصفحة نفسه، فتبقى الملاحظة في اليد ويقدر «تراجع»
                    // أن يرجعها (انظر SideEffect تحت).
                    OpenedNoteDialog(notes, note) { notes.opened = null }
                }

                if (meaningOpen) {
                    AlertDialog(
                        onDismissRequest = { meaningOpen = false },
                        title = { Text("معنى", fontWeight = FontWeight.Bold) },
                        text = {
                            Column(Modifier.heightIn(max = 420.dp)) {
                                // The field the card has always had: a word or a root he types,
                                // searched as it stands. It stays where it was; «الجذر» below is
                                // the other way in, not a replacement for it.
                                OutlinedTextField(
                                    value = meaningTyped,
                                    onValueChange = { meaningTyped = it },
                                    singleLine = true,
                                    label = { Text("الكلمة أو جذرها") },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    TextButton(onClick = {
                                        meaningAsk = meaningTyped.trim()
                                    }) {
                                        Text("بحث", fontWeight = FontWeight.Bold)
                                    }
                                }
                                // «الجذر: عون» مع «تعديل»، أو سطر فاضي مع «اكتب الجذر»: البطاقة
                                // تقول الجذر اللي وصلت بيه، ولو ما عرفتهوش يكتبه هو ويبحث بيه على
                                // طول. البحث التلقائي زي ما هو، وده مسار يدوي جنبه.
                                var rootEditing by remember { mutableStateOf(false) }
                                var rootTyped by remember { mutableStateOf("") }
                                var rootNote by remember { mutableStateOf<String?>(null) }
                                RootLine(
                                    root = shownRoot(meaning),
                                    editing = rootEditing,
                                    typed = rootTyped,
                                    note = rootNote,
                                    onEdit = {
                                        rootTyped = shownRoot(meaning) ?: meaningTyped
                                        rootNote = null
                                        rootEditing = true
                                    },
                                    onTyped = { rootTyped = it },
                                    onSearch = {
                                        val word = Dictionaries.oneWord(rootTyped)
                                        if (word.isEmpty()) {
                                            rootNote = "اكتب جذرًا أولًا."
                                        } else {
                                            scope.launch {
                                                val answer = withContext(Dispatchers.IO) {
                                                    Dictionaries.byRoot(context, word)
                                                }
                                                when {
                                                    answer == null -> {
                                                        meaning = null
                                                        meaningHits = emptyList()
                                                        // The sentence that stood for the word goes
                                                        // with it: the root's answer is the one to
                                                        // read, and saying it twice says nothing.
                                                        meaningNote = null
                                                        rootNote = "لم يُنزَّل قاموس بعد."
                                                    }
                                                    answer.first == null && answer.second.isEmpty() -> {
                                                        meaning = null
                                                        meaningHits = emptyList()
                                                        meaningNote = null
                                                        // A root the packs do not know: said plainly,
                                                        // and the field stays open to change it.
                                                        rootNote = "لا مدخل للجذر «$word» في القواميس المثبَّتة."
                                                    }
                                                    else -> {
                                                        meaning = answer.first
                                                        meaningHits = answer.second
                                                        meaningNote = null
                                                        rootNote = null
                                                        rootEditing = false
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    onClose = {
                                        rootEditing = false
                                        rootNote = null
                                    },
                                )
                                Column(Modifier.verticalScroll(rememberScrollState())) {
                                    val found = meaning
                                    if (found != null) {
                                        // A meaning reached by a root or a guess is not the
                                        // word's own meaning, and the card says so before it says
                                        // anything else.
                                        if (found.derived) {
                                            Text(
                                                "أقرب مدخل · من «${found.looked}»",
                                                fontSize = 11.sp,
                                                color = Soft,
                                            )
                                            Spacer(Modifier.height(2.dp))
                                        }
                                        Text(
                                            found.head,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(found.text, fontSize = 13.sp)
                                        Spacer(Modifier.height(8.dp))
                                    }
                                    meaningHits.forEach { hit ->
                                        if (hit.head != found?.head) {
                                            Text(
                                                hit.head,
                                                fontSize = 13.sp,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { meaning = hit }
                                                    .padding(vertical = 6.dp),
                                            )
                                        }
                                    }
                                    if (found == null && meaningHits.isEmpty() && meaningNote != null) {
                                        Text(
                                            meaningNote.orEmpty(),
                                            fontSize = 13.sp,
                                            color = Soft,
                                        )
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { meaningOpen = false }) { Text("رجوع") }
                        },
                    )
                }
        // The layer a note is drawn on stands over the page and under the bars: while he is drawing
        // a box the page must not pan, turn or scroll, and the bar he armed it from must still
        // answer a finger. It is placed after the page and before the bars for exactly that.
        NoteDragLayer(
            armed = noteArmed,
            least = NOTE_LEAST,
            pageAt = { at ->
                if (scrolling) {
                    noteSpotAt(columnBounds.entries.map { it.key to it.value }, layerOrigin + at)
                } else {
                    noteSpotAt(listOf(page to paperArea()), at)
                }
            },
            onStart = { spot -> noteSpot = spot },
            onBox = { box -> marquee = box },
            onDrawn = { spot, box ->
                noteSpot = null
                noteArmed = false
                notes.startNote(
                    PdfMarks.cfiOf(spot.page, listOf(box)),
                    "",
                    "الصفحة ${spot.page + 1}",
                )
            },
            onTooSmall = {
                noteSpot = null
                noteArmed = false
                pageHint = "المساحة صغيرة على الملاحظة؛ اسحب مستطيلًا أكبر."
            },
            onNowhere = {
                noteSpot = null
                noteArmed = false
                pageHint = "ابدأ السحب على الصفحة نفسها."
            },
            modifier = Modifier.onGloballyPositioned { layerOrigin = it.localToWindow(Offset.Zero) },
        )

        if (tocOpen) {
            Dialog(onDismissRequest = { tocOpen = false }) {
                Surface(shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("الفهرس", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        when {
                            tocLoading -> Text("يُقرأ…", style = MaterialTheme.typography.bodySmall)
                            tocEntries.isEmpty() ->
                                Text("لا فهرس لهذا الملف.", style = MaterialTheme.typography.bodySmall)
                            else -> Text(
                                "${tocEntries.size} موضعًا",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                            items(tocEntries) { entry ->
                                Text(
                                    entry.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val at = entry.page.coerceIn(0, (pages - 1).coerceAtLeast(0))
                                            page = at
                                            if (scrolling) {
                                                scope.launch { listState.animateScrollToItem(at) }
                                            }
                                            tocOpen = false
                                        }
                                        .padding(start = (entry.depth * 16).dp, top = 8.dp, bottom = 8.dp),
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Text(
                                text = "تم",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.clickable { tocOpen = false }.padding(8.dp),
                            )
                        }
                    }
                }
            }
        }

        if (searchOpen) {
            Dialog(onDismissRequest = { searchOpen = false }) {
                Surface(shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("بحث في الكتاب", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            placeholder = { Text("كلمة") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (searching) {
                                "يقرأ الصفحات للبحث… ${words.size} من $pages"
                            } else {
                                "قُرئت ${words.size} صفحة من $pages؛ البحث فيما قُرئ."
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (words.size < pages) {
                            TextButton(
                                onClick = {
                                    if (searching) return@TextButton
                                    searching = true
                                    scope.launch {
                                        val language = withContext(Dispatchers.IO) {
                                            OcrModels.installedLanguages(context)
                                        }
                                        if (language.isNotEmpty()) {
                                            for (index in 0 until pages) {
                                                if (!searchOpen) break
                                                if (words.containsKey(index)) continue
                                                val kept = withContext(Dispatchers.IO) {
                                                    OcrText.words(context, loaded.id, index)
                                                }
                                                if (!kept.isNullOrEmpty()) {
                                                    words = words + (index to kept)
                                                    continue
                                                }
                                                val layer = withContext(Dispatchers.IO) {
                                                    pdfText?.let { PdfTextPage.words(it, index) }
                                                }
                                                if (!layer.isNullOrEmpty()) {
                                                    withContext(Dispatchers.IO) {
                                                        OcrText.save(context, loaded.id, index, layer)
                                                    }
                                                    words = words + (index to layer)
                                                    continue
                                                }
                                                val picture = withContext(Dispatchers.IO) {
                                                    draw(index, OCR_WIDTH, 1f, OCR_CAP, null, screen = true)
                                                } ?: continue
                                                val outcome = PageOcr.read(context, engine, waraqa, picture.bitmap, language)
                                                if (outcome is TextReader.Outcome.Read) {
                                                    withContext(Dispatchers.IO) {
                                                        OcrText.save(context, loaded.id, index, outcome.words)
                                                    }
                                                    words = words + (index to outcome.words)
                                                }
                                                delay(20)
                                            }
                                        }
                                        searching = false
                                    }
                                },
                            ) {
                                Text("اقرأ بقية الصفحات للبحث", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (searchQuery.trim().length >= 2 && searchHits.isEmpty() && !searching) {
                            Text(
                                "لا موضع لهذه الكلمة فيما قُرئ من الكتاب.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else if (searchHits.isNotEmpty()) {
                            Text("${searchHits.size} موضعًا", style = MaterialTheme.typography.bodySmall)
                        }
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                            items(searchHits) { hit ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val at = hit.page.coerceIn(0, (pages - 1).coerceAtLeast(0))
                                            page = at
                                            foundPage = at
                                            found = hit.word to hit.word
                                            if (scrolling) {
                                                scope.launch {
                                                    listState.animateScrollToItem(at)
                                                    // The page is brought to the middle of the
                                                    // screen, so the word is under his eye and not
                                                    // at the edge of it.
                                                    val view = listState.layoutInfo.viewportEndOffset -
                                                        listState.layoutInfo.viewportStartOffset
                                                    listState.scrollBy(-view / 3f)
                                                }
                                            }
                                            searchOpen = false
                                        }
                                        .padding(vertical = 8.dp),
                                ) {
                                    Text(hit.snippet, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        "الصفحة ${hit.page + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Text(
                                text = "تم",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.clickable { searchOpen = false }.padding(8.dp),
                            )
                        }
                    }
                }
            }
        }

        if (marksOpen) {
            Dialog(onDismissRequest = { marksOpen = false }) {
                Surface(shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "الإشارات المرجعية",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "الفهرس",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable { marksOpen = false; tocOpen = true }
                                    .padding(8.dp),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = {
                            // «الملاحظات» has its door here and not on the top bar: that bar is
                            // full once the lock stands in it, and a button squeezed to nothing is
                            // worse than a door one tap further in. It comes first in this window,
                            // above the page note and the bookmark, because it is the one he opens.
                            marksOpen = false
                            notes.sheetOpen = true
                            bars.hide()
                        }) {
                            Text("الملاحظات", color = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(onClick = {
                            // «ملاحظة على الصفحة» lived on the top bar until the «+» became the
                            // text box; it keeps its door here, beside the bookmark.
                            marksOpen = false
                            noteArmed = true
                            noteSpot = null
                            marquee = null
                            bars.reveal()
                        }) {
                            Text("ملاحظة على الصفحة", color = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(onClick = {
                            val mark = Bookmark(
                                href = "pdf:$page",
                                progression = if (pages > 1) page.toDouble() / (pages - 1) else 0.0,
                                title = "الصفحة ${page + 1}",
                                at = System.currentTimeMillis(),
                            )
                            bookmarks.add(loaded.id, mark)
                            bookmarkList = bookmarks.list(loaded.id)
                        }) {
                            Text("إضافة علامة هنا", color = MaterialTheme.colorScheme.primary)
                        }
                        if (bookmarkList.isEmpty()) {
                            Text("لا إشارات في هذا الملف.", style = MaterialTheme.typography.bodySmall)
                        }
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                            items(bookmarkList) { mark ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        Modifier
                                            .weight(1f)
                                            .clickable {
                                                val at = mark.href.removePrefix("pdf:")
                                                    .toIntOrNull()
                                                if (at != null) {
                                                    page = at.coerceIn(0, (pages - 1).coerceAtLeast(0))
                                                    if (scrolling) {
                                                        scope.launch { listState.animateScrollToItem(at) }
                                                    }
                                                }
                                                marksOpen = false
                                            },
                                    ) {
                                        Text(
                                            mark.title.ifBlank { "موضع" },
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                        )
                                        Text(
                                            "${(mark.progression * 100).toInt()}٪",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = "حذف",
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier
                                            .clickable {
                                                bookmarks.remove(loaded.id, mark.at)
                                                bookmarkList = bookmarks.list(loaded.id)
                                            }
                                            .padding(8.dp),
                                    )
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Text(
                                text = "تم",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.clickable { marksOpen = false }.padding(8.dp),
                            )
                        }
                    }
                }
            }
        }

        if (notes.sheetOpen) {
            NotesSheet(
                state = notes,
                onJump = { note ->
                    notes.sheetOpen = false
                    val at = PdfMarks.pageOf(note.cfi)
                    if (at != null) {
                        page = at.coerceIn(0, (pages - 1).coerceAtLeast(0))
                        if (scrolling) {
                            scope.launch { listState.animateScrollToItem(at) }
                        }
                        // The note comes back with its page: the bar that carries «تعديل» and
                        // «حذف» stands on the passage it was written on.
                        openMark = note.id
                        openMarkPage = at
                        pick = markRange(note.id)
                        // The page may not be read yet: the selection is made when its words arrive.
                        pickWhenWords = if (pick == null) note.id else null
                    }
                },
                onExport = { notes.export() },
                onClose = { notes.sheetOpen = false },
            )
        }

        // «تراجع»: the line that stands after a note is deleted, from the page or from the list.
        // It is composed after the list so it shows over it, it keeps clear of the bars, and it goes
        // by itself, so nothing is left lying over the page he is reading.
        undoNote?.let { gone ->
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                shadowElevation = 3.dp,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 120.dp),
            ) {
                Row(
                    Modifier.padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        // A mark with no words on it is a highlight, and erasing one is not the
                        // same as deleting a note: the line says what he did.
                        if (gone.note.isBlank()) "اتمسح التظليل" else "حُذفت الملاحظة",
                        fontSize = 12.sp,
                        color = Soft,
                    )
                    TextButton(onClick = { restoreMark(gone) }) {
                        Text("تراجع", color = Accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (testOpen) {
            AlertDialog(
                onDismissRequest = { testOpen = false },
                title = { Text("فحص النصّاص", fontWeight = FontWeight.Bold) },
                text = {
                    Column(
                        Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            if (testing) "يُفحص…" else testReport,
                            fontSize = 13.sp,
                            color = Charcoal,
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { testOpen = false }) { Text("رجوع") }
                },
            )
        }

        if (barsVisible || editing) {
            ReaderTopBar(
                title = loaded.title,
                onBack = onClose,
                // The bar keeps clear of the status bar and of the cutout in either way he holds
                // the phone: upright, or lying sideways with the cutout at one end. The lock sits
                // first among the options, so a narrow bar never drops it off the end.
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onGloballyPositioned {
                        topBarBottom = it.positionInParent().y + it.size.height
                    }
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                        ),
                    ),
                actions = {
                    // «فحص»: the reading path, run on demand, with what it found on the screen.
                    TextButton(onClick = {
                        testReport = ""
                        runReadingTest()
                        testOpen = true
                    }) {
                        Text("فحص", fontSize = 12.sp, color = Charcoal)
                    }
                    if (scrolling && zoom < 1f) {
                        // Narrower than the screen there is nothing to move sideways: the control is
                        // there, quiet, rather than pretending to hold something.
                        Row(
                            Modifier
                                .background(CreamDeep, RoundedCornerShape(20.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.LockOpen,
                                contentDescription = "الموضع غير مثبَّت",
                                tint = Soft,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text("تثبيت", fontSize = 12.sp, color = Soft)
                        }
                        Spacer(Modifier.size(4.dp))
                    } else if (lockX || PdfPlacement.holds(zoom)) {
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
                    if (prefs.pdfEditing) {
                        TopBarButton(
                            icon = if (editing) Icons.Filled.Check else Icons.Filled.Create,
                            name = if (editing) "إنهاء الكتابة" else "الكتابة على الصفحة",
                            tint = if (editing) Accent else Charcoal,
                            onClick = {
                                // Editing no longer throws him out of «تمرير»: the mode he reads in
                                // is the mode he marks in, and a box there is written in where it
                                // stands.
                                editing = !editing
                                textPlace = false
                                bars.reveal()
                            },
                        )
                    }
                    if (textPlace) {
                        Text("انقر على الصفحة لتكتب", fontSize = 11.sp, color = Accent)
                    }
                    // The «+» he circled is the text box: tap it, then tap the page, and a box
                    // opens there to write in. One placement per tap of the button.
                    TopBarButton(
                        icon = Icons.Filled.TextFields,
                        name = "مربع نص على الصفحة",
                        tint = if (textPlace) Accent else Charcoal,
                        onClick = {
                            if (textPlace) {
                                textPlace = false
                            } else {
                                if (!editing) editing = true
                                tool = EditTool.Text
                                textPlace = true
                            }
                            bars.reveal()
                        },
                    )
                    TopBarButton(
                        icon = Icons.Filled.Search,
                        name = "بحث في الكتاب",
                        onClick = { searchOpen = true; bars.reveal() },
                    )
                    TopBarButton(
                        icon = Icons.Filled.BookmarkBorder,
                        name = "الإشارات المرجعية",
                        onClick = { marksOpen = true; bars.reveal() },
                    )
                    TopBarButton(
                        icon = Icons.Outlined.Save,
                        name = "حفظ",
                        onClick = { saveNote = null; saveOpen = true },
                    )
                    TopBarButton(
                        icon = Icons.Outlined.Settings,
                        name = "إعدادات الصفحة",
                        onClick = { settingsOpen = true },
                    )
                },
            )

            if (editing) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .imePadding()
                        .onGloballyPositioned {
                            barTop = it.positionInParent().y
                            barHeight = it.size.height.toFloat()
                        },
                ) {
                    if (tool == EditTool.Text) {
                        // His writing strip, with the keyboard under it: the tools of a box of words
                        // and nothing of the pen.
                        WritingBar(
                            set = textSet,
                            onSet = { applyTextSet(it) },
                            size = inkSize,
                            onSize = { value ->
                                inkSize = value
                                openText?.let { id -> changeText(id) { it.copy(size = textHeight()) } }
                            },
                            colour = inkColour,
                            palette = offeredColours,
                            kept = prefs.inkCustom,
                            onKeep = { prefs.keepInkColour(it) },
                            setsMask = prefs.inkSets,
                            onSets = { prefs.chooseInkSets(it) },
                            dropping = dropping,
                            onColour = { picked ->
                                dropping = false
                                useColour(picked)
                            },
                            onEyedropper = { dropping = !dropping },
                            canUndo = undoStack.isNotEmpty(),
                            onUndo = {
                                if (undoStack.isNotEmpty()) {
                                    val previous = undoStack.removeAt(undoStack.lastIndex)
                                    redoStack.add(pagesInk)
                                    pagesInk = previous
                                }
                            },
                            canRedo = redoStack.isNotEmpty(),
                            onRedo = {
                                if (redoStack.isNotEmpty()) {
                                    val next = redoStack.removeAt(redoStack.lastIndex)
                                    undoStack.add(pagesInk)
                                    pagesInk = next
                                }
                            },
                            onDelete = { deleteOpenText() },
                            onToPen = {
                                // The pen in the circle at the end of the strip: the same page, and
                                // the hand draws on it instead of writing.
                                dropEmptyText()
                                openText = null
                                panelOpen = true
                                tool = EditTool.Pen
                            },
                        )
                    } else {
                    PdfEditBar(
                        tool = tool,
                        onTool = {
                            tool = it
                            if (it != EditTool.Text) {
                                // Leaving the writing tool puts the box away: its frame goes, and
                                // the keyboard with it.
                                dropEmptyText()
                                openText = null
                                selectedText = null
                                movingText = null
                            } else {
                                // Picking the writing tool arms one box, as the top-bar button does.
                                textPlace = true
                            }
                        },
                        nib = nib,
                        onNib = { nib = it },
                        colour = inkColour,
                        onColour = { picked ->
                            dropping = false
                            useColour(picked)
                        },
                        palette = offeredColours,
                        kept = prefs.inkCustom,
                        onKeep = { prefs.keepInkColour(it) },
                        setsMask = prefs.inkSets,
                        onSets = { prefs.chooseInkSets(it) },
                        dropping = dropping,
                        onEyedropper = { dropping = !dropping },
                        opacity = prefs.highAlpha,
                        onOpacity = { prefs.chooseHighAlpha(it) },
                        textWeight = prefs.textWeight,
                        onTextWeight = { prefs.chooseTextWeight(it) },
                        textWeightOn = prefs.textWeightOn,
                        onTextWeightOn = { prefs.chooseTextWeightOn(it) },
                        laserShape = prefs.laserShape,
                        onLaserShape = { prefs.chooseLaserShape(it) },
                        laserRainbow = prefs.laserRainbow,
                        onLaserRainbow = { prefs.chooseLaserRainbow(it) },
                        eraseHighlightOnly = prefs.eraseHighlightOnly,
                        onEraseHighlightOnly = { prefs.chooseEraseHighlightOnly(it) },
                        selectFree = prefs.selectionFree,
                        onSelectFree = { prefs.chooseSelectionFree(it) },
                        selectPartial = prefs.selectionPartial,
                        onSelectPartial = { prefs.chooseSelectionPartial(it) },
                        onEraseAll = {
                            // Every mark on this page, in one step that «تراجع» puts back.
                            keepUndo()
                            // Every mark on this page, words included: «مسح كل العلامات» used to
                            // leave the text boxes behind.
                            withLayers(
                                page,
                                layersOf(page).map { it.copy(strokes = emptyList(), texts = emptyList()) },
                            )
                            openText = null
                            openTextPage = null
                            selectedText = null
                            selection = emptySet()
                            selectionBox = null
                        },
                        size = inkSize,
                        onSize = { value ->
                            inkSize = value
                            if (tool == EditTool.Select) {
                                restyleSelection(width = 0.0015f + value * 0.012f)
                            } else {
                                openText?.let { id -> changeText(id) { it.copy(size = textHeight()) } }
                            }
                        },
                        straighten = straightenOn,
                        onStraighten = { straightenOn = it },
                        strokeEraser = strokeEraser,
                        onStrokeEraser = { strokeEraser = it },
                        canUndo = undoStack.isNotEmpty(),
                        onUndo = {
                            if (undoStack.isNotEmpty()) {
                                val previous = undoStack.removeAt(undoStack.lastIndex)
                                redoStack.add(pagesInk)
                                pagesInk = previous
                            }
                        },
                        canRedo = redoStack.isNotEmpty(),
                        onRedo = {
                            if (redoStack.isNotEmpty()) {
                                val next = redoStack.removeAt(redoStack.lastIndex)
                                undoStack.add(pagesInk)
                                pagesInk = next
                            }
                        },
                        hasSelection = selection.isNotEmpty(),
                        onDeleteSelection = { deleteSelection() },
                        onCopySelection = { copySelection() },
                        onLayers = { layersOpen = true },
                        onDone = {
                            editing = false
                            dropEmptyText()
                            openText = null
                            selectedText = null
                            movingText = null
                            textPlace = false
                        },
                        panelOpen = panelOpen,
                        onPanel = { panelOpen = it },
                        // His magnifier, in place of the panel, while a selection is being drawn.
                        magnifier = if (tool == EditTool.Select &&
                            (marquee != null || selectionBox != null)
                        ) {
                            {
                                SelectionMagnifier(
                                    bitmap = sheet?.bitmap,
                                    filter = filter,
                                    layers = layersOf(page),
                                    fittedX = fitted.x,
                                    fittedY = fitted.y,
                                    at = selectAt,
                                    onBack = { moveSelection(-0.008f, 0f) },
                                    onForward = { moveSelection(0.008f, 0f) },
                                    onReturn = { clearSelection() },
                                )
                            }
                        } else {
                            null
                        },
                    )
                    }
                }
            } else {
                // The bar with the page and the way to another. The line he drags is not here: he
                // asked for it gone from a document, and the counter and the percentage stay.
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
    }

    if (goToPageOpen) {
        GoToPageDialog(
            pages = pages,
            onGo = { wanted -> page = (wanted - 1).coerceIn(0, (pages - 1).coerceAtLeast(0)) },
            onClose = { goToPageOpen = false },
        )
    }

    if (layersOpen) {
        LayersDialog(
            layers = layersOf(page),
            current = layerId,
            onPick = { layerId = it },
            onToggle = { id ->
                withLayers(
                    page,
                    layersOf(page).map { if (it.id == id) it.copy(visible = !it.visible) else it },
                )
            },
            onAdd = {
                keepUndo()
                val id = "layer-${System.currentTimeMillis()}"
                withLayers(page, layersOf(page) + InkLayer(id, "طبقة ${layersOf(page).size + 1}"))
                layerId = id
            },
            onDelete = { id ->
                keepUndo()
                withLayers(page, layersOf(page).filterNot { it.id == id })
                if (layerId == id) layerId = FIRST_LAYER
            },
            onClose = { layersOpen = false },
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

    if (saveOpen) {
        Dialog(onDismissRequest = { if (!saving) saveOpen = false }) {
            Surface(shape = RoundedCornerShape(18.dp), color = CreamDeep) {
                Column(Modifier.padding(18.dp)) {
                    Text("حفظ", fontSize = 17.sp, color = Charcoal)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "التعديل يكون إما على نسخة من الملف أو الملف نفسه.",
                        fontSize = 12.sp,
                        color = Soft,
                    )
                    Spacer(Modifier.height(14.dp))
                    if (saving) {
                        Text("يُكتب الملف…", fontSize = 13.sp, color = Charcoal)
                    } else {
                        SaveChoice(
                            title = "نسخة من الملف",
                            subtitle = "تُضاف إلى المكتبة، والأصل كما هو",
                        ) { startSave(false) }
                        Spacer(Modifier.height(8.dp))
                        SaveChoice(
                            title = "على الملف نفسه",
                            subtitle = "يُكتب الملف كاملًا ثم يحلّ محلّ الأصل، ونسخة مما كان محفوظة",
                        ) { startSave(true) }
                    }
                    saveNote?.let {
                        Spacer(Modifier.height(12.dp))
                        Text(it, fontSize = 12.sp, color = Accent)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "إغلاق",
                        fontSize = 13.sp,
                        color = Soft,
                        modifier = Modifier
                            .clickable { if (!saving) saveOpen = false }
                            .padding(vertical = 6.dp),
                    )
                }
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
                    PageSettingRow(
                        title = "لون الورقة يتبع الشاشة",
                        subtitle = "أطفئه لتبقى للصفحة حدودها",
                        checked = prefs.paperFollowsScreen,
                    ) { prefs.choosePaperFollowsScreen(it) }
                    Spacer(Modifier.height(6.dp))
                    // His way out: with this off the document is a document to read, and the pen
                    // has no entry anywhere.
                    PageSettingRow(
                        title = "وضع التعديل",
                        subtitle = "أطفئه فيصير المستند للقراءة وحدها",
                        checked = prefs.pdfEditing,
                    ) { prefs.choosePdfEditing(it) }
                    Spacer(Modifier.height(10.dp))
                    Text("المظهر", fontSize = 14.sp, color = Soft)
                    ThemeControl(prefs) { }
                    // «شدة التظليل»: how strong the wash under a highlight is. One value for the
                    // whole app, so a mark reads the same in a book and on a page.
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(
                            "شدة التظليل",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("أخفّ", fontSize = 11.sp, color = Soft)
                            Slider(
                                value = prefs.highlightAlpha.toFloat(),
                                onValueChange = { prefs.chooseHighlightAlpha(it.toInt()) },
                                valueRange = HIGHLIGHT_ALPHA_MIN.toFloat()..HIGHLIGHT_ALPHA_MAX.toFloat(),
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            )
                            Text("أقوى", fontSize = 11.sp, color = Soft)
                        }
                    }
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
                    // «الطبقات»: his old marks, and which of them is hidden. It used to sit in the
                    // editing strip; it is management of what is already on the page, not one of the
                    // two tools, so it lives here and the strip stays two tools wide.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .clickable {
                                settingsOpen = false
                                layersOpen = true
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "طبقات الصفحة",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Charcoal,
                            modifier = Modifier.weight(1f),
                        )
                        Text("‹", fontSize = 18.sp, color = Soft)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(
                            "انتهى",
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

/** The layer a page starts with, so the first stroke has somewhere to go. */
private const val FIRST_LAYER = "layer-1"

/** One page of the document inside the scrolling column, drawn when it comes into view. */
@Composable
private fun ScrolledPage(
    index: Int,
    washAlpha: Float = 0.34f,
    width: Int,
    paper: Color,
    filter: androidx.compose.ui.graphics.ColorFilter?,
    marks: Marks,
    edge: Color,
    sharp: Float,
    words: List<OcrText.Word>?,
    pageMarks: List<PdfMarks.Mark>,
    selected: Pair<Int, Int>?,
    found: Pair<Int, Int>? = null,
    reading: Boolean,
    onPick: (Pair<Int, Int>?) -> Unit,
    onTapMark: (String) -> Unit,
    onClear: () -> Unit,
    onEdgeScroll: (Float) -> Unit,
    /** Whether the highlighter is in his hand here: the page takes the finger and lays a band. */
    drawActive: Boolean = false,
    liveInk: InkStroke? = null,
    onInkStart: (Float, Float) -> Unit = { _, _ -> },
    onInkMove: (Float, Float) -> Unit = { _, _ -> },
    onInkEnd: () -> Unit = {},
    /** Whether the writing tool is in his hand here, and which box on this page it has hold of. */
    textActive: Boolean = false,
    openBoxId: Long? = null,
    selectedBoxId: Long? = null,
    onText: (Long, String) -> Unit = { _, _ -> },
    onBoxShape: (Long, Float, Float, Float, Float) -> Unit = { _, _, _, _, _ -> },
    onSelectBox: (Long) -> Unit = {},
    onOpenBox: (Long) -> Unit = {},
    onMoveBox: (Long, Float, Float) -> Unit = { _, _, _ -> },
    onGrabBox: (Long) -> Unit = {},
    onDropBox: () -> Unit = {},
    /** The words of a box as this sheet lays them out: left, top, width and height, as shares of it. */
    onWords: (Long, Float, Float, Float, Float) -> Unit = { _, _, _, _, _ -> },
    draw: suspend () -> Bitmap?,
    /** Where this sheet stands on the screen, so a note drawn on it knows which page it is on. */
    onBounds: (Rect) -> Unit = {},
    /** The sheet has left the column: its place on the screen is no longer its own. */
    onGone: () -> Unit = {},
    /** The box of a note being drawn on this page, as fractions of its paper. */
    marquee: FloatArray? = null,
) {
    // A page that leaves the column takes its place on the screen with it: a stale rectangle
    // would still answer a finger and put a box on the page that used to stand there.
    DisposableEffect(index) { onDispose { onGone() } }
    // The picture of this page stays on the screen while the next one is drawn. It used to be
    // remembered against the zoom as well, so every settled pinch began at nothing: the page went
    // blank for as long as its new picture took, which is the blink he saw in «تمرير» too. It is
    // remembered against the page alone, so a new page still starts clean and a new zoom does not.
    var image by remember(index) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(index, width, sharp) {
        if (width <= 0) return@LaunchedEffect
        val next = draw()
        if (next != null) image = next
    }
    val shown = image
    // The sheet is lifted off the ground with an edge and a shadow, and the gap between two sheets
    // stays narrow: he asked for the break to be seen, not for a band of empty screen, and the
    // number a page carries is the document's own, not one of ours.
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 3.dp)
                .shadow(3.dp, RoundedCornerShape(1.dp))
                .border(0.5.dp, edge, RoundedCornerShape(1.dp))
                .background(paper)
                .onSizeChanged { boxSize = it }
                .onGloballyPositioned { onBounds(it.boundsInWindow()) },
        ) {
            if (shown != null && shown.width > 0) {
                // The page and his marks are one surface here too, so a marked page reads marked
                // in the column, at whatever size the column stands.
                // Kept for the same reason as on the page itself: a new wrapper means the whole
                // picture goes to the screen again.
                val picture = remember(shown) { shown.asImageBitmap() }
                Image(
                    bitmap = picture,
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    colorFilter = filter,
                    modifier = Modifier.fillMaxWidth(),
                )
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .let { base ->
                            if (!drawActive) base else base.pointerInput(index, drawActive) {
                                val w = boxSize.width.coerceAtLeast(1).toFloat()
                                val h = boxSize.height.coerceAtLeast(1).toFloat()
                                detectDragGestures(
                                    onDragStart = { at ->
                                        onInkStart((at.x / w).coerceIn(0f, 1f), (at.y / h).coerceIn(0f, 1f))
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        onInkMove(
                                            (change.position.x / w).coerceIn(0f, 1f),
                                            (change.position.y / h).coerceIn(0f, 1f),
                                        )
                                    },
                                    onDragEnd = { onInkEnd() },
                                    onDragCancel = { onInkEnd() },
                                )
                            }
                        },
                ) {
                    marks.layers.forEach { layer ->
                        if (layer.visible) {
                            layer.strokes.forEach { drawInkStroke(it, size.width, size.height) }
                        }
                    }
                    liveInk?.let { drawInkStroke(it, size.width, size.height) }
                    // The box of a note, drawn as his finger moves it: the same rectangle the single
                    // page draws for a selection, in the column's own size.
                    marquee?.let { box ->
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
                }
                // The words of this page, if it has been read, over the picture at the size it is
                // drawn at here: the same layer the single page uses, in the column's own terms.
                OcrOverlay(
                    // The column shares the gesture with its scroller, so a selection's own release
                    // must not be read as a tap that lets it go.
                    holdSelection = true,
                    washAlpha = washAlpha,
                    words = words,
                    marks = pageMarks,
                    selected = selected,
                    found = found,
                    enabled = true,
                    viewWidth = boxSize.width,
                    viewHeight = boxSize.height,
                    fitted = Offset(boxSize.width.toFloat(), boxSize.height.toFloat()),
                    zoom = 1f,
                    pan = Offset.Zero,
                    onPick = onPick,
                    onTapMark = onTapMark,
                    onClear = onClear,
                    onEdgeScroll = onEdgeScroll,
                    // The page in the column has no bounded height, so the layer takes the sheet's
                    // own size instead of asking for the whole screen: measured against an endless
                    // column it came out with no size at all — no drawing and no touch.
                    modifier = Modifier.matchParentSize(),
                )
                marks.layers.forEach { layer ->
                    if (layer.visible) {
                        layer.texts.forEach { box ->
                            TextOnPage(
                                box = box,
                                pageWidth = shown.width.toFloat(),
                                pageHeight = shown.height.toFloat(),
                                open = box.id == openBoxId,
                                selected = box.id == selectedBoxId,
                                active = textActive,
                                onText = { typed -> onText(box.id, typed) },
                                onBox = { id, x, y, wide, high -> onBoxShape(id, x, y, wide, high) },
                                onSelect = onSelectBox,
                                onOpen = onOpenBox,
                                onMove = onMoveBox,
                                onGrab = onGrabBox,
                                onDrop = onDropBox,
                                onWords = onWords,
                            )
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxWidth().height(360.dp))
            }
        }
    }
}

/**
 * A picture that is made when the things it depends on change, and kept until they change again.
 * [key] says what it depends on: the page, the width, the zoom and the slice.
 */
@Composable
private fun pictureFor(key: Any?, produce: suspend () -> PagePicture?): PagePicture? {
    // The picture he already has stays up while the next one is made. It used to be remembered
    // against the key, so a new key began at nothing: at every step of a pinch the sharp slice was
    // dropped for as long as its replacement took to render, and the blurred sheet showed through
    // between the two. One picture, replaced only when its successor has actually arrived.
    val held = remember { mutableStateOf<PagePicture?>(null) }
    val request = rememberUpdatedState(produce)
    LaunchedEffect(key) {
        val next = request.value()
        if (next != null) held.value = next
    }
    return held.value
}

/**
 * The part of the page that is on the screen, as fractions of it, for the zoom and the place he has
 * come to rest at. Null when the whole sheet already fits, which is the ordinary case. A margin is
 * left round the slice so that a small move does not show a blank edge before the next one lands.
 */
private fun visibleCrop(
    zoom: Float,
    panX: Float,
    panY: Float,
    fitted: Offset,
    viewWidth: Int,
    viewHeight: Int,
): FloatArray? {
    if (zoom <= 1.02f || fitted.x <= 0f || fitted.y <= 0f || viewWidth == 0 || viewHeight == 0) {
        return null
    }
    val wide = fitted.x * zoom
    val high = fitted.y * zoom
    val left = viewWidth / 2f - wide / 2f + panX
    val top = viewHeight / 2f - high / 2f + panY
    val x0 = ((0f - left) / wide).coerceIn(0f, 1f)
    val x1 = ((viewWidth - left) / wide).coerceIn(0f, 1f)
    val y0 = ((0f - top) / high).coerceIn(0f, 1f)
    val y1 = ((viewHeight - top) / high).coerceIn(0f, 1f)
    if (x1 - x0 <= 0.02f || y1 - y0 <= 0.02f) return null
    val marginX = (x1 - x0) * 0.25f
    val marginY = (y1 - y0) * 0.25f
    return floatArrayOf(
        (x0 - marginX).coerceAtLeast(0f),
        (y0 - marginY).coerceAtLeast(0f),
        (x1 + marginX).coerceAtMost(1f),
        (y1 + marginY).coerceAtMost(1f),
    )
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

/** One of the two ways his marks leave the app, as a row he can read and tap. */
@Composable
private fun SaveChoice(title: String, subtitle: String, onPick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Cream, RoundedCornerShape(14.dp))
            .clickable { onPick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(title, fontSize = 15.sp, color = Charcoal)
        Spacer(Modifier.height(3.dp))
        Text(subtitle, fontSize = 11.sp, color = Soft)
    }
}

/**
 * One button of the reader's top bar: the same size for every one of them, so the row reads as
 * separate buttons with an even gap rather than a strip of shapes pressed together, and the name
 * shows on a long press instead of taking room in the bar.
 */
@Composable
private fun TopBarButton(
    icon: ImageVector,
    name: String,
    onClick: () -> Unit,
    tint: Color = Charcoal,
) {
    var named by remember { mutableStateOf(false) }
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = { named = true },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = name, tint = tint, modifier = Modifier.size(22.dp))
        if (named) {
            Popup(
                alignment = Alignment.BottomCenter,
                offset = IntOffset(0, 26),
                onDismissRequest = { named = false },
            ) {
                Text(
                    name,
                    fontSize = 11.sp,
                    color = Cream,
                    modifier = Modifier
                        .background(Charcoal, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            LaunchedEffect(named) {
                delay(1400)
                named = false
            }
        }
    }
}
