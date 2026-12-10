package app.maktaba.reader.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Library
import app.maktaba.reader.reader.ReaderBridge
import app.maktaba.reader.reader.ReaderWebView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class TocEntry(val label: String, val href: String, val depth: Int)

data class PluginPanel(val pluginId: String, val title: String, val html: String)

class ReaderSession(
    private val library: Library,
    private val bookId: String,
    private val prefs: ReaderPrefs,
    private val scope: CoroutineScope,
) {
    var book by mutableStateOf<Book?>(null)
    var title by mutableStateOf("")
    var toc by mutableStateOf<List<TocEntry>>(emptyList())
    var pluginsJson by mutableStateOf("[]")
    var loaded by mutableStateOf(false)
    var ready by mutableStateOf(false)
    var bars by mutableStateOf(false)
    var tocOpen by mutableStateOf(false)
    var settingsOpen by mutableStateOf(false)
    var fraction by mutableStateOf(0f)
    var page by mutableStateOf(0)
    var total by mutableStateOf(0)
    var rtl by mutableStateOf(true)
    var failure by mutableStateOf<String?>(null)
    var panel by mutableStateOf<PluginPanel?>(null)
    var webView by mutableStateOf<ReaderWebView?>(null)

    private var saveJob: Job? = null

    suspend fun load() {
        val found = library.book(bookId)
        if (found == null) {
            failure = "الكتاب مش موجود في المكتبة"
            return
        }
        book = found
        title = found.title
        fraction = found.fraction
        page = found.page
        total = found.totalPages
        pluginsJson = library.enabledPluginsJson()
        library.touch(bookId)
        loaded = true
    }

    fun js(code: String) {
        try {
            webView?.evaluateJavascript(code, null)
        } catch (e: Exception) {
            failure = e.message
        }
    }

    /** If the page never reports that the book opened, say so instead of showing a blank page. */
    suspend fun watchOpen() {
        delay(12000)
        if (loaded && !ready && failure == null) {
            failure = "الكتاب مفتحش. اقفل الصفحة وافتحه تاني."
        }
    }

    fun applyPrefs() {
        js("Reader.applyPrefs(${JSONObject.quote(prefs.json())})")
    }

    fun goToHref(href: String) {
        js("Reader.goToHref(${JSONObject.quote(href)})")
        tocOpen = false
    }

    fun onPageLoaded() {
        val current = book ?: return
        val url = "/books/" + current.fileName
        val cfi = current.cfi ?: ""
        js(
            "Reader.open(" +
                "${JSONObject.quote(url)}, " +
                "${JSONObject.quote(cfi)}, " +
                "${JSONObject.quote(prefs.json())}, " +
                "${JSONObject.quote(pluginsJson)})"
        )
    }

    private fun onProgress(cfi: String, value: Float, current: Int, all: Int, isRtl: Boolean) {
        fraction = value
        page = current
        total = all
        rtl = isRtl
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(700)
            library.saveProgress(bookId, cfi, value, current, all)
        }
    }

    val events = object : ReaderBridge.Events {
        override fun onPageLoaded() = this@ReaderSession.onPageLoaded()

        override fun onReady(title: String, author: String, toc: String) {
            this@ReaderSession.ready = true
            if (title.isNotBlank()) this@ReaderSession.title = title
            this@ReaderSession.toc = parseToc(toc)
        }

        override fun onProgress(cfi: String, fraction: Float, page: Int, total: Int, rtl: Boolean) =
            this@ReaderSession.onProgress(cfi, fraction, page, total, rtl)

        override fun onError(message: String) {
            failure = message
        }

        override fun onLog(message: String) = Unit

        override fun onPluginPanel(pluginId: String, title: String, html: String) {
            panel = PluginPanel(pluginId, title, html)
        }

        override fun onPluginClose(pluginId: String) {
            panel = null
        }
    }

    private fun parseToc(json: String): List<TocEntry> {
        val out = ArrayList<TocEntry>()
        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                out.add(
                    TocEntry(
                        label = item.optString("label"),
                        href = item.optString("href"),
                        depth = item.optInt("depth", 0),
                    )
                )
            }
        } catch (e: Exception) {
            // a book without a usable table of contents still reads fine
        }
        return out
    }
}
