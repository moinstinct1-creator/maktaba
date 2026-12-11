package app.maktaba.reader.reader

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

/** The reader page talks to the app only through this. */
class ReaderBridge(
    private val store: PluginStore,
    private val events: Events,
) {
    interface Events {
        fun onPageLoaded()
        fun onReady(title: String, author: String, toc: String)
        fun onProgress(cfi: String, fraction: Float, page: Int, total: Int, rtl: Boolean)
        fun onError(message: String)
        fun onLog(message: String)
        fun onSelection(text: String, cfi: String, place: String)
        fun onSelectionAction(note: Boolean)
        fun onAnnotation(value: String)
        fun onPluginPanel(pluginId: String, title: String, html: String)
        fun onPluginClose(pluginId: String)
    }

    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun pageLoaded() {
        main.post { events.onPageLoaded() }
    }

    @JavascriptInterface
    fun ready(title: String, author: String, toc: String) {
        main.post { events.onReady(title, author, toc) }
    }

    @JavascriptInterface
    fun progress(cfi: String, fraction: Float, page: Int, total: Int, rtl: Boolean) {
        main.post { events.onProgress(cfi, fraction, page, total, rtl) }
    }

    @JavascriptInterface
    fun error(message: String) {
        main.post { events.onError(message) }
    }

    @JavascriptInterface
    fun log(message: String) {
        main.post { events.onLog(message) }
    }

    /** The passage he has selected, and the place in the book that holds it. */
    @JavascriptInterface
    fun selection(text: String, cfi: String, place: String) {
        main.post { events.onSelection(text, cfi, place) }
    }

    /** «تظليل» from the bar drawn in the page: keep the passage, or write on it. */
    @JavascriptInterface
    fun markSelection() {
        main.post { events.onSelectionAction(false) }
    }

    @JavascriptInterface
    fun noteSelection() {
        main.post { events.onSelectionAction(true) }
    }

    /** A marked passage he tapped: the note that sits on it is opened. */
    @JavascriptInterface
    fun annotation(value: String) {
        main.post { events.onAnnotation(value) }
    }

    @JavascriptInterface
    fun pluginPanel(pluginId: String, title: String, html: String) {
        main.post { events.onPluginPanel(pluginId, title, html) }
    }

    @JavascriptInterface
    fun pluginClose(pluginId: String) {
        main.post { events.onPluginClose(pluginId) }
    }

    @JavascriptInterface
    fun pluginStoreGet(pluginId: String, key: String): String = store.get(pluginId, key) ?: ""

    @JavascriptInterface
    fun pluginStoreSet(pluginId: String, key: String, value: String) {
        store.set(pluginId, key, value)
    }
}
