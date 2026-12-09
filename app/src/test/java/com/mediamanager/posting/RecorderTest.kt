package com.mediamanager.posting

import com.mediamanager.TestSupport
import com.mediamanager.data.db.AccountEntity
import com.mediamanager.data.db.AppDatabase
import com.mediamanager.data.db.AttemptEntity
import com.mediamanager.data.db.AttemptPhase
import com.mediamanager.data.db.AttemptResult
import com.mediamanager.data.db.BucketEntity
import com.mediamanager.data.db.Platform
import com.mediamanager.data.db.ResultKind
import com.mediamanager.data.db.SlotEntity
import com.mediamanager.data.db.SlotStatus
import com.mediamanager.data.db.VideoEntity
import com.mediamanager.data.db.VideoLocation
import com.mediamanager.data.storage.VideoStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecorderTest {
    private val clock = TestSupport.fixedClock("2026-12-07T11:00:00Z")
    private lateinit var db: AppDatabase
    private lateinit var store: VideoStore
    private lateinit var root: File
    private val pauses = mutableListOf<String>()

    private fun recorder() = ResultRecorder(db, store, clock) { what, reason -> pauses += "$what: $reason" }

    private suspend fun world(accounts: Int): Pair<List<Long>, VideoEntity> {
        db = TestSupport.memoryDb()
        root = Files.createTempDirectory("rec").toFile()
        store = VideoStore(root)
        val b = db.bucketDao().insert(BucketEntity(name = "b", createdAt = Instant.EPOCH))
        val ids = List(accounts) { db.accountDao().insert(AccountEntity(expectedHandle = "@a$it", bucketId = b)) }
        val f = store.importStream(b, "video".byteInputStream(), "mp4")
        val vid = db.videoDao().insert(VideoEntity(bucketId = b, fileName = f.fileName, contentHash = f.contentHash, addedAt = Instant.EPOCH))
        return ids to db.videoDao().get(vid)!!
    }

    private suspend fun attempt(account: Long, video: Long, dryRun: Boolean = false, startedAt: Instant = clock.instant()): AttemptEntity {
        val slot = if (dryRun) null else db.slotDao().insert(SlotEntity(accountId = account, date = LocalDate.of(2026, 12, 7),
            plannedAt = clock.instant(), status = SlotStatus.RUNNING))
        val a = AttemptEntity(slotId = slot, accountId = account, videoId = video, dryRun = dryRun, startedAt = startedAt)
        return a.copy(id = db.attemptDao().insert(a))
    }

    @Test
    fun singleAccountPostedMovesToPosted() = runBlocking {
        val (accs, v) = world(1)
        recorder().record(attempt(accs[0], v.id), AttemptEnd(AttemptResult.POSTED, null))
        assertEquals(VideoLocation.POSTED, db.videoDao().get(v.id)!!.location)
        assertTrue(File(root, "buckets/${v.bucketId}/posted/${v.fileName}").exists())
    }

    @Test
    fun sharedBucketMovesOnlyWhenAllAccountsHaveAResult() = runBlocking {
        val (accs, v) = world(2)
        val r = recorder()
        r.record(attempt(accs[0], v.id), AttemptEnd(AttemptResult.POSTED, null))
        assertEquals(VideoLocation.QUEUED, db.videoDao().get(v.id)!!.location)
        r.record(attempt(accs[1], v.id), AttemptEnd(AttemptResult.UNKNOWN, "no confirmation"))
        assertEquals(VideoLocation.FAILED, db.videoDao().get(v.id)!!.location)
    }

    @Test
    fun abortBeforePostIsAFailureAndPausesWhenAsked() = runBlocking {
        val (accs, v) = world(1)
        recorder().record(attempt(accs[0], v.id), AttemptEnd(AttemptResult.ABORTED_BEFORE_POST, "CAPTCHA", pauseAccount = true))
        assertEquals(ResultKind.FAILED, db.resultDao().resultsForVideo(v.id).single().result)
        assertEquals(VideoLocation.FAILED, db.videoDao().get(v.id)!!.location)
        val acc = db.accountDao().get(accs[0])!!
        assertNotNull(acc.pausedUntil)
        assertEquals("CAPTCHA", acc.pauseReason)
        // Default pauseEndsAt is midnight: next midnight in Berlin after 12:00.
        assertEquals(Instant.parse("2026-12-07T23:00:00Z"), acc.pausedUntil)
    }

    @Test
    fun dryRunWritesNoResultMovesNothingPausesNothing() = runBlocking {
        val (accs, v) = world(1)
        recorder().record(attempt(accs[0], v.id, dryRun = true), AttemptEnd(AttemptResult.ABORTED_BEFORE_POST, "unknown screen", pauseAccount = true))
        assertTrue(db.resultDao().resultsForVideo(v.id).isEmpty())
        assertEquals(VideoLocation.QUEUED, db.videoDao().get(v.id)!!.location)
        assertNull(db.accountDao().get(accs[0])!!.pausedUntil)
    }

    @Test
    fun twoUnknownsInARowPauseThePlatform() = runBlocking {
        db = TestSupport.memoryDb()
        root = Files.createTempDirectory("rec").toFile()
        store = VideoStore(root)
        val b = db.bucketDao().insert(BucketEntity(name = "b", createdAt = Instant.EPOCH))
        val acc = db.accountDao().insert(AccountEntity(expectedHandle = "@a", bucketId = b))
        val r = recorder()
        repeat(2) { i ->
            val f = store.importStream(b, "v$i".byteInputStream(), "mp4")
            val vid = db.videoDao().insert(VideoEntity(bucketId = b, fileName = f.fileName, contentHash = f.contentHash, addedAt = Instant.EPOCH))
            r.record(attempt(acc, vid, startedAt = clock.instant().plusSeconds(i.toLong())), AttemptEnd(AttemptResult.UNKNOWN, "no confirmation"))
        }
        assertNotNull(db.platformStateDao().get(Platform.TIKTOK)!!.pausedUntil)
        assertTrue(pauses.any { it.startsWith("TIKTOK") })
    }

    @Test
    fun wrongAccountPausesThePlatform() = runBlocking {
        val (accs, v) = world(1)
        recorder().record(attempt(accs[0], v.id), AttemptEnd(AttemptResult.POSTED, "banner name differs", wrongAccount = true))
        assertNotNull(db.platformStateDao().get(Platform.TIKTOK)!!.pausedUntil)
        assertEquals(VideoLocation.POSTED, db.videoDao().get(v.id)!!.location)
    }

    @Test
    fun recoveryResolvesUnfinishedAttempts() = runBlocking {
        val (accs, v) = world(1)
        val tapped = attempt(accs[0], v.id, startedAt = clock.instant().minusSeconds(60))
        db.attemptDao().update(tapped.copy(phase = AttemptPhase.POST_TAPPED))
        StartupRecovery(db, recorder(), store, clock).run(processStart = clock.instant())
        val a = db.attemptDao().get(tapped.id)!!
        assertEquals(AttemptResult.UNKNOWN, a.result)
        assertEquals(ResultKind.UNKNOWN, db.resultDao().resultsForVideo(v.id).single().result)
        assertEquals(SlotStatus.UNKNOWN, db.slotDao().get(a.slotId!!)!!.status)
    }

    @Test
    fun recoveryIgnoresAttemptsFromThisProcess() = runBlocking {
        val (accs, v) = world(1)
        val fresh = attempt(accs[0], v.id, startedAt = clock.instant().plusSeconds(5))
        StartupRecovery(db, recorder(), store, clock).run(processStart = clock.instant())
        assertNull(db.attemptDao().get(fresh.id)!!.result)
    }
}
