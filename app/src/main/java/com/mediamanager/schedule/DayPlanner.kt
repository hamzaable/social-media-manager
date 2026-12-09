package com.mediamanager.schedule

import com.mediamanager.data.db.AppDatabase
import com.mediamanager.data.db.SlotEntity
import com.mediamanager.data.db.SlotStatus
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.random.Random

class DayPlanner(
    private val db: AppDatabase,
    private val clock: Clock,
    private val random: Random = Random.Default,
) {
    private val zone: ZoneId get() = clock.zone

    /** Replaces every account's future planned slots for [date]. Only plans times still in the future. */
    suspend fun planDay(date: LocalDate) {
        val now = clock.instant()
        val settings = db.settingsDao().get()
        val gaps = db.platformStateDao().all().associate { it.platform to it.acrossAccountGapMinutes }
        val accounts = db.accountDao().enabled().sortedBy { it.id }
        accounts.forEach { db.slotDao().deleteFuturePlanned(it.id, now.toEpochMilli()) }
        val existing = db.slotDao().forDate(date)

        // Minutes already taken on each platform, for the gap across accounts.
        val accountPlatform = accounts.associate { it.id to it.platform }
        val taken = existing
            .filter { it.status != SlotStatus.SKIPPED && it.status != SlotStatus.MISSED }
            .groupBy({ accountPlatform[it.accountId] }, { minuteOf(it) })
            .mapValues { it.value.toMutableList() }
            .toMutableMap()

        val nowMinute = if (date == LocalDate.now(clock)) LocalTime.now(clock).let { it.hour * 60 + it.minute + 1 } else 0

        for (account in accounts) {
            if (account.pausedUntil?.isAfter(now) == true) continue
            // A failed slot did not post, so it doesn't use up one of today's posts: re-planning replaces it.
            val own = existing.filter { it.accountId == account.id && it.skipReason != BUCKET_EMPTY && it.status != SlotStatus.FAILED }
            val remaining = account.postsPerDay - own.size
            if (remaining <= 0) {
                db.accountDao().update(account.copy(planWarning = null))
                continue
            }
            val available = db.videoDao().countAvailableForAccount(account.id, account.bucketId)
            if (available == 0) {
                if (existing.none { it.accountId == account.id && it.skipReason == BUCKET_EMPTY }) {
                    db.slotDao().insert(
                        SlotEntity(
                            accountId = account.id, date = date, plannedAt = now,
                            status = SlotStatus.SKIPPED, skipReason = BUCKET_EMPTY,
                        )
                    )
                }
                db.accountDao().update(account.copy(planWarning = "Bucket is empty"))
                continue
            }
            val want = minOf(remaining, available)
            // The gap still counts from failed slots: TikTok saw that activity.
            val lastOwn = existing.filter { it.accountId == account.id && it.skipReason != BUCKET_EMPTY }.maxOfOrNull { minuteOf(it) }
            val start = maxOf(account.activeFromMinute, nowMinute, lastOwn?.plus(account.minGapMinutes) ?: 0)
            val end = account.activeToMinute
            if (start > end) {
                db.accountDao().update(account.copy(planWarning = "No active time left today"))
                continue
            }

            val crossGap = gaps[account.platform] ?: 0
            val others = taken[account.platform].orEmpty()
            var best: List<Int> = emptyList()
            var bestConflicts = Int.MAX_VALUE
            repeat(settings.planRetries.coerceAtLeast(1)) {
                if (bestConflicts == 0) return@repeat
                val times = RandomTimes.pickTimes(start, end, want, account.minGapMinutes, random)
                val conflicts = times.count { t -> others.any { abs(it - t) < crossGap } }
                if (conflicts < bestConflicts || (conflicts == bestConflicts && times.size > best.size)) {
                    best = times
                    bestConflicts = conflicts
                }
            }
            val final = best.filter { t -> others.none { abs(it - t) < crossGap } }

            db.slotDao().insertAll(final.map { m ->
                val at = date.atTime(LocalTime.of(m / 60, m % 60, random.nextInt(60))).atZone(zone).toInstant()
                SlotEntity(accountId = account.id, date = date, plannedAt = at)
            })
            taken.getOrPut(account.platform) { mutableListOf() }.addAll(final)
            val warning = if (final.size < want) "Only ${final.size} of $want posts fit today" else null
            db.accountDao().update(account.copy(planWarning = warning))
        }
    }

    private fun minuteOf(slot: SlotEntity): Int = slot.plannedAt.atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }

    companion object {
        const val BUCKET_EMPTY = "bucket empty"
    }
}
