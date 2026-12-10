package app.maktaba.reader.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Book::class, Plugin::class, Folder::class, Collection::class, CollectionBook::class],
    version = 6,
    exportSchema = true,
)
abstract class MaktabaDatabase : RoomDatabase() {
    abstract fun books(): BookDao
    abstract fun plugins(): PluginDao
    abstract fun folders(): FolderDao
    abstract fun collections(): CollectionDao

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

        /**
         * 0.3.12 and before had no marks on a book and no collections. A book gains the three
         * marks (all off, so nothing he already has moves), what its file says about it, and the
         * name of the file he picked; the collections he makes get their two tables.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE books ADD COLUMN later INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE books ADD COLUMN finished INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE books ADD COLUMN description TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE books ADD COLUMN originalName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE books ADD COLUMN format TEXT NOT NULL DEFAULT 'EPUB'")
                // Written exactly as Room writes these tables, so what the migration leaves
                // behind is what Room expects to find when it opens the file.
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS collections (" +
                        "id TEXT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "addedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(id))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS collection_books (" +
                        "collectionId TEXT NOT NULL, " +
                        "bookId TEXT NOT NULL, " +
                        "PRIMARY KEY(collectionId, bookId))",
                )
            }
        }

        /**
         * «يُقرأ» became a list he keeps: a book enters it when he opens it, and «إزالة من القائمة»
         * takes it out without deleting anything. Every book he already has starts in it, which is
         * where it was before.
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN inReading INTEGER NOT NULL DEFAULT 1")
            }
        }

        /**
         * A book can now carry the file it came from. Nothing that exists gains one: a book added
         * before this stays as it was, and only a DOCX brought in from now on keeps its original.
         */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN originalFile TEXT")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN sourceUri TEXT")
            }
        }

        fun get(context: Context): MaktabaDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                MaktabaDatabase::class.java,
                "maktaba.db",
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build().also { instance = it }
        }
    }
}
