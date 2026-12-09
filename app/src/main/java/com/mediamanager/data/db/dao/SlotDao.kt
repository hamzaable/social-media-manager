package com.mediamanager.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.mediamanager.data.db.SlotEntity
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

@Dao
interface SlotDao {
    @Insert suspend fun insert(slot: SlotEntity): Long
    @Insert suspend fun insertAll(slots: List<SlotEntity>)
    @Update suspend fun update(slot: SlotEntity)

    @Query("SELECT * FROM slot WHERE id = :id") suspend fun get(id: Long): SlotEntity?

    @Query("SELECT * FROM slot WHERE status = 'PLANNED' AND plannedAt >= :now ORDER BY plannedAt LIMIT 1")
    suspend fun nextPlanned(now: Long): SlotEntity?

    @Query("SELECT * FROM slot WHERE status = 'PLANNED' AND plannedAt < :now")
    suspend fun overduePlanned(now: Long): List<SlotEntity>

    @Query("SELECT * FROM slot WHERE date = :date ORDER BY plannedAt") suspend fun forDate(date: LocalDate): List<SlotEntity>
    @Query("SELECT * FROM slot WHERE date = :date ORDER BY plannedAt") fun observeForDate(date: LocalDate): Flow<List<SlotEntity>>
    @Query("SELECT * FROM slot WHERE status = 'RUNNING'") suspend fun running(): List<SlotEntity>

    @Query("DELETE FROM slot WHERE accountId = :accountId AND status = 'PLANNED' AND plannedAt >= :now")
    suspend fun deleteFuturePlanned(accountId: Long, now: Long)
}
