package app.maktaba.reader.readium

import android.content.Context
import android.os.Bundle
import android.view.MotionEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.maktaba.reader.R
import app.maktaba.reader.ui.ReaderPrefs
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.css.FontStyle
import org.readium.r2.navigator.epub.css.FontWeight
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.shared.publication.Link

/**
 * Hosts the Readium EPUB navigator. The navigator is a Fragment, so it needs a Fragment host of
 * its own; this is that host. It reads the publication opened by the Compose screen.
 */
class ReadiumReaderFragment : Fragment() {

    private var navigator: EpubNavigatorFragment? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = TapFrameLayout(requireContext()).apply { id = R.id.readium_nav_container }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val bookId = requireArguments().getString(ARG_BOOK_ID) ?: return
        val publication = ReadiumSession.publication(bookId) ?: return
        val handle = ReadiumSession.handle(bookId)
        val prefs = ReaderPrefs(requireContext())

        handle.toc = flatten(publication.tableOfContents)

        val factory = EpubNavigatorFactory(publication = publication)
        childFragmentManager.fragmentFactory = factory.createFragmentFactory(
            initialLocator = null,
            initialPreferences = prefs.toEpubPreferences(),
            configuration = EpubNavigatorFragment.Configuration {
                // In scrolling mode a swipe past the end may turn to the next resource; the
                // end-of-section watcher below does it on its own as well.
                disablePageTurnsWhileScrolling = false
                // The font files we ship in assets/fonts, exposed to the navigator.
                servedAssets = listOf("fonts/.*")

                addFontFamilyDeclaration(FontFamily(AMIRI)) {
                    addFontFace {
                        addSource("fonts/Amiri-Regular.ttf", preload = true)
                        setFontStyle(FontStyle.NORMAL)
                        setFontWeight(FontWeight.NORMAL)
                    }
                    addFontFace {
                        addSource("fonts/Amiri-Bold.ttf")
                        setFontStyle(FontStyle.NORMAL)
                        setFontWeight(FontWeight.BOLD)
                    }
                }
            },
        )

        if (savedInstanceState == null) {
            childFragmentManager.commitNow {
                add(R.id.readium_nav_container, EpubNavigatorFragment::class.java, Bundle(), NAVIGATOR_TAG)
            }
        }

        val nav = childFragmentManager.findFragmentByTag(NAVIGATOR_TAG) as? EpubNavigatorFragment ?: return
        navigator = nav
        handle.attach(nav)

        // A tap anywhere on the page shows or hides the bars. The container only watches the
        // gesture; the navigator still receives every event.
        (view as? TapFrameLayout)?.onTap = { handle.toggleBars() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                nav.settings.collect { settings -> handle.appliedFontSize = settings.fontSize }
            }
        }

        watchForBlankPage(nav, handle, prefs)
        watchScrollEnd(nav, handle, prefs)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                nav.currentLocator.collect { locator ->
                    handle.fraction = locator.locations.totalProgression?.toFloat() ?: 0f
                    handle.position = locator.locations.position ?: 0
                    handle.chapter = locator.title.orEmpty()
                }
            }
        }
    }

    /**
     * A page that has text but paints no glyphs is the failure this device showed on the old
     * engine: the document loads, nothing is drawn. Watch the paginated view after it settles and,
     * only if two probes in a row find text and not one painted glyph, switch to scrolling and say
     * so once. A healthy page paints on the first probe and nothing happens.
     */
    private fun watchForBlankPage(nav: EpubNavigatorFragment, handle: ReadiumHandle, prefs: ReaderPrefs) {
        if (prefs.layoutMode != "paged") return
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                runCatching { nav.currentLocator.filterNotNull().first() }
                delay(SETTLE_MS)
                val first = probePaintedGlyphs(nav)
                if (first != 0) return@repeatOnLifecycle
                delay(SETTLE_MS)
                val second = probePaintedGlyphs(nav)
                if (second != 0) return@repeatOnLifecycle
                handle.markFellBack()
                prefs.chooseLayoutMode("scroll")
                handle.applyPreferences(prefs.toEpubPreferences())
            }
        }
    }

    /**
     * Scroll mode shows one resource at a time, so the end of a section is a dead end unless
     * something carries the reader into the next one. Watch the scroll position and, when it
     * reaches the bottom, turn forward once. If there is nothing after it, stop asking.
     */
    private fun watchScrollEnd(nav: EpubNavigatorFragment, handle: ReadiumHandle, prefs: ReaderPrefs) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var atEnd = false
                var refusals = 0
                while (true) {
                    delay(SCROLL_WATCH_MS)
                    if (prefs.layoutMode != "scroll") {
                        atEnd = false
                        continue
                    }
                    val state = probeScrollEnd(nav) ?: continue
                    if (state == 0) {
                        atEnd = false
                    } else if (!atEnd && refusals < MAX_REFUSALS) {
                        atEnd = true
                        if (!nav.goForward(true)) refusals++
                    }
                }
            }
        }
    }

    /** 1 when the visible document is scrolled to its end, 0 when it is not, null when unknown. */
    private suspend fun probeScrollEnd(nav: EpubNavigatorFragment): Int? = runCatching {
        val raw = nav.evaluateJavascript(SCROLL_PROBE) ?: return@runCatching null
        raw.trim().trim('"').toIntOrNull()?.takeIf { it == 0 || it == 1 }
    }.getOrNull()

    /**
     * Counts painted glyph boxes in the navigator, looking inside its frames. Returns the count,
     * or null when the answer is unknown (no document, no text, bridge error). Only an exact zero
     * is treated as "nothing painted".
     */
    private suspend fun probePaintedGlyphs(nav: EpubNavigatorFragment): Int? = runCatching {
        val raw = nav.evaluateJavascript(PAINT_PROBE) ?: return@runCatching null
        raw.trim().trim('"').toIntOrNull()
    }.getOrNull()

    override fun onDestroyView() {
        ReadiumSession.handle(requireArguments().getString(ARG_BOOK_ID) ?: "").detach()
        navigator = null
        super.onDestroyView()
    }

    private fun flatten(links: List<Link>, depth: Int = 0): List<TocEntry> = buildList {
        links.forEach { link ->
            val label = link.title?.trim().orEmpty().ifEmpty { "بلا عنوان" }
            add(TocEntry(label, depth, link))
            addAll(flatten(link.children, depth + 1))
        }
    }

    companion object {
        private const val ARG_BOOK_ID = "bookId"
        private const val SETTLE_MS = 3000L
        private const val SCROLL_WATCH_MS = 600L
        private const val MAX_REFUSALS = 3

        /** Returns 1 when the visible scrolling document has reached its end, 0 when it has not. */
        private val SCROLL_PROBE = """
            (function () {
              var found = null;
              function scan(w) {
                try {
                  var d = w.document;
                  if (d && d.documentElement) {
                    var el = d.scrollingElement || d.documentElement;
                    var sh = el.scrollHeight || 0;
                    var ch = w.innerHeight || el.clientHeight || 0;
                    if (sh > ch + 8) {
                      found = { top: (w.scrollY || el.scrollTop || 0), sh: sh, ch: ch };
                    }
                  }
                } catch (e) {}
                for (var i = 0; i < w.frames.length; i++) {
                  try { scan(w.frames[i]); } catch (e) {}
                }
              }
              scan(window);
              if (!found) return 0;
              return (found.top + found.ch >= found.sh - 8) ? 1 : 0;
            })()
        """.trimIndent()

        /**
         * Returns the number of painted glyph rectangles found in the navigator and its frames,
         * -2 when there is no text at all, -1 when there is no document.
         */
        private val PAINT_PROBE = """
            (function () {
              var docs = [];
              function collect(w) {
                try { docs.push(w.document); } catch (e) {}
                for (var i = 0; i < w.frames.length; i++) {
                  try { collect(w.frames[i]); } catch (e) {}
                }
              }
              collect(window);
              var texts = 0, rects = 0;
              for (var k = 0; k < docs.length; k++) {
                var d = docs[k];
                if (!d || !d.body) continue;
                var walker = d.createTreeWalker(d.body, NodeFilter.SHOW_TEXT, null, false);
                var n;
                while ((n = walker.nextNode())) {
                  if (!n.nodeValue || !n.nodeValue.trim()) continue;
                  texts++;
                  var range = d.createRange();
                  range.selectNodeContents(n);
                  var rs = range.getClientRects();
                  for (var j = 0; j < rs.length; j++) {
                    if (rs[j].width > 1 && rs[j].height > 1) rects++;
                  }
                  if (texts >= 25 || rects > 0) break;
                }
                if (rects > 0) break;
              }
              if (texts === 0) return -2;
              return rects;
            })()
        """.trimIndent()
        private const val NAVIGATOR_TAG = "readium-navigator"

        fun newInstance(bookId: String): ReadiumReaderFragment =
            ReadiumReaderFragment().apply {
                arguments = Bundle().apply { putString(ARG_BOOK_ID, bookId) }
            }
    }
}

/**
 * A container that notices a tap without taking it: the gesture is passed on to the navigator,
 * which needs every touch for paging and scrolling.
 */
private class TapFrameLayout(context: Context) : FrameLayout(context) {

    var onTap: (() -> Unit)? = null

    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    private var moved = false

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downAt = System.currentTimeMillis()
                moved = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(event.x - downX) > slop || abs(event.y - downY) > slop) moved = true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved && System.currentTimeMillis() - downAt < TAP_MS) onTap?.invoke()
            }
        }
        return false
    }

    private companion object {
        const val TAP_MS = 350L
    }
}
