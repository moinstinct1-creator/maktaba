package app.maktaba.reader.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY lastOpenedAt DESC, addedAt DESC")
    fun observeAll(): Flow<List<Book>>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun byId(id: String): Book?

    /** Every book, for work that has to look at all of them once, such as filling a missing cover. */
    @Query("SELECT * FROM books")
    suspend fun every(): List<Book>

    @Query("SELECT * FROM books WHERE lastOpenedAt > 0 ORDER BY lastOpenedAt DESC LIMIT 1")
    fun observeContinue(): Flow<Book?>

    /** The books he has opened, the last one first. An imported book is not one of them until he
     *  opens it: importing is not reading. */
    @Query("SELECT * FROM books WHERE lastOpenedAt > 0 AND inReading = 1 ORDER BY lastOpenedAt DESC")
    fun observeStarted(): Flow<List<Book>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(book: Book)

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun delete(id: String)

    @Query(
        "UPDATE books SET cfi = :cfi, fraction = :fraction, page = :page, " +
            "totalPages = :total, lastOpenedAt = :at WHERE id = :id"
    )
    suspend fun saveProgress(id: String, cfi: String?, fraction: Float, page: Int, total: Int, at: Long)

    /** Opening a book puts it back in «يُقرأ», even if he had removed it from the list before. */
    @Query("UPDATE books SET lastOpenedAt = :at, inReading = 1 WHERE id = :id")
    suspend fun touch(id: String, at: Long)

    /** Out of «يُقرأ» only: the file, the marks and the reading position all stay as they are. */
    @Query("UPDATE books SET inReading = 0 WHERE id = :id")
    suspend fun leaveReadingList(id: String)

    /** The same, for a selection he made: only the ids he picked are touched. */
    @Query("UPDATE books SET inReading = 0 WHERE id IN (:ids)")
    suspend fun leaveReadingList(ids: List<String>)

    /** Puts a selection back where it was, for «تراجع». */
    @Query("UPDATE books SET inReading = 1 WHERE id IN (:ids)")
    suspend fun restoreReadingList(ids: List<String>)

    @Query("SELECT * FROM books WHERE folderId = :folderId AND relativePath = :path LIMIT 1")
    suspend fun byPath(folderId: String, path: String): Book?

    @Query("SELECT * FROM books WHERE favorite = 1 ORDER BY title")
    fun observeFavorites(): Flow<List<Book>>

    @Query("SELECT * FROM books WHERE later = 1 ORDER BY lastOpenedAt DESC, addedAt DESC")
    fun observeLater(): Flow<List<Book>>

    @Query("SELECT * FROM books WHERE finished = 1 ORDER BY lastOpenedAt DESC, addedAt DESC")
    fun observeFinished(): Flow<List<Book>>

    @Query("UPDATE books SET favorite = :on WHERE id = :id")
    suspend fun setFavorite(id: String, on: Boolean)

    @Query("UPDATE books SET later = :on WHERE id = :id")
    suspend fun setLater(id: String, on: Boolean)

    @Query("UPDATE books SET finished = :on WHERE id = :id")
    suspend fun setFinished(id: String, on: Boolean)

    @Query("UPDATE books SET description = :text WHERE id = :id")
    suspend fun setDescription(id: String, text: String)

    @Query("UPDATE books SET originalName = :name WHERE id = :id")
    suspend fun setOriginalName(id: String, name: String)
}

/** One collection and how many books are in it, for the list of collections. */
data class CollectionCount(
    val collectionId: String,
    val books: Int,
)

@Dao
interface CollectionDao {
    @Query("SELECT * FROM collections ORDER BY name")
    fun observeAll(): Flow<List<Collection>>

    @Query("SELECT collectionId, COUNT(*) AS books FROM collection_books GROUP BY collectionId")
    fun observeCounts(): Flow<List<CollectionCount>>

    @Query("SELECT * FROM collection_books WHERE collectionId = :collectionId")
    fun observeMembers(collectionId: String): Flow<List<CollectionBook>>

    @Query("SELECT collectionId FROM collection_books WHERE bookId = :bookId")
    suspend fun collectionsOf(bookId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(collection: Collection)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMember(member: CollectionBook)

    @Query("DELETE FROM collection_books WHERE collectionId = :collectionId AND bookId = :bookId")
    suspend fun removeMember(collectionId: String, bookId: String)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders ORDER BY name")
    fun observeAll(): Flow<List<Folder>>

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun byId(id: String): Folder?

    @Query("SELECT * FROM folders WHERE uri = :uri")
    suspend fun byUri(uri: String): Folder?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(folder: Folder)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface PluginDao {
    @Query("SELECT * FROM plugins ORDER BY name")
    fun observeAll(): Flow<List<Plugin>>

    @Query("SELECT * FROM plugins WHERE enabled = 1 ORDER BY name")
    suspend fun enabled(): List<Plugin>

    @Query("SELECT * FROM plugins WHERE id = :id")
    suspend fun byId(id: String): Plugin?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(plugin: Plugin)

    @Query("UPDATE plugins SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM plugins WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE bookId = :bookId ORDER BY createdAt")
    suspend fun forBook(bookId: String): List<Note>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun get(id: String): Note?

    @Query("SELECT * FROM notes ORDER BY createdAt")
    suspend fun all(): List<Note>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(note: Note)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM notes WHERE bookId = :bookId")
    suspend fun clear(bookId: String)
}
