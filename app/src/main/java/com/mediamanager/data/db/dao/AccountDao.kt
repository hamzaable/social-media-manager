package com.mediamanager.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.mediamanager.data.db.AccountEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Insert suspend fun insert(account: AccountEntity): Long
    @Update suspend fun update(account: AccountEntity)

    @Query("SELECT * FROM account WHERE id = :id") suspend fun get(id: Long): AccountEntity?
    @Query("SELECT * FROM account WHERE id = :id") fun observe(id: Long): Flow<AccountEntity?>
    @Query("SELECT * FROM account ORDER BY expectedHandle") fun observeAll(): Flow<List<AccountEntity>>
    @Query("SELECT * FROM account WHERE enabled = 1") suspend fun enabled(): List<AccountEntity>
    @Query("SELECT * FROM account WHERE enabled = 1 AND bucketId = :bucketId") suspend fun accountsForBucket(bucketId: Long): List<AccountEntity>
    @Query("SELECT * FROM account WHERE bucketId = :bucketId") fun observeForBucket(bucketId: Long): Flow<List<AccountEntity>>

    @Query("UPDATE account SET pausedUntil = NULL, pauseReason = NULL WHERE pausedUntil IS NOT NULL AND pausedUntil <= :now")
    suspend fun clearExpiredPauses(now: Long)
}
