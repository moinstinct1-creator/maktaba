package app.maktaba.reader

import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import app.maktaba.reader.ui.WindowPage
import app.maktaba.reader.ui.MaktabaDrawer
import app.maktaba.reader.ui.AuthorsScreen
import app.maktaba.reader.ui.BookListScreen
import app.maktaba.reader.ui.BookMenuHost
import app.maktaba.reader.ui.CollectionsScreen
import app.maktaba.reader.ui.WindowsScreen
import app.maktaba.reader.ui.FoldersScreen
import app.maktaba.reader.ui.FormatsScreen
import app.maktaba.reader.ui.SettingsScreen
import app.maktaba.reader.ui.ZonePrefs
import app.maktaba.reader.ui.TrashScreen
import app.maktaba.reader.ui.WindowPrefs
import app.maktaba.reader.ui.Cream
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import app.maktaba.reader.data.Library
import app.maktaba.reader.ui.LibraryScreen
import app.maktaba.reader.ui.MaktabaPalette
import app.maktaba.reader.ui.MaktabaTheme
import app.maktaba.reader.ui.PluginsScreen
import app.maktaba.reader.readium.ReadiumSession
import app.maktaba.reader.ui.ReaderPrefs
import app.maktaba.reader.readium.ReadiumReaderScreen
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private lateinit var library: Library
    private lateinit var prefs: ReaderPrefs
    private lateinit var zones: ZonePrefs
    private var currentBook: String? = null
    private var handedBook by mutableStateOf<String?>(null)
    private var handedFailure by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Readium restores its navigator Fragment from the saved state before this method runs.
        // If the process was killed while reading, there is no publication to rebuild it from, so
        // give the fragment manager Readium's dummy factory; the reader is reopened from the
        // library instead of crashing on a restored fragment.
        if (savedInstanceState != null) {
            supportFragmentManager.fragmentFactory = EpubNavigatorFragment.createDummyFactory()
        }
        super.onCreate(savedInstanceState)
        library = Library(applicationContext)
        prefs = ReaderPrefs(applicationContext)
        zones = ZonePrefs(applicationContext)
        // The interface's colours are his, stored apart from the reading page's; the theme reads
        // them from here on, so a colour he changes reaches every screen.
        app.maktaba.reader.ui.InterfaceColours.attach(applicationContext)
        val windows = WindowPrefs(applicationContext)
        setContent {
            // One place decides which palette the app wears: his own switch if he set one, otherwise
            // the phone's own light/dark setting.
            val systemDark = isSystemInDarkTheme()
            val night = when (prefs.appNight) {
                "night" -> true
                "day" -> false
                else -> systemDark
            }
            if (MaktabaPalette.night != night) MaktabaPalette.night = night
            // The window itself, so the frame before the first screen is not a cream flash at night,
            // and the status bar's own icons stay visible on whichever ground is behind them.
            LaunchedEffect(night) {
                window.setBackgroundDrawable(
                    ColorDrawable(if (night) 0xFF221A15.toInt() else 0xFFF8F2E4.toInt()),
                )
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !night
                    isAppearanceLightNavigationBars = !night
                }
            }
            MaktabaTheme {
                App(
                    library = library,
                    prefs = prefs,
                    windows = windows,
                    zones = zones,
                    handedBook = handedBook,
                    onBookShown = { currentBook = it },
                    handedFailure = handedFailure,
                    onHandedBookTaken = { handedBook = null },
                    onHandedFailureDismissed = { handedFailure = null },
                )
            }
        }
        if (savedInstanceState == null) takeBookFrom(intent)
    }

    /**
     * The volume keys turn the page while a book is open, when he has that switched on. They keep
     * their normal job everywhere else in the app.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val bookId = currentBook
        if (bookId != null && ::prefs.isInitialized && prefs.volumeKeys) {
            // A document turns its own pages: it is not a Readium book, so the handle below would
            // swallow the key and do nothing.
            app.maktaba.reader.ui.ReadingKeys.turn?.let { turnPdf ->
                when (keyCode) {
                    KeyEvent.KEYCODE_VOLUME_DOWN -> {
                        turnPdf(true)
                        return true
                    }
                    KeyEvent.KEYCODE_VOLUME_UP -> {
                        turnPdf(false)
                        return true
                    }
                }
            }
            val handle = ReadiumSession.handle(bookId)
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    handle.next(prefs.animatedTurns)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    handle.prev(prefs.animatedTurns)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeBookFrom(intent)
    }

    /**
     * A book handed to us by another app: «افتح بـ» from a file manager, a download,
     * a chat. We copy it into the library and open it.
     */
    private fun takeBookFrom(intent: Intent?) {
        if (intent == null || intent.action != Intent.ACTION_VIEW) return
        val uri: Uri = intent.data ?: return
        // Handled once: a rotation or a restart must not import the same file twice.
        intent.action = null
        lifecycleScope.launch {
            val name = library.displayName(uri).ifBlank { "الملف" }
            library.import(uri).fold(
                onSuccess = { handedBook = it.id },
                onFailure = { handedFailure = "«$name»: ${it.message ?: "تعذّرت الإضافة"}" },
            )
        }
    }
}

@Composable
private fun App(
    library: Library,
    prefs: ReaderPrefs,
    windows: WindowPrefs,
    zones: ZonePrefs,
    handedBook: String?,
    onBookShown: (String?) -> Unit,
    handedFailure: String?,
    onHandedBookTaken: () -> Unit,
    onHandedFailureDismissed: () -> Unit,
) {
    var openBook by remember { mutableStateOf<String?>(null) }
    var showPlugins by remember { mutableStateOf(false) }
    var windowId by remember { mutableStateOf<String?>(null) }
    var bookMenu by remember { mutableStateOf<app.maktaba.reader.data.Book?>(null) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    LaunchedEffect(handedBook) {
        val handed = handedBook ?: return@LaunchedEffect
        openBook = handed
        onHandedBookTaken()
    }

    LaunchedEffect(openBook) { onBookShown(openBook) }

    val book = openBook
    when {
        book != null -> {
            BackHandler { openBook = null }
            BookRoute(book, library, prefs, zones) { openBook = null }
        }
        showPlugins -> {
            BackHandler { showPlugins = false }
            PluginsScreen(library) { showPlugins = false }
        }
        else -> CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = Cream,
                        drawerShape = androidx.compose.foundation.shape.RoundedCornerShape(0.dp),
                    ) {
                        MaktabaDrawer(
                            windows = windows.windows,
                            currentId = windowId,
                            onPick = { picked ->
                                windowId = picked.id
                                scope.launch { drawerState.close() }
                            },
                            onSettings = {
                                windowId = "settings"
                                scope.launch { drawerState.close() }
                            },
                        )
                    }
                },
            ) {
                val current = windows.byId(windowId)
                val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }
                val openPlugins: () -> Unit = { showPlugins = true }
                when {
                    windowId == "favorites" -> {
                        BackHandler { windowId = null }
                        val list by library.favorites.collectAsState(initial = emptyList())
                        BookListScreen(
                            title = "المفضلة",
                            prefs = prefs,
                            books = list,
                            emptyText = "لا كتاب في المفضلة بعد. اضغط على كتابٍ ضغطًا مطوّلًا ثم اختر «المفضلة».",
                            onOpen = { openBook = it },
                            onLongPress = { bookMenu = it },
                            onMenu = openDrawer,
                        )
                        BookMenuHost(library, bookMenu) { bookMenu = null }
                    }
                    windowId == "later" -> {
                        BackHandler { windowId = null }
                        val list by library.later.collectAsState(initial = emptyList())
                        BookListScreen(
                            title = "لاحقًا",
                            prefs = prefs,
                            books = list,
                            emptyText = "لا كتاب في «لاحقًا» بعد. اضغط على كتابٍ ضغطًا مطوّلًا ثم اختر «القراءة لاحقًا».",
                            onOpen = { openBook = it },
                            onLongPress = { bookMenu = it },
                            onMenu = openDrawer,
                        )
                        BookMenuHost(library, bookMenu) { bookMenu = null }
                    }
                    windowId == "finished" -> {
                        BackHandler { windowId = null }
                        val list by library.finished.collectAsState(initial = emptyList())
                        BookListScreen(
                            title = "المقروء",
                            prefs = prefs,
                            books = list,
                            emptyText = "لا كتاب في «المقروء» بعد. يُضاف الكتاب إليه من نفسه حين تبلغ آخر صفحة وتغلقه.",
                            onOpen = { openBook = it },
                            onLongPress = { bookMenu = it },
                            onMenu = openDrawer,
                        )
                        BookMenuHost(library, bookMenu) { bookMenu = null }
                    }
                    windowId == "windows" -> {
                        BackHandler { windowId = null }
                        WindowsScreen(windows = windows, onMenu = openDrawer)
                    }
                    windowId == "collections" -> {
                        BackHandler { windowId = null }
                        CollectionsScreen(
                            library = library,
                            prefs = prefs,
                            onOpen = { openBook = it },
                            onMenu = openDrawer,
                        )
                    }
                    windowId == "authors" -> {
                        BackHandler { windowId = null }
                        AuthorsScreen(
                            library = library,
                            prefs = prefs,
                            onMenu = openDrawer,
                            onOpen = { openBook = it },
                        )
                    }
                    windowId == "folders" -> {
                        BackHandler { windowId = null }
                        FoldersScreen(
                            library = library,
                            onMenu = openDrawer,
                            onOpen = { openBook = it },
                        )
                    }
                    windowId == "trash" -> {
                        BackHandler { windowId = null }
                        TrashScreen(windows, onMenu = openDrawer)
                    }
                    windowId == "formats" -> {
                        BackHandler { windowId = null }
                        FormatsScreen(
                            library = library,
                            prefs = prefs,
                            onOpen = { openBook = it },
                            onLongPress = { bookMenu = it },
                            onMenu = openDrawer,
                        )
                        BookMenuHost(library, bookMenu) { bookMenu = null }
                    }
                    windowId == "settings" -> {
                        BackHandler { windowId = null }
                        SettingsScreen(
                            library = library,
                            prefs = prefs,
                            zones = zones,
                            onMenu = openDrawer,
                            onPlugins = openPlugins,
                        )
                    }
                    current == null || current.home -> LibraryScreen(
                        library = library,
                        prefs = prefs,
                        onOpen = { openBook = it },
                        onMenu = openDrawer,
                        outsideFailure = handedFailure,
                        onDismissOutsideFailure = onHandedFailureDismissed,
                    )
                    else -> {
                        BackHandler { windowId = null }
                        WindowPage(window = current, onMenu = openDrawer)
                    }
                }
            }
        }
    }
}

/** Sends a book to the reader that fits it: a PDF is drawn page by page, everything else is EPUB. */
@Composable
private fun BookRoute(
    bookId: String,
    library: app.maktaba.reader.data.Library,
    prefs: app.maktaba.reader.ui.ReaderPrefs,
    zones: app.maktaba.reader.ui.ZonePrefs,
    onClose: () -> Unit,
) {
    var format by remember(bookId) { mutableStateOf<String?>(null) }
    LaunchedEffect(bookId) { format = library.book(bookId)?.format }
    when (format) {
        null -> Box(Modifier.fillMaxSize())
        "UNSUPPORTED" -> app.maktaba.reader.ui.UnsupportedScreen(bookId, library, onClose)
        "PDF" -> app.maktaba.reader.pdf.PdfReaderScreen(
            bookId = bookId,
            library = library,
            prefs = prefs,
            onClose = onClose,
        )
        else -> ReadiumReaderScreen(bookId, library, prefs, zones, onClose)
    }
}
