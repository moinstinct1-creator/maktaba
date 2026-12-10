package app.maktaba.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.maktaba.reader.data.Library
import app.maktaba.reader.ui.LibraryScreen
import app.maktaba.reader.ui.MaktabaTheme
import app.maktaba.reader.ui.PluginsScreen
import app.maktaba.reader.ui.ReaderPrefs
import app.maktaba.reader.ui.ReaderScreen

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val library = Library(applicationContext)
        val prefs = ReaderPrefs(applicationContext)
        setContent {
            MaktabaTheme { App(library, prefs) }
        }
    }
}

@Composable
private fun App(library: Library, prefs: ReaderPrefs) {
    var openBook by remember { mutableStateOf<String?>(null) }
    var showPlugins by remember { mutableStateOf(false) }

    val book = openBook
    when {
        book != null -> {
            BackHandler { openBook = null }
            ReaderScreen(book, library, prefs) { openBook = null }
        }
        showPlugins -> {
            BackHandler { showPlugins = false }
            PluginsScreen(library) { showPlugins = false }
        }
        else -> LibraryScreen(
            library = library,
            onOpen = { openBook = it },
            onPlugins = { showPlugins = true },
        )
    }
}
