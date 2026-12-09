package com.mediamanager.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.mediamanager.data.db.BucketEntity
import kotlinx.coroutines.flow.Flow

data class BucketCounts(val bucketId: Long, val queued: Int, val posted: Int, val failed: Int)

@Dao
interface BucketDao {
    @Insert suspend fun insert(bucket: BucketEntity): Long
    @Update suspend fun update(bucket: BucketEntity)
    @Delete suspend fun delete(bucket: BucketEntity)

    @Query("SELECT * FROM bucket WHERE id = :id") suspend fun get(id: Long): BucketEntity?
    @Query("SELECT * FROM bucket WHERE id = :id") fun observe(id: Long): Flow<BucketEntity?>
    @Query("SELECT * FROM bucket ORDER BY name") fun observeAll(): Flow<List<BucketEntity>>
    @Query("SELECT * FROM bucket ORDER BY name") suspend fun all(): List<BucketEntity>

    @Query(
        """SELECT b.id AS bucketId,
           (SELECT COUNT(*) FROM video v WHERE v.bucketId = b.id AND v.location = 'QUEUED') AS queued,
           (SELECT COUNT(*) FROM video v WHERE v.bucketId = b.id AND v.location = 'POSTED') AS posted,
           (SELECT COUNT(*) FROM video v WHERE v.bucketId = b.id AND v.location = 'FAILED') AS failed
           FROM bucket b"""
    )
    fun observeCounts(): Flow<List<BucketCounts>>
}
