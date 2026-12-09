package com.mediamanager.posting

import com.mediamanager.data.db.AppDatabase
import kotlinx.coroutines.sync.Mutex
import java.time.Clock

/** Only one run may use the screen. The time in the database lets a lock from a crashed run expire. */
class RunLock(private val db: AppDatabase, private val clock: Clock) {
    private val mutex = Mutex()

    suspend fun tryAcquire(): Boolean {
        if (!mutex.tryLock()) return false
        val s = db.settingsDao().get()
        val now = clock.instant()
        if (s.runLockHeldUntil != null && s.runLockHeldUntil.isAfter(now)) {
            mutex.unlock()
            return false
        }
        db.settingsDao().update(s.copy(runLockHeldUntil = now.plusSeconds(s.runLockMinutes * 60L)))
        return true
    }

    suspend fun release() {
        val s = db.settingsDao().get()
        db.settingsDao().update(s.copy(runLockHeldUntil = null))
        if (mutex.isLocked) mutex.unlock()
    }
}
