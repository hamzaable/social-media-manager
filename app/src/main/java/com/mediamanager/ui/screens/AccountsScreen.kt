package com.mediamanager.ui.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mediamanager.data.SettingsSpec
import com.mediamanager.ui.InfoCard
import com.mediamanager.ui.LocalContainer
import com.mediamanager.ui.Muted
import com.mediamanager.ui.Warning
import com.mediamanager.ui.hhmm
import java.time.Instant

@Composable
fun AccountsScreen(nav: NavController) {
    val c = LocalContainer.current
    val accounts by c.db.accountDao().observeAll().collectAsStateWithLifecycle(emptyList())
    val buckets by c.db.bucketDao().observeAll().collectAsStateWithLifecycle(emptyList())
    val bucketName = buckets.associate { it.id to it.name }
    val now = Instant.now()

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Button(onClick = { nav.navigate("account/0") }, enabled = buckets.isNotEmpty(), modifier = Modifier.padding(vertical = 8.dp)) {
                Text("Add TikTok account")
            }
            if (buckets.isEmpty()) Muted("Create a bucket first.")
        }
        items(accounts, key = { it.id }) { a ->
            InfoCard {
                Text(a.expectedHandle + if (!a.enabled) " (disabled)" else "")
                Muted("${a.platform} · bucket ${bucketName[a.bucketId] ?: "?"}")
                Muted("${a.postsPerDay} per day, ${SettingsSpec.formatTime(a.activeFromMinute)}–${SettingsSpec.formatTime(a.activeToMinute)}, gap ${a.minGapMinutes} min")
                if (a.pausedUntil?.isAfter(now) == true) Warning("Paused until ${a.pausedUntil.hhmm()}: ${a.pauseReason}")
                a.planWarning?.let { Warning(it) }
                TextButton(onClick = { nav.navigate("account/${a.id}") }) { Text("Edit") }
            }
        }
    }
}
