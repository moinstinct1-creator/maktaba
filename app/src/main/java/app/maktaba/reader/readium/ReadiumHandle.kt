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

    /** Where the reader is now: the file part it shows and how far into it, as the engine reports. */
    var href by mutableStateOf<String?>(null)
    var progression by mutableStateOf(0.0)

    /** Set by the screen: a touch on the page, in fractions of its width and height. */
    var onTapAt: ((Float, Float) -> Unit)? = null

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

    fun next(animated: Boolean = true) { navigator?.goForward(animated) }

    fun prev(animated: Boolean = true) { navigator?.goBackward(animated) }

    fun goTo(entry: TocEntry) { navigator?.go(entry.link, true) }

    /**
     * A search hit: the part of the book it is in and how far into that part. Readium 3.4.0 has no
     * search API, so this is as close as a result can be taken without one.
     */
    fun goToHref(href: String, progression: Double): Boolean {
        val nav = navigator ?: return false
        val url = org.readium.r2.shared.util.Url(href) ?: return false
        val locator = org.readium.r2.shared.publication.Locator(
            href = url,
            mediaType = org.readium.r2.shared.util.mediatype.MediaType.XHTML,
            locations = org.readium.r2.shared.publication.Locator.Locations(
                progression = progression,
            ),
        )
        return nav.go(locator, true)
    }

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

    /**
     * Marks the word he searched for in the page he landed on, and brings the nearest mark into
     * view. The engine has no search of its own, but it does let us run a script inside the page,
     * so the mark is put on the page's own words: the text is not rewritten, only wrapped.
     * Returns how many marks were placed; zero means the word is not in the text as it stands
     * (different diacritics, a word split across lines, or the page still loading).
     */
    suspend fun markInPage(needle: String, progression: Double?, tries: Int = 10): Int {
        val nav = navigator ?: return 0
        if (needle.isBlank()) return 0
        var count = 0
        var attempt = 0
        while (attempt < tries) {
            count = runCatching {
                nav.evaluateJavascript(highlightScript(needle.trim(), progression))
                    ?.trim()?.trim('"')?.toIntOrNull() ?: 0
            }.getOrDefault(0)
            if (count > 0) return count
            attempt++
            if (attempt < tries) kotlinx.coroutines.delay(250)
        }
        return count
    }

    /** Takes the marks off the page, leaving the text exactly as the book has it. */
    suspend fun unmarkInPage() {
        runCatching { navigator?.evaluateJavascript(CLEAR_SCRIPT) }
    }

    /** What the document root actually received, so a setting that does nothing can be seen. */
    suspend fun cssState(): String? = runCatching {
        navigator?.evaluateJavascript(CSS_PROBE)?.trim()?.trim('"')
    }.getOrNull()

    private companion object {

        /** Quotes a string for the page's script without letting a quote or a newline break it. */
        fun jsString(text: String): String = buildString {
            append('"')
            for (c in text) {
                when {
                    c == '\\' -> append("\\\\")
                    c == '"' -> append("\\\"")
                    c == '\n' -> append("\\n")
                    c == '\r' -> append("\\r")
                    c == '\t' -> append("\\t")
                    c.code < 0x20 -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
                    else -> append(c)
                }
            }
            append('"')
        }

        fun highlightScript(needle: String, progression: Double?): String =
            HIGHLIGHT_SCRIPT
                .replace("__NEEDLE__", jsString(needle))
                .replace("__AT__", progression?.toString() ?: "null")

        val CLEAR_SCRIPT = """
            (function () {
              function clearDoc(d) {
                var marks = d.querySelectorAll('mark.maktaba-find');
                for (var i = 0; i < marks.length; i++) {
                  var m = marks[i];
                  var parent = m.parentNode;
                  if (!parent) continue;
                  while (m.firstChild) parent.insertBefore(m.firstChild, m);
                  parent.removeChild(m);
                  parent.normalize();
                }
              }
              function run(w) {
                try { if (w.document) clearDoc(w.document); } catch (e) {}
                for (var i = 0; i < w.frames.length; i++) { try { run(w.frames[i]); } catch (e) {} }
              }
              run(window);
              return 1;
            })()
        """.trimIndent()

        val HIGHLIGHT_SCRIPT = """
            (function () {
              var needle = __NEEDLE__;
              needle = (needle || '').toLowerCase();
              var want = __AT__;
              function clearDoc(d) {
                var marks = d.querySelectorAll('mark.maktaba-find');
                for (var i = 0; i < marks.length; i++) {
                  var m = marks[i];
                  var parent = m.parentNode;
                  if (!parent) continue;
                  while (m.firstChild) parent.insertBefore(m.firstChild, m);
                  parent.removeChild(m);
                  parent.normalize();
                }
              }
              function markDoc(d) {
                if (!d || !d.body) return 0;
                clearDoc(d);
                if (!needle) return 0;
                var walker = d.createTreeWalker(d.body, NodeFilter.SHOW_TEXT, {
                  acceptNode: function (n) {
                    if (!n.nodeValue || !n.nodeValue.trim()) return NodeFilter.FILTER_REJECT;
                    var p = n.parentNode;
                    if (!p) return NodeFilter.FILTER_REJECT;
                    var tag = (p.nodeName || '').toLowerCase();
                    if (tag === 'script' || tag === 'style' || tag === 'mark' || tag === 'textarea') {
                      return NodeFilter.FILTER_REJECT;
                    }
                    return NodeFilter.FILTER_ACCEPT;
                  }
                }, false);
                var nodes = [];
                var n;
                while ((n = walker.nextNode())) nodes.push(n);
                var count = 0;
                for (var k = 0; k < nodes.length; k++) {
                  var node = nodes[k];
                  var text = node.nodeValue || '';
                  var lower = text.toLowerCase();
                  var idx = lower.indexOf(needle);
                  if (idx < 0) continue;
                  var frag = d.createDocumentFragment();
                  var pos = 0;
                  while (idx >= 0) {
                    if (idx > pos) frag.appendChild(d.createTextNode(text.slice(pos, idx)));
                    var mark = d.createElement('mark');
                    mark.className = 'maktaba-find';
                    mark.setAttribute('style', 'background:rgba(196,120,60,0.38);color:inherit;padding:0;margin:0;border-radius:2px;');
                    mark.textContent = text.slice(idx, idx + needle.length);
                    frag.appendChild(mark);
                    count++;
                    pos = idx + needle.length;
                    idx = lower.indexOf(needle, pos);
                  }
                  if (pos < text.length) frag.appendChild(d.createTextNode(text.slice(pos)));
                  if (node.parentNode) node.parentNode.replaceChild(frag, node);
                }
                return count;
              }
              var total = 0;
              function run(w) {
                try { total += markDoc(w.document); } catch (e) {}
                for (var i = 0; i < w.frames.length; i++) { try { run(w.frames[i]); } catch (e) {} }
              }
              run(window);
              if (want !== null) {
                var best = null;
                var bestDelta = 1e9;
                function pick(w) {
                  try {
                    var d = w.document;
                    var marks = d ? d.querySelectorAll('mark.maktaba-find') : [];
                    var el = d ? (d.scrollingElement || d.documentElement) : null;
                    var full = el && el.scrollHeight ? el.scrollHeight : 0;
                    for (var i = 0; i < marks.length; i++) {
                      var top = marks[i].getBoundingClientRect().top + (w.scrollY || 0);
                      var frac = full > 0 ? top / full : 0;
                      var delta = Math.abs(frac - want);
                      if (delta < bestDelta) { bestDelta = delta; best = marks[i]; }
                    }
                  } catch (e) {}
                  for (var i = 0; i < w.frames.length; i++) { try { pick(w.frames[i]); } catch (e) {} }
                }
                pick(window);
                if (best && best.scrollIntoView) {
                  try { best.scrollIntoView({ block: 'center', inline: 'nearest' }); }
                  catch (e) { try { best.scrollIntoView(); } catch (e2) {} }
                }
              }
              return total;
            })()
        """.trimIndent()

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
