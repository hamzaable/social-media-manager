package com.mediamanager.posting

import androidx.room.withTransaction
import com.mediamanager.data.db.AccountEntity
import com.mediamanager.data.db.AccountVideoResultEntity
import com.mediamanager.data.db.AppDatabase
import com.mediamanager.data.db.AttemptEntity
import com.mediamanager.data.db.AttemptPhase
import com.mediamanager.data.db.AttemptResult
import com.mediamanager.data.db.ResultKind
import com.mediamanager.data.db.SlotStatus
import com.mediamanager.data.db.VideoLocation
import com.mediamanager.data.storage.VideoStore
import com.mediamanager.schedule.AlarmScheduler
import java.time.Clock

/** How an attempt ended, before it is written to the database. */
data class AttemptEnd(
    val result: AttemptResult,
    val reason: String?,
    val pauseAccount: Boolean = false,
    val wrongAccount: Boolean = false,
)

/** Called when an account or platform gets paused. */
fun interface PauseListener {
    fun paused(what: String, reason: String)
}

/**
 * Turns attempt endings into database changes: result rows, slot status, pauses and file moves.
 * Every attempt that started and did not post is a failure for that account (author's rule); dry-runs write nothing but the attempt.
 */
class ResultRecorder(
    private val db: AppDatabase,
    private val videos: VideoStore,
    private val clock: Clock,
    private val onPause: PauseListener = PauseListener { _, _ -> },
) {
    suspend fun record(attempt: AttemptEntity, end: AttemptEnd) {
        val now = clock.instant()
        val settings = db.settingsDao().get()
        val pauseUntil = AlarmScheduler.nextOccurrence(settings.pauseEndsAtMinute, clock)
        val kind = when {
            attempt.dryRun -> null
            end.result == AttemptResult.POSTED -> ResultKind.POSTED
            end.result == AttemptResult.UNKNOWN -> ResultKind.UNKNOWN
            else -> ResultKind.FAILED
        }
        var account: AccountEntity? = null
        db.withTransaction {
            db.attemptDao().update(
                attempt.copy(
                    phase = AttemptPhase.FINISHED, result = end.result, reason = end.reason,
                    endedAt = now, wrongAccount = end.wrongAccount,
                )
            )
            if (kind != null) {
                db.resultDao().insert(AccountVideoResultEntity(attempt.accountId, attempt.videoId, kind, attempt.id, now))
            }
            attempt.slotId?.let { id -> db.slotDao().get(id)?.let { db.slotDao().update(it.copy(status = SlotStatus.afterAttempt(end.result))) } }
            account = db.accountDao().get(attempt.accountId)
            val acc = account
            if (acc != null && !attempt.dryRun && end.pauseAccount) {
                db.accountDao().update(acc.copy(pausedUntil = pauseUntil, pauseReason = end.reason))
            }
        }
        val acc = account ?: return
        if (!attempt.dryRun && end.pauseAccount) onPause.paused(acc.expectedHandle, end.reason ?: "stopped")

        if (!attempt.dryRun) {
            val unknownStreak = settings.platformPauseAfterUnknowns
            val latest = db.attemptDao().latestFinishedForPlatform(acc.platform.name, unknownStreak)
            val platformReason = when {
                end.wrongAccount -> "posted from the wrong account (${acc.expectedHandle})"
                latest.size >= unknownStreak && latest.all { it.result == AttemptResult.UNKNOWN } -> "$unknownStreak unknown results in a row"
                else -> null
            }
            if (platformReason != null) {
                db.platformStateDao().get(acc.platform)?.let {
                    db.platformStateDao().update(it.copy(pausedUntil = pauseUntil, pauseReason = platformReason))
                }
                onPause.paused(acc.platform.name, platformReason)
            }
        }
        if (kind != null) moveFileIfComplete(attempt.videoId)
    }

    /** Moves the video once every enabled account linked to its bucket has a result: all POSTED → posted/, else failed/. */
    suspend fun moveFileIfComplete(videoId: Long) {
        val video = db.videoDao().get(videoId) ?: return
        val accounts = db.accountDao().accountsForBucket(video.bucketId)
        val results = db.resultDao().resultsForVideo(videoId).associateBy { it.accountId }
        if (accounts.isEmpty() || accounts.any { it.id !in results }) return
        val target = if (accounts.all { results[it.id]?.result == ResultKind.POSTED }) VideoLocation.POSTED else VideoLocation.FAILED
        if (video.location == target) return
        if (videos.moveTo(video, target)) db.videoDao().update(video.copy(location = target))
    }
}
