package com.mediamanager.schedule

import com.mediamanager.TestSupport
import com.mediamanager.data.db.AccountEntity
import com.mediamanager.data.db.BucketEntity
import com.mediamanager.data.db.Platform
import com.mediamanager.data.db.SlotStatus
import com.mediamanager.data.db.VideoEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import kotlin.math.abs
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DayPlannerTest {
    // 12:00 in Berlin on 2026-12-07
    private val clock = TestSupport.fixedClock("2026-12-07T11:00:00Z")
    private val today = LocalDate.of(2026, 12, 7)

    private suspend fun setup(videos: Int, accounts: Int = 1, perDay: Int = 3): com.mediamanager.data.db.AppDatabase {
        val db = TestSupport.memoryDb()
        val b = db.bucketDao().insert(BucketEntity(name = "b", createdAt = Instant.EPOCH))
        repeat(videos) { db.videoDao().insert(VideoEntity(bucketId = b, fileName = "$it.mp4", contentHash = "h$it", addedAt = Instant.ofEpochSecond(it.toLong()))) }
        repeat(accounts) {
            db.accountDao().insert(AccountEntity(expectedHandle = "@a$it", bucketId = b, postsPerDay = perDay,
                activeFromMinute = 9 * 60, activeToMinute = 22 * 60, minGapMinutes = 60))
        }
        return db
    }

    @Test
    fun plansOnlyFutureTimesWithinHoursAndGap() = runBlocking {
        val db = setup(videos = 10)
        DayPlanner(db, clock, Random(3)).planDay(today)
        val slots = db.slotDao().forDate(today).filter { it.status == SlotStatus.PLANNED }.sortedBy { it.plannedAt }
        assertEquals(3, slots.size)
        assertTrue(slots.all { it.plannedAt.isAfter(clock.instant()) })
        val last = slots.last().plannedAt.atZone(clock.zone).toLocalTime()
        assertTrue(last.hour < 22 || (last.hour == 22 && last.minute == 0))
        slots.zipWithNext().forEach { (a, b) -> assertTrue(b.plannedAt.epochSecond - a.plannedAt.epochSecond >= 60 * 60) }
    }

    @Test
    fun emptyBucketGivesOneSkippedSlot() = runBlocking {
        val db = setup(videos = 0)
        val p = DayPlanner(db, clock, Random(3))
        p.planDay(today)
        p.planDay(today)
        val slots = db.slotDao().forDate(today)
        assertEquals(1, slots.size)
        assertEquals(SlotStatus.SKIPPED, slots.single().status)
        assertEquals(DayPlanner.BUCKET_EMPTY, slots.single().skipReason)
    }

    @Test
    fun fewerVideosThanPostsPlansOnlyWhatExists() = runBlocking {
        val db = setup(videos = 2, perDay = 5)
        DayPlanner(db, clock, Random(3)).planDay(today)
        assertEquals(2, db.slotDao().forDate(today).count { it.status == SlotStatus.PLANNED })
    }

    @Test
    fun gapAcrossAccountsOnSamePlatformIsRespected() = runBlocking {
        val db = setup(videos = 20, accounts = 2, perDay = 3)
        val state = db.platformStateDao().get(Platform.TIKTOK)!!
        db.platformStateDao().update(state.copy(acrossAccountGapMinutes = 20))
        DayPlanner(db, clock, Random(5)).planDay(today)
        val slots = db.slotDao().forDate(today).filter { it.status == SlotStatus.PLANNED }
        val byAccount = slots.groupBy { it.accountId }.values.toList()
        for (a in byAccount[0]) for (b in byAccount[1]) {
            assertTrue(abs(a.plannedAt.epochSecond - b.plannedAt.epochSecond) >= 19 * 60)
        }
    }

    @Test
    fun replanningReplacesFuturePlannedSlotsOnly() = runBlocking {
        val db = setup(videos = 10)
        val p = DayPlanner(db, clock, Random(3))
        p.planDay(today)
        val first = db.slotDao().forDate(today)
        db.slotDao().update(first.first().copy(status = SlotStatus.DONE))
        p.planDay(today)
        val after = db.slotDao().forDate(today)
        assertEquals(3, after.size)
        assertEquals(1, after.count { it.status == SlotStatus.DONE })
    }

    @Test
    fun failedSlotDoesNotUseUpADailyPost() = runBlocking {
        val db = setup(videos = 10)
        val p = DayPlanner(db, clock, Random(3))
        p.planDay(today)
        val first = db.slotDao().forDate(today).sortedBy { it.plannedAt }
        db.slotDao().update(first[0].copy(status = SlotStatus.FAILED, plannedAt = clock.instant().minusSeconds(600)))
        db.slotDao().update(first[1].copy(status = SlotStatus.UNKNOWN, plannedAt = clock.instant().minusSeconds(300)))
        p.planDay(today)
        val after = db.slotDao().forDate(today)
        assertEquals("the failed slot is replaced, the unknown one is not", 2, after.count { it.status == SlotStatus.PLANNED })
    }

    @Test
    fun pausedAccountGetsNoSlots() = runBlocking {
        val db = setup(videos = 10)
        val acc = db.accountDao().enabled().single()
        db.accountDao().update(acc.copy(pausedUntil = clock.instant().plusSeconds(3600)))
        DayPlanner(db, clock, Random(3)).planDay(today)
        assertTrue(db.slotDao().forDate(today).isEmpty())
    }
}
