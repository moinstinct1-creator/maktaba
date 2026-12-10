package app.maktaba.reader.data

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
