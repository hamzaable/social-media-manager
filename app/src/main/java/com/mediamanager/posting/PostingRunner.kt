package com.mediamanager.posting

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.mediamanager.automation.AutomationService
import com.mediamanager.automation.CaptionBuilder
import com.mediamanager.automation.EngineLimits
import com.mediamanager.automation.EngineOutcome
import com.mediamanager.automation.PostJob
import com.mediamanager.automation.ScreenEngine
import com.mediamanager.automation.rules.RulesRepository
import com.mediamanager.data.db.AccountEntity
import com.mediamanager.data.db.AppDatabase
import com.mediamanager.data.db.AttemptEntity
import com.mediamanager.data.db.AttemptPhase
import com.mediamanager.data.db.AttemptResult
import com.mediamanager.data.db.SlotEntity
import com.mediamanager.data.db.SlotStatus
import com.mediamanager.data.db.StepLogEntity
import com.mediamanager.data.db.VideoEntity
import com.mediamanager.data.storage.LogStore
import com.mediamanager.data.storage.VideoStore
import com.mediamanager.schedule.AlarmScheduler
import com.mediamanager.setup.SetupChecks
import com.mediamanager.summary.Notifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.Duration

/** Runs one slot (or one dry-run) from start to end. See "Running one slot" in the design. */
class PostingRunner(
    private val context: Context,
    private val db: AppDatabase,
    private val clock: Clock,
    private val rules: RulesRepository,
    private val videos: VideoStore,
    private val logs: LogStore,
    private val recorder: ResultRecorder,
    private val runLock: RunLock,
    private val alarms: AlarmScheduler,
    private val setup: SetupChecks,
    private val notifier: Notifier,
) {
    private val power = context.getSystemService(PowerManager::class.java)

    /** [manual] = started by the author from the app: skips the late-start and tablet-in-use checks. */
    suspend fun runSlot(slotId: Long, manual: Boolean = false) {
        try {
            runSlotChecked(slotId, manual)
        } finally {
            alarms.armNext()
        }
    }

    private suspend fun runSlotChecked(slotId: Long, manual: Boolean) {
        val slot = db.slotDao().get(slotId) ?: return
        if (slot.status != SlotStatus.PLANNED) return
        val skip = preChecks(slot, manual) ?: return
        if (!runLock.tryAcquire()) {
            skip("another post is running")
            return
        }
        try {
            runLocked(slot, manual, skip)
        } finally {
            runLock.release()
        }
    }

    private suspend fun runLocked(slot: SlotEntity, manual: Boolean, skip: suspend (String) -> Unit) {
        val account = db.accountDao().get(slot.accountId)
        if (account == null) {
            skip("account deleted")
            return
        }
        db.slotDao().update(slot.copy(status = SlotStatus.RUNNING))
        val video = db.videoDao().nextForAccount(account.id, account.bucketId)
        if (video == null) {
            db.slotDao().update(slot.copy(status = SlotStatus.SKIPPED, skipReason = "bucket empty"))
            return
        }
        runAttempt(account, video, slot.id, dryRun = false, lockAfter = !manual)
    }

    /** Posts a chosen video to a chosen account now, outside the schedule. Shows a notification if it can't start. */
    suspend fun postVideoNow(accountId: Long, videoId: Long) {
        startManualPost(accountId, videoId)?.let { notifier.problem("Post not started", it) }
    }

    private suspend fun startManualPost(accountId: Long, videoId: Long): String? {
        val settings = db.settingsDao().get()
        if (settings.stopSwitch) return "stop switch is on"
        val account = db.accountDao().get(accountId) ?: return "account deleted"
        val video = db.videoDao().get(videoId) ?: return "video deleted"
        if (db.resultDao().resultsForVideo(videoId).any { it.accountId == accountId }) {
            return "${account.expectedHandle} already has a result for this video"
        }
        val version = setup.installedVersion(account.platform)
        if (!rules.isSupported(account.platform, version)) return "unsupported ${account.platform} version ${version ?: "(not installed)"}"
        setup.blockingProblems(settings).firstOrNull()?.let { return "not ready: $it" }
        if (!runLock.tryAcquire()) return "another post is running"
        try {
            runAttempt(account, video, slotId = null, dryRun = false)
        } finally {
            runLock.release()
        }
        return null
    }

    /** Returns a function that marks the slot skipped, or null if the slot was already handled here. */
    private suspend fun preChecks(slot: SlotEntity, manual: Boolean): (suspend (String) -> Unit)? {
        val settings = db.settingsDao().get()
        val now = clock.instant()
        val skip: suspend (String) -> Unit = { reason ->
            db.slotDao().get(slot.id)?.let { db.slotDao().update(it.copy(status = SlotStatus.SKIPPED, skipReason = reason)) }
        }
        if (!manual && Duration.between(slot.plannedAt, now).toMinutes() > settings.lateStartLimitMinutes) {
            db.slotDao().update(slot.copy(status = SlotStatus.MISSED, skipReason = "alarm ran late"))
            return null
        }
        if (settings.stopSwitch) return null.also { skip("stop switch is on") }
        val account = db.accountDao().get(slot.accountId) ?: return null.also { skip("account deleted") }
        if (!account.enabled) return null.also { skip("account disabled") }
        if (account.pausedUntil?.isAfter(now) == true) return null.also { skip("account paused: ${account.pauseReason}") }
        val platform = db.platformStateDao().get(account.platform)
        if (platform?.pausedUntil?.isAfter(now) == true) return null.also { skip("${account.platform} paused: ${platform.pauseReason}") }

        val version = setup.installedVersion(account.platform)
        if (!rules.isSupported(account.platform, version)) {
            val reason = "unsupported ${account.platform} version ${version ?: "(not installed)"}"
            skip(reason)
            platform?.let {
                db.platformStateDao().update(it.copy(pausedUntil = AlarmScheduler.nextOccurrence(settings.pauseEndsAtMinute, clock), pauseReason = reason))
            }
            notifier.problem("${account.platform} paused", reason)
            return null
        }
        setup.blockingProblems(settings).firstOrNull()?.let {
            skip("not ready: $it")
            notifier.problem("Post skipped", it)
            return null
        }

        // Tablet in use: the screen is on. Wait and re-check.
        if (manual) return skip
        var waited = 0
        while (power.isInteractive && waited < settings.tabletInUseWaitMinutes) {
            delay(settings.tabletInUseRecheckMinutes * 60_000L)
            waited += settings.tabletInUseRecheckMinutes
        }
        if (power.isInteractive) return null.also { skip("tablet in use") }
        return skip
    }

    /** [lockAfter]: scheduled runs started with the screen off, so they lock it again when done (setting lockAfterScheduledPost). */
    private suspend fun runAttempt(account: AccountEntity, video: VideoEntity, slotId: Long?, dryRun: Boolean, lockAfter: Boolean = false): String {
        val settings = db.settingsDao().get()
        val ruleSet = rules.load(account.platform)
        val pkg = setup.installedPackage(account.platform)
        var attempt = AttemptEntity(
            slotId = slotId, accountId = account.id, videoId = video.id, dryRun = dryRun,
            startedAt = clock.instant(), appVersion = setup.installedVersion(account.platform), rulesVersion = ruleSet.rulesVersion,
        )
        attempt = attempt.copy(id = db.attemptDao().insert(attempt))

        val caption = CaptionBuilder.tiktok(video)
        // Keeps the screen on for the whole attempt, so the tablet's screen timeout can't switch it off mid-post.
        @Suppress("DEPRECATION")
        val screenLock = power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "MediaManager:screen")
        screenLock.acquire(settings.runLockMinutes * 60_000L)
        val end: AttemptEnd = try { when {
            pkg == null -> AttemptEnd(AttemptResult.ABORTED_BEFORE_POST, "app not installed")
            caption.length > ruleSet.captionMaxLength ->
                AttemptEnd(AttemptResult.ABORTED_BEFORE_POST, "caption longer than ${ruleSet.captionMaxLength} characters")
            !wakeScreen(settings.unlockTimeoutSeconds) -> AttemptEnd(AttemptResult.ABORTED_BEFORE_POST, "screen locked with PIN or could not wake")
            else -> {
                val device = AutomationService.instance
                if (device == null) {
                    AttemptEnd(AttemptResult.ABORTED_BEFORE_POST, "accessibility service is off")
                } else {
                    try {
                        runFlows(device, attempt, account, video, pkg, caption, dryRun, settings.screenshotQuality,
                            EngineLimits.from(settings), ruleSet.shareActivity)
                    } finally {
                        device.home()
                    }
                }
            }
        } } finally {
            if (screenLock.isHeld) screenLock.release()
            if (lockAfter && settings.lockAfterScheduledPost) AutomationService.instance?.lockScreen()
        }
        val latest = db.attemptDao().get(attempt.id) ?: attempt
        recorder.record(latest, end)
        return "${end.result}${end.reason?.let { ": $it" } ?: ""}"
    }

    private suspend fun runFlows(
        device: AutomationService,
        attempt: AttemptEntity,
        account: AccountEntity,
        video: VideoEntity,
        pkg: String,
        caption: String,
        dryRun: Boolean,
        quality: Int,
        limits: EngineLimits,
        shareActivity: String?,
    ): AttemptEnd {
        var step = 0
        val engine = ScreenEngine(device, rules.load(account.platform), limits) { screenId, action, snap ->
            val shot = device.screenshot(quality)
            val (shotPath, treePath) = logs.saveStep(attempt.id, step, shot, snap?.toJson())
            db.stepLogDao().insert(StepLogEntity(attemptId = attempt.id, stepIndex = step, at = clock.instant(),
                screenId = screenId, action = action, screenshotPath = shotPath, treePath = treePath))
            step++
        }

        // 1. Check the account on the profile tab, right before sharing. TikTok shows the handle nowhere else.
        //    If another account is active, switch with TikTok's own account switcher and check again.
        if (!ShareLauncher.openApp(context, pkg)) return AttemptEnd(AttemptResult.ABORTED_BEFORE_POST, "could not open the app")
        engine.clearLeftovers()?.let { return toEnd(it, account) }
        if (!ShareLauncher.openApp(context, pkg)) return AttemptEnd(AttemptResult.ABORTED_BEFORE_POST, "could not open the app")
        val first = engine.readHandle()
        if (first !is EngineOutcome.HandleRead) return toEnd(first, account)
        if (!sameHandle(first.handle, account.expectedHandle)) {
            val switched = engine.switchAccount(account.expectedHandle)
            if (switched != EngineOutcome.Switched) return toEnd(switched, account)
            val second = engine.readHandle()
            if (second !is EngineOutcome.HandleRead) return toEnd(second, account)
            if (!sameHandle(second.handle, account.expectedHandle)) {
                return AttemptEnd(AttemptResult.ABORTED_BEFORE_POST,
                    "wrong account after switching: saw ${second.handle}, expected ${account.expectedHandle}", pauseAccount = true)
            }
        }

        // 2. Hand the exact file to the app; it opens its editor.
        ShareLauncher.share(context, pkg, videos.shareUri(video), shareActivity)

        // 3. Editor → post details → caption → (commit) Post → wait for "Video posted!".
        val outcome = engine.post(PostJob(caption, dryRun)) {
            db.attemptDao().update(attempt.copy(phase = AttemptPhase.POST_TAPPED))
        }
        return toEnd(outcome, account)
    }

    private fun toEnd(o: EngineOutcome, account: AccountEntity): AttemptEnd = when (o) {
        is EngineOutcome.Done -> {
            val expected = account.expectedDisplayName.trim()
            val wrong = expected.isNotEmpty() && o.displayName != null && !o.displayName.trim().equals(expected, ignoreCase = true)
            val note = when {
                wrong -> "posted, but banner shows '${o.displayName}' instead of '$expected'"
                expected.isNotEmpty() && o.displayName == null -> "posted; display name not found in banner"
                else -> null
            }
            AttemptEnd(AttemptResult.POSTED, note, wrongAccount = wrong)
        }
        is EngineOutcome.Unknown -> AttemptEnd(AttemptResult.UNKNOWN, o.reason)
        is EngineOutcome.Stopped -> AttemptEnd(AttemptResult.ABORTED_BEFORE_POST, o.reason, pauseAccount = true)
        is EngineOutcome.Aborted -> AttemptEnd(AttemptResult.ABORTED_BEFORE_POST, o.reason, pauseAccount = o.pauseAccount)
        EngineOutcome.DryRunOk -> AttemptEnd(AttemptResult.DRY_RUN_OK, null)
        is EngineOutcome.HandleRead, EngineOutcome.Switched -> AttemptEnd(AttemptResult.ABORTED_BEFORE_POST, "unexpected engine result")
    }

    private fun sameHandle(seen: String, expected: String): Boolean =
        seen.trim().removePrefix("@").equals(expected.trim().removePrefix("@"), ignoreCase = true)

    /** Turns the screen on and removes a Swipe/None lock screen. False if a PIN lock stays. */
    private suspend fun wakeScreen(timeoutSeconds: Int): Boolean {
        val result = CompletableDeferred<Boolean>()
        WakeActivity.result = result
        context.startActivity(
            Intent(context, WakeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra(WakeActivity.EXTRA_TIMEOUT_MS, timeoutSeconds * 1000L)
        )
        val ok = withTimeoutOrNull(timeoutSeconds * 1000L + 5000) { result.await() } ?: false
        WakeActivity.result = null
        return ok
    }
}
