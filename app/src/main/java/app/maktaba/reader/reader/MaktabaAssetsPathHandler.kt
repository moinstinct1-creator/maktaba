package app.maktaba.reader.reader

import android.content.Context
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader

/**
 * Serves the reader's own files out of the APK.
 *
 * The content type is set here instead of left to the platform's guess: a module
 * script that arrives with anything other than a JavaScript type is refused by the
 * WebView before a line of it runs, and the platform's guess is not the same on
 * every phone. A blank reader with no error is what that failure looks like.
 */
class MaktabaAssetsPathHandler(private val context: Context) : WebViewAssetLoader.PathHandler {

    override fun handle(path: String): WebResourceResponse? {
        val name = path.removePrefix("/")
        if (name.isEmpty()) return null
        val mime = when (name.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html"
            "js", "mjs" -> "text/javascript"
            "css" -> "text/css"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "epub" -> "application/epub+zip"
            else -> "application/octet-stream"
        }
        val stream = try {
            context.assets.open(name)
        } catch (e: Exception) {
            return null
        }
        return WebResourceResponse(
            mime,
            null,
            200,
            "OK",
            mapOf("Cache-Control" to "no-store"),
            stream,
        )
    }
}
