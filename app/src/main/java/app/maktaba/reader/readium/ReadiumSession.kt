package app.maktaba.reader.readium

import android.content.Context
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File

/** A refusal the reader screen can show as-is. */
class ReadiumOpenError(message: String) : Exception(message)

/**
 * Opens EPUBs with the Readium toolkit and keeps the Publication alive while a book is open.
 * The Compose screen opens the book; the host fragment renders it from here.
 */
object ReadiumSession {

    private val opened = HashMap<String, Publication>()
    private val handles = HashMap<String, ReadiumHandle>()

    fun publication(bookId: String): Publication? = opened[bookId]

    /** One handle per open book: the screen reads it, the fragment writes it. */
    fun handle(bookId: String): ReadiumHandle = handles.getOrPut(bookId) { ReadiumHandle() }

    suspend fun open(context: Context, bookId: String, file: File): Publication {
        opened[bookId]?.let { return it }

        if (!file.exists()) throw ReadiumOpenError("ملف الكتاب غير موجود")

        val app = context.applicationContext
        val httpClient = DefaultHttpClient()
        val assets = AssetRetriever(app.contentResolver, httpClient)
        val parser = DefaultPublicationParser(app, httpClient, assets, null)
        val opener = PublicationOpener(parser)

        val asset = assets.retrieve(file).getOrElse {
            throw ReadiumOpenError("تعذّر فتح الملف: ${it}")
        }

        val publication = opener.open(asset, allowUserInteraction = false).getOrElse { error ->
            asset.close()
            throw ReadiumOpenError("تعذّرت قراءة الكتاب: $error")
        }

        opened[bookId] = publication
        return publication
    }

    fun close(bookId: String) {
        handles.remove(bookId)
        opened.remove(bookId)?.close()
    }
}
