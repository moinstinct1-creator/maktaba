package app.maktaba.reader.readium

import android.view.ViewGroup
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commit
import app.maktaba.reader.R
import app.maktaba.reader.data.Bookmark
import app.maktaba.reader.data.Dictionaries
import app.maktaba.reader.ui.RootLine
import app.maktaba.reader.ui.meaningCardOpen
import app.maktaba.reader.ui.shownRoot
import app.maktaba.reader.data.Bookmarks
import app.maktaba.reader.data.Library
import app.maktaba.reader.data.MarkIntensity
import app.maktaba.reader.data.Note
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.publication.Locator
import app.maktaba.reader.ui.Accent
import app.maktaba.reader.ui.ComposeNoteDialog
import app.maktaba.reader.ui.NotesSheet
import app.maktaba.reader.ui.NotesState
import app.maktaba.reader.ui.OpenedNoteDialog
import app.maktaba.reader.ui.SelectionActions
import app.maktaba.reader.ui.CustomColoursScreen
import app.maktaba.reader.pdf.ColourSetsDialog
import app.maktaba.reader.ui.customPageColour
import app.maktaba.reader.ui.MaktabaPalette
import app.maktaba.reader.ui.readerTheme
import app.maktaba.reader.ui.Charcoal
import app.maktaba.reader.epub.EpubSearch
import app.maktaba.reader.ui.Cream
import app.maktaba.reader.ui.DirectionControl
import app.maktaba.reader.ui.FontFamilyControl
import app.maktaba.reader.ui.isRightToLeft
import app.maktaba.reader.ui.towardPage
import app.maktaba.reader.ui.LayoutModeControl
import app.maktaba.reader.ui.MarginsControl
import app.maktaba.reader.ui.Soft
import app.maktaba.reader.ui.TextAlignControl
import app.maktaba.reader.ui.FontSizeControl
import app.maktaba.reader.ui.FontWeightControl
import app.maktaba.reader.ui.LineSpacingControl
import app.maktaba.reader.ui.ReaderGroup
import app.maktaba.reader.ui.SelectionDelayControl
import app.maktaba.reader.ui.HIGHLIGHT_ALPHA_MAX
import app.maktaba.reader.ui.HIGHLIGHT_ALPHA_MIN
import app.maktaba.reader.ui.ReaderPrefs
import app.maktaba.reader.ui.ReaderBottomBar
import app.maktaba.reader.ui.ReaderTopBar
import app.maktaba.reader.ui.RULER_HEIGHT
import app.maktaba.reader.ui.ProgressRuler
import app.maktaba.reader.ui.percent
import app.maktaba.reader.ui.ThemeControl
import app.maktaba.reader.ui.ZoneAction
import app.maktaba.reader.ui.ZonePrefs
import app.maktaba.reader.ui.zoneAt
import app.maktaba.reader.ui.Terracotta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.text.NumberFormat
import java.util.Locale

/**
 * The reader screen, on the Readium navigator. Everything outside the page is ours: the bars,
 * the table of contents, the settings. The page itself is Readium's.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReadiumReaderScreen(
    bookId: String,
    library: Library,
    prefs: ReaderPrefs,
    zones: ZonePrefs,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val handle = remember(bookId) { ReadiumSession.handle(bookId) }
    val scope = rememberCoroutineScope()
    // What «معنى» found for the word he selected, or the sentence that says why there is nothing.
    var meaning by remember { mutableStateOf<Dictionaries.Meaning?>(null) }
    // The other entries the same question found: a word that is not a head word of its own can
    // still be the beginning of several, and those are what he is offered to choose from.
    var meaningHits by remember { mutableStateOf<List<Dictionaries.Meaning>>(emptyList()) }
    var meaningNote by remember { mutableStateOf<String?>(null) }
    /** The word he asked about, for the line that says what the entries below it are. */
    var meaningWord by remember { mutableStateOf("") }
    // «الجذر»: what the card stands on, and the field he writes his own in when the app did not
    // know it.
    var rootEditing by remember { mutableStateOf(false) }
    var rootTyped by remember { mutableStateOf("") }
    var rootNote by remember { mutableStateOf<String?>(null) }
    // Closing the card is one act: the meaning, the entries under it and the sentence all go, or
    // the card stays standing with nothing in it.
    fun closeMeaning() {
        meaning = null
        meaningHits = emptyList()
        meaningNote = null
        meaningWord = ""
        // The root he was writing belongs to the word he was writing it for: a new word starts
        // from its own root, not from the last one's.
        rootEditing = false
        rootTyped = ""
        rootNote = null
    }
    // «وضع الشاشة الدائمة»: while the reader is open the screen stays awake, and it lets go the
    // moment he leaves or turns the setting off.
    DisposableEffect(prefs.keepAwake, activity) {
        val window = activity?.window
        if (prefs.keepAwake) {
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // The gesture strip along the bottom edge is there whether the system bars are shown or not,
    // so the chrome is kept clear of it by the inset the window still reports when they are hidden.
    // (safeDrawing falls to zero once the bars hide, which is what left the ruler on the edge.)
    val bottomGesture = WindowInsets.navigationBarsIgnoringVisibility.only(WindowInsetsSides.Bottom)
    // His notes on this book, kept in the app's database and drawn on the page by the reader.
    val notes = remember(bookId) { NotesState(library, bookId, scope, prefs) }
    LaunchedEffect(bookId) { notes.load() }
    LaunchedEffect(notes.notes, prefs.highlightAlpha) {
        handle.drawNotes(notes.notes.mapNotNull { decorationOf(it, prefs.highlightAlpha) })
    }
    DisposableEffect(handle) {
        handle.onNoteTapped = { id -> notes.opened = notes.notes.firstOrNull { it.id == id } }
        onDispose { handle.onNoteTapped = null }
    }

    var title by remember { mutableStateOf("") }
    var failure by remember { mutableStateOf<String?>(null) }
    var tocOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var fallbackNote by remember { mutableStateOf(true) }
    var stage by remember { mutableStateOf("يفتح الملف") }
    var opened by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<EpubSearch.Hit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var bookFile by remember { mutableStateOf<java.io.File?>(null) }
    val bookmarks = remember(bookId) { Bookmarks(context) }
    var marks by remember(bookId) { mutableStateOf(bookmarks.list(bookId)) }
    var marksOpen by remember { mutableStateOf(false) }
    var goToPageOpen by remember { mutableStateOf(false) }
    var markNote by remember { mutableStateOf<String?>(null) }
    var coloursOpen by remember { mutableStateOf(false) }
    var noteSetsOpen by remember { mutableStateOf(false) }

    // One place where a change becomes a command to the engine, whichever surface wrote the value.
    val apply: () -> Unit = { handle.applyPreferences(prefs.toEpubPreferences()) }
    val prefsKey = listOf(
        prefs.layoutMode, prefs.fontSize, prefs.lineHeight, prefs.theme, MaktabaPalette.night,
        prefs.customPage, prefs.customText, prefs.customShift,
        prefs.direction, prefs.fontWeight, prefs.fontArabic, prefs.fontLatin, prefs.textAlign, prefs.pageMargins,
    ).joinToString("|")
    var appliedKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(prefsKey) {
        // The book already opened with these values; only a later change is a command.
        if (appliedKey == null) {
            appliedKey = prefsKey
            return@LaunchedEffect
        }
        appliedKey = prefsKey
        handle.applyPreferences(prefs.toEpubPreferences())
    }

    LaunchedEffect(query) {
        val needle = query.trim()
        val file = bookFile
        if (needle.length < 2 || file == null) {
            hits = emptyList()
            return@LaunchedEffect
        }
        searching = true
        delay(300)
        hits = withContext(Dispatchers.IO) { EpubSearch.search(file, needle) }
        searching = false
    }

    LaunchedEffect(bookId) {
        val book = library.book(bookId)
        if (book == null) {
            failure = "الكتاب غير موجود في المكتبة"
            return@LaunchedEffect
        }
        title = book.title
        // A book that has to be built from his own file is built off the main thread: a Word
        // document or a comic can take a moment, and the screen must not wait for it.
        bookFile = withContext(Dispatchers.IO) { library.bookFile(book) }
        try {
            stage = "يفتح الملف"
            withContext(Dispatchers.IO) {
                withTimeout(OPEN_TIMEOUT_MS) {
                    ReadiumSession.open(context, bookId, library.bookFile(book))
                }
            }
            opened = true
            stage = "يهيّئ الصفحات"
        } catch (t: TimeoutCancellationException) {
            failure = "تأخّر فتح الكتاب ولم يكتمل. أعد فتحه، فإن تكرّر فالملف هو السبب."
        } catch (t: Throwable) {
            failure = t.message ?: "تعذّر فتح الكتاب"
        }
    }

    // A new search starts on a clean page: the marks of the last one are taken off first.
    LaunchedEffect(searchOpen) {
        if (searchOpen) handle.unmarkInPage()
    }

    // The bars are chrome, not furniture: they come back on a tap and leave on their own.
    LaunchedEffect(handle.barsVisible) {
        if (handle.barsVisible) {
            delay(BARS_VISIBLE_MS)
            handle.hideBars()
        }
    }

    // The zones he laid out: a touch on the page goes to whichever zone holds it, and the zone
    // does what he gave it. The page still gets every touch; this only reads where it landed.
    DisposableEffect(handle) {
        handle.onTapAt = { x, y ->
            // The light a search left on the page goes out at his first touch: it was a signpost,
            // not a mark of his own.
            scope.launch { handle.unmarkInPage() }
            val rtl = handle.rtl
            when (zoneAt(zones.zones, x, y)?.action?.towardPage(rtl)) {
                ZoneAction.Next -> handle.next(prefs.animatedTurns)
                ZoneAction.Prev -> handle.prev(prefs.animatedTurns)
                ZoneAction.Options -> handle.toggleBars()
                ZoneAction.Bookmark -> {
                    val href = handle.href
                    markNote = if (href == null) {
                        "لم يُعرف موضع الصفحة بعد"
                    } else {
                        val added = bookmarks.add(
                            bookId,
                            Bookmark(
                                href = href,
                                progression = handle.progression,
                                title = handle.chapter.ifBlank { title },
                                at = System.currentTimeMillis(),
                            ),
                        )
                        marks = bookmarks.list(bookId)
                        if (added) "وُضعت إشارة مرجعية" else "الموضع مُشار إليه بالفعل"
                    }
                }
                ZoneAction.Theme -> {
                    val order = listOf("auto", "day", "sepia", "night", "custom")
                    val next = order[(order.indexOf(prefs.theme).coerceAtLeast(0) + 1) % order.size]
                    prefs.chooseTheme(next)
                }
                ZoneAction.None, null -> Unit
            }
        }
        onDispose { handle.onTapAt = null }
    }

    LaunchedEffect(markNote) {
        if (markNote != null) {
            delay(MARK_NOTE_MS)
            markNote = null
        }
    }

    // The navigator must not be able to leave the screen turning forever with no word.
    LaunchedEffect(opened) {
        if (!opened) return@LaunchedEffect
        delay(NAVIGATOR_TIMEOUT_MS)
        if (!handle.ready) {
            failure = "فُتح الملف، لكن العرض لم يبدأ. المرحلة: $stage"
        }
    }

    // Fullscreen: the status bar and the navigation bar step aside while he reads, and come back
    // the moment the book is closed, whatever the setting says afterwards.
    val rootView = LocalView.current
    LaunchedEffect(prefs.fullscreen, rootView) {
        val window = rootView.context.findActivity()?.window ?: return@LaunchedEffect
        val controller = androidx.core.view.WindowCompat.getInsetsController(window, rootView)
        if (prefs.fullscreen) {
            controller.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }

    // Where he stopped is written down as he reads and kept when he leaves, so the library shows his
    // real percentage and the book opens where he left it. Nothing was written before this, so
    // every EPUB read so far showed 0% and reopened at its first page.
    var restored by remember(bookId) { mutableStateOf(false) }
    LaunchedEffect(handle.ready) {
        if (!handle.ready || restored) return@LaunchedEffect
        restored = true
        val stored = library.book(bookId)?.cfi ?: return@LaunchedEffect
        val href = stored.substringBeforeLast('#', "")
        val progression = stored.substringAfterLast('#', "").toDoubleOrNull()
        if (href.isNotBlank() && progression != null) handle.goToHref(href, progression)
    }
    LaunchedEffect(handle.ready, handle.fraction, handle.href, handle.progression) {
        if (!handle.ready || !restored) return@LaunchedEffect
        val at = handle.href?.let { "$it#${handle.progression}" } ?: return@LaunchedEffect
        library.saveProgress(bookId, at, handle.fraction, handle.position, handle.pages ?: 0)
    }

    DisposableEffect(bookId) {
        onDispose {
            val window = rootView.context.findActivity()?.window
            if (window != null) {
                androidx.core.view.WindowCompat.getInsetsController(window, rootView)
                    .show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    DisposableEffect(bookId) {
        onDispose {
            // The place he was in is written on the way out as well, so closing the app straight
            // after a page turn cannot lose it.
            if (handle.ready) {
                val at = handle.href?.let { "$it#${handle.progression}" }
                if (at != null) scope.launch {
                    library.saveProgress(bookId, at, handle.fraction, handle.position, handle.pages ?: 0)
                }
            }
            // «المقروء» fills itself: a book closed at its last page joins the list on its own.
            if (handle.fraction >= FINISHED_FRACTION) library.markFinished(bookId)
            activity?.supportFragmentManager?.findFragmentById(R.id.readium_host)?.let { fragment ->
                activity.supportFragmentManager.commit { remove(fragment) }
            }
            ReadiumSession.close(bookId)
            library.releaseFile(bookId)
        }
    }

    val error = failure
    // The bands above and below the page take the page's colour, and they take it from the engine
    // itself rather than from a copy of it: Theme.LIGHT paints #FFFFFF, SEPIA #FAF4E8, DARK #000000,
    // and our own copies of those (#F8F2E4, #F3E7CE, #14110F) were three seams he could see. Reading
    // the value from the engine means the two can never drift apart again.
    val pageColour = androidx.compose.ui.graphics.Color(
        when (prefs.readerTheme()) {
            "night" -> Theme.DARK.backgroundColor
            "sepia" -> Theme.SEPIA.backgroundColor
            // His own page: the band takes the very value the page is painted with, so his two
            // colours cannot leave a seam either.
            "custom" -> prefs.customPageColour()
            else -> Theme.LIGHT.backgroundColor
        },
    )
    Box(Modifier.fillMaxSize().background(pageColour)) {
        when {
            error != null -> Failure(error, onClose)
            !handle.ready -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(stage, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (activity != null && error == null) {
            AndroidView(
                // The bars float above the page and never change its size, so the text cannot
                // jump when they appear or leave.
                modifier = Modifier
                    .fillMaxSize()
                    // The camera cutout and the curved edges never eat a line: the page keeps the
                    // safe area at the top and bottom, and a margin of its own that stays when the
                    // bars are hidden in full screen and the insets fall away.
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical),
                    )
                    // No band of our own at the top: the system inset already clears the status
                    // bar and the camera, and the first line of an Arabic page sits right under it.
                    .padding(top = 0.dp, bottom = PAGE_SAFE_MARGIN),
                factory = { ctx ->
                    FragmentContainerView(ctx).apply {
                        id = R.id.readium_host
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    }
                },
                update = { view ->
                    val manager = activity.supportFragmentManager
                    if (opened && manager.findFragmentById(R.id.readium_host) == null) {
                        manager.commit {
                            replace(R.id.readium_host, ReadiumReaderFragment.newInstance(bookId))
                        }
                    }
                },
            )
        }

        // A footnote opens here, over the page he is reading, and «رجوع» puts him back where he was
        // without a jump through the book.
        handle.footnote?.let { note ->
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 24.dp)
                    .windowInsetsPadding(bottomGesture),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "هامش",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        note.text.ifBlank { "لم يُقرأ نصّ الحاشية." },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(
                            "رجوع",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable { handle.footnote = null }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        // What he selects is offered here, over the page itself: keep it, or write on it.
        handle.selection?.let { found ->
            val quote = found.locator.text.highlight.orEmpty()
            val anchor = runCatching { found.locator.toJSON().toString() }.getOrDefault("")
            if (quote.isNotBlank() && anchor.isNotEmpty()) {
                SelectionActions(
                    onHighlight = {
                        notes.highlight(anchor, quote, handle.chapter)
                        handle.clearSelection()
                    },
                    onNote = {
                        notes.startNote(anchor, quote, handle.chapter)
                        handle.clearSelection()
                    },
                    onMeaning = {
                        val word = quote.trim()
                        // A word asked for on top of another starts clean: the card, the root field
                        // and the sentence of the last one are not carried over to this one.
                        closeMeaning()
                        meaningWord = word
                        handle.clearSelection()
                        scope.launch {
                            // The same answer the page gives: the surest meaning across every
                            // installed pack, so a word Arabic knows is never answered in English.
                            val answer = withContext(Dispatchers.IO) {
                                Dictionaries.lookUp(context, word)
                            }
                            if (answer == null) {
                                meaning = null
                                meaningHits = emptyList()
                                meaningNote = "لم يُنزَّل قاموس بعد. تجده في الإعدادات › القواميس، " +
                                    "وحجمه يُعرض قبل التنزيل."
                            } else if (answer.first == null && answer.second.isEmpty()) {
                                meaning = null
                                meaningHits = emptyList()
                                meaningNote = "لم يُعثر على «$word» في القواميس المثبَّتة."
                            } else {
                                // The same card the page shows: the meaning, and the entries the
                                // search found under it. A word with no entry of its own but with
                                // entries that begin with it is answered by those, not by nothing.
                                meaning = answer.first
                                meaningHits = answer.second
                                meaningNote = null
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 96.dp)
                        .windowInsetsPadding(bottomGesture),
                )
            }
        }

        // «معنى»: the word he selected, read from the pack on the phone, in the same card a
        // footnote opens in. Nothing is fetched here: a pack that is not on the phone says so.
        // The card stays while the root field is open: a root the packs do not know must be
        // answered in the card that asked for it, not by the card disappearing.
        if (rootEditing || meaningCardOpen(meaning, meaningHits, meaningNote)) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 24.dp)
                    .windowInsetsPadding(bottomGesture),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "معنى",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    val found = meaning
                    if (found != null) {
                        Text(
                            if (found.derived) {
                                "أقرب مدخل · من «${found.looked}»"
                            } else {
                                "بحث عن: ${found.looked}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            found.text,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .heightIn(max = 300.dp)
                                .verticalScroll(rememberScrollState()),
                        )
                        // The other entries the same question found, each one a tap away from
                        // being read in full.
                        meaningHits.forEach { hit ->
                            if (hit.head != found.head) {
                                Text(
                                    hit.head,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { meaning = hit }
                                        .padding(vertical = 6.dp),
                                )
                            }
                        }
                    } else if (meaningHits.isEmpty()) {
                        Text(
                            meaningNote.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        // No meaning of the word itself, but the entries that begin with it: they
                        // are the answer, and the sentence says what they are.
                        Text(
                            "أقرب مداخل تبدأ بـ«$meaningWord»",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        meaningHits.forEach { hit ->
                            Text(
                                hit.head,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { meaning = hit }
                                    .padding(vertical = 6.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    // The root the card stands on, or the field for the one he writes himself.
                    RootLine(
                        root = shownRoot(meaning),
                        editing = rootEditing,
                        typed = rootTyped,
                        note = rootNote,
                        onEdit = {
                            rootTyped = shownRoot(meaning) ?: meaningWord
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
                                            // One sentence, not two: the card says it once, under
                                            // the field, and the meaning it was showing goes.
                                            meaning = null
                                            meaningHits = emptyList()
                                            meaningNote = null
                                            rootNote = "لم يُنزَّل قاموس بعد."
                                        }
                                        answer.first == null && answer.second.isEmpty() -> {
                                            meaning = null
                                            meaningHits = emptyList()
                                            meaningNote = null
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
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(
                            "رجوع",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable { closeMeaning() }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        if (handle.ready && handle.barsVisible) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
            ) {
            ReaderTopBar(
                title = handle.chapter.ifBlank { title },
                onBack = onClose,
                container = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                content = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
                actions = {
                    IconButton(onClick = { notes.sheetOpen = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = "الملاحظات")
                    }
                    IconButton(onClick = { marksOpen = true }) {
                        Icon(Icons.Filled.BookmarkBorder, contentDescription = "الإشارات المرجعية")
                    }
                    IconButton(onClick = { searchOpen = true }) {
                        Icon(Icons.Filled.Search, contentDescription = "بحث")
                    }
                    IconButton(onClick = { tocOpen = true }) {
                        Icon(Icons.Filled.List, contentDescription = "الفهرس")
                    }
                    IconButton(onClick = { settingsOpen = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = "الإعدادات")
                    }
                },
            )
                // The progress he has read, drawn along the bar's own bottom edge: it lies on the
                // bar, so it reads against the bar's colour whatever colour the page is.
                ProgressRuler(
                    fraction = handle.fraction,
                    big = false,
                    onSeek = { handle.goToFraction(it) },
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                    line = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                    bead = MaterialTheme.colorScheme.primary,
                )
            }

            if (handle.autoFellBack && fallbackNote) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 56.dp)
                        .clickable { fallbackNote = false },
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = "فُتح الكتاب في وضع التمرير، إذ لم تُرسم الصفحات على هذا الجهاز.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            ReaderBottomBar(
                position = handle.position,
                total = handle.pages ?: 0,
                fraction = handle.fraction,
                rtl = handle.rtl,
                onTurn = { forward ->
                    if (forward) handle.next(prefs.animatedTurns) else handle.prev(prefs.animatedTurns)
                },
                onGoToPage = { goToPageOpen = true },
                container = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                content = MaterialTheme.colorScheme.onSurface,
                quiet = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 10.dp, end = 10.dp, bottom = RULER_HEIGHT)
                    .windowInsetsPadding(bottomGesture),
            )
        }

        if (markNote != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = markNote.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }


    }

    if (goToPageOpen) {
        GoToPageDialog(
            pages = handle.pages ?: 0,
            onGo = { number ->
                handle.goToPage(number)
                goToPageOpen = false
            },
            onClose = { goToPageOpen = false },
        )
    }

    if (notes.sheetOpen) {
        NotesSheet(
            state = notes,
            onJump = { note ->
                notes.sheetOpen = false
                handle.goToAnchor(MarkIntensity.without(note.cfi))
            },
            onExport = { notes.export() },
            onClose = { notes.sheetOpen = false },
        )
    }
    notes.composing?.let { draft ->
        ComposeNoteDialog(notes, draft) { notes.composing = null }
    }
    notes.opened?.let { note ->
        OpenedNoteDialog(notes, note) { notes.opened = null }
    }

    if (tocOpen) {
        Dialog(onDismissRequest = { tocOpen = false }) {
            Surface(shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("الفهرس", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.fillMaxWidth().height(420.dp)) {
                        items(handle.toc) { entry ->
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        handle.goTo(entry)
                                        tocOpen = false
                                    }
                                    .padding(start = (entry.depth * 16).dp, top = 10.dp, bottom = 10.dp),
                            )
                        }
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
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("كلمة") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    when {
                        searching -> Text("يبحث…", style = MaterialTheme.typography.bodySmall)
                        query.trim().length >= 2 && hits.isEmpty() ->
                            Text("لا موضع لهذه الكلمة في هذا الكتاب.", style = MaterialTheme.typography.bodySmall)
                        else -> Text(
                            if (hits.isEmpty()) "" else "${hits.size} موضعًا",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    LazyColumn(Modifier.fillMaxWidth().height(360.dp)) {
                        items(hits) { hit ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val needle = query.trim()
                                        searchOpen = false
                                        scope.launch {
                                            handle.goToHref(hit.href, hit.progression)
                                            val marks = handle.markInPage(needle, hit.progression, hit.href)
                                            if (marks == 0) {
                                                markNote = "وُصل إلى الموضع، ولم تُلوَّن الكلمة في هذه الصفحة."
                                            }
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                            ) {
                                Text(hit.snippet, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    hit.chapter,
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
                    Text("الإشارات المرجعية", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    if (marks.isEmpty()) {
                        Text("لا إشارات في هذا الكتاب.", style = MaterialTheme.typography.bodySmall)
                    }
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                        items(marks) { mark ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clickable {
                                            handle.goToHref(mark.href, mark.progression)
                                            marksOpen = false
                                        },
                                ) {
                                    Text(
                                        mark.title.ifBlank { "موضع" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                    )
                                    Text(
                                        percent(mark.progression.toFloat()),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = "حذف",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier
                                        .clickable {
                                            bookmarks.remove(bookId, mark.at)
                                            marks = bookmarks.list(bookId)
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

    if (noteSetsOpen) {
        ColourSetsDialog(prefs.noteSets, { prefs.chooseNoteSets(it) }) { noteSetsOpen = false }
    }

    if (settingsOpen) {
        Dialog(onDismissRequest = { settingsOpen = false }) {
            Surface(shape = MaterialTheme.shapes.large) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 620.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                ) {
                    // Like sits with like: the font together, the page together, the look together.
                    ReaderGroup("الخط")
                    FontSizeControl(prefs, (handle.appliedFontSize?.times(100))?.toInt(), apply)
                    FontWeightControl(prefs, apply)
                    FontFamilyControl(prefs, apply)
                    ReaderGroup("التحديد")
                    SelectionDelayControl(prefs)
                    ReaderGroup("الصفحة")
                    LineSpacingControl(prefs, apply)
                    LayoutModeControl(prefs, apply)
                    DirectionControl(prefs, apply)
                    TextAlignControl(prefs, apply)
                    MarginsControl(prefs, apply)
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "وضع ملء الشاشة",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Checkbox(
                            checked = prefs.fullscreen,
                            onCheckedChange = { prefs.chooseFullscreen(it) },
                            colors = CheckboxDefaults.colors(
                                checkedColor = Terracotta,
                                uncheckedColor = Soft,
                                checkmarkColor = Cream,
                            ),
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "إبقاء الشاشة مضاءة",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Checkbox(
                            checked = prefs.keepAwake,
                            onCheckedChange = { prefs.chooseKeepAwake(it) },
                            colors = CheckboxDefaults.colors(
                                checkedColor = Terracotta,
                                uncheckedColor = Soft,
                                checkmarkColor = Cream,
                            ),
                        )
                    }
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
                    ReaderGroup("المظهر")
                    ThemeControl(prefs, apply)
                    // The fourth choice opens its own page: his two colours and the strip that moves
                    // them. It sits here as well as in الإعدادات, so it is where he is when he wants it.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { coloursOpen = true }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "ألوان القراءة",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text("‹", fontSize = 18.sp, color = Soft)
                    }
                    // The notes take their colours from the same sets the pen offers; here he
                    // says which of them stand in front of him while he reads.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { noteSetsOpen = true }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "ألوان الملاحظات",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text("‹", fontSize = 18.sp, color = Soft)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(
                            text = "تم",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.clickable { settingsOpen = false }.padding(8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Failure(message: String, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Text(
                text = "رجوع",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.clickable(onClick = onClose).padding(8.dp),
            )
        }
    }
}

/** The reading page's own bottom margin, kept even when the system bars are hidden. */
private val PAGE_SAFE_MARGIN = 8.dp

/** The activity a view lives in, through whatever context wrappers sit between them. */
private fun android.content.Context.findActivity(): android.app.Activity? {
    var context: android.content.Context? = this
    while (context is android.content.ContextWrapper) {
        if (context is android.app.Activity) return context
        context = context.baseContext
    }
    return null
}

/** The height the top bar takes, so the ruler hangs directly under it. */
private val RULER_TOP_GAP = 56.dp

private const val BARS_VISIBLE_MS = 4_000L
private const val MARK_NOTE_MS = 2_000L

/** Where a book counts as read to its end: the last page reached, not a hair short of it. */
private const val FINISHED_FRACTION = 0.99f
private const val OPEN_TIMEOUT_MS = 15_000L
private const val NAVIGATOR_TIMEOUT_MS = 20_000L


/**
 * «اذهب إلى صفحة»: he types a page and lands on it. A number past the end takes him to the last
 * page rather than refusing, and anything that is not a number says so in one line.
 */
@Composable
private fun GoToPageDialog(pages: Int, onGo: (Int) -> Unit, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onClose) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text("اذهب إلى صفحة", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        problem = null
                    },
                    singleLine = true,
                    label = { Text("رقم الصفحة") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                    ),
                )
                problem?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = Accent, fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "إلغاء",
                        color = Soft,
                        modifier = Modifier
                            .clickable(onClick = onClose)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                    Text(
                        "انتقال",
                        color = Accent,
                        modifier = Modifier
                            .clickable {
                                val number = text.trim().toIntOrNull()
                                if (number == null || number <= 0) {
                                    problem = "اكتب رقم صفحة"
                                } else {
                                    onGo(if (pages > 0) number.coerceAtMost(pages) else number)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/** A note as the reader draws it: a highlight over the words it was made on, in its own colour. */
private fun decorationOf(note: Note, alpha: Int): Decoration? = runCatching {
    // «شدة التظليل»: the strength this mark was given when he set one, and the reader's own
    // setting when it has none. The number rides in the note's own place record, so the reader is
    // handed the locator it wrote and nothing else.
    val own = MarkIntensity.of(note.cfi)
    val locator = Locator.fromJSON(org.json.JSONObject(MarkIntensity.without(note.cfi))) ?: return null
    // The same wash the pages of a document take: the colour at a third, so the words under the
    // highlight stay readable — one rule for a book and for a page.
    val wash = (note.colour and 0x00FFFFFF) or ((if (own > 0) own else alpha) shl 24)
    Decoration(note.id, locator, Decoration.Style.Highlight(wash, false))
}.getOrNull()
