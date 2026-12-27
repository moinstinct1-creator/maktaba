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
import kotlinx.coroutines.CancellationException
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

/**
 * What a repair may do to a book's own file: nothing when it opens or there is no copy to put back,
 * a fresh write when there is no file at all, and a move aside first when there is one that does not
 * open — a file is never written over on a guess, and never deleted to make room.
 */
internal fun repairFor(hasFile: Boolean, readable: Boolean, hasBackup: Boolean): Library.Repair = when {
    !hasBackup -> Library.Repair.NONE
    readable -> Library.Repair.NONE
    hasFile -> Library.Repair.MOVE_ASIDE
    else -> Library.Repair.WRITE
}

/** A refusal the library screen can show as-is: the message is the sentence for the reader. */
class ImportError(message: String) : Exception(message)

/**
 * Whether the once-a-run upkeep (the covers, and giving back the copies an older build kept) has
 * been done: it is heavy on the storage and one of the two deletes files, so it happens once, after
 * the library has answered, never on every coming back to it.
 */
@Volatile
var libraryMaintenanceDone = false

class Library(private val context: Context) {

    private companion object {
        /** The folder the device scan fills, told apart from a folder he picked by its own uri. */
        const val DEVICE_FOLDER_URI = "device:"
        const val DEVICE_FOLDER_NAME = "ملفات الجهاز"

        /** A folder of books is not a disk image: these stop a runaway tree without hurting him. */
        /** Formats the library knows of and cannot open yet: listed, marked, and said plainly. */
        val UNREADABLE = setOf("djvu", "lit")

        /**
         * The formats that only read after being turned into an EPUB. His own file is never
         * written to: the book he gets is built beside it.
         */
        val CONVERTED = setOf("fb2", "cbz", "cbr", "docx", "txt", "mobi", "azw", "azw3", "odt")
        const val MAX_DEPTH = 12
        const val MAX_FILES = 2000
    }

    private val db = MaktabaDatabase.get(context)
    private val booksDir = File(context.filesDir, "books").apply { mkdirs() }
    /**
     * A book that lives in his own folder is opened from a copy that is thrown away when he leaves
     * it. Nothing of it is kept: the folder holds the only copy, and the app holds none.
     */
    private val openDir = File(context.cacheDir, "open").apply { mkdirs() }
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

    /** The file to read: his own, materialised for the reading and then dropped. */
    /** The extension the book came in with, before it was turned into an EPUB. */
    private fun sourceExtension(book: Book): String =
        (book.relativePath ?: book.originalName ?: book.fileName)
            .substringAfterLast('.', "").lowercase()

    /**
     * The Word document the book came in as, for the converter: the copy kept beside the book when it
     * was added, or the file in his own folder brought over for the moment it is needed. Null when
     * the book was an EPUB to begin with — the library has already built that one, and handing the
     * built book back to the Word converter is how a perfectly good document came to be refused.
     */
    fun sourceFile(book: Book): File? {
        val kept = book.originalFile?.let { File(booksDir, it) }
        if (kept != null && kept.isFile && kept.length() > 0L) return kept
        val uri = book.sourceUri ?: return null
        val ext = sourceExtension(book)
        if (ext !in CONVERTED) return null
        val copy = File(context.cacheDir, "source-${book.id}.$ext")
        if (copy.length() > 0L) return copy
        return runCatching {
            context.contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
                copy.outputStream().use { input.copyTo(it) }
            }
            copy.takeIf { it.length() > 0L }
        }.getOrNull()
    }

    /** True when the book still has the document it came in as, so it can be converted again. */
    fun hasSource(book: Book): Boolean =
        book.originalFile?.let { File(booksDir, it).isFile } == true ||
            (book.sourceUri != null && sourceExtension(book) in CONVERTED)

    /** True when the book only reads after it has been turned into an EPUB first. */
    private fun needsConversion(book: Book): Boolean = sourceExtension(book) in CONVERTED

    /** The books whose files are in hand, so a release by id alone can still let the copy go. */
    private val openedBooks = java.util.concurrent.ConcurrentHashMap<String, Book>()

    /**
     * Why a book that has to be converted could not be, by book id. The reader asks for it when the
     * file is missing, so he hears the real reason instead of being told his file is not on the
     * phone when it is.
     */
    private val refusals = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun conversionProblem(bookId: String): String? = refusals[bookId]

    // ---- «الملاحظات»: what he wrote on a book's passages ---------------------

    suspend fun notesFor(bookId: String): List<Note> = withContext(Dispatchers.IO) {
        runCatching { db.notes().forBook(bookId) }.getOrDefault(emptyList())
    }

    /** One note by its id, whatever the list in hand holds. */
    suspend fun noteById(id: String): Note? = withContext(Dispatchers.IO) { db.notes().get(id) }

    suspend fun putNote(note: Note): Unit = withContext(Dispatchers.IO) {
        runCatching { db.notes().put(note) }.let { }
    }

    suspend fun deleteNote(id: String): Unit = withContext(Dispatchers.IO) {
        runCatching { db.notes().delete(id) }.let { }
    }

    /**
     * His notes on a book, written to a file he keeps. This is the one thing that outlives the app:
     * uninstalling wipes its data, so the export is not a convenience, it is the copy that survives.
     * Plain text in Markdown, so any editor on any phone or computer opens it.
     */
    suspend fun exportNotes(book: Book, notes: List<Note>): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val stamp = java.text.SimpleDateFormat("yyyy/MM/dd", java.util.Locale.US)
                .format(java.util.Date())
            val text = buildString {
                append("# ملاحظات: ").append(book.title.ifBlank { "بلا عنوان" }).append('\n')
                if (book.author.isNotBlank()) append(book.author).append('\n')
                append("صُدِّرت في ").append(arabicDate(stamp)).append('\n')
                if (notes.isEmpty()) {
                    append('\n').append("لا ملاحظات على هذا الكتاب.\n")
                }
                notes.forEachIndexed { index, note ->
                    append('\n').append("## ").append(arabicNumber(index + 1))
                    if (note.place.isNotBlank()) append(" — ").append(note.place)
                    append('\n')
                    if (note.quote.isNotBlank()) {
                        note.quote.lineSequence().forEach { line ->
                            append("> ").append(line).append('\n')
                        }
                        append('\n')
                    }
                    if (note.note.isNotBlank()) {
                        append(note.note).append('\n')
                    }
                }
            }
            val name = "ملاحظات " + book.title.trim().ifBlank { "كتاب" }
                .replace(Regex("[/\\\\:*?\"<>|]"), " ").take(60) + ".md"
            writeToDownloads(name, text.toByteArray(Charsets.UTF_8), "text/markdown")
        }
    }

    /** Writes a file he keeps into his own Downloads, and gives back where it went. */
    private fun writeToDownloads(name: String, bytes: ByteArray, mime: String): Uri {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Downloads.MIME_TYPE, mime)
                put(
                    android.provider.MediaStore.Downloads.RELATIVE_PATH,
                    android.os.Environment.DIRECTORY_DOWNLOADS,
                )
                put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("تعذّر إنشاء الملف في التنزيلات")
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: error("تعذّرت الكتابة في التنزيلات")
            values.clear()
            values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        }
        val dir = File(
            context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
                ?: context.filesDir,
            "",
        )
        dir.mkdirs()
        val out = File(dir, name)
        out.writeBytes(bytes)
        return Uri.fromFile(out)
    }

    private fun arabicNumber(value: Int): String {
        val digits = "٠١٢٣٤٥٦٧٨٩"
        return value.toString().map { digits[it - '0'] }.joinToString("")
    }

    private fun arabicDate(text: String): String {
        val digits = "٠١٢٣٤٥٦٧٨٩"
        return text.map { if (it in '0'..'9') digits[it - '0'] else it }.joinToString("")
    }

    /** How many copies of saved-over books are kept: a way back, not an archive. */
    private val KEEP_BACKUPS = 8

    /** The copy kept of a book's own file before the last save wrote over it. */
    private fun backupOf(book: Book): File =
        File(File(context.filesDir, "backups").apply { mkdirs() }, "${book.id}.pdf")

    /** When the copy of this book was kept, or null when there is no copy: the details show it. */
    fun backupTime(book: Book): Long? =
        backupOf(book).takeIf { it.isFile && it.length() > 0L }?.lastModified()

    /** What a repair may do to the file it finds, decided before anything is touched. */
    internal enum class Repair { NONE, WRITE, MOVE_ASIDE }

    /**
     * A book whose own file will not open is put back from the copy kept before its last save — and
     * nothing is ever replaced on a guess:
     *
     * - a file that opens is never touched, whatever the copy says;
     * - a file that is gone is written again, because there is nothing to lose;
     * - a file that is there but is not a PDF is **moved aside** to `.broken`, not deleted, and only
     *   then is the copy put in its place — so both are still on the phone afterwards;
     * - a file that cannot be moved aside is left exactly where it is, and the copy is not used.
     *
     * Runs off the drawing thread: it may copy the whole book. Answers whether it put a copy back.
     */
    suspend fun repairFromBackup(book: Book): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (book.sourceUri != null || !book.format.equals("PDF", true)) return@runCatching false
            val own = File(booksDir, book.fileName)
            val copy = backupOf(book)
            val hasBackup = copy.isFile && copy.length() > 0L
            val there = own.isFile && own.length() > 0L
            val plan = repairFor(hasFile = there, readable = isPdf(own), hasBackup = hasBackup)
            if (plan == Repair.NONE) return@runCatching false
            if (plan == Repair.MOVE_ASIDE) {
                val aside = File(booksDir, "${book.fileName}.broken")
                aside.delete()
                if (!own.renameTo(aside)) return@runCatching false
            }
            val fresh = File(booksDir, "${book.fileName}.restore")
            copy.copyTo(fresh, overwrite = true)
            FileOutputStream(fresh, true).use { it.fd.sync() }
            if (!fresh.renameTo(own)) {
                fresh.delete()
                return@runCatching false
            }
            true
        }.getOrDefault(false)
    }

    /**
     * «رجّع النسخة»: the copy kept before the last save takes the book's file's place again. It is
     * the way back for a book that lives in his own folder, where the save writes into a stream
     * that cannot be swapped for a finished file.
     */
    suspend fun restoreBackup(book: Book): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val copy = backupOf(book)
            if (!copy.isFile || copy.length() == 0L) error("لا نسخة محفوظة لهذا الكتاب.")
            val uri = book.sourceUri
            if (uri != null) {
                context.contentResolver.openOutputStream(Uri.parse(uri), "wt")
                    ?.use { out -> copy.inputStream().use { input -> input.copyTo(out) }; out.flush() }
                    ?: error("تعذّرت الكتابة على الملف.")
                return@runCatching
            }
            val own = File(booksDir, book.fileName)
            val fresh = File(booksDir, "${book.fileName}.restore")
            copy.copyTo(fresh, overwrite = true)
            FileOutputStream(fresh, true).use { it.fd.sync() }
            if (!fresh.renameTo(own)) {
                fresh.delete()
                error("تعذّر إرجاع النسخة.")
            }
        }
    }

    /** Whether the file is a PDF at all: a save that stopped halfway leaves one that is not. */
    private fun isPdf(file: File): Boolean = runCatching {
        if (!file.isFile || file.length() < 5L) return false
        val head = ByteArray(5)
        file.inputStream().use { it.read(head) }
        String(head, Charsets.US_ASCII) == "%PDF-"
    }.getOrDefault(false)

    /**
     * The copies are a way back from one bad save, not an archive: the oldest go first, so a phone
     * that keeps saving never carries a second library of its own in the app's files.
     */
    private fun pruneBackups(keep: Int) {
        runCatching {
            val dir = File(context.filesDir, "backups")
            val all = dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }
                ?: return
            all.drop(keep).forEach { it.delete() }
        }
    }

    fun bookFile(book: Book): File {
        openedBooks[book.id] = book
        val own = File(booksDir, book.fileName)
        val uri = book.sourceUri ?: return own
        // A book from his folder that has to be turned into an EPUB before it can be read. The copy
        // is made when he opens it and dropped when he leaves, so a folder costs him the space once,
        // not twice, and his own file is never written to.
        if (needsConversion(book)) {
            if (own.length() == 0L) {
                refusals.remove(book.id)
                val bytes = runCatching {
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
                }.getOrNull()
                if (bytes == null) {
                    refusals[book.id] = "تعذّر قراءة ملف الكتاب من مكانه، فلم يُفتح."
                    return own
                }
                // The converter's own reason, kept: a refusal is not a failure of the phone but a
                // sentence about the document, and it is the sentence he needs to see.
                val refusal = runCatching { convertInto(bytes, own, sourceExtension(book), book.title) }
                    .getOrElse { app.maktaba.reader.convert.DocxToEpub.reason(it) }
                if (refusal != null) {
                    own.delete()
                    refusals[book.id] = refusal
                }
            }
            return own
        }
        val name = book.fileName.ifBlank { book.relativePath?.substringAfterLast('/') ?: "book" }
        val target = File(openDir, "${book.id}-$name")
        if (target.length() > 0L) return target
        runCatching {
            context.contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }.onFailure { target.delete() }
        return target
    }

    private fun dropOpenCopies(bookId: String) {
        runCatching {
            openDir.listFiles()?.filter { it.name.startsWith("$bookId-") }?.forEach { it.delete() }
        }
    }

    /**
     * Called when he leaves a book: the copy made for reading goes, and the space with it. A book
     * from his folder that had to be converted goes entirely: his own file is still in the folder,
     * untouched, and the EPUB is built again the next time he opens the book.
     */
    fun releaseFile(book: Book) {
        dropOpenCopies(book.id)
        openedBooks.remove(book.id)
        runCatching {
            if (book.sourceUri != null && needsConversion(book)) {
                File(booksDir, book.fileName).delete()
            }
        }
    }

    /**
     * A copy of a book with his marks written into it, added to the library beside the original.
     * The file comes in already written and whole; it only takes its place among the books here.
     */
    suspend fun addExportedPdf(file: File, title: String, pages: Int): Book = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val target = File(booksDir, "$id.pdf")
        if (!file.renameTo(target)) {
            file.copyTo(target, overwrite = true)
            file.delete()
        }
        val book = Book(
            id = id,
            title = title,
            author = "",
            fileName = target.name,
            coverFile = null,
            addedAt = System.currentTimeMillis(),
            lastOpenedAt = 0L,
            cfi = null,
            fraction = 0f,
            page = 0,
            totalPages = pages,
            description = "",
            originalName = target.name,
            format = "PDF",
            sourceUri = null,
        )
        db.books().put(book)
        book
    }

    /**
     * His marks written onto the book's own file. The new file is written whole first, and only
     * then does it take the old one's place; a copy of what was there is kept before anything is
     * touched, so a save that stops halfway leaves the book as it was.
     *
     * Returns the path of the copy kept of the old file.
     */
    suspend fun saveOntoOriginal(book: Book, written: File): Result<String> = withContext(Dispatchers.IO) {
        try {
            val kept = backupOf(book)
            val uri = book.sourceUri
            if (uri != null) {
                // A file in his own folder: the old bytes are read out first, then the new file is
                // written into it in one go. If the writing fails, the old bytes go back.
                val old = context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
                    ?: return@withContext Result.failure(ImportError("تعذّر قراءة الملف الأصلي."))
                kept.writeBytes(old)
                val sink = context.contentResolver.openOutputStream(Uri.parse(uri), "wt")
                    ?: return@withContext Result.failure(ImportError("تعذّر الكتابة على الملف."))
                val done = runCatching {
                    sink.use { out ->
                        written.inputStream().use { input -> input.copyTo(out) }
                        out.flush()
                    }
                }
                if (done.isFailure) {
                    runCatching {
                        context.contentResolver.openOutputStream(Uri.parse(uri), "wt")?.use { out ->
                            out.write(old)
                        }
                    }
                    return@withContext Result.failure(ImportError("تعذّر إتمام الحفظ؛ الملف كما كان."))
                }
                pruneBackups(KEEP_BACKUPS)
                return@withContext Result.success(kept.absolutePath)
            }
            val target = File(booksDir, book.fileName)
            target.copyTo(kept, overwrite = true)
            val fresh = File(booksDir, "${book.fileName}.new")
            written.copyTo(fresh, overwrite = true)
            FileOutputStream(fresh, true).use { it.fd.sync() }
            if (!fresh.renameTo(target)) {
                fresh.delete()
                return@withContext Result.failure(ImportError("تعذّر إتمام الحفظ؛ الملف كما كان."))
            }
            pruneBackups(KEEP_BACKUPS)
            Result.success(kept.absolutePath)
        } catch (error: Throwable) {
            Result.failure(ImportError("تعذّر إتمام الحفظ؛ الملف كما كان."))
        }
    }

    /** For a caller that holds only the id: the book it opened is remembered, so its copy goes too. */
    fun releaseFile(bookId: String) {
        val known = openedBooks.remove(bookId)
        if (known != null) releaseFile(known) else dropOpenCopies(bookId)
    }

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
     * «الاطلاع على ملفات الجهاز»: walks the phone's own files and brings in what the library can
     * read, one after another, in the order the walk met them. A book that is already known is
     * passed over, so running it twice adds nothing twice.
     *
     * The order is his own word «أول بأول»: the first file found sits at the top of the list, and
     * each one after it below, so what he sees is the order the app found them in.
     */
    suspend fun scanDevice(): Result<FolderScan> = withContext(Dispatchers.IO) {
        runCatching {
            val folder = deviceFolder()
            // The phone's own storage first, then any card he put in it: a card is part of the
            // phone's files as much as the built-in storage is.
            val roots = deviceRoots()
            val seen = HashSet<String>()
            val files = ArrayList<File>()
            for (root in roots) {
                val found = DeviceScan.walk(root)
                for (file in found.files) {
                    if (files.size >= DeviceScan.MAX_FILES) break
                    if (seen.add(file.absolutePath)) files.add(file)
                }
                if (files.size >= DeviceScan.MAX_FILES) break
            }
            var added = 0
            var skipped = 0
            var failed = 0
            var stamp = System.currentTimeMillis() + files.size
            for (file in files) {
                val path = file.absolutePath.trimStart('/')
                if (db.books().byPath(folder.id, path) != null) {
                    skipped++
                    continue
                }
                val uri = Uri.fromFile(file)
                val ext = path.substringAfterLast('.', "").lowercase()
                val outcome = when {
                    ext == "epub" || ext == "pdf" -> recordInPlace(uri, folder.id, path, stamp)
                    ext in CONVERTED -> recordConverted(uri, folder.id, path, stamp)
                    else -> importFile(uri, folder.id, path)
                }
                outcome.fold(onSuccess = { added++ }, onFailure = { failed++ })
                stamp--
            }
            FolderScan(folder, added, skipped, failed)
        }
    }

    /** Every place the phone keeps his files: its own storage, and any card he has put in it. */
    private fun deviceRoots(): List<File> {
        val roots = ArrayList<File>()
        roots.add(DeviceScan.root())
        runCatching {
            context.getExternalFilesDirs(null).filterNotNull().forEach { dir ->
                var step: File? = dir
                while (step != null && step.name != "Android") step = step.parentFile
                step?.parentFile?.let { root ->
                    if (roots.none { it.absolutePath == root.absolutePath }) roots.add(root)
                }
            }
        }
        return roots
    }

    /** The folder the scan fills, made the first time he asks for the scan. */
    private suspend fun deviceFolder(): Folder {
        val existing = db.folders().byUri(DEVICE_FOLDER_URI)
        if (existing != null) return existing
        val folder = Folder(
            id = UUID.randomUUID().toString(),
            uri = DEVICE_FOLDER_URI,
            name = DEVICE_FOLDER_NAME,
            addedAt = System.currentTimeMillis(),
        )
        db.folders().put(folder)
        return folder
    }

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

    /**
     * The folder the device walk fills is read by the walk itself, not by the tree reader, so a
     * screen that lists folders to search has to tell it apart from the ones he picked.
     */
    fun isDeviceFolder(folder: Folder): Boolean = folder.uri == DEVICE_FOLDER_URI

    /**
     * «تحويل إلى PDF»: the Word document he has becomes a PDF that sits in the library as a book of
     * its own, laid out again at A4 in the face he reads in. His own file is never touched, and the
     * copy keeps his title, his author and his description.
     */
    suspend fun docxToPdf(
        book: Book,
        look: app.maktaba.reader.convert.PdfLook = app.maktaba.reader.convert.PdfLook(page = "a4"),
        onProgress: (Float) -> Unit = {},
        /** How many pages were written, and whether the document was longer than the writer takes. */
        onPages: (pages: Int, truncated: Boolean) -> Unit = { _, _ -> },
    ): Result<Book> = withContext(Dispatchers.IO) {
        runCatching {
            val source = originalBytes(book) ?: error("تعذّر قراءة ملف المستند من مكانه.")
            val outcome = app.maktaba.reader.convert.DocxToPdf
                .convert(context, source, book.title, look, onProgress)
                .getOrThrow()
            onPages(outcome.pages, outcome.truncated)
            val id = UUID.randomUUID().toString()
            val fileName = "$id.pdf"
            File(booksDir, fileName).writeBytes(outcome.bytes)
            // What the conversion cost on his own phone, so a large document can be measured where
            // it will actually be converted rather than guessed at.
            android.util.Log.i(
                "MaktabaConvert",
                "docx to pdf: ${outcome.millis} ms, peak ${outcome.peakBytes / (1024 * 1024)} MB, " +
                    "${outcome.bytes.size / 1024} KB",
            )
            val copy = Book(
                id = id,
                title = book.title,
                author = book.author,
                fileName = fileName,
                coverFile = null,
                addedAt = System.currentTimeMillis(),
                lastOpenedAt = 0L,
                cfi = null,
                fraction = 0f,
                page = 0,
                totalPages = 0,
                description = book.description,
                originalName = book.originalName.ifBlank { book.title + ".pdf" },
                format = "PDF",
                inReading = false,
            )
            db.books().put(copy)
            copy
        }
    }

    /** The Word file itself, wherever it lives: kept beside the book, or in the folder he added. */
    private fun originalBytes(book: Book): ByteArray? {
        val kept = book.originalFile?.let { File(booksDir, it) }
        if (kept != null && kept.isFile && kept.length() > 0L) return kept.readBytes()
        val uri = book.sourceUri ?: return null
        return runCatching {
            context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
        }.getOrNull()
    }

    /**
     * «البحث عن ملفات»: one pass over the folders he chose and, when he chooses it, the whole phone.
     * It says where it has reached while it runs and stops the moment he asks it to, so a card full
     * of books never leaves the screen sitting on a still picture.
     *
     * Nothing is added twice: a file met twice in one pass is kept once, and a book already in the
     * library is passed over by the place it was found in and by the file it came from.
     */
    data class ScanProgress(
        val phase: Phase,
        /** The folder being read right now, by the name he knows it by. */
        val reading: String,
        val foldersDone: Int,
        val foldersTotal: Int,
        /** Files met so far, while the search is still looking. */
        val filesFound: Int,
        val filesDone: Int,
        val filesTotal: Int,
        val added: Int,
        val skipped: Int,
        val failed: Int,
    ) {
        enum class Phase { Walking, Adding }
    }

    /** What one search did, so the screen can say it in his words instead of a bare number. */
    data class ScanReport(
        val added: Int,
        val skipped: Int,
        val failed: Int,
        val found: Int,
        val folders: Int,
        val stopped: Boolean,
    )

    /** One file the search met, and the folder it was met in. */
    private class Candidate(val uri: Uri, val folderId: String, val path: String)

    /**
     * [stopped] is asked between folders and between files: the moment it answers true the search
     * stops looking, and what it had already found is still added rather than thrown away.
     */
    suspend fun scan(
        folders: List<Folder>,
        device: Boolean,
        hidden: Boolean,
        stopped: () -> Boolean = { false },
        onProgress: (ScanProgress) -> Unit = {},
    ): Result<ScanReport> = withContext(Dispatchers.IO) {
        try {
            Result.success(scanNow(folders, device, hidden, stopped, onProgress))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun scanNow(
        folders: List<Folder>,
        device: Boolean,
        hidden: Boolean,
        stopped: () -> Boolean,
        onProgress: (ScanProgress) -> Unit,
    ): ScanReport {
        val targets = ArrayList<Pair<Folder, Boolean>>()
        for (folder in folders) {
            if (folder.uri == DEVICE_FOLDER_URI) continue
            targets += folder to false
        }
        if (device) targets += deviceFolder() to true

        // ---- what is there, before anything is added -------------------------
        val candidates = ArrayList<Candidate>()
        val seen = HashSet<String>()
        var foldersDone = 0
        var stoppedEarly = false
        for ((folder, isDevice) in targets) {
            if (stopped()) {
                stoppedEarly = true
                break
            }
            val before = candidates.size
            val step: (Int) -> Unit = { found ->
                onProgress(
                    ScanProgress(
                        phase = ScanProgress.Phase.Walking,
                        reading = folder.name,
                        foldersDone = foldersDone,
                        foldersTotal = targets.size,
                        filesFound = before + found,
                        filesDone = 0,
                        filesTotal = 0,
                        added = 0,
                        skipped = 0,
                        failed = 0,
                    ),
                )
            }
            if (isDevice) {
                for (root in deviceRoots()) {
                    if (stopped()) {
                        stoppedEarly = true
                        break
                    }
                    val found = DeviceScan.walk(root, hidden, stopped) { _, files -> step(files) }
                    for (file in found.files) {
                        val uri = Uri.fromFile(file)
                        if (seen.add(uri.toString())) {
                            candidates += Candidate(uri, folder.id, file.absolutePath.trimStart('/'))
                        }
                    }
                    if (found.stopped) {
                        stoppedEarly = true
                        break
                    }
                }
            } else {
                val found = ArrayList<Pair<Uri, String>>()
                runCatching {
                    walkTree(Uri.parse(folder.uri), null, "", found, 0, hidden, stopped, step)
                }
                for ((uri, path) in found) {
                    if (seen.add(uri.toString())) candidates += Candidate(uri, folder.id, path)
                }
            }
            foldersDone++
        }

        // ---- what is not in the library yet ----------------------------------
        val knownUri = HashSet<String>()
        val knownPath = HashSet<String>()
        for (book in db.books().every()) {
            book.sourceUri?.let { knownUri += it }
            val id = book.folderId
            val path = book.relativePath
            if (id != null && path != null) knownPath += "$id\u0000$path"
        }
        var added = 0
        var skipped = 0
        var failed = 0
        var stamp = System.currentTimeMillis() + candidates.size
        for (index in candidates.indices) {
            // A stop while looking keeps what was found; a stop while adding ends it there.
            if (!stoppedEarly && stopped()) {
                stoppedEarly = true
                break
            }
            val candidate = candidates[index]
            val key = "${candidate.folderId}\u0000${candidate.path}"
            if (candidate.uri.toString() in knownUri || key in knownPath) {
                skipped++
            } else {
                record(candidate, stamp).fold(
                    onSuccess = {
                        added++
                        knownUri += candidate.uri.toString()
                        knownPath += key
                    },
                    onFailure = { failed++ },
                )
                stamp--
            }
            onProgress(
                ScanProgress(
                    phase = ScanProgress.Phase.Adding,
                    reading = "",
                    foldersDone = targets.size,
                    foldersTotal = targets.size,
                    filesFound = candidates.size,
                    filesDone = index + 1,
                    filesTotal = candidates.size,
                    added = added,
                    skipped = skipped,
                    failed = failed,
                ),
            )
        }
        return ScanReport(
            added = added,
            skipped = skipped,
            failed = failed,
            found = candidates.size,
            folders = targets.size,
            stopped = stoppedEarly || stopped(),
        )
    }

    /** The one place a file becomes a book, whichever way it was found. */
    private suspend fun record(candidate: Candidate, addedAt: Long): Result<Book> {
        val ext = candidate.path.substringAfterLast('.', "").lowercase()
        return when {
            ext in UNREADABLE -> recordUnsupported(candidate.uri, candidate.folderId, candidate.path)
            ext == "epub" || ext == "pdf" ->
                recordInPlace(candidate.uri, candidate.folderId, candidate.path, addedAt)
            ext in CONVERTED ->
                recordConverted(candidate.uri, candidate.folderId, candidate.path, addedAt)
            else -> importFile(candidate.uri, candidate.folderId, candidate.path)
        }
    }

    /** The same tree the folder screen reads, told how far it has got and when to stop. */
    private fun walkTree(
        treeUri: Uri,
        parentId: String?,
        prefix: String,
        out: MutableList<Pair<Uri, String>>,
        depth: Int,
        hidden: Boolean,
        stopped: () -> Boolean,
        onStep: (found: Int) -> Unit,
    ) {
        if (depth > MAX_DEPTH || out.size >= MAX_FILES || stopped()) return
        val parent = parentId ?: DocumentsContract.getTreeDocumentId(treeUri)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parent)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        runCatching {
            context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext() && out.size < MAX_FILES) {
                    if (stopped()) return
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    if (!hidden && name.startsWith(".")) continue
                    val mime = cursor.getString(2)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walkTree(treeUri, id, "$prefix$name/", out, depth + 1, hidden, stopped, onStep)
                    } else if (readableName(name)) {
                        out += DocumentsContract.buildDocumentUriUsingTree(treeUri, id) to "$prefix$name"
                    }
                }
            }
        }
        onStep(out.size)
    }

    /** Whether the library can do anything with a file of this name, readable or only listed. */
    private fun readableName(name: String): Boolean {
        val lower = name.lowercase()
        val ext = lower.substringAfterLast('.', "")
        return ext in DeviceScan.READABLE || UNREADABLE.any { lower.endsWith(".$it") }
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
            // A book the reader can open as it is stays where it is; only a file that has to be
            // turned into another format is copied in, because there is no way to read it otherwise.
            val ext = path.substringAfterLast('.', "").lowercase()
            val outcome = when {
                ext in UNREADABLE -> recordUnsupported(uri, folder.id, path)
                ext == "epub" || ext == "pdf" -> recordInPlace(uri, folder.id, path)
                ext in CONVERTED -> recordConverted(uri, folder.id, path)
                else -> importFile(uri, folder.id, path)
            }
            outcome.fold(
                onSuccess = { added++ },
                onFailure = { failed++ },
            )
        }
        return FolderScan(folder, added, skipped, failed)
    }

    /**
     * A book that already sits in his folder: the library keeps its name, its place and where it
     * lives, and nothing else. No copy, no cover drawn yet — the cover is the book's own first page
     * or its drawn cover, and both come the first time he opens it.
     */
    private suspend fun recordInPlace(
        uri: Uri,
        folderId: String,
        path: String,
        addedAt: Long = System.currentTimeMillis(),
    ): Result<Book> =
        withContext(Dispatchers.IO) {
            val name = path.substringAfterLast('/')
            val ext = name.substringAfterLast('.', "").lowercase()
            val book = Book(
                id = UUID.randomUUID().toString(),
                title = name.substringBeforeLast('.').ifBlank { "بلا عنوان" },
                author = "",
                fileName = "",
                coverFile = null,
                addedAt = addedAt,
                lastOpenedAt = 0L,
                cfi = null,
                fraction = 0f,
                page = 0,
                totalPages = 0,
                folderId = folderId,
                relativePath = path,
                originalName = name,
                format = if (ext == "pdf") "PDF" else "EPUB",
                sourceUri = uri.toString(),
            )
            db.books().put(book)
            Result.success(book)
        }

    /**
     * A file the library cannot open yet. It is listed with its own name and marked, so it is where
     * he left it and the app can say plainly why it will not open, instead of the file disappearing
     * from a folder he knows is full of books.
     */
    /**
     * A book from his folder that has to be turned into an EPUB before it can be read. Nothing is
     * built yet: the copy is made the moment he opens the book and dropped the moment he leaves, so
     * a folder of Word documents costs him nothing until he actually reads one of them.
     */
    private suspend fun recordConverted(
        uri: Uri,
        folderId: String,
        path: String,
        addedAt: Long = System.currentTimeMillis(),
    ): Result<Book> =
        withContext(Dispatchers.IO) {
            val name = path.substringAfterLast('/')
            val ext = name.substringAfterLast('.', "").lowercase()
            val id = UUID.randomUUID().toString()
            val book = Book(
                id = id,
                title = name.substringBeforeLast('.').ifBlank { "بلا عنوان" },
                author = "",
                fileName = "$id.epub",
                coverFile = null,
                addedAt = addedAt,
                lastOpenedAt = 0L,
                cfi = null,
                fraction = 0f,
                page = 0,
                totalPages = 0,
                folderId = folderId,
                relativePath = path,
                originalName = name,
                format = ext.uppercase(),
                sourceUri = uri.toString(),
            )
            db.books().put(book)
            Result.success(book)
        }

    private suspend fun recordUnsupported(uri: Uri, folderId: String, path: String): Result<Book> =
        withContext(Dispatchers.IO) {
            val name = path.substringAfterLast('/')
            val book = Book(
                id = UUID.randomUUID().toString(),
                title = name.substringBeforeLast('.').ifBlank { "بلا عنوان" },
                author = "",
                fileName = "",
                coverFile = null,
                addedAt = System.currentTimeMillis(),
                lastOpenedAt = 0L,
                cfi = null,
                fraction = 0f,
                page = 0,
                totalPages = 0,
                folderId = folderId,
                relativePath = path,
                originalName = name,
                format = "UNSUPPORTED",
                sourceUri = uri.toString(),
            )
            db.books().put(book)
            Result.success(book)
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
                    name.endsWith(".pdf", true) || name.endsWith(".docx", true) ||
                    name.endsWith(".txt", true) || name.endsWith(".mobi", true) ||
                    name.endsWith(".azw", true) || name.endsWith(".azw3", true) ||
                    // Formats the library cannot open yet. They are listed rather than dropped, so
                    // a book he can see in his folder does not simply vanish from the app.
                    UNREADABLE.any { name.endsWith(".$it", true) }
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
            val shown = displayName(uri)
            val ext = extensionOf(shown, uri, file)
            // A book that came from his folder needs no copy of its own: the original is right
            // there, and a copy would be the same bytes twice on his phone.
            val inFolder = folderId != null && relativePath != null
            val bareName = shown.substringBeforeLast('.').ifBlank { "بلا عنوان" }
            // The file he picked, kept beside the book when the book had to be turned into
            // something else to be read.
            var keptOriginal: String? = null
            // What the file was, kept for «التفاصيل»; the file itself is an EPUB by the time it is
            // read, whichever of these it came in as.
            var formatLabel = "EPUB"
            if (ext in CONVERTED) {
                val source = file.readBytes()
                val refusal = convertInto(source, file, ext, bareName)
                if (refusal != null) {
                    file.delete()
                    return@withContext Result.failure(ImportError(refusal))
                }
                formatLabel = ext.uppercase()
                // His document is kept exactly as it came, so nothing is lost even if the shape the
                // converter built leaves something out. It sits beside the EPUB, same folder.
                if (!inFolder) {
                    val kept = File(booksDir, "$id.$ext")
                    runCatching { kept.writeBytes(source) }
                        .onSuccess { keptOriginal = kept.name }
                        .onFailure { kept.delete() }
                }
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
                format = formatLabel,
                sourceUri = if (inFolder) uri.toString() else null,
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
    /**
     * One file in, an EPUB at [dest] out, for every format the library reads by converting. Returns
     * the reason, in his words, when the file cannot be read, and null when it was.
     */
    private fun convertInto(bytes: ByteArray, dest: File, ext: String, title: String): String? {
        val converted: ByteArray? = when (ext) {
            "fb2" -> if (app.maktaba.reader.convert.Fb2ToEpub.isFb2(bytes)) {
                app.maktaba.reader.convert.Fb2ToEpub.convert(bytes)
            } else {
                null
            }
            "cbz" -> app.maktaba.reader.convert.CbzToEpub.convert(bytes)
            "odt" -> app.maktaba.reader.convert.OdtToEpub.convert(bytes, title).getOrNull()
            "cbr" -> app.maktaba.reader.convert.CbrToEpub.convert(bytes)
            "docx" -> app.maktaba.reader.convert.DocxToEpub.toEpubBytes(bytes, title)
                .getOrElse { return app.maktaba.reader.convert.DocxToEpub.reason(it) }
            "txt" -> app.maktaba.reader.convert.TxtToEpub.convert(bytes, title)
            "mobi", "azw", "azw3" ->
                when (val outcome = app.maktaba.reader.convert.MobiToEpub.convert(bytes, title)) {
                    is app.maktaba.reader.convert.MobiToEpub.Result.Book -> outcome.epub
                    is app.maktaba.reader.convert.MobiToEpub.Result.Refused -> return outcome.reason
                }
            else -> return "صيغة هذا الملف غير معروفة، فلم يُضَف."
        }
        if (converted == null) {
            return when (ext) {
                "fb2" -> "ملف FB2 تالف أو غير مكتمل، فلم يُضَف."
                "cbz" -> "ملف CBZ لا يحوي صفحات صورة، فلم يُضَف."
                "odt" -> "مستند ODT تالف أو بلا نصّ، فلم يُضَف."
                "cbr" -> "ملف CBR تالف أو مقفل، فلم يُضَف."
                "txt" -> "ملف نصّي فارغ، فلم يُضَف."
                else -> "ملف هذا الكتاب تالف أو غير مكتمل، فلم يُضَف."
            }
        }
        dest.writeBytes(converted)
        return null
    }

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
            val cover = pdfCover(file, target).also { releaseFile(book) } ?: continue
            db.books().put(book.copy(coverFile = cover.absolutePath))
        }
    }

    /**
     * The copies an older build made of books that already live in his folder. Each one is found
     * again in its folder by its path, and only when it is still there and readable is the private
     * copy deleted and the book pointed at its own file. A book whose file has gone keeps its copy.
     * Returns the bytes freed, so the app can say what it did.
     */
    /** A book opened this recently is never treated as dead weight (see [freeRedundantCopies]). */
    private val JUST_READ_MS = 15 * 60 * 1000L

    suspend fun freeRedundantCopies(): Long = withContext(Dispatchers.IO) {
        var freed = 0L
        // Two kinds of dead weight in one pass: the copy an older build made of a book that lives in
        // his folder, and the EPUB an older build built from a Word, FB2 or comic file and then kept
        // for good. A converted book is built again from his own file when he next opens it.
        val books = db.books().every().filter { it.folderId != null && it.relativePath != null }
        if (books.isEmpty()) return@withContext 0L
        val byFolder = HashMap<String, Map<String, Uri>>()
        for (book in books) {
            val folderId = book.folderId ?: continue
            val path = book.relativePath ?: continue
            val folder = db.folders().byId(folderId) ?: continue
            val index = byFolder.getOrPut(folderId) {
                val found = ArrayList<Pair<Uri, String>>()
                runCatching { walk(Uri.parse(folder.uri), null, "", found, 0) }
                found.associate { (uri, at) -> at to uri }
            }
            val uri = index[path] ?: continue
            // Opened in the last few minutes: it is the book he is reading, and nothing of it is
            // touched on the strength of one look at the folder.
            if (book.lastOpenedAt > 0L && System.currentTimeMillis() - book.lastOpenedAt < JUST_READ_MS) continue
            // Whole, not merely openable: the file's own size, then its first byte and its last
            // one, so a folder whose file is half there — or a permission that answers and then
            // fails — never counts as holding the book. A copy is only given up to a file proved
            // to be its source, and only two bytes are read to prove it.
            val readable = runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    val size = pfd.statSize
                    if (size <= 1L) {
                        false
                    } else {
                        java.io.FileInputStream(pfd.fileDescriptor).use { input ->
                            val first = input.read()
                            val last = if (runCatching { input.channel.position(size - 1) }.isSuccess) input.read() else -1
                            first >= 0 && last >= 0
                        }
                    }
                } ?: false
            }.getOrDefault(false)
            if (!readable) continue
            if (book.fileName.isNotBlank()) {
                val privateCopy = File(booksDir, book.fileName)
                val size = privateCopy.length()
                if (privateCopy.delete()) freed += size
            }
            book.originalFile?.let { kept ->
                File(booksDir, kept).let { if (it.delete()) freed += it.length() }
            }
            val converted = sourceExtension(book) in CONVERTED
            db.books().put(
                book.copy(
                    sourceUri = uri.toString(),
                    originalFile = null,
                    format = if (converted) sourceExtension(book).uppercase() else book.format,
                ),
            )
        }
        freed
    }

    /**
     * What the app is holding, split by what it is and by whether it can be let go.
     *
     * The books he brought in from outside live here: nothing else holds them, so they are counted
     * apart and left alone. The books that live in his own folder cost him nothing but a copy made
     * for reading or an EPUB built from his file, and both are built again the next time he opens
     * the book. Files that belong to no book are what a deleted book or an interrupted build left
     * behind.
     */
    data class StorageReport(
        val copiesBytes: Long,
        val copiesCount: Int,
        val convertedBytes: Long,
        val convertedCount: Int,
        val orphanBytes: Long,
        val orphanCount: Int,
        val keptBytes: Long,
        val keptCount: Int,
        val coversBytes: Long,
        val otherBytes: Long,
        val totalBytes: Long,
    ) {
        val clearableBytes: Long get() = copiesBytes + convertedBytes + orphanBytes
        val clearableCount: Int get() = copiesCount + convertedCount + orphanCount
    }

    private class StorageScan(val report: StorageReport, val delete: List<File>)

    private fun dirBytes(dir: File, depth: Int = 0): Long {
        if (depth > 6) return 0L
        return dir.listFiles()?.sumOf { file ->
            if (file.isDirectory) dirBytes(file, depth + 1) else file.length()
        } ?: 0L
    }

    private fun folderFileReadable(uri: String?): Boolean {
        if (uri == null) return false
        return runCatching {
            context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.read() } != null
        }.getOrDefault(false)
    }

    private suspend fun scanStorage(): StorageScan {
        val books = db.books().every()
        val byName = HashMap<String, Book>()
        val originals = HashSet<String>()
        val rebuilt = HashMap<String, Book>()
        for (book in books) {
            if (book.fileName.isNotBlank()) byName[book.fileName] = book
            book.originalFile?.let { originals += it }
            // The EPUB built from a file that lives in his folder: his own file is the source, so
            // the built one is made again whenever he opens the book.
            if (book.sourceUri != null && needsConversion(book)) rebuilt["${book.id}.epub"] = book
        }

        var copiesB = 0L; var copiesN = 0
        var rebuiltB = 0L; var rebuiltN = 0
        var orphanB = 0L; var orphanN = 0
        var keptB = 0L; var keptN = 0
        val delete = ArrayList<File>()

        // A copy made for reading is dropped when he leaves the book; one still here is dead weight,
        // unless the book is open right now.
        openDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val id = file.name.substringBefore('-')
            if (openedBooks.containsKey(id)) return@forEach
            copiesB += file.length(); copiesN++; delete += file
        }

        booksDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val size = file.length()
            val asRebuilt = rebuilt[file.name]
            val asBook = byName[file.name]
            when {
                asRebuilt != null && asRebuilt.fileName != file.name -> {
                    rebuiltB += size; rebuiltN++; delete += file
                }
                asBook != null && asBook.sourceUri != null && folderFileReadable(asBook.sourceUri) -> {
                    copiesB += size; copiesN++; delete += file
                }
                asBook != null -> { keptB += size; keptN++ }
                file.name in originals -> { keptB += size; keptN++ }
                else -> { orphanB += size; orphanN++; delete += file }
            }
        }

        val covers = dirBytes(coversDir)
        val total = dirBytes(context.filesDir) + dirBytes(context.cacheDir)
        val report = StorageReport(
            copiesBytes = copiesB, copiesCount = copiesN,
            convertedBytes = rebuiltB, convertedCount = rebuiltN,
            orphanBytes = orphanB, orphanCount = orphanN,
            keptBytes = keptB, keptCount = keptN,
            coversBytes = covers,
            otherBytes = (total - copiesB - rebuiltB - orphanB - keptB - covers).coerceAtLeast(0L),
            totalBytes = total,
        )
        return StorageScan(report, delete)
    }

    /** What the app holds, measured now. */
    suspend fun storageReport(): StorageReport = withContext(Dispatchers.IO) { scanStorage().report }

    /**
     * Clears what can be cleared and nothing else: the copies made for reading, the EPUBs built from
     * files that live in his folder, and files that belong to no book. A book the app alone holds
     * stays where it is, because clearing it would clear the book.
     */
    suspend fun clearStorage(): Long = withContext(Dispatchers.IO) {
        val scan = scanStorage()
        var freed = 0L
        for (file in scan.delete) {
            val size = file.length()
            if (runCatching { file.delete() }.getOrDefault(false)) freed += size
        }
        freed
    }

    suspend fun delete(book: Book) = withContext(Dispatchers.IO) {
        // A book kept in his folder is never deleted from there: only what the app itself holds.
        if (book.sourceUri == null) File(booksDir, book.fileName).delete() else releaseFile(book)
        // The file he brought in goes with the book, so nothing is left behind unseen.
        book.originalFile?.let { File(booksDir, it).delete() }
        book.coverFile?.let { File(it).delete() }
        // The copy kept before the last save goes with the book it was kept for.
        backupOf(book).delete()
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
        val parsed = bookFile(book)
        val meta = runCatching { EpubParser.parse(parsed) }.getOrNull().also { releaseFile(book) }
            ?: return@withContext book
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

    /**
     * What a file is, for one whose own name does not say. The name carries it best; failing that,
     * the type the provider reports; failing that, the file's own first bytes, because a DOCX is a
     * zip with a Word document inside it and nothing else a library opens is.
     */
    private fun extensionOf(shown: String, uri: Uri, file: File): String {
        val named = shown.substringAfterLast('.', "").lowercase()
        if (named.isNotEmpty() && named != shown.lowercase()) return named
        val fromType = mimeExtension(runCatching { context.contentResolver.getType(uri) }.getOrNull())
        if (fromType != null) return fromType
        return sniffExtension(file) ?: ""
    }

    /** The extension a reported type names, where it names one that is not merely "a zip". */
    private fun mimeExtension(mime: String?): String? =
        when (mime?.lowercase()?.substringBefore(';')?.trim()) {
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
            "application/msword", "application/vnd.ms-word" -> "doc"
            "application/epub+zip" -> "epub"
            "application/pdf" -> "pdf"
            "text/plain" -> "txt"
            "application/x-fictionbook+xml", "application/x-fictionbook" -> "fb2"
            "application/vnd.comicbook+zip", "application/x-cbz" -> "cbz"
            "application/vnd.comicbook-rar", "application/x-cbr" -> "cbr"
            "application/x-mobipocket-ebook" -> "mobi"
            "application/vnd.amazon.ebook" -> "azw3"
            // A zip is not a format: the file inside decides, so the sniff below is asked.
            "application/zip", "application/x-zip-compressed" -> null
            else -> null
        }

    /** What the file itself is, when neither its name nor its type says. */
    private fun sniffExtension(file: File): String? = runCatching {
        java.util.zip.ZipFile(file).use { zip ->
            when {
                zip.getEntry("word/document.xml") != null -> "docx"
                zip.getEntry("mimetype") != null -> {
                    val type = zip.getInputStream(zip.getEntry("mimetype"))
                        .use { it.readBytes().toString(Charsets.UTF_8) }
                    if (type.contains("epub")) "epub" else null
                }
                else -> null
            }
        }
    }.getOrNull()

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
