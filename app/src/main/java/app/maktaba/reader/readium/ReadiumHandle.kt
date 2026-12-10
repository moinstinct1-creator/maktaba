package app.maktaba.reader.readium

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.shared.publication.Link

data class TocEntry(val label: String, val depth: Int, val link: Link)

/**
 * The bridge between the Compose screen and the Readium navigator living in the fragment.
 * Compose reads the state, the fragment writes it.
 */
class ReadiumHandle {
    var toc by mutableStateOf<List<TocEntry>>(emptyList())
    var fraction by mutableStateOf(0f)
    var position by mutableStateOf(0)
    var chapter by mutableStateOf("")
    var ready by mutableStateOf(false)

    /** True when the paged view painted no glyphs and we switched to scrolling ourselves. */
    var autoFellBack by mutableStateOf(false)
        private set

    private var navigator: EpubNavigatorFragment? = null

    fun attach(navigator: EpubNavigatorFragment) {
        this.navigator = navigator
        ready = true
    }

    fun detach() {
        navigator = null
        ready = false
    }

    fun next() { navigator?.goForward(true) }

    fun prev() { navigator?.goBackward(true) }

    fun goTo(entry: TocEntry) { navigator?.go(entry.link, true) }

    fun markFellBack() {
        autoFellBack = true
    }

    fun clearFellBack() {
        autoFellBack = false
    }

    fun applyPreferences(preferences: EpubPreferences) {
        navigator?.submitPreferences(preferences)
    }
}
