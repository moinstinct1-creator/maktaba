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

    @Query("SELECT * FROM books WHERE lastOpenedAt > 0 ORDER BY lastOpenedAt DESC LIMIT 1")
    fun observeContinue(): Flow<Book?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(book: Book)

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun delete(id: String)

    @Query(
        "UPDATE books SET cfi = :cfi, fraction = :fraction, page = :page, " +
            "totalPages = :total, lastOpenedAt = :at WHERE id = :id"
    )
    suspend fun saveProgress(id: String, cfi: String?, fraction: Float, page: Int, total: Int, at: Long)

    @Query("UPDATE books SET lastOpenedAt = :at WHERE id = :id")
    suspend fun touch(id: String, at: Long)

    @Query("SELECT * FROM books WHERE folderId = :folderId AND relativePath = :path LIMIT 1")
    suspend fun byPath(folderId: String, path: String): Book?
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders ORDER BY name")
    fun observeAll(): Flow<List<Folder>>

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun byId(id: String): Folder?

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
