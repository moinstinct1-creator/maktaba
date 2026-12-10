package app.maktaba.reader.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import app.maktaba.reader.epub.EpubParser
import app.maktaba.reader.plugin.PluginInstaller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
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

    private companion object {
        /** A folder of books is not a disk image: these stop a runaway tree without hurting him. */
        const val MAX_DEPTH = 12
        const val MAX_FILES = 2000
    }

    private val db = MaktabaDatabase.get(context)
    private val booksDir = File(context.filesDir, "books").apply { mkdirs() }
    private val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
    private val pluginsDir = File(context.filesDir, "plugins").apply { mkdirs() }
    private val logLock = Any()

    val books: Flow<List<Book>> = db.books().observeAll()
    val continueReading: Flow<Book?> = db.books().observeContinue()
    /** What «يُقرأ» lists: the books he actually opened. */
    val started: Flow<List<Book>> = db.books().observeStarted()
    val plugins: Flow<List<Plugin>> = db.plugins().observeAll()
    val folders: Flow<List<Folder>> = db.folders().observeAll()
    val favorites: Flow<List<Book>> = db.books().observeFavorites()
    val later: Flow<List<Book>> = db.books().observeLater()
    val finished: Flow<List<Book>> = db.books().observeFinished()
    val collections: Flow<List<Collection>> = db.collections().observeAll()
    val collectionCounts: Flow<Map<String, Int>> =
        db.collections().observeCounts().map { rows -> rows.associate { it.collectionId to it.books } }

    /** Writes that must outlive the screen that started them, such as closing a book at its end. */
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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

    suspend fun import(uri: Uri): Result<Book> = importFile(uri, null, null)

    /** What one folder read did, so the screen can say it in his words instead of a bare number. */
    data class FolderScan(val folder: Folder, val added: Int, val skipped: Int, val failed: Int)

    /**
     * He picks a folder once; the app reads everything readable inside it, folders inside folders
     * included, and keeps the grant so the same folder can be read again later when he adds books
     * to it. Each book remembers where it sat, which is what the tree in «المجلدات» is built from.
     */
    suspend fun addFolder(treeUri: Uri): Result<FolderScan> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val name = runCatching { folderName(treeUri) }.getOrNull().orEmpty().ifBlank { "مجلد" }
        val folder = Folder(
            id = UUID.randomUUID().toString(),
            uri = treeUri.toString(),
            name = name,
            addedAt = System.currentTimeMillis(),
        )
        db.folders().put(folder)
        Result.success(scanFolder(folder))
    }

    suspend fun rescanFolder(folder: Folder): Result<FolderScan> = withContext(Dispatchers.IO) {
        runCatching { scanFolder(folder) }
    }

    /** Forgetting a folder leaves the books it brought in the library; only the root is removed. */
    suspend fun forgetFolder(folder: Folder) = withContext(Dispatchers.IO) {
        db.folders().delete(folder.id)
    }

    private suspend fun scanFolder(folder: Folder): FolderScan {
        val files = ArrayList<Pair<Uri, String>>()
        runCatching { walk(Uri.parse(folder.uri), null, "", files, 0) }
        var added = 0
        var skipped = 0
        var failed = 0
        for ((uri, path) in files) {
            if (db.books().byPath(folder.id, path) != null) {
                skipped++
                continue
            }
            importFile(uri, folder.id, path).fold(
                onSuccess = { added++ },
                onFailure = { failed++ },
            )
        }
        return FolderScan(folder, added, skipped, failed)
    }

    private fun folderName(treeUri: Uri): String? {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri),
        )
        return context.contentResolver.query(docUri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }

    /**
     * Reads one directory and everything under it. Bounded on purpose: a very deep or very large
     * tree stops instead of running away with his phone.
     */
    private fun walk(
        treeUri: Uri,
        parentId: String?,
        prefix: String,
        out: MutableList<Pair<Uri, String>>,
        depth: Int,
    ) {
        if (depth > MAX_DEPTH || out.size >= MAX_FILES) return
        val parent = parentId ?: DocumentsContract.getTreeDocumentId(treeUri)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parent)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext() && out.size < MAX_FILES) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                val mime = cursor.getString(2)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    walk(treeUri, id, "$prefix$name/", out, depth + 1)
                } else if (
                    name.endsWith(".epub", true) || name.endsWith(".fb2", true) ||
                    name.endsWith(".cbz", true) || name.endsWith(".cbr", true) ||
                    name.endsWith(".pdf", true)
                ) {
                    out += DocumentsContract.buildDocumentUriUsingTree(treeUri, id) to "$prefix$name"
                }
            }
        }
    }

    private suspend fun importFile(uri: Uri, folderId: String?, relativePath: String?): Result<Book> = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val file = File(booksDir, "$id.epub")
        try {
            val input = context.contentResolver.openInputStream(uri)
            if (input == null) {
                file.delete()
                return@withContext Result.failure(
                    ImportError("تعذّر فتح هذا الملف. اختره من مدير الملفات.")
                )
            }
            input.use { source ->
                file.outputStream().use { output -> source.copyTo(output) }
            }

            // The library reads EPUB. A book in another format is turned into one here, so the
            // reader never has to know it came from anywhere else.
            val ext = displayName(uri).substringAfterLast('.', "").lowercase()
            // The file he picked, kept beside the book when the book had to be turned into
            // something else to be read.
            var keptOriginal: String? = null
            if (ext == "fb2" || ext == "cbz" || ext == "cbr") {
                val source = file.readBytes()
                val converted = when (ext) {
                    "fb2" -> if (app.maktaba.reader.convert.Fb2ToEpub.isFb2(source)) {
                        app.maktaba.reader.convert.Fb2ToEpub.convert(source)
                    } else {
                        null
                    }
                    "cbz" -> app.maktaba.reader.convert.CbzToEpub.convert(source)
                    else -> app.maktaba.reader.convert.CbrToEpub.convert(source)
                }
                if (converted == null) {
                    file.delete()
                    val why = when (ext) {
                        "fb2" -> "ملف FB2 تالف أو غير مكتمل، فلم يُضَف."
                        "cbz" -> "ملف CBZ لا يحوي صفحات صورة، فلم يُضَف."
                        else -> "ملف CBR تالف أو مقفل، فلم يُضَف."
                    }
                    return@withContext Result.failure(ImportError(why))
                }
                file.writeBytes(converted)
            }

            // A DOCX is turned into an EPUB that keeps its shape: its chapters, its paragraphs and
            // its pictures. Its look is not carried, because an EPUB lets the reader choose the
            // face and the size; the screen says so when it is added.
            if (ext == "docx") {
                val source = file.readBytes()
                val converted = app.maktaba.reader.convert.DocxToEpub
                    .toEpubBytes(source, displayName(uri))
                if (converted == null) {
                    file.delete()
                    return@withContext Result.failure(ImportError("ملف DOCX لا يحوي نصًّا، فلم يُضَف."))
                }
                // His document is kept exactly as it came, so nothing is lost even if the shape the
                // converter built leaves something out. It sits beside the EPUB, same folder.
                val kept = File(booksDir, "$id.docx")
                runCatching { kept.writeBytes(source) }
                    .onSuccess { keptOriginal = kept.name }
                    .onFailure { kept.delete() }
                file.writeBytes(converted)
            }

            // A PDF is not turned into anything: it is kept as it is and read page by page.
            if (ext == "pdf") {
                val pdfFile = File(booksDir, "$id.pdf")
                if (!file.renameTo(pdfFile)) {
                    file.delete()
                    return@withContext Result.failure(ImportError("تعذّر حفظ الملف. حاول مرة أخرى."))
                }
                val pages = runCatching {
                    android.graphics.pdf.PdfRenderer(
                        android.os.ParcelFileDescriptor.open(
                            pdfFile,
                            android.os.ParcelFileDescriptor.MODE_READ_ONLY,
                        ),
                    ).use { it.pageCount }
                }.getOrDefault(0)
                if (pages <= 0) {
                    pdfFile.delete()
                    return@withContext Result.failure(ImportError("ملف PDF تالف أو مقفل، فلم يُضَف."))
                }
                // The document shows itself: its own first page is its cover. It is drawn here,
                // once, at the same moment the pages are counted, so it is there the moment the
                // book appears and a long document costs no more than a short one.
                val pdfCover = pdfCover(pdfFile, File(coversDir, "$id.jpg"))
                val pdfName = displayName(uri).substringBeforeLast('.')
                val book = Book(
                    id = id,
                    title = pdfName.ifBlank { "بلا عنوان" },
                    author = "",
                    fileName = pdfFile.name,
                    coverFile = pdfCover?.absolutePath,
                    addedAt = System.currentTimeMillis(),
                    lastOpenedAt = 0L,
                    cfi = null,
                    fraction = 0f,
                    page = 0,
                    totalPages = pages,
                    folderId = folderId,
                    relativePath = relativePath,
                    originalName = displayName(uri),
                    format = "PDF",
                )
                db.books().put(book)
                return@withContext Result.success(book)
            }

            if (file.length() < 1024L) {
                file.delete()
                return@withContext Result.failure(ImportError("الملف فارغ أو ليس كتابًا."))
            }

            if (!EpubParser.isEpub(file)) {
                file.delete()
                return@withContext Result.failure(
                    ImportError("ليس كتاب EPUB. المكتبة تفتح كتب EPUB فقط.")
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
                folderId = folderId,
                relativePath = relativePath,
                description = meta.description,
                originalName = displayName(uri),
                originalFile = keptOriginal,
            )
            db.books().put(book)
            Result.success(book)
        } catch (e: ImportError) {
            file.delete()
            Result.failure(e)
        } catch (e: Exception) {
            file.delete()
            Result.failure(ImportError("تعذّر نسخ الملف. حاول مرة أخرى."))
        }
    }

    /**
     * Page one of a PDF, drawn as its cover. One page at a small size, so even a long document
     * costs only that. Returns null when the page cannot be drawn, and the book keeps the cover the
     * app makes for itself.
     */
    private fun pdfCover(pdf: File, target: File): File? = runCatching {
        android.os.ParcelFileDescriptor.open(
            pdf,
            android.os.ParcelFileDescriptor.MODE_READ_ONLY,
        ).use { descriptor ->
            android.graphics.pdf.PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount <= 0) return null
                renderer.openPage(0).use { page ->
                    val width = 600
                    val scale = width.toFloat() / page.width.coerceAtLeast(1)
                    val height = (page.height * scale).toInt().coerceAtLeast(1)
                    val bitmap = android.graphics.Bitmap.createBitmap(
                        width,
                        height,
                        android.graphics.Bitmap.Config.ARGB_8888,
                    )
                    android.graphics.Canvas(bitmap).drawColor(android.graphics.Color.WHITE)
                    page.render(
                        bitmap,
                        null,
                        null,
                        android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
                    )
                    target.outputStream().use { output ->
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, output)
                    }
                    bitmap.recycle()
                }
            }
        }
        target.takeIf { it.length() > 0 }
    }.getOrNull()

    /**
     * A PDF added before this change has no cover of its own yet. The first time the library is
     * shown, its first page is drawn and kept, so he does not have to add the book again.
     */
    suspend fun fillMissingPdfCovers() = withContext(Dispatchers.IO) {
        // A cover path that points at nothing is as good as no cover: without this the row keeps a
        // dead path, the backfill never retries, and the book stays on the drawn placeholder for
        // good.
        val pending = db.books().every().filter { book ->
            book.format.equals("PDF", true) &&
                (book.coverFile == null || File(book.coverFile).let { !it.exists() || it.length() == 0L })
        }
        for (book in pending) {
            val file = bookFile(book)
            if (!file.exists()) continue
            val target = File(coversDir, "${book.id}.jpg")
            val cover = pdfCover(file, target) ?: continue
            db.books().put(book.copy(coverFile = cover.absolutePath))
        }
    }

    suspend fun delete(book: Book) = withContext(Dispatchers.IO) {
        bookFile(book).delete()
        // The file he brought in goes with the book, so nothing is left behind unseen.
        book.originalFile?.let { File(booksDir, it).delete() }
        book.coverFile?.let { File(it).delete() }
        db.books().delete(book.id)
    }

    suspend fun saveProgress(id: String, cfi: String, fraction: Float, page: Int, total: Int) =
        withContext(Dispatchers.IO) {
            db.books().saveProgress(id, cfi, fraction, page, total, System.currentTimeMillis())
        }

    /** Takes a book out of «يُقرأ» and nothing else: the file and the position stay as they are. */
    suspend fun leaveReadingList(id: String) = withContext(Dispatchers.IO) {
        db.books().leaveReadingList(id)
    }

    suspend fun leaveReadingList(ids: List<String>) = withContext(Dispatchers.IO) {
        if (ids.isNotEmpty()) db.books().leaveReadingList(ids)
    }

    suspend fun restoreReadingList(ids: List<String>) = withContext(Dispatchers.IO) {
        if (ids.isNotEmpty()) db.books().restoreReadingList(ids)
    }

    suspend fun touch(id: String) = withContext(Dispatchers.IO) {
        db.books().touch(id, System.currentTimeMillis())
    }

    suspend fun setFavorite(id: String, on: Boolean) = withContext(Dispatchers.IO) {
        db.books().setFavorite(id, on)
    }

    suspend fun setLater(id: String, on: Boolean) = withContext(Dispatchers.IO) {
        db.books().setLater(id, on)
    }

    suspend fun setFinished(id: String, on: Boolean) = withContext(Dispatchers.IO) {
        db.books().setFinished(id, on)
    }

    /**
     * «المقروء» fills itself: a book closed at its last page joins the list without being asked.
     * Called from the moment the reader leaves, so it must not depend on that screen living on.
     */
    fun markFinished(id: String) {
        background.launch { db.books().setFinished(id, true) }
    }

    /**
     * What the file itself says about the book, read the first time «التفاصيل» is opened. Books
     * that came in before this was kept have no description yet; this fills it from the file.
     */
    suspend fun refreshDetails(id: String): Book? = withContext(Dispatchers.IO) {
        val book = db.books().byId(id) ?: return@withContext null
        if (book.description.isNotEmpty()) return@withContext book
        val meta = runCatching { EpubParser.parse(bookFile(book)) }.getOrNull() ?: return@withContext book
        if (meta.description.isNotEmpty()) db.books().setDescription(id, meta.description)
        db.books().byId(id)
    }

    /** A collection he named himself; the same name twice is a second collection, not an error. */
    suspend fun createCollection(name: String): Collection? = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext null
        val collection = Collection(
            id = UUID.randomUUID().toString(),
            name = clean,
            addedAt = System.currentTimeMillis(),
        )
        db.collections().put(collection)
        collection
    }

    suspend fun addToCollection(collectionId: String, bookId: String) = withContext(Dispatchers.IO) {
        db.collections().addMember(CollectionBook(collectionId, bookId))
    }

    suspend fun removeFromCollection(collectionId: String, bookId: String) = withContext(Dispatchers.IO) {
        db.collections().removeMember(collectionId, bookId)
    }

    suspend fun collectionsOf(bookId: String): Set<String> = withContext(Dispatchers.IO) {
        db.collections().collectionsOf(bookId).toSet()
    }

    fun collectionBookIds(collectionId: String): Flow<Set<String>> =
        db.collections().observeMembers(collectionId).map { members -> members.map { it.bookId }.toSet() }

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
