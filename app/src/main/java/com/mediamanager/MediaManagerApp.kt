package com.mediamanager

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant

class MediaManagerApp : Application() {
    lateinit var container: AppContainer
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val processStart = Instant.now()
        container = AppContainer(this)
        container.notifier.createChannels()
        appScope.launch {
            container.db.ensureSeeded()
            container.recovery.run(processStart)
            container.replanToday()
        }
    }
}
