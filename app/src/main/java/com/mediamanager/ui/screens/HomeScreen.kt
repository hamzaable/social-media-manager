package com.mediamanager.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mediamanager.AppContainer
import com.mediamanager.data.db.SlotEntity
import com.mediamanager.data.db.SlotStatus
import com.mediamanager.data.db.VideoEntity
import com.mediamanager.ui.VideoThumb
import com.mediamanager.ui.label
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.mediamanager.posting.PostingService
import com.mediamanager.ui.InfoCard
import com.mediamanager.ui.LocalApp
import com.mediamanager.ui.LocalContainer
import com.mediamanager.ui.Muted
import com.mediamanager.ui.SectionTitle
import com.mediamanager.ui.Warning
import com.mediamanager.ui.hhmm
import com.mediamanager.ui.write
import java.time.Instant
import java.time.LocalDate

@Composable
fun HomeScreen(nav: NavController) {
    val c = LocalContainer.current
    val app = LocalApp.current
    val ctx = LocalContext.current
    val today = LocalDate.now(c.clock)
    val settings by c.db.settingsDao().observe().collectAsStateWithLifecycle(null)
    val slots by c.db.slotDao().observeForDate(today).collectAsStateWithLifecycle(emptyList())
    val accounts by c.db.accountDao().observeAll().collectAsStateWithLifecycle(emptyList())
    val platforms by c.db.platformStateDao().observeAll().collectAsStateWithLifecycle(emptyList())
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    val slotVideos by produceState(emptyMap<Long, VideoEntity>(), slots) {
        value = withContext(Dispatchers.IO) { videosForSlots(c, slots) }
    }
    val s = settings ?: return
    val problems = remember(tick, s) { c.setup.blockingProblems(s) }
    val now = Instant.now()
    val byId = accounts.associateBy { it.id }
    val next = slots.filter { it.status == SlotStatus.PLANNED && it.plannedAt.isAfter(now) }.minByOrNull { it.plannedAt }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            if (problems.isNotEmpty()) {
                InfoCard {
                    Warning("Posting is blocked until this is fixed: ${problems.first()}" + if (problems.size > 1) " (+${problems.size - 1} more)" else "")
                    Button(onClick = { nav.navigate("setup") }) { Text("Open setup") }
                }
            } else {
                TextButton(onClick = { nav.navigate("setup") }) { Text("Setup checklist: all required checks pass") }
            }
            InfoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column2(Modifier.weight(1f), "Stop all posting", if (s.stopSwitch) "On: no posts will run" else "Off: posts run as planned")
                    Switch(s.stopSwitch, { v -> app.write { c.db.settingsDao().update(s.copy(stopSwitch = v)) } })
                }
            }
            InfoCard {
                Text("Next post", style = MaterialTheme.typography.titleSmall)
                if (next == null) Muted("Nothing planned for the rest of today")
                else Text("${next.plannedAt.hhmm()} · ${byId[next.accountId]?.expectedHandle ?: "?"}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { app.write { c.replanToday() } }) { Text("Re-plan today") }
                    if (next != null) Button(onClick = {
                        app.write {
                            c.db.slotDao().update(next.copy(plannedAt = Instant.now()))
                            ContextCompat.startForegroundService(ctx, PostingService.slotIntent(ctx, next.id, manual = true))
                        }
                    }) { Text("Run next post now") }
                }
            }
            platforms.filter { it.pausedUntil?.isAfter(now) == true }.forEach { p ->
                InfoCard {
                    Warning("${p.platform} paused until ${p.pausedUntil!!.hhmm()}: ${p.pauseReason}")
                    OutlinedButton(onClick = { app.write { c.db.platformStateDao().update(p.copy(pausedUntil = null, pauseReason = null)); c.replanToday() } }) { Text("Resume") }
                }
            }
            accounts.filter { it.pausedUntil?.isAfter(now) == true }.forEach { a ->
                InfoCard {
                    Warning("${a.expectedHandle} paused until ${a.pausedUntil!!.hhmm()}: ${a.pauseReason}")
                    OutlinedButton(onClick = { app.write { c.db.accountDao().update(a.copy(pausedUntil = null, pauseReason = null)); c.replanToday() } }) { Text("Resume") }
                }
            }
            SectionTitle("Today")
            if (slots.isEmpty()) Muted("No posts planned today. Add a bucket with videos and an account, then Re-plan.")
        }
        items(slots, key = { it.id }) { slot ->
            val acc = byId[slot.accountId]
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(slot.plannedAt.hhmm(), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.padding(6.dp))
                val video = slotVideos[slot.id]
                if (video != null) {
                    VideoThumb(c.videos.file(video), Modifier.clickable { nav.navigate("video/${video.id}") })
                    Spacer(Modifier.padding(6.dp))
                }
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text(video?.label() ?: acc?.expectedHandle ?: "?")
                    if (video != null) Muted(acc?.expectedHandle ?: "?")
                    val text = slot.status.label + (slot.skipReason?.let { ": $it" } ?: "") +
                        if (video != null && slot.status == SlotStatus.PLANNED) " · next in line" else ""
                    if (slot.status == SlotStatus.FAILED || slot.status == SlotStatus.UNKNOWN) Warning(text) else Muted(text)
                }
            }
        }
        item {
            TextButton(onClick = { nav.navigate("summary") }, modifier = Modifier.padding(vertical = 12.dp)) { Text("Open today's summary") }
        }
    }
}

/**
 * Video per slot: the one actually used for slots that ran, and for planned slots the video next in line
 * for that account (the k-th planned slot of an account gets its k-th upcoming video). A prediction: the
 * real choice is made when the slot runs, so reordering or removing videos changes it.
 */
private suspend fun videosForSlots(c: AppContainer, slots: List<SlotEntity>): Map<Long, VideoEntity> {
    val out = mutableMapOf<Long, VideoEntity>()
    val upcoming = mutableMapOf<Long, ArrayDeque<VideoEntity>>()
    for (slot in slots.sortedBy { it.plannedAt }) {
        val video = if (slot.status == SlotStatus.PLANNED) {
            upcoming.getOrPut(slot.accountId) {
                val acc = c.db.accountDao().get(slot.accountId)
                val n = slots.count { it.accountId == slot.accountId && it.status == SlotStatus.PLANNED }
                ArrayDeque(acc?.let { c.db.videoDao().upcomingForAccount(it.id, it.bucketId, n) }.orEmpty())
            }.removeFirstOrNull()
        } else {
            c.db.attemptDao().forSlot(slot.id)?.let { c.db.videoDao().get(it.videoId) }
        }
        if (video != null) out[slot.id] = video
    }
    return out
}

@Composable
private fun Column2(modifier: Modifier, title: String, subtitle: String) {
    androidx.compose.foundation.layout.Column(modifier) {
        Text(title)
        Muted(subtitle)
    }
}
