package com.mediamanager.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.mediamanager.MediaManagerApp
import com.mediamanager.posting.PostingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}

/** A planned slot is due: hand it to the foreground posting service. */
class SlotAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val slotId = intent.getLongExtra(EXTRA_SLOT_ID, -1)
        if (slotId < 0) return
        ContextCompat.startForegroundService(context, PostingService.slotIntent(context, slotId))
    }

    companion object {
        const val EXTRA_SLOT_ID = "slotId"
    }
}

/** Daily planning at dailyPlanTime and the end-of-day summary at summaryTime. */
class DailyAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = (context.applicationContext as MediaManagerApp).container
        async {
            when (intent.action) {
                ACTION_PLAN -> c.replanToday()
                ACTION_SUMMARY -> {
                    c.summaryNotifier.postDailySummary()
                    c.alarms.armDaily()
                }
            }
        }
    }

    companion object {
        const val ACTION_PLAN = "com.mediamanager.PLAN"
        const val ACTION_SUMMARY = "com.mediamanager.SUMMARY"
    }
}

/** Reboot, app update, time or time-zone change: re-plan the rest of today and set all alarms again. */
class RescheduleReceiver : BroadcastReceiver() {
    private val actions = setOf(
        Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
    )

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in actions) return
        val c = (context.applicationContext as MediaManagerApp).container
        async { c.replanToday() }
    }
}
