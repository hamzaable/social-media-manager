package com.mediamanager.posting

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import com.mediamanager.MediaManagerApp
import com.mediamanager.summary.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger

/** Foreground service that runs posting attempts one at a time and stops itself when idle. */
class PostingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Mutex()
    private val pending = AtomicInteger(0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val c = (application as MediaManagerApp).container
        ServiceCompat.startForeground(
            this, Notifier.ID_POSTING, c.notifier.postingNotification("Posting…"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        val slotId = intent?.getLongExtra(EXTRA_SLOT_ID, -1) ?: -1
        val manual = intent?.getBooleanExtra(EXTRA_MANUAL, false) ?: false
        val videoId = intent?.getLongExtra(EXTRA_VIDEO_ID, -1) ?: -1
        val accountId = intent?.getLongExtra(EXTRA_ACCOUNT_ID, -1) ?: -1
        pending.incrementAndGet()
        scope.launch {
            queue.withLock {
                val pm = getSystemService(PowerManager::class.java)
                val s = c.db.settingsDao().get()
                val cpu = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MediaManager:run")
                val timeout = s.runLockMinutes * 60_000L
                cpu.acquire(timeout)
                try {
                    if (videoId >= 0 && accountId >= 0) c.runner.postVideoNow(accountId, videoId)
                    else if (slotId >= 0) c.runner.runSlot(slotId, manual)
                } finally {
                    if (cpu.isHeld) cpu.release()
                }
            }
            if (pending.decrementAndGet() == 0) stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_SLOT_ID = "slotId"
        private const val EXTRA_MANUAL = "manual"
        private const val EXTRA_VIDEO_ID = "videoId"
        private const val EXTRA_ACCOUNT_ID = "accountId"

        fun videoIntent(context: Context, accountId: Long, videoId: Long) =
            Intent(context, PostingService::class.java).putExtra(EXTRA_ACCOUNT_ID, accountId).putExtra(EXTRA_VIDEO_ID, videoId)

        fun slotIntent(context: Context, slotId: Long, manual: Boolean = false) =
            Intent(context, PostingService::class.java).putExtra(EXTRA_SLOT_ID, slotId).putExtra(EXTRA_MANUAL, manual)
    }
}
