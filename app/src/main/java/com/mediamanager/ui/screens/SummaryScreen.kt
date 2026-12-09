package com.mediamanager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mediamanager.summary.DaySummary
import com.mediamanager.ui.InfoCard
import com.mediamanager.ui.LocalApp
import com.mediamanager.ui.LocalContainer
import com.mediamanager.ui.Muted
import com.mediamanager.ui.Warning
import com.mediamanager.ui.write
import java.time.LocalDate

@Composable
fun SummaryScreen() {
    val c = LocalContainer.current
    val app = LocalApp.current
    var date by remember { mutableStateOf(LocalDate.now(c.clock)) }
    var refresh by remember { mutableStateOf(0) }
    val summary by produceState<DaySummary?>(null, date, refresh) { value = c.summaryBuilder.build(date) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { date = date.minusDays(1) }) { Text("‹") }
                Text(date.toString())
                OutlinedButton(onClick = { date = date.plusDays(1) }, enabled = date < LocalDate.now(c.clock)) { Text("›") }
            }
            summary?.let { s -> Text("Posted ${s.posted} · failed ${s.failed} · unknown ${s.unknown} · missed ${s.missed} · skipped ${s.skipped}", modifier = Modifier.padding(vertical = 8.dp)) }
        }
        items(summary?.accounts.orEmpty(), key = { it.accountId }) { a ->
            InfoCard {
                Text(a.handle)
                Muted("Posted ${a.posted} · unknown ${a.unknown} · missed ${a.missed}")
                a.failed.forEach { Warning("Failed: $it") }
                a.skipped.forEach { Muted("Skipped: $it") }
                if (a.unknown > 0) Warning("Check the TikTok profile by hand for the ${a.unknown} unknown post(s)")
                if (a.wrongAccount > 0) Warning("${a.wrongAccount} post(s) went to the wrong account")
                if (a.lowOnVideos) Warning("Only ${a.videosLeft} videos left")
                a.pausedReason?.let { reason ->
                    Warning("Paused: $reason")
                    OutlinedButton(onClick = {
                        app.write {
                            c.db.accountDao().get(a.accountId)?.let { c.db.accountDao().update(it.copy(pausedUntil = null, pauseReason = null)) }
                            c.replanToday()
                            refresh++
                        }
                    }) { Text("Resume") }
                }
            }
        }
    }
}
