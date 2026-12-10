package app.maktaba.reader.ui

import android.os.Build
import android.webkit.WebView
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
    var status by mutableStateOf("بنفتح الصفحة")
    var framePath by mutableStateOf("-")
    var pageProbe by mutableStateOf("-")
    var panel by mutableStateOf<PluginPanel?>(null)
    var webView by mutableStateOf<ReaderWebView?>(null)

    private var saveJob: Job? = null
    private var pageFinished = false
    private var openSent = false
    private var lastConsole: String? = null
    private var pageHref: String? = null
    private var pageError: String? = null
    private var readerType: String? = null
    private var readerState: String? = null
    private var readyFlag: String? = null
    private var readyState: String? = null
    private val marks = ArrayList<String>()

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
        val file = library.bookFile(found)
        if (!file.isFile || file.length() < 1024L) {
            failure = "ملف الكتاب مش موجود على التليفون. امسحه من المكتبة وضيفه تاني."
            library.note("open: missing file ${found.fileName} len=${file.length()}")
            return
        }
        loaded = true
        status = "الصفحة بتفتح"
        library.note("open: ${found.fileName} ${file.length()} bytes")
        // The page may have finished before the book lookup did.
        if (pageFinished) openInPage()
    }

    fun js(code: String) {
        try {
            webView?.evaluateJavascript(code, null)
        } catch (e: Exception) {
            failure = e.message
        }
    }

    /** A fresh page is loading: it needs the open request again once it is up. */
    fun onPageCreated() {
        pageFinished = false
        openSent = false
        ready = false
        status = "الصفحة بتفتح"
    }

    fun onPageStarted(url: String) {
        pageHref = url
        mark("page started")
    }

    fun onPageFinished() {
        pageFinished = true
        status = "الصفحة اشتغلت، بنجهّز المحرّك"
        mark("page finished")
        probeValues()
        openInPage()
        scope.launch { checkEngine() }
    }

    fun onLoadError(description: String) {
        pageError = description
        mark("load error: $description")
    }

    fun onConsole(message: String) {
        library.note("console: $message")
        if (message.startsWith("ERROR") || message.contains("frame:")) lastConsole = message
    }

    private fun mark(line: String) {
        marks.add(line)
        if (marks.size > 8) marks.removeAt(0)
    }

    /**
     * Everything we need to see on his screen when a book will not open: the WebView
     * it ran on, the file it was given, what the page reported, and what the engine
     * said. He copies it and sends it; we do not have to guess again.
     */
    fun diagnosticsText(): String {
        val sb = StringBuilder()
        sb.append("WebView ").append(webViewVersion())
        sb.append(" · Android ").append(Build.VERSION.RELEASE)
        sb.append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n")
        val current = book
        if (current != null) {
            val file = library.bookFile(current)
            sb.append("book: ").append(file.name).append(" ")
                .append(file.length()).append(" bytes\n")
        } else {
            sb.append("book: not loaded\n")
        }
        sb.append("page: ").append(pageHref ?: "-").append("\n")
        pageError?.let { sb.append("page error: ").append(it).append("\n") }
        sb.append("ReaderReady=").append(readyFlag ?: "-").append("\n")
        sb.append("Reader keys=").append(readerType ?: "-").append("\n")
        sb.append("Reader state=").append(readerState ?: "-").append("\n")
        sb.append("readyState=").append(readyState ?: "-").append("\n")
        lastConsole?.let { sb.append("console: ").append(it.take(220)).append("\n") }
        for (line in marks) sb.append("· ").append(line).append("\n")
        return sb.toString().trim()
    }

    /**
     * Ask the page which book to open. The page and the book lookup start together
     * and either can finish first, so both sides call this and the page holds the
     * request until its engine is ready. Sending it twice would reopen the book and
     * lose the position, so it goes once per page.
     */
    private fun openInPage() {
        val current = book ?: return
        if (!pageFinished || openSent) return
        openSent = true
        val url = "/books/" + current.fileName
        val cfi = current.cfi ?: ""
        js(
            "window.MaktabaBoot && window.MaktabaBoot(" +
                "${JSONObject.quote(url)}, " +
                "${JSONObject.quote(cfi)}, " +
                "${JSONObject.quote(prefs.json())}, " +
                "${JSONObject.quote(pluginsJson)})"
        )
    }

    /**
     * If the reader engine never came up, say so quickly instead of leaving him in
     * front of a spinner. The detail line is what tells us why on his phone.
     */
    private suspend fun checkEngine() {
        delay(3500)
        if (ready || failure != null) return
        var answer: String? = null
        probeValues()
        probe("String(window.ReaderReady)") { value -> answer = value }
        delay(1200)
        if (ready || failure != null) return
        val value = answer ?: return
        if (value.contains("undefined") || value.contains("false")) {
            status = "المحرّك ما اشتغلش"
            failure = engineFailure()
        } else {
            status = "المحرّك اشتغل، الكتاب بيتفتح"
        }
    }

    /** If the page never reports that the book opened, say so instead of showing a blank page. */
    suspend fun watchOpen() {
        delay(14000)
        if (!loaded || ready || failure != null) return
        var answer: String? = null
        probe("typeof window.ReaderReady") { value -> answer = value }
        delay(1500)
        if (ready || failure != null) return
        val value = answer
        failure = if (value != null && value.contains("undefined")) {
            engineFailure()
        } else {
            "الكتاب ما فتحش. اقفل الصفحة وافتحه تاني."
        }
        library.note("watchdog: ${failure}")
    }

    /** The values themselves, not their types: a report of types says nothing. */
    private fun probeValues() {
        probe("String(window.ReaderReady)") { value -> readyFlag = plain(value) }
        probe("window.Reader ? Object.keys(window.Reader).join(',') : 'none'") { value ->
            readerType = plain(value)
        }
        probe("window.Reader && window.Reader.state ? window.Reader.state() : 'none'") { value ->
            readerState = plain(value)
        }
        probe("document.readyState") { value -> readyState = plain(value) }
    }

    private fun plain(value: String): String = value.trim().removeSurrounding("\"")

    private fun probe(script: String, then: (String) -> Unit) {
        val web: WebView? = webView
        if (web == null) return
        try {
            web.evaluateJavascript(script) { value -> then(value ?: "") }
        } catch (e: Exception) {
            // page is gone; the watchdog speaks instead
        }
    }

    /** The message he can send back: what the engine said, and the WebView it ran on. */
    private fun engineFailure(): String {
        val detail = (lastConsole ?: "").trim().take(180)
        val engine = "WebView " + webViewVersion()
        val base = "محرّك القراءة ما اشتغلش على التليفون."
        val tail = if (detail.isEmpty()) engine else "$engine\n$detail"
        return "$base\n$tail"
    }

    private fun webViewVersion(): String = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val info = WebView.getCurrentWebViewPackage()
            info?.versionName ?: "?"
        } else {
            "?"
        }
    } catch (e: Exception) {
        "?"
    }

    /** Some phones run the page without ever painting it. Software drawing always paints. */
    fun applyRenderMode() {
        val web = webView ?: return
        try {
            web.setLayerType(
                if (prefs.renderMode == "sw") WebView.LAYER_TYPE_SOFTWARE else WebView.LAYER_TYPE_HARDWARE,
                null,
            )
            web.invalidate()
        } catch (e: Exception) {
            // the page is gone
        }
    }

    /** A way through the book that does not depend on gestures at all. */
    fun turnPage(next: Boolean) {
        js(if (next) "Reader.next()" else "Reader.prev()")
    }

    fun applyPrefs() {
        js("Reader.applyPrefs(${JSONObject.quote(prefs.json())})")
    }

    fun goToHref(href: String) {
        js("Reader.goToHref(${JSONObject.quote(href)})")
        tocOpen = false
    }

    fun onPageLoaded() {
        openInPage()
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
            this@ReaderSession.failure = null
            this@ReaderSession.status = "الكتاب اتفتح"
            if (title.isNotBlank()) this@ReaderSession.title = title
            this@ReaderSession.toc = parseToc(toc)
            library.note("ready: ${this@ReaderSession.title}")
        }

        override fun onProgress(cfi: String, fraction: Float, page: Int, total: Int, rtl: Boolean) =
            this@ReaderSession.onProgress(cfi, fraction, page, total, rtl)

        override fun onError(message: String) {
            lastConsole = message
            library.note("error: $message")
            failure = message
        }

        override fun onLog(message: String) {
            mark("js: $message")
            library.note("js: $message")
            // What he sees while it loads, in plain words, without pressing anything.
            if (message.startsWith("frame: ")) {
                framePath = when {
                    message.contains("src") -> "عادي"
                    message.contains("srcdoc") -> "بديل srcdoc"
                    message.contains("write") -> "كتابة مباشرة"
                    else -> message
                }
            }
            if (message.startsWith("page: ")) pageProbe = message.removePrefix("page: ")
            status = when {
                message.startsWith("frame: src") -> "الصفحة بتفتح - المسار العادي"
                message.startsWith("frame: srcdoc") -> "الصفحة بتفتح - مسار بديل"
                message.startsWith("frame: write") -> "الصفحة بتفتح - كتابة مباشرة"
                message == "read:start" -> "بنقرا الكتاب"
                message == "read:done" -> "الكتاب اتقرا، بنجهّز الصفحات"
                message == "view:open" -> "بنفتح صفحات الكتاب"
                message == "view:opened" -> "الصفحات اتفتحت، بنرتّبها"
                message == "view:init" -> "بنحسب الصفحة الأولى"
                message == "view:inited" -> "الصفحة الأولى جاهزة"
                else -> status
            }
        }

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
