package app.maktaba.reader.readium

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.readium.r2.navigator.DecorableNavigator
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.SelectableNavigator
import org.readium.r2.navigator.Selection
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
    var chapter by mutableStateOf("")
    var ready by mutableStateOf(false)

    /** Where the reader is now: the file part it shows and how far into it, as the engine reports. */
    var href by mutableStateOf<String?>(null)
    var progression by mutableStateOf(0.0)

    /**
     * Which page of the file he is on, and how many pages the file holds. The count is three
     * states, not one: unknown while the engine is counting, a number when it lands, and
     * unavailable when the count finishes with nothing. A book the engine cannot count shows the
     * percentage alone instead of a bar that looks broken.
     */
    var position by mutableStateOf(0)
    var pages by mutableStateOf<Int?>(null)
    var pagesUnavailable by mutableStateOf(false)
    private var positions: List<org.readium.r2.shared.publication.Locator> = emptyList()

    /** The engine's own page list, kept so a drag on the ruler can land on a page and not between. */
    fun setPositions(list: List<org.readium.r2.shared.publication.Locator>) {
        positions = list
        pages = list.size.takeIf { it > 1 }
        pagesUnavailable = pages == null
    }

    fun markPagesUnavailable() {
        pages = null
        pagesUnavailable = true
    }

    /** A page number he typed: 1 is the first page, and anything past the end is the last page. */
    fun goToPage(page: Int): Boolean {
        val nav = navigator ?: return false
        if (positions.isEmpty()) return false
        val index = (page - 1).coerceIn(0, positions.size - 1)
        return nav.go(positions[index], false)
    }

    /** A drag on the ruler: go to that page of the file. */
    fun goToFraction(fraction: Float) {
        val nav = navigator ?: return
        if (positions.isEmpty()) return
        val safe = fraction.coerceIn(0f, 1f)
        val index = Math.round(safe * (positions.size - 1))
        nav.go(positions[index.coerceIn(0, positions.size - 1)], false)
    }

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

    /**
     * What he has selected on the page right now, or null. Read from the navigator itself, which is
     * the only thing that knows where a finger ended up in the book's own text.
     */
    var selection by mutableStateOf<Selection?>(null)

    /** A footnote he tapped: its words, and the place in the book it came from. */
    var footnote by mutableStateOf<Footnote?>(null)

    /** Opens a footnote in a card instead of carrying him away from the page he is reading. */
    fun showFootnote(html: String, href: String) {
        footnote = Footnote(text = plainText(html), href = href)
    }

    /** Set by the screen: he tapped a marked passage, by the id of the note drawn on it. */
    var onNoteTapped: ((String) -> Unit)? = null

    private var navigator: EpubNavigatorFragment? = null

    /** How long a selection may go quiet before it counts as gone. */
    private val QUIET_BEFORE_CLEAR = 400L

    /** The notes last handed to us, kept so a page that arrives late still gets them. */
    private var drawn: List<Decoration> = emptyList()
    private var scope: CoroutineScope? = null

    fun attach(navigator: EpubNavigatorFragment, scope: CoroutineScope) {
        this.navigator = navigator
        this.scope = scope
        ready = true
        // The notes may have been read before the page was ready to draw them.
        if (drawn.isNotEmpty()) drawNotes(drawn)
    }

    fun detach() {
        navigator = null
        scope = null
        selection = null
        ready = false
    }

    /**
     * Asks the navigator what is selected and keeps the answer only when it changed, so a screen
     * watching it is not rebuilt sixty times a second by the same selection.
     */
    /** When the page last answered that nothing is selected, so a drag is not read as a clear. */
    private var emptySince = 0L

    suspend fun readSelection() {
        val nav = navigator as? SelectableNavigator ?: return
        val found = runCatching { nav.currentSelection() }.getOrNull()
        if (found == null) {
            // Between two positions of a handle being dragged, the page answers nothing. Taking
            // that for a cleared selection is what made the menu vanish and come back under his
            // finger, so a selection is only given up after it has stayed quiet for a while.
            if (selection != null) {
                val now = System.currentTimeMillis()
                if (emptySince == 0L) {
                    emptySince = now
                    return
                }
                if (now - emptySince < QUIET_BEFORE_CLEAR) return
            }
            emptySince = 0L
            selection = null
            return
        }
        emptySince = 0L
        val before = selection
        val sameText = found.locator?.text?.highlight == before?.locator?.text?.highlight
        val samePlace = found.locator?.href?.toString() == before?.locator?.href?.toString()
        if (sameText && samePlace) return
        selection = found
    }

    /** Drops the selection, and the platform's own selection toolbar with it. */
    fun clearSelection() {
        runCatching { (navigator as? SelectableNavigator)?.clearSelection() }
        emptySince = 0L
        selection = null
    }

    /** Draws every note of this book on the page, in one group the navigator keeps for us. */
    fun drawNotes(decorations: List<Decoration>) {
        drawn = decorations
        val nav = navigator as? DecorableNavigator ?: return
        scope?.launch { runCatching { nav.applyDecorations(decorations, NOTES_GROUP) } }
    }

    /**
     * The way this book runs, decided once when it opens: right to left for Arabic, and the other
     * way for a Latin book. The buttons, the touch zones and the swipe all read this one answer.
     */
    var rtl: Boolean = true

    fun next(animated: Boolean = true) { navigator?.goForward(animated) }

    fun prev(animated: Boolean = true) { navigator?.goBackward(animated) }

    fun goTo(entry: TocEntry) { navigator?.go(entry.link, true) }

    /** Takes him back to the words a note was made on, from the place it kept. */
    fun goToAnchor(json: String) {
        val locator = runCatching {
            org.readium.r2.shared.publication.Locator.fromJSON(org.json.JSONObject(json))
        }.getOrNull() ?: return
        navigator?.go(locator, true)
    }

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

    /** Set by the fragment: the engine rewrote its own CSS, so what we put on the page goes back. */
    var onPreferencesApplied: (() -> Unit)? = null

    fun applyPreferences(preferences: EpubPreferences) {
        navigator?.submitPreferences(preferences)
        onPreferencesApplied?.invoke()
    }

    /**
     * Marks the word he searched for in the page he landed on, and settles the page so it stands
     * whole. Two things had to be got right for this to hold on his phone: the marking must wait
     * until the book is actually showing the part the result lives in (marking the page it is
     * leaving marks nothing on the page it arrives at), and the letters must be compared the way
     * the search compared them, without the Arabic marks, or a plainly typed word never matches a
     * vocalised text.
     *
     * Returns how many marks were placed; zero means the word is not in the text as it stands.
     */
    suspend fun markInPage(needle: String, progression: Double?, href: String?, tries: Int = 26): Int {
        val nav = navigator ?: return 0
        if (needle.isBlank()) return 0
        var landed = href == null
        var attempt = 0
        while (attempt < tries) {
            if (!landed) landed = isShowing(nav, href.orEmpty())
            if (landed) {
                val count = runCatching {
                    nav.evaluateJavascript(highlightScript(needle.trim(), progression))
                        ?.trim()?.trim('"')?.toIntOrNull() ?: 0
                }.getOrDefault(0)
                if (count > 0) return count
            }
            attempt++
            kotlinx.coroutines.delay(300)
        }
        return 0
    }

    /** Whether the page on screen is the part of the book this href names. */
    private suspend fun isShowing(nav: EpubNavigatorFragment, href: String): Boolean = runCatching {
        val here = nav.evaluateJavascript("String(location.href)")?.trim()?.trim('"').orEmpty()
        val file = href.substringAfterLast('/')
        here.contains(href) || (file.isNotEmpty() && here.contains(file))
    }.getOrDefault(false)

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
              var want = __AT__;

              // The same letters the search compared: no Arabic marks, no tatweel, and lower case
              // for Latin. The map keeps every normalised letter tied to where it came from, so
              // the mark is put on the book's own letters and not on a rewritten copy of them.
              function normalise(s) {
                var out = '';
                var map = [];
                for (var i = 0; i < s.length; i++) {
                  var c = s.charCodeAt(i);
                  if ((c >= 0x064B && c <= 0x0652) || c === 0x0670 || c === 0x0640 ||
                      (c >= 0x06D6 && c <= 0x06ED) || (c >= 0x064B && c <= 0x065F)) continue;
                  out += s.charAt(i).toLowerCase();
                  map.push(i);
                }
                return { text: out, map: map };
              }

              var plain = normalise(needle || '').text;
              if (!plain) return 0;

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
                  var original = node.nodeValue || '';
                  var flat = normalise(original);
                  if (flat.text.indexOf(plain) < 0) continue;
                  // Ranges in the book's own letters, taken from the end so earlier ones stay put.
                  var ranges = [];
                  var at = flat.text.indexOf(plain);
                  while (at >= 0) {
                    var from = flat.map[at];
                    var last = at + plain.length - 1;
                    if (last < flat.map.length) {
                      ranges.push([from, flat.map[last] + 1]);
                    }
                    at = flat.text.indexOf(plain, at + plain.length);
                  }
                  for (var r = ranges.length - 1; r >= 0; r--) {
                    var a = ranges[r][0];
                    var b = ranges[r][1];
                    if (b <= a || b > original.length) continue;
                    var after = node.splitText(a);
                    after.splitText(b - a);
                    var mark = d.createElement('mark');
                    mark.className = 'maktaba-find';
                    mark.setAttribute('style', 'background:rgba(196,120,60,0.42);color:inherit;padding:0;margin:0;border-radius:2px;');
                    var parent = after.parentNode;
                    parent.replaceChild(mark, after);
                    mark.appendChild(after);
                    count++;
                    node = parent.firstChild || node;
                  }
                }
                return count;
              }

              var total = 0;
              function run(w) {
                try { total += markDoc(w.document); } catch (e) {}
                for (var i = 0; i < w.frames.length; i++) { try { run(w.frames[i]); } catch (e) {} }
              }
              run(window);

              // Bring the nearest mark into view, then leave the page standing on a page and not
              // between two: the paged view moves sideways one page at a time.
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
                    var delta = Math.abs(frac - (want === null ? 0 : want));
                    if (delta < bestDelta) { bestDelta = delta; best = marks[i]; }
                  }
                } catch (e) {}
                for (var i = 0; i < w.frames.length; i++) { try { pick(w.frames[i]); } catch (e) {} }
              }
              if (want !== null || total > 0) pick(window);
              if (best && best.scrollIntoView) {
                try { best.scrollIntoView({ block: 'center', inline: 'center' }); }
                catch (e) { try { best.scrollIntoView(); } catch (e2) {} }
              }
              function settle(d) {
                if (!d) return;
                var el = d.scrollingElement || d.documentElement;
                if (!el) return;
                if (el.scrollWidth > el.clientWidth + 4 && el.clientWidth > 0) {
                  var page = el.clientWidth;
                  el.scrollLeft = Math.round(el.scrollLeft / page) * page;
                }
              }
              try { settle(window.document); } catch (e) {}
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

/** The group the notes' decorations live in, told apart from any other the reader may draw. */
const val NOTES_GROUP = "notes"

/** A footnote as the book gives it: the words, and where they sit in the file. */
data class Footnote(val text: String, val href: String)

/**
 * The words of a fragment of the book's own HTML. The navigator hands the note over as markup, and
 * what he reads in the card is the text inside it, with the tags gone and the entities put back.
 */
fun plainText(html: String): String = html
    .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
    .replace(Regex("(?i)<br\\s*/?>"), "\n")
    .replace(Regex("(?i)</p>"), "\n")
    .replace(Regex("(?s)<[^>]+>"), "")
    .replace("&nbsp;", " ")
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace(Regex("[ \\t]+"), " ")
    .replace(Regex("\n{3,}"), "\n\n")
    .trim()
