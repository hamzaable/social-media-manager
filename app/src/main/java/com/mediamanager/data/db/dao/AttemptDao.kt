package com.mediamanager.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.mediamanager.data.db.AttemptEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AttemptDao {
    @Insert suspend fun insert(attempt: AttemptEntity): Long
    @Update suspend fun update(attempt: AttemptEntity)

    @Query("SELECT * FROM attempt WHERE id = :id") suspend fun get(id: Long): AttemptEntity?
    @Query("SELECT * FROM attempt WHERE id = :id") fun observe(id: Long): Flow<AttemptEntity?>
    @Query("SELECT * FROM attempt ORDER BY startedAt DESC LIMIT 300") fun observeRecent(): Flow<List<AttemptEntity>>
    @Query("SELECT * FROM attempt WHERE startedAt >= :from AND startedAt < :to ORDER BY startedAt") suspend fun between(from: Long, to: Long): List<AttemptEntity>
    @Query("SELECT * FROM attempt WHERE slotId = :slotId ORDER BY startedAt DESC LIMIT 1") suspend fun forSlot(slotId: Long): AttemptEntity?

    @Query("SELECT id FROM attempt WHERE result IS NOT NULL") suspend fun finishedIds(): List<Long>
    /** Step logs go with them (foreign key cascade). Running attempts are kept. */
    @Query("DELETE FROM attempt WHERE result IS NOT NULL") suspend fun deleteFinished()

    @Query("SELECT * FROM attempt WHERE phase = 'POST_TAPPED' AND result IS NULL") suspend fun unfinishedPostTapped(): List<AttemptEntity>
    @Query("SELECT * FROM attempt WHERE phase = 'STARTED' AND result IS NULL") suspend fun unfinishedStarted(): List<AttemptEntity>

    /** Latest finished real attempts for accounts of one platform, newest first. */
    @Query(
        """SELECT a.* FROM attempt a JOIN account acc ON acc.id = a.accountId
           WHERE acc.platform = :platform AND a.dryRun = 0 AND a.result IS NOT NULL
           ORDER BY a.endedAt DESC LIMIT :limit"""
    )
    suspend fun latestFinishedForPlatform(platform: String, limit: Int): List<AttemptEntity>
}
