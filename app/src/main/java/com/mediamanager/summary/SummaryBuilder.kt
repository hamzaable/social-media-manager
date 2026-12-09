package com.mediamanager.summary

import com.mediamanager.data.db.AppDatabase
import com.mediamanager.data.db.AttemptResult
import com.mediamanager.data.db.SlotStatus
import java.time.Clock
import java.time.LocalDate

data class AccountSummary(
    val accountId: Long,
    val handle: String,
    val posted: Int,
    val failed: List<String>,
    val unknown: Int,
    val wrongAccount: Int,
    val missed: Int,
    val skipped: List<String>,
    val pausedReason: String?,
    val videosLeft: Int,
    val lowOnVideos: Boolean,
)

data class DaySummary(val date: LocalDate, val accounts: List<AccountSummary>) {
    val posted get() = accounts.sumOf { it.posted }
    val failed get() = accounts.sumOf { it.failed.size }
    val unknown get() = accounts.sumOf { it.unknown }
    val missed get() = accounts.sumOf { it.missed }
    val skipped get() = accounts.sumOf { it.skipped.size }
}

class SummaryBuilder(private val db: AppDatabase, private val clock: Clock) {

    suspend fun build(date: LocalDate): DaySummary {
        val settings = db.settingsDao().get()
        val from = date.atStartOfDay(clock.zone).toInstant().toEpochMilli()
        val to = date.plusDays(1).atStartOfDay(clock.zone).toInstant().toEpochMilli()
        val attempts = db.attemptDao().between(from, to).filter { !it.dryRun }
        val slots = db.slotDao().forDate(date)
        val now = clock.instant()
        val accounts = db.accountDao().enabled().map { acc ->
            val mine = attempts.filter { it.accountId == acc.id }
            val mySlots = slots.filter { it.accountId == acc.id }
            val left = db.videoDao().countAvailableForAccount(acc.id, acc.bucketId)
            AccountSummary(
                accountId = acc.id,
                handle = acc.expectedHandle,
                posted = mine.count { it.result == AttemptResult.POSTED },
                failed = mine.filter { it.result == AttemptResult.ABORTED_BEFORE_POST || it.result == AttemptResult.FAILED }
                    .map { it.reason ?: "no reason" },
                unknown = mine.count { it.result == AttemptResult.UNKNOWN },
                wrongAccount = mine.count { it.wrongAccount },
                missed = mySlots.count { it.status == SlotStatus.MISSED },
                skipped = mySlots.filter { it.status == SlotStatus.SKIPPED }.map { it.skipReason ?: "skipped" },
                pausedReason = acc.pauseReason.takeIf { acc.pausedUntil?.isAfter(now) == true },
                videosLeft = left,
                lowOnVideos = left < settings.lowBucketWarnDays * acc.postsPerDay,
            )
        }
        return DaySummary(date, accounts)
    }
}

class SummaryNotifier(private val builder: SummaryBuilder, private val notifier: Notifier, private val clock: Clock) {
    suspend fun postDailySummary() {
        val s = builder.build(LocalDate.now(clock))
        val lines = buildList {
            add("Posted ${s.posted}, failed ${s.failed}, unknown ${s.unknown}, missed ${s.missed}, skipped ${s.skipped}")
            s.accounts.filter { it.pausedReason != null }.forEach { add("${it.handle} paused: ${it.pausedReason}") }
            s.accounts.filter { it.lowOnVideos }.forEach { add("${it.handle}: only ${it.videosLeft} videos left") }
        }
        notifier.summary("Today's posts", lines.joinToString("\n"))
    }
}
