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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.readium.r2.navigator.DecorableNavigator
import org.readium.r2.navigator.HyperlinkNavigator
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.css.FontStyle
import org.readium.r2.navigator.epub.css.FontWeight
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.publication.services.positions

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
        // The book's own language and declared progression decide its direction, once.
        handle.rtl = app.maktaba.reader.ui.bookIsRightToLeft(
            languages = publication.metadata.languages,
            progression = publication.metadata.readingProgression?.name,
            setting = prefs.direction,
        )

        val factory = EpubNavigatorFactory(publication = publication)
        childFragmentManager.fragmentFactory = factory.createFragmentFactory(
            initialLocator = null,
            initialPreferences = prefs.toEpubPreferences(),
            // A footnote marker is a link in the book's own markup. The navigator would carry him
            // to the notes at the back of the book; he wants the note where he is, so the tap is
            // taken here, and the card is drawn over the page he was reading.
            listener = object : EpubNavigatorFragment.Listener {
                override fun shouldFollowInternalLink(
                    link: Link,
                    context: HyperlinkNavigator.LinkContext?,
                ): Boolean {
                    if (context is HyperlinkNavigator.FootnoteContext) {
                        handle.showFootnote(context.noteContent, link.href.toString())
                        return false
                    }
                    return true
                }

                override fun onExternalLinkActivated(url: AbsoluteUrl) = Unit
            },
            configuration = EpubNavigatorFragment.Configuration {
                // In scrolling mode a swipe past the end may turn to the next resource; the
                // end-of-section watcher below does it on its own as well.
                disablePageTurnsWhileScrolling = false
                // The font files we ship in assets/fonts, exposed to the navigator.
                servedAssets = listOf("fonts/.*")

                addFontFamilyDeclaration(FontFamily(GARAMOND)) {
                    addFontFace {
                        addSource("fonts/EBGaramond.ttf", preload = false)
                        setFontStyle(FontStyle.NORMAL)
                        setFontWeight(FontWeight.NORMAL)
                    }
                }

                addFontFamilyDeclaration(FontFamily(INTER_LATIN)) {
                    addFontFace {
                        addSource("fonts/Inter.ttf", preload = false)
                        setFontStyle(FontStyle.NORMAL)
                        setFontWeight(FontWeight.NORMAL)
                    }
                }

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
        handle.attach(nav, viewLifecycleOwner.lifecycleScope)

        // The navigator is the only thing that knows what is selected in the book's own text, and
        // it has no change callback, so it is asked while the page is on screen. The answer is kept
        // only when it differs, which costs the screen nothing while nothing is selected.
        val prefs = app.maktaba.reader.ui.ReaderPrefs(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    handle.readSelection()
                    // His own setting, read every time round so the slider takes effect at once.
                    // Nought still leaves one frame between looks rather than a hot loop.
                    val wait = prefs.selectionDelay.toLong()
                    kotlinx.coroutines.delay(if (wait <= 0L) 16L else wait)
                }
            }
        }

        // A tap on a passage that carries a note opens that note.
        runCatching {
            nav.addDecorationListener(
                NOTES_GROUP,
                object : DecorableNavigator.Listener {
                    override fun onDecorationActivated(
                        event: DecorableNavigator.OnActivatedEvent,
                    ): Boolean {
                        handle.onNoteTapped?.invoke(event.decoration.id)
                        return true
                    }
                },
            )
        }

        // A tap anywhere on the page shows or hides the bars. The container only watches the
        // gesture; the navigator still receives every event.
        (view as? TapFrameLayout)?.onTap = { x, y ->
            val w = view.width.takeIf { it > 0 } ?: 1
            val h = view.height.takeIf { it > 0 } ?: 1
            handle.onTapAt?.invoke(x / w, y / h)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                nav.settings.collect { settings -> handle.appliedFontSize = settings.fontSize }
            }
        }

        handOverFontStack(nav, handle, prefs)
        watchForBlankPage(nav, handle, prefs)
        watchScrollPull(nav, handle, prefs)

        // The engine's own page list, for the page count on the bottom bar and for the ruler.
        viewLifecycleOwner.lifecycleScope.launch {
            val counted = runCatching { publication.positions() }.getOrNull()
            if (!counted.isNullOrEmpty()) handle.setPositions(counted) else handle.markPagesUnavailable()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                nav.currentLocator.collect { locator ->
                    handle.href = locator.href.toString()
                    handle.progression = locator.locations.progression
                        ?: locator.locations.totalProgression ?: 0.0
                    handle.fraction = locator.locations.totalProgression?.toFloat() ?: 0f
                    handle.position = locator.locations.position ?: 0
                    handle.chapter = locator.title.orEmpty()
                }
            }
        }
    }

    /**
     * Two faces work at once: the Arabic one draws the book's own letters, the Latin one the words
     * inside it. The engine takes a single family, so the pair is handed to the page as a stack,
     * Latin first: a Latin letter comes from the Latin face, and anything it cannot draw falls
     * through to the Arabic face and then to the system's own serif. A face he brought in is not in
     * the app's assets, so it rides along as a font face of its own.
     *
     * The page is new every time the book moves to another part of the file, and every change of
     * font makes the engine rewrite its own CSS, so the stack is put back on both.
     */
    private fun handOverFontStack(nav: EpubNavigatorFragment, handle: ReadiumHandle, prefs: ReaderPrefs) {
        val stack = cssFamily(prefs.fontLatin) + ", " + cssFamily(prefs.fontArabic) + ", serif"
        val fonts = app.maktaba.reader.data.Fonts(requireContext())
        val faces = buildString {
            listOf(prefs.fontArabic, prefs.fontLatin).forEach { choice ->
                if (!choice.startsWith("own:")) return@forEach
                val name = choice.removePrefix("own:")
                val font = fonts.list().firstOrNull { it.name == name } ?: return@forEach
                val bytes = runCatching { fonts.file(font).readBytes() }.getOrNull() ?: return@forEach
                val base64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                append("@font-face{font-family:'").append(name.replace("'", ""))
                append("';src:url(data:font/ttf;base64,").append(base64).append(");}")
            }
        }
        val again = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        handle.onPreferencesApplied = { again.tryEmit(Unit) }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var last: String? = null
                launch {
                    nav.currentLocator.collect { locator ->
                        val href = locator.href.toString()
                        if (href == last) return@collect
                        last = href
                        delay(FONT_SETTLE_MS)
                        runCatching { nav.evaluateJavascript(fontScript(faces, stack)) }
                    }
                }
                launch {
                    again.collect {
                        delay(FONT_SETTLE_MS)
                        runCatching { nav.evaluateJavascript(fontScript(faces, stack)) }
                    }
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
     * Scroll mode shows one resource at a time. Carrying the reader into the next one must follow
     * his gesture, never his position: only a pull past the bottom of the page turns forward, and
     * never right after arriving somewhere or right after a step backwards.
     */
    private fun watchScrollPull(nav: EpubNavigatorFragment, handle: ReadiumHandle, prefs: ReaderPrefs) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var arrivalAt = System.currentTimeMillis()
                var lastPull = 0L
                var lastResource: String? = null
                launch {
                    // Only a change of section counts as an arrival: scrolling inside one must
                    // not keep pushing the guard forward.
                    nav.currentLocator.collect { locator ->
                        if (locator.href.toString() != lastResource) {
                            lastResource = locator.href.toString()
                            arrivalAt = System.currentTimeMillis()
                        }
                    }
                }
                while (true) {
                    delay(PULL_WATCH_MS)
                    if (prefs.layoutMode != "scroll") continue
                    val pull = probePull(nav) ?: continue
                    if (pull <= lastPull) continue
                    lastPull = pull
                    if (System.currentTimeMillis() - arrivalAt < ARRIVAL_GUARD_MS) continue
                    nav.goForward(true)
                    arrivalAt = System.currentTimeMillis()
                }
            }
        }
    }

    /** Timestamp of the last pull past the bottom, as the document itself recorded it. */
    private suspend fun probePull(nav: EpubNavigatorFragment): Long? = runCatching {
        val raw = nav.evaluateJavascript(PULL_PROBE) ?: return@runCatching null
        raw.trim().trim('"').toLongOrNull()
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
        private const val PULL_WATCH_MS = 500L
        private const val ARRIVAL_GUARD_MS = 1_500L

        /**
         * Watches for a deliberate pull past the bottom of the visible document and reports when
         * the last one happened. Being at the bottom is not a pull: only a finger that starts at
         * the bottom and drags further up counts.
         */
        private val PULL_PROBE = """
            (function () {
              function install(w) {
                try {
                  var d = w.document;
                  if (!d || d.__maktabaPull) return;
                  var state = { armed: false, startY: 0, fired: 0 };
                  d.__maktabaPull = state;
                  d.addEventListener('touchstart', function (e) {
                    var t = e.touches && e.touches[0];
                    if (!t) return;
                    var el = d.scrollingElement || d.documentElement;
                    var top = w.scrollY || el.scrollTop || 0;
                    var view = w.innerHeight || el.clientHeight || 0;
                    var full = el.scrollHeight || 0;
                    state.armed = (top + view >= full - 4);
                    state.startY = t.clientY;
                  }, { passive: true });
                  d.addEventListener('touchmove', function (e) {
                    var t = e.touches && e.touches[0];
                    if (!t || !state.armed) return;
                    if (state.startY - t.clientY > 28) {
                      state.fired = Date.now();
                      state.armed = false;
                    }
                  }, { passive: true });
                } catch (err) {}
                for (var i = 0; i < w.frames.length; i++) {
                  try { install(w.frames[i]); } catch (err) {}
                }
              }
              install(window);
              var latest = 0;
              function read(w) {
                try {
                  var d = w.document;
                  if (d && d.__maktabaPull && d.__maktabaPull.fired > latest) latest = d.__maktabaPull.fired;
                } catch (err) {}
                for (var i = 0; i < w.frames.length; i++) {
                  try { read(w.frames[i]); } catch (err) {}
                }
              }
              read(window);
              return latest;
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
        private const val FONT_SETTLE_MS = 200L

        /** The page's own script that installs the faces and hands the stack to the engine. */
        private fun fontScript(css: String, stack: String): String {
            fun quote(text: String): String = "\"" +
                text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") +
                "\""
            val face = quote(stack)
            return "(function () {" +
                "var id = 'maktaba-font';" +
                "var s = document.getElementById(id);" +
                "if (!s) { s = document.createElement('style'); s.id = id;" +
                " (document.head || document.documentElement).appendChild(s); }" +
                "s.textContent = " + quote(css) + ";" +
                "document.documentElement.style.setProperty('--USER__fontFamily', " + face + ");" +
                "return 1; })()"
        }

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

    var onTap: ((Float, Float) -> Unit)? = null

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
                if (!moved && System.currentTimeMillis() - downAt < TAP_MS) onTap?.invoke(event.x, event.y)
            }
        }
        return false
    }

    private companion object {
        const val TAP_MS = 350L
    }
}
