package com.mediamanager.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.mediamanager.data.db.VideoEntity
import com.mediamanager.data.db.VideoLocation
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoDao {
    @Insert suspend fun insert(video: VideoEntity): Long
    @Update suspend fun update(video: VideoEntity)
    @Update suspend fun updateAll(videos: List<VideoEntity>)
    @Delete suspend fun delete(video: VideoEntity)

    @Query("SELECT * FROM video WHERE id = :id") suspend fun get(id: Long): VideoEntity?
    @Query("SELECT * FROM video WHERE id = :id") fun observe(id: Long): Flow<VideoEntity?>
    @Query("SELECT * FROM video") suspend fun all(): List<VideoEntity>

    @Query("SELECT * FROM video WHERE bucketId = :bucketId AND location = :location ORDER BY sortOrder, addedAt, id")
    fun observeByLocation(bucketId: Long, location: VideoLocation): Flow<List<VideoEntity>>

    @Query("SELECT COALESCE(MAX(sortOrder), 0) FROM video WHERE bucketId = :bucketId") suspend fun maxSortOrder(bucketId: Long): Int
    @Query("SELECT COALESCE(MIN(sortOrder), 0) FROM video WHERE bucketId = :bucketId AND location = 'QUEUED'") suspend fun minQueuedSortOrder(bucketId: Long): Int
    @Query("SELECT * FROM video WHERE bucketId = :bucketId") suspend fun inBucket(bucketId: Long): List<VideoEntity>
    @Query("DELETE FROM video WHERE bucketId = :bucketId") suspend fun deleteInBucket(bucketId: Long)

    @Query("SELECT COUNT(*) FROM video WHERE bucketId = :bucketId AND contentHash = :hash")
    suspend fun countWithHash(bucketId: Long, hash: String): Int

    /** Oldest queued video in the bucket that this account has no result for yet. */
    @Query(
        """SELECT * FROM video v WHERE v.bucketId = :bucketId AND v.location = 'QUEUED'
           AND NOT EXISTS (SELECT 1 FROM account_video_result r WHERE r.accountId = :accountId AND r.videoId = v.id)
           ORDER BY v.sortOrder, v.addedAt, v.id LIMIT 1"""
    )
    suspend fun nextForAccount(accountId: Long, bucketId: Long): VideoEntity?

    /** The next [limit] videos this account would post, in posting order. */
    @Query(
        """SELECT * FROM video v WHERE v.bucketId = :bucketId AND v.location = 'QUEUED'
           AND NOT EXISTS (SELECT 1 FROM account_video_result r WHERE r.accountId = :accountId AND r.videoId = v.id)
           ORDER BY v.sortOrder, v.addedAt, v.id LIMIT :limit"""
    )
    suspend fun upcomingForAccount(accountId: Long, bucketId: Long, limit: Int): List<VideoEntity>

    @Query(
        """SELECT COUNT(*) FROM video v WHERE v.bucketId = :bucketId AND v.location = 'QUEUED'
           AND NOT EXISTS (SELECT 1 FROM account_video_result r WHERE r.accountId = :accountId AND r.videoId = v.id)"""
    )
    suspend fun countAvailableForAccount(accountId: Long, bucketId: Long): Int
}
