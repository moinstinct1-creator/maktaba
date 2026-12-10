package app.maktaba.reader.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [Book::class, Plugin::class], version = 1, exportSchema = false)
abstract class MaktabaDatabase : RoomDatabase() {
    abstract fun books(): BookDao
    abstract fun plugins(): PluginDao

    companion object {
        @Volatile
        private var instance: MaktabaDatabase? = null

        fun get(context: Context): MaktabaDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                MaktabaDatabase::class.java,
                "maktaba.db",
            ).build().also { instance = it }
        }
    }
}
