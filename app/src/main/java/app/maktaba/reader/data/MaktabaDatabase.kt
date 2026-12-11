package app.maktaba.reader.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File

@Database(
    entities = [
        Book::class, Plugin::class, Folder::class, Collection::class, CollectionBook::class,
        Note::class,
    ],
    version = 8,
    exportSchema = true,
)
abstract class MaktabaDatabase : RoomDatabase() {
    abstract fun books(): BookDao
    abstract fun plugins(): PluginDao
    abstract fun folders(): FolderDao
    abstract fun collections(): CollectionDao
    abstract fun notes(): NoteDao

    companion object {
        @Volatile
        private var instance: MaktabaDatabase? = null

        private const val NAME = "maktaba.db"

        /**
         * How Room writes the books table, column for column, exactly as the entity declares it.
         * A table that has to be rebuilt is rebuilt with this, so what the migration leaves behind
         * is what Room expects to find when it opens the file.
         */
        private const val BOOKS_CREATE =
            "CREATE TABLE IF NOT EXISTS `books` (" +
                "`id` TEXT NOT NULL, `title` TEXT NOT NULL, `author` TEXT NOT NULL, " +
                "`fileName` TEXT NOT NULL, `coverFile` TEXT, `addedAt` INTEGER NOT NULL, " +
                "`lastOpenedAt` INTEGER NOT NULL, `cfi` TEXT, `fraction` REAL NOT NULL, " +
                "`page` INTEGER NOT NULL, `totalPages` INTEGER NOT NULL, `folderId` TEXT, " +
                "`relativePath` TEXT, `favorite` INTEGER NOT NULL DEFAULT 0, " +
                "`later` INTEGER NOT NULL DEFAULT 0, `finished` INTEGER NOT NULL DEFAULT 0, " +
                "`description` TEXT NOT NULL DEFAULT '', `originalName` TEXT NOT NULL DEFAULT '', " +
                "`format` TEXT NOT NULL DEFAULT 'EPUB', `inReading` INTEGER NOT NULL DEFAULT 1, " +
                "`originalFile` TEXT, `sourceUri` TEXT DEFAULT NULL, " +
                "PRIMARY KEY(`id`))"

        private val BOOKS_COLUMNS = listOf(
            "id", "title", "author", "fileName", "coverFile", "addedAt", "lastOpenedAt", "cfi",
            "fraction", "page", "totalPages", "folderId", "relativePath", "favorite", "later",
            "finished", "description", "originalName", "format", "inReading", "originalFile",
            "sourceUri",
        )

        /**
         * 0.3.9 and before had books and plugins only. A book can now say which folder it came
         * from and where it sat inside it, and the folders he added are kept so they can be read
         * again. His existing library is untouched: both new columns are empty for old books.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumn(RoomDb(db), "books", "folderId", "TEXT")
                addColumn(RoomDb(db), "books", "relativePath", "TEXT")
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
                addColumn(RoomDb(db), "books", "favorite", "INTEGER NOT NULL DEFAULT 0")
                addColumn(RoomDb(db), "books", "later", "INTEGER NOT NULL DEFAULT 0")
                addColumn(RoomDb(db), "books", "finished", "INTEGER NOT NULL DEFAULT 0")
                addColumn(RoomDb(db), "books", "description", "TEXT NOT NULL DEFAULT ''")
                addColumn(RoomDb(db), "books", "originalName", "TEXT NOT NULL DEFAULT ''")
                addColumn(RoomDb(db), "books", "format", "TEXT NOT NULL DEFAULT 'EPUB'")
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
                addColumn(RoomDb(db), "books", "inReading", "INTEGER NOT NULL DEFAULT 1")
            }
        }

        /**
         * A book can now carry the file it came from. Nothing that exists gains one: a book added
         * before this stays as it was, and only a DOCX brought in from now on keeps its original.
         */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumn(RoomDb(db), "books", "originalFile", "TEXT")
            }
        }

        /**
         * A book that already lives in his folder keeps no copy inside the app. The column is
         * added with the default Room writes for it, because Room checks the shape of the table
         * after a migration and refuses the library over a column that does not match.
         */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumn(RoomDb(db), "books", "sourceUri", "TEXT DEFAULT NULL")
            }
        }

        /**
         * A file that was left half-migrated is brought the rest of the way instead of being
         * refused. Nothing is dropped and nothing is rebuilt unless it has to be: a column that is
         * missing is added, and a table whose shape cannot be altered is rebuilt with its rows
         * copied across by name.
         */
        /** «الملاحظات»: a table of its own, beside the books it belongs to. */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `notes` (" +
                        "`id` TEXT NOT NULL, `bookId` TEXT NOT NULL, `cfi` TEXT NOT NULL, " +
                        "`place` TEXT NOT NULL, " +
                        "`quote` TEXT NOT NULL, `note` TEXT NOT NULL, " +
                        "`colour` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_bookId` ON `notes` (`bookId`)")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                repairBooks(RoomDb(db))
            }
        }

        /**
         * One way to read and change a table, whether the file is being repaired inside a migration
         * or by hand before Room opens it.
         */
        private interface Db {
            fun exec(sql: String)
            fun columns(table: String): Map<String, String?>
        }

        private class RoomDb(private val db: SupportSQLiteDatabase) : Db {
            override fun exec(sql: String) = db.execSQL(sql)
            override fun columns(table: String): Map<String, String?> =
                readColumns { db.query("PRAGMA table_info(`$table`)") }
        }

        private class RawDb(private val db: SQLiteDatabase) : Db {
            override fun exec(sql: String) = db.execSQL(sql)
            override fun columns(table: String): Map<String, String?> =
                readColumns { db.rawQuery("PRAGMA table_info(`$table`)", null) }
        }

        /** The columns a table actually has, and what each one falls back to. */
        private fun readColumns(query: () -> Cursor): Map<String, String?> {
            val found = LinkedHashMap<String, String?>()
            runCatching {
                query().use { cursor ->
                    val name = cursor.getColumnIndex("name")
                    val fallback = cursor.getColumnIndex("dflt_value")
                    while (cursor.moveToNext()) {
                        if (name < 0) break
                        found[cursor.getString(name)] =
                            if (fallback >= 0 && !cursor.isNull(fallback)) {
                                cursor.getString(fallback)
                            } else {
                                null
                            }
                    }
                }
            }
            return found
        }

        /** Adds a column only when it is not there already, so a half-run migration can run again. */
        private fun addColumn(db: Db, table: String, column: String, type: String) {
            if (db.columns(table).containsKey(column)) return
            db.exec("ALTER TABLE `$table` ADD COLUMN `$column` $type")
        }

        /**
         * Brings the books table to the shape Room wrote for it. A column added without the
         * fallback Room declares makes Room refuse the whole library, so a table that is off is
         * rebuilt from [BOOKS_CREATE] with every row carried over by column name. Anything a
         * column cannot hold is left at its fallback; nothing he has is thrown away.
         */
        private fun repairBooks(db: Db) {
            val present = db.columns("books")
            if (present.isEmpty()) return
            val missing = BOOKS_COLUMNS.filter { it !in present }
            // Room declares a fallback for this one; a table that has the column without it is
            // the half-migrated file this whole path exists for.
            val sourceUriOff = present.containsKey("sourceUri") &&
                present["sourceUri"]?.trim()?.uppercase() != "NULL"
            if (missing.isEmpty() && !sourceUriOff) return

            val shared = BOOKS_COLUMNS.filter { it in present }
            val list = shared.joinToString(", ") { "`$it`" }
            db.exec(BOOKS_CREATE.replace("`books`", "`books_rebuilt`"))
            if (shared.isNotEmpty()) {
                db.exec("INSERT OR IGNORE INTO `books_rebuilt` ($list) SELECT $list FROM `books`")
            }
            db.exec("DROP TABLE `books`")
            db.exec("ALTER TABLE `books_rebuilt` RENAME TO `books`")
        }

        fun get(context: Context): MaktabaDatabase = instance ?: synchronized(this) {
            instance ?: open(context).also { instance = it }
        }

        private fun builder(context: Context): RoomDatabase.Builder<MaktabaDatabase> =
            Room.databaseBuilder(
                context.applicationContext,
                MaktabaDatabase::class.java,
                NAME,
            ).addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
            )

        /**
         * The library is opened here, once, inside a guard: a file that cannot be migrated must
         * not take the app down with it. His library is opened as it is; if Room refuses it, the
         * file is copied aside, brought to the shape Room expects by hand, and opened again. Only
         * if even that fails does the app come up on an empty library, with his file kept aside.
         */
        private fun open(context: Context): MaktabaDatabase {
            runCatching { builder(context).build().also { it.openHelper.writableDatabase } }
                .getOrNull()?.let { return it }

            runCatching { repairFile(context) }

            runCatching { builder(context).build().also { it.openHelper.writableDatabase } }
                .getOrNull()?.let { return it }

            // Last resort: nothing of his is deleted, the file is kept under a name he can come
            // back to, and the app opens with what it can rather than closing on him.
            runCatching {
                val file = context.getDatabasePath(NAME)
                if (file.exists()) {
                    val aside = File(
                        file.parentFile,
                        "maktaba.db.unreadable-${System.currentTimeMillis()}",
                    )
                    file.copyTo(aside, overwrite = true)
                    context.deleteDatabase(NAME)
                }
            }
            return runCatching { builder(context).build().also { it.openHelper.writableDatabase } }
                .getOrElse {
                    Room.inMemoryDatabaseBuilder(
                        context.applicationContext,
                        MaktabaDatabase::class.java,
                    ).build()
                }
        }

        /**
         * The file itself, opened without Room, repaired, and handed back to Room to open again.
         * The version is set to zero on purpose: Room then writes its own tables and its own stamp
         * over what is there, which is how a file with no stamp of its own becomes usable again.
         */
        private fun repairFile(context: Context) {
            val file = context.getDatabasePath(NAME)
            if (!file.exists()) return
            val aside = File(file.parentFile, "maktaba.db.before-repair-${System.currentTimeMillis()}")
            runCatching { file.copyTo(aside, overwrite = true) }
            val raw = SQLiteDatabase.openDatabase(
                file.path,
                null,
                SQLiteDatabase.OPEN_READWRITE,
            )
            try {
                repairBooks(RawDb(raw))
                raw.execSQL("PRAGMA user_version = 0")
            } finally {
                runCatching { raw.close() }
            }
        }
    }
}
