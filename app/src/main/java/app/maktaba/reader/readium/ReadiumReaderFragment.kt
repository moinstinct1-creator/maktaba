package app.maktaba.reader.readium

import android.os.Bundle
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
    ): View = FrameLayout(requireContext()).apply { id = R.id.readium_nav_container }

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

        watchForBlankPage(nav, handle, prefs)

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
