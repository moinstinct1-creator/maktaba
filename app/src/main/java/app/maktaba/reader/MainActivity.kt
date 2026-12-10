package app.maktaba.reader

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import app.maktaba.reader.ui.WindowPage
import app.maktaba.reader.ui.MaktabaDrawer
import app.maktaba.reader.ui.AuthorsScreen
import app.maktaba.reader.ui.FoldersScreen
import app.maktaba.reader.ui.SettingsScreen
import app.maktaba.reader.ui.TrashScreen
import app.maktaba.reader.ui.WindowPrefs
import app.maktaba.reader.ui.Cream
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import app.maktaba.reader.data.Library
import app.maktaba.reader.ui.LibraryScreen
import app.maktaba.reader.ui.MaktabaTheme
import app.maktaba.reader.ui.PluginsScreen
import app.maktaba.reader.ui.ReaderPrefs
import app.maktaba.reader.readium.ReadiumReaderScreen
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private lateinit var library: Library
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
        val prefs = ReaderPrefs(applicationContext)
        val windows = WindowPrefs(applicationContext)
        setContent {
            MaktabaTheme {
                App(
                    library = library,
                    prefs = prefs,
                    windows = windows,
                    handedBook = handedBook,
                    handedFailure = handedFailure,
                    onHandedBookTaken = { handedBook = null },
                    onHandedFailureDismissed = { handedFailure = null },
                )
            }
        }
        if (savedInstanceState == null) takeBookFrom(intent)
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
    handedBook: String?,
    handedFailure: String?,
    onHandedBookTaken: () -> Unit,
    onHandedFailureDismissed: () -> Unit,
) {
    var openBook by remember { mutableStateOf<String?>(null) }
    var showPlugins by remember { mutableStateOf(false) }
    var windowId by remember { mutableStateOf<String?>(null) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    LaunchedEffect(handedBook) {
        val handed = handedBook ?: return@LaunchedEffect
        openBook = handed
        onHandedBookTaken()
    }

    val book = openBook
    when {
        book != null -> {
            BackHandler { openBook = null }
            ReadiumReaderScreen(book, library, prefs) { openBook = null }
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
                    windowId == "authors" -> {
                        BackHandler { windowId = null }
                        AuthorsScreen(
                            library = library,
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
                    windowId == "settings" -> {
                        BackHandler { windowId = null }
                        SettingsScreen(
                            windows = windows,
                            prefs = prefs,
                            onMenu = openDrawer,
                            onPlugins = openPlugins,
                        )
                    }
                    current == null || current.home -> LibraryScreen(
                        library = library,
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
