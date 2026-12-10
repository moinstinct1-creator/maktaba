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
