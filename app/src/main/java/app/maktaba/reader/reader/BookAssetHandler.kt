package app.maktaba.reader.reader

import android.content.Context
import androidx.webkit.WebViewAssetLoader
import java.io.File
import java.io.FileInputStream

/** Serves imported books and installed plugins to the reader page, and nothing else. */
class BookAssetHandler(private val context: Context) : WebViewAssetLoader.PathHandler {

    override fun handle(path: String): android.webkit.WebResourceResponse? {
        val root = File(context.filesDir, "books").canonicalFile
        val file = File(root, path).canonicalFile
        if (!file.path.startsWith(root.path + File.separator) || !file.isFile) return null
        return android.webkit.WebResourceResponse(
            "application/epub+zip",
            null,
            200,
            "OK",
            mapOf("Cache-Control" to "no-store"),
            FileInputStream(file),
        )
    }
}

class PluginAssetHandler(private val context: Context) : WebViewAssetLoader.PathHandler {

    override fun handle(path: String): android.webkit.WebResourceResponse? {
        val root = File(context.filesDir, "plugins").canonicalFile
        val file = File(root, path).canonicalFile
        if (!file.path.startsWith(root.path + File.separator) || !file.isFile) return null
        val mime = when (file.extension.lowercase()) {
            "js", "mjs" -> "application/javascript"
            "json" -> "application/json"
            "css" -> "text/css"
            "html" -> "text/html"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "svg" -> "image/svg+xml"
            "ttf" -> "font/ttf"
            "woff2" -> "font/woff2"
            else -> "application/octet-stream"
        }
        return android.webkit.WebResourceResponse(
            mime,
            null,
            200,
            "OK",
            mapOf("Cache-Control" to "no-store"),
            FileInputStream(file),
        )
    }
}
