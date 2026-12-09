package com.mediamanager.posting

import com.mediamanager.data.db.AppDatabase
import com.mediamanager.data.db.AttemptResult
import com.mediamanager.data.db.SlotStatus
import com.mediamanager.data.storage.VideoStore
import java.time.Clock
import java.time.Instant

/** Cleans up after a crash or kill. Only touches attempts started before this process started. */
class StartupRecovery(
    private val db: AppDatabase,
    private val recorder: ResultRecorder,
    private val videos: VideoStore,
    private val clock: Clock,
) {
    suspend fun run(processStart: Instant) {
        db.attemptDao().unfinishedPostTapped().filter { it.startedAt.isBefore(processStart) }.forEach {
            recorder.record(it, AttemptEnd(AttemptResult.UNKNOWN, "app restarted after the Post tap"))
        }
        db.attemptDao().unfinishedStarted().filter { it.startedAt.isBefore(processStart) }.forEach {
            recorder.record(it, AttemptEnd(AttemptResult.ABORTED_BEFORE_POST, "app restarted"))
        }
        db.slotDao().running().forEach { slot ->
            val attempt = db.attemptDao().forSlot(slot.id)
            if (attempt == null || attempt.startedAt.isBefore(processStart)) {
                db.slotDao().update(slot.copy(status = SlotStatus.afterAttempt(attempt?.result)))
            }
        }
        val late = db.settingsDao().get().lateStartLimitMinutes * 60_000L
        db.slotDao().overduePlanned(clock.millis() - late).forEach {
            db.slotDao().update(it.copy(status = SlotStatus.MISSED, skipReason = "alarm did not run"))
        }
        // The database decides where a file belongs; move files that disagree.
        db.videoDao().all().forEach { v ->
            val actual = videos.actualLocation(v)
            if (actual != null && actual != v.location) videos.moveTo(v.copy(location = actual), v.location)
        }
    }
}
