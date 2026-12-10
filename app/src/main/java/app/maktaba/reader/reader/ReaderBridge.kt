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
