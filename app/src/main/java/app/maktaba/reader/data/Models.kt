package app.maktaba.reader.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "books")
data class Book(
    @PrimaryKey val id: String,
    val title: String,
    val author: String,
    val fileName: String,
    val coverFile: String?,
    val addedAt: Long,
    val lastOpenedAt: Long,
    val cfi: String?,
    val fraction: Float,
    val page: Int,
    val totalPages: Int,
    /** The folder he added this book from, and where it sat inside it. Null for a single file. */
    val folderId: String? = null,
    val relativePath: String? = null,
    /** His marks: in «المفضلة», in «لاحقًا», and finished (which fills itself at the last page). */
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
    @ColumnInfo(defaultValue = "0") val later: Boolean = false,
    @ColumnInfo(defaultValue = "0") val finished: Boolean = false,
    /** What the file itself says about the book, for «التفاصيل». Empty when the file says nothing. */
    @ColumnInfo(defaultValue = "''") val description: String = "",
    /** The name of the file he picked, before it was copied in. */
    @ColumnInfo(defaultValue = "''") val originalName: String = "",
    @ColumnInfo(defaultValue = "'EPUB'") val format: String = "EPUB",
    /**
     * Whether the book is in «يُقرأ». It enters when he opens it, and «إزالة من القائمة» takes it
     * out without touching the file or the reading position; opening it again brings it back.
     */
    @ColumnInfo(defaultValue = "1") val inReading: Boolean = true,
    /**
     * The file he brought in, kept beside the book as it was. A DOCX becomes an EPUB to be read,
     * but the original stays untouched in the app's own folder, and deleting the book deletes both.
     */
    val originalFile: String? = null,
    /**
     * Where the book already lives, when it lives in his own folder. A book with this set keeps no
     * copy inside the app: it is opened from where it sits, and nothing of it stays behind. A book
     * without it (one he picked from the file manager) is kept in the app's own folder, because
     * there is nowhere else to keep it.
     */
    @ColumnInfo(defaultValue = "NULL") val sourceUri: String? = null,
)

/** A collection he made: a name and the books he put in it. */
@Entity(tableName = "collections")
data class Collection(
    @PrimaryKey val id: String,
    val name: String,
    val addedAt: Long,
)

/** Which books are in which collection. A book can sit in more than one. */
@Entity(tableName = "collection_books", primaryKeys = ["collectionId", "bookId"])
data class CollectionBook(
    val collectionId: String,
    val bookId: String,
)

/** A folder he added: the tree the system granted us, kept so it can be read again later. */
@Entity(tableName = "folders")
data class Folder(
    @PrimaryKey val id: String,
    val uri: String,
    val name: String,
    val addedAt: Long,
)

@Entity(tableName = "plugins")
data class Plugin(
    @PrimaryKey val id: String,
    val name: String,
    val version: String,
    val description: String,
    val entry: String,
    val capabilities: String,
    val enabled: Boolean,
    val installedAt: Long,
    val dirName: String,
)

/**
 * A note on a passage of a book: the words he marked, what he wrote about them, and where they are.
 * The place is an EPUB CFI range, not a page number, so the note still lands on the same words after
 * the font, the size or the paper colour changes.
 */
@Entity(tableName = "notes", indices = [androidx.room.Index("bookId")])
data class Note(
    @PrimaryKey val id: String,
    val bookId: String,
    val cfi: String,
    /** The chapter it sits in, as the book names it, so the list and the export read like a book. */
    val place: String,
    /** The words he marked, kept as they were, so a note reads on its own in the list. */
    val quote: String,
    /** What he wrote about them. Empty when it is a highlight only. */
    val note: String,
    val colour: Int,
    val createdAt: Long,
)
