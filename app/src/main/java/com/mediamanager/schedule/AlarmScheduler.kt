package com.mediamanager.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.mediamanager.data.db.AppDatabase
import com.mediamanager.summary.Notifier
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class AlarmScheduler(
    private val context: Context,
    private val db: AppDatabase,
    private val clock: Clock,
    private val notifier: Notifier,
) {
    private val am = context.getSystemService(AlarmManager::class.java)

    private fun pending(cls: Class<*>, code: Int, action: String? = null, extra: Long? = null): PendingIntent {
        val intent = Intent(context, cls).apply {
            action?.let { this.action = it }
            extra?.let { putExtra(SlotAlarmReceiver.EXTRA_SLOT_ID, it) }
        }
        return PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun setExact(at: Instant, pi: PendingIntent) {
        if (!am.canScheduleExactAlarms()) {
            notifier.problem("Exact alarms are not allowed", "Posts cannot run on time. Allow exact alarms in Setup.")
            return
        }
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), pi)
    }

    /** One alarm for the earliest planned slot; setting it again replaces the previous one. */
    suspend fun armNext() {
        val pi = pending(SlotAlarmReceiver::class.java, CODE_SLOT)
        val next = db.slotDao().nextPlanned(clock.millis())
        if (next == null) {
            am.cancel(pi)
            return
        }
        setExact(next.plannedAt, pending(SlotAlarmReceiver::class.java, CODE_SLOT, extra = next.id))
    }

    suspend fun armDaily() {
        val s = db.settingsDao().get()
        setExact(nextOccurrence(s.dailyPlanTimeMinute), pending(DailyAlarmReceiver::class.java, CODE_DAILY, DailyAlarmReceiver.ACTION_PLAN))
        setExact(nextOccurrence(s.summaryTimeMinute), pending(DailyAlarmReceiver::class.java, CODE_SUMMARY, DailyAlarmReceiver.ACTION_SUMMARY))
    }

    suspend fun armAll() {
        armNext()
        armDaily()
    }

    fun nextOccurrence(minuteOfDay: Int): Instant = nextOccurrence(minuteOfDay, clock)

    companion object {
        private const val CODE_SLOT = 1
        private const val CODE_DAILY = 2
        private const val CODE_SUMMARY = 3

        fun nextOccurrence(minuteOfDay: Int, clock: Clock): Instant {
            val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
            val today = LocalDate.now(clock).atTime(time).atZone(clock.zone).toInstant()
            return if (today.isAfter(clock.instant())) today else today.atZone(clock.zone).plusDays(1).toInstant()
        }
    }
}
