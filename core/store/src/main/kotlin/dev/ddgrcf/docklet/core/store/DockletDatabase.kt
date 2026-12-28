package dev.ddgrcf.docklet.core.store

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase

@Database(
    entities = [SessionEntity::class, MessageEntity::class, HistoryEntity::class, CacheEntryEntity::class],
    version = 10,
    exportSchema = false,
)
abstract class DockletDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao
    abstract fun historyDao(): HistoryDao
    abstract fun cacheDao(): CacheDao

    companion object {
        fun create(context: Context): DockletDatabase =
            Room.databaseBuilder(context.applicationContext, DockletDatabase::class.java, "docklet.db")
                .build()
    }
}
