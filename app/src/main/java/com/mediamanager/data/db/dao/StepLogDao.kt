package com.mediamanager.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.mediamanager.data.db.StepLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StepLogDao {
    @Insert suspend fun insert(step: StepLogEntity): Long
    @Query("SELECT * FROM step_log WHERE attemptId = :attemptId ORDER BY stepIndex") fun observeForAttempt(attemptId: Long): Flow<List<StepLogEntity>>
    @Query("SELECT * FROM step_log WHERE at < :before") suspend fun olderThan(before: Long): List<StepLogEntity>
    @Query("DELETE FROM step_log WHERE at < :before") suspend fun deleteOlderThan(before: Long)
}
