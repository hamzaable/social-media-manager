package com.mediamanager.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.mediamanager.data.db.dao.AccountDao
import com.mediamanager.data.db.dao.AttemptDao
import com.mediamanager.data.db.dao.BucketDao
import com.mediamanager.data.db.dao.PlatformStateDao
import com.mediamanager.data.db.dao.ResultDao
import com.mediamanager.data.db.dao.SettingsDao
import com.mediamanager.data.db.dao.SlotDao
import com.mediamanager.data.db.dao.StepLogDao
import com.mediamanager.data.db.dao.VideoDao

@Database(
    entities = [
        BucketEntity::class, VideoEntity::class, AccountEntity::class, AccountVideoResultEntity::class,
        SlotEntity::class, AttemptEntity::class, StepLogEntity::class, PlatformStateEntity::class,
        SettingsEntity::class,
    ],
    version = 5,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
    ],
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bucketDao(): BucketDao
    abstract fun videoDao(): VideoDao
    abstract fun accountDao(): AccountDao
    abstract fun resultDao(): ResultDao
    abstract fun slotDao(): SlotDao
    abstract fun attemptDao(): AttemptDao
    abstract fun stepLogDao(): StepLogDao
    abstract fun platformStateDao(): PlatformStateDao
    abstract fun settingsDao(): SettingsDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "media-manager.db").build()
    }

    /** Inserts the default settings row and one row per platform if missing. Kotlin defaults are not SQL defaults. */
    suspend fun ensureSeeded() {
        settingsDao().insertIfMissing(SettingsEntity())
        Platform.entries.forEach { platformStateDao().insertIfMissing(PlatformStateEntity(platform = it)) }
    }
}
