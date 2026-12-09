package com.mediamanager.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.mediamanager.data.db.SettingsEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SettingsDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIfMissing(settings: SettingsEntity)
    @Update suspend fun update(settings: SettingsEntity)
    @Query("SELECT * FROM settings WHERE id = 1") suspend fun get(): SettingsEntity
    @Query("SELECT * FROM settings WHERE id = 1") fun observe(): Flow<SettingsEntity?>
}
