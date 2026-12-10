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

    /** Whether the reading chrome (bars) is on screen. Hidden while reading. */
    var barsVisible by mutableStateOf(true)
        private set

    /** The font size the navigator actually applied, in percent. Null until it reports one. */
    var appliedFontSize by mutableStateOf<Double?>(null)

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

    fun showBars() {
        barsVisible = true
    }

    fun hideBars() {
        barsVisible = false
    }

    fun toggleBars() {
        barsVisible = !barsVisible
    }

    fun markFellBack() {
        autoFellBack = true
    }

    fun clearFellBack() {
        autoFellBack = false
    }

    fun applyPreferences(preferences: EpubPreferences) {
        navigator?.submitPreferences(preferences)
    }

    /** What the document root actually received, so a setting that does nothing can be seen. */
    suspend fun cssState(): String? = runCatching {
        navigator?.evaluateJavascript(CSS_PROBE)?.trim()?.trim('"')
    }.getOrNull()

    private companion object {
        val CSS_PROBE = """
            (function () {
              var d = document.documentElement;
              var s = (d && d.getAttribute('style')) || '';
              var f = s.match(/--USER__fontSize:[^;]*/);
              var l = s.match(/--USER__lineHeight:[^;]*/);
              return (f ? f[0] : 'fontSize:none') + ' / ' + (l ? l[0] : 'lineHeight:none')
                + ' / ' + (s.indexOf('readium-advanced-on') >= 0 ? 'advanced:on' : 'advanced:off');
            })()
        """.trimIndent()
    }
}
