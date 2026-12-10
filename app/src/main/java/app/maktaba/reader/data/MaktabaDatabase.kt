package app.maktaba.reader.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Book::class, Plugin::class, Folder::class], version = 2, exportSchema = false)
abstract class MaktabaDatabase : RoomDatabase() {
    abstract fun books(): BookDao
    abstract fun plugins(): PluginDao
    abstract fun folders(): FolderDao

    companion object {
        @Volatile
        private var instance: MaktabaDatabase? = null

        /**
         * 0.3.9 and before had books and plugins only. A book can now say which folder it came
         * from and where it sat inside it, and the folders he added are kept so they can be read
         * again. His existing library is untouched: both new columns are empty for old books.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN folderId TEXT")
                db.execSQL("ALTER TABLE books ADD COLUMN relativePath TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS folders (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "uri TEXT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "addedAt INTEGER NOT NULL)",
                )
            }
        }

        fun get(context: Context): MaktabaDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                MaktabaDatabase::class.java,
                "maktaba.db",
            ).addMigrations(MIGRATION_1_2).build().also { instance = it }
        }
    }
}
