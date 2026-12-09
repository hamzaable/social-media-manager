package com.mediamanager.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mediamanager.data.db.AccountVideoResultEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ResultDao {
    /** ABORT on conflict: a second result for the same account and video is a bug and must fail loudly. */
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(result: AccountVideoResultEntity)

    @Query("SELECT * FROM account_video_result WHERE videoId = :videoId") suspend fun resultsForVideo(videoId: Long): List<AccountVideoResultEntity>
    @Query("SELECT * FROM account_video_result WHERE videoId = :videoId") fun observeForVideo(videoId: Long): Flow<List<AccountVideoResultEntity>>
    @Query("SELECT COUNT(*) FROM account_video_result WHERE videoId = :videoId") suspend fun countForVideo(videoId: Long): Int
    @Query("DELETE FROM account_video_result WHERE videoId = :videoId AND result = 'FAILED'") suspend fun deleteFailedForVideo(videoId: Long)
    @Query("DELETE FROM account_video_result WHERE videoId IN (:videoIds)") suspend fun deleteForVideos(videoIds: List<Long>)
    /** The author checked TikTok: the video is not there. POSTED results stay. */
    @Query("DELETE FROM account_video_result WHERE videoId = :videoId AND result IN ('FAILED', 'UNKNOWN')") suspend fun deleteNotPostedForVideo(videoId: Long)
}
