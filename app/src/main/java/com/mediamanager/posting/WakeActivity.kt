package com.mediamanager.posting

import android.app.Activity
import android.app.KeyguardManager
import android.os.Bundle
import kotlinx.coroutines.CompletableDeferred

/** No visible UI: turns the screen on, asks Android to remove a Swipe/None lock screen, reports, then closes. */
class WakeActivity : Activity() {

    companion object {
        const val EXTRA_TIMEOUT_MS = "timeoutMs"

        /** Set by the runner before starting this activity; completed with true when the lock screen is gone. */
        @Volatile
        var result: CompletableDeferred<Boolean>? = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val km = getSystemService(KeyguardManager::class.java)
        km.requestDismissKeyguard(this, null)
        val timeout = intent.getLongExtra(EXTRA_TIMEOUT_MS, 5000)
        window.decorView.postDelayed({
            result?.complete(!km.isKeyguardLocked)
            finish()
        }, if (km.isKeyguardLocked) timeout else 300)
    }
}
