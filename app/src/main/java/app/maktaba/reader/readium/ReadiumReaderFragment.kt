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
        private const val NAVIGATOR_TAG = "readium-navigator"

        fun newInstance(bookId: String): ReadiumReaderFragment =
            ReadiumReaderFragment().apply {
                arguments = Bundle().apply { putString(ARG_BOOK_ID, bookId) }
            }
    }
}
