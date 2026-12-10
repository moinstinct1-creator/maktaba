package app.maktaba.reader.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import app.maktaba.reader.epub.EpubParser
import app.maktaba.reader.plugin.PluginInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** A refusal the library screen can show as-is: the message is the sentence for the reader. */
class ImportError(message: String) : Exception(message)

class Library(private val context: Context) {

    private val db = MaktabaDatabase.get(context)
    private val booksDir = File(context.filesDir, "books").apply { mkdirs() }
    private val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
    private val pluginsDir = File(context.filesDir, "plugins").apply { mkdirs() }
    private val logLock = Any()

    val books: Flow<List<Book>> = db.books().observeAll()
    val continueReading: Flow<Book?> = db.books().observeContinue()
    val plugins: Flow<List<Plugin>> = db.plugins().observeAll()

    fun bookFile(book: Book): File = File(booksDir, book.fileName)

    /**
     * A small rolling log of what the reader did, so a book that will not open can be
     * explained after the fact instead of guessed at.
     */
    fun note(text: String) {
        try {
            synchronized(logLock) {
                val file = File(context.filesDir, "reader.log")
                if (file.length() > 64_000L) file.delete()
                val stamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                file.appendText("$stamp $text\n")
            }
        } catch (e: Exception) {
            // logging must never be the reason a book fails to open
        }
    }

    suspend fun book(id: String): Book? = db.books().byId(id)

    suspend fun import(uri: Uri): Result<Book> = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val file = File(booksDir, "$id.epub")
        try {
            val input = context.contentResolver.openInputStream(uri)
            if (input == null) {
                file.delete()
                return@withContext Result.failure(
                    ImportError("مش قادر أفتح الملف ده. جرّب تختاره من مدير الملفات.")
                )
            }
            input.use { source ->
                file.outputStream().use { output -> source.copyTo(output) }
            }

            if (file.length() < 1024L) {
                file.delete()
                return@withContext Result.failure(ImportError("الملف فاضي أو مش كتاب."))
            }

            if (!EpubParser.isEpub(file)) {
                file.delete()
                return@withContext Result.failure(
                    ImportError("مش كتاب EPUB. المكتبة بتفتح كتب EPUB بس.")
                )
            }

            val meta = EpubParser.parse(file)
            val cover = meta.cover?.let { saveCover(it, File(coversDir, "$id.jpg")) }
            val fallback = displayName(uri).removeSuffix(".epub").removeSuffix(".EPUB")
            val title = meta.title.ifEmpty { fallback.ifEmpty { "بلا عنوان" } }

            val book = Book(
                id = id,
                title = title,
                author = meta.author,
                fileName = file.name,
                coverFile = cover?.absolutePath,
                addedAt = System.currentTimeMillis(),
                lastOpenedAt = 0L,
                cfi = null,
                fraction = 0f,
                page = 0,
                totalPages = 0,
            )
            db.books().put(book)
            Result.success(book)
        } catch (e: ImportError) {
            file.delete()
            Result.failure(e)
        } catch (e: Exception) {
            file.delete()
            Result.failure(ImportError("حصلت مشكلة وأنا بنسخ الملف. جرّب تاني."))
        }
    }

    suspend fun delete(book: Book) = withContext(Dispatchers.IO) {
        bookFile(book).delete()
        book.coverFile?.let { File(it).delete() }
        db.books().delete(book.id)
    }

    suspend fun saveProgress(id: String, cfi: String, fraction: Float, page: Int, total: Int) =
        withContext(Dispatchers.IO) {
            db.books().saveProgress(id, cfi, fraction, page, total, System.currentTimeMillis())
        }

    suspend fun touch(id: String) = withContext(Dispatchers.IO) {
        db.books().touch(id, System.currentTimeMillis())
    }

    suspend fun installPlugin(uri: Uri): Result<Plugin> = withContext(Dispatchers.IO) {
        val result = PluginInstaller.install(context, uri, pluginsDir)
        result.getOrNull()?.let { db.plugins().put(it) }
        result
    }

    suspend fun setPluginEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        db.plugins().setEnabled(id, enabled)
    }

    suspend fun removePlugin(id: String) = withContext(Dispatchers.IO) {
        db.plugins().delete(id)
        File(pluginsDir, id).deleteRecursively()
    }

    /** The enabled plugins, in the shape the reader page expects. */
    suspend fun enabledPluginsJson(): String = withContext(Dispatchers.IO) {
        val array = JSONArray()
        for (plugin in db.plugins().enabled()) {
            val caps = JSONArray()
            plugin.capabilities.split(",").filter { it.isNotBlank() }.forEach { caps.put(it) }
            array.put(
                JSONObject()
                    .put("id", plugin.id)
                    .put("name", plugin.name)
                    .put("version", plugin.version)
                    .put("entry", plugin.entry)
                    .put("capabilities", caps)
            )
        }
        array.toString()
    }

    private fun saveCover(bytes: ByteArray, target: File): File? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth > 0 && bounds.outWidth / sample > 700) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (bitmap == null) {
            null
        } else {
            FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 82, it) }
            bitmap.recycle()
            target
        }
    } catch (e: Exception) {
        null
    }

    fun displayName(uri: Uri): String {
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) return cursor.getString(index) ?: ""
                }
            }
        } catch (e: Exception) {
            // fall through
        }
        return ""
    }
}
