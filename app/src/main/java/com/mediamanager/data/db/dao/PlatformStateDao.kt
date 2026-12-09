package com.mediamanager.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.mediamanager.data.db.Platform
import com.mediamanager.data.db.PlatformStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlatformStateDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIfMissing(state: PlatformStateEntity)
    @Update suspend fun update(state: PlatformStateEntity)
    @Query("SELECT * FROM platform_state WHERE platform = :platform") suspend fun get(platform: Platform): PlatformStateEntity?
    @Query("SELECT * FROM platform_state") suspend fun all(): List<PlatformStateEntity>
    @Query("SELECT * FROM platform_state") fun observeAll(): Flow<List<PlatformStateEntity>>

    @Query("UPDATE platform_state SET pausedUntil = NULL, pauseReason = NULL WHERE pausedUntil IS NOT NULL AND pausedUntil <= :now")
    suspend fun clearExpiredPauses(now: Long)
}
