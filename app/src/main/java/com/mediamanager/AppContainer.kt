package com.mediamanager

import android.content.Context
import com.mediamanager.automation.rules.RulesRepository
import com.mediamanager.data.db.AppDatabase
import com.mediamanager.data.db.ResultKind
import com.mediamanager.data.db.SlotStatus
import com.mediamanager.data.db.VideoLocation
import com.mediamanager.data.storage.LogStore
import com.mediamanager.data.storage.VideoStore
import com.mediamanager.posting.PauseListener
import com.mediamanager.posting.PostingRunner
import com.mediamanager.posting.ResultRecorder
import com.mediamanager.posting.RunLock
import com.mediamanager.posting.StartupRecovery
import com.mediamanager.schedule.AlarmScheduler
import com.mediamanager.schedule.DayPlanner
import com.mediamanager.setup.SetupChecks
import com.mediamanager.summary.Notifier
import com.mediamanager.summary.SummaryBuilder
import com.mediamanager.summary.SummaryNotifier
import java.time.Clock
import java.time.LocalDate

/** Holds the app's single instances. No DI library: the app is small. */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    val clock: Clock = Clock.systemDefaultZone()
    val db: AppDatabase by lazy { AppDatabase.build(app) }
    val notifier by lazy { Notifier(app) }
    val videos by lazy { VideoStore(app) }
    val logs by lazy { LogStore(app.filesDir) }
    val rules by lazy { RulesRepository(app) }
    val planner by lazy { DayPlanner(db, clock) }
    val alarms by lazy { AlarmScheduler(app, db, clock, notifier) }
    val recorder by lazy {
        ResultRecorder(db, videos, clock, PauseListener { what, reason -> notifier.problem("$what paused", reason) })
    }
    val runLock by lazy { RunLock(db, clock) }
    val setup by lazy { SetupChecks(app, rules) }
    val runner by lazy { PostingRunner(app, db, clock, rules, videos, logs, recorder, runLock, alarms, setup, notifier) }
    val summaryBuilder by lazy { SummaryBuilder(db, clock) }
    val summaryNotifier by lazy { SummaryNotifier(summaryBuilder, notifier, clock) }
    val recovery by lazy { StartupRecovery(db, recorder, videos, clock) }

    /** Clears expired pauses, re-plans the rest of today, sets all alarms and deletes old logs. */
    suspend fun replanToday() {
        db.ensureSeeded()
        val now = clock.millis()
        db.accountDao().clearExpiredPauses(now)
        db.platformStateDao().clearExpiredPauses(now)
        planner.planDay(LocalDate.now(clock))
        alarms.armAll()
        val cutoff = now - db.settingsDao().get().logRetentionDays * 86_400_000L
        logs.deleteOlderThan(cutoff)
        db.stepLogDao().deleteOlderThan(cutoff)
    }

    /**
     * Puts a video back at the front of its queue and re-plans today. Clears its FAILED results, and with
     * [notOnTikTok] (the author checked TikTok) its UNKNOWN results too; that run's slot then counts as failed,
     * so today gets a replacement slot. POSTED results always stay.
     */
    suspend fun requeueToFront(videoId: Long, notOnTikTok: Boolean) {
        val v = db.videoDao().get(videoId) ?: return
        if (notOnTikTok) {
            db.resultDao().resultsForVideo(videoId).filter { it.result == ResultKind.UNKNOWN }.forEach { r ->
                val slotId = db.attemptDao().get(r.attemptId)?.slotId ?: return@forEach
                db.slotDao().get(slotId)?.let { db.slotDao().update(it.copy(status = SlotStatus.FAILED)) }
            }
            db.resultDao().deleteNotPostedForVideo(videoId)
        } else {
            db.resultDao().deleteFailedForVideo(videoId)
        }
        val front = db.videoDao().minQueuedSortOrder(v.bucketId) - 1
        if (videos.moveTo(v, VideoLocation.QUEUED)) {
            db.videoDao().update(v.copy(location = VideoLocation.QUEUED, sortOrder = front))
        }
        replanToday()
    }
}
