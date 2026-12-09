package com.mediamanager.ui.screens

import android.content.ContentValues
import android.graphics.BitmapFactory
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mediamanager.data.db.AttemptResult
import com.mediamanager.ui.InfoCard
import com.mediamanager.ui.LocalApp
import com.mediamanager.ui.LocalContainer
import com.mediamanager.ui.write
import com.mediamanager.ui.Muted
import com.mediamanager.ui.Warning
import com.mediamanager.ui.dayTime
import java.io.File

@Composable
fun LogScreen(nav: NavController) {
    val c = LocalContainer.current
    val attempts by c.db.attemptDao().observeRecent().collectAsStateWithLifecycle(emptyList())
    val accounts by c.db.accountDao().observeAll().collectAsStateWithLifecycle(emptyList())
    val byId = accounts.associateBy { it.id }
    val app = LocalApp.current
    var confirmClear by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            if (attempts.isEmpty()) Muted("No attempts yet.")
            else OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.padding(vertical = 8.dp)) { Text("Clear log") }
        }
        items(attempts, key = { it.id }) { a ->
            InfoCard {
                Text(
                    "${a.startedAt.dayTime()} · ${byId[a.accountId]?.expectedHandle ?: "?"}" + if (a.dryRun) " · dry-run" else "",
                    modifier = Modifier.fillMaxWidth().clickable { nav.navigate("attempt/${a.id}") },
                )
                val label = a.result?.name?.lowercase()?.replace('_', ' ') ?: "running"
                if (a.result == AttemptResult.POSTED || a.result == AttemptResult.DRY_RUN_OK) Muted(label) else Warning(label)
                a.reason?.let { Muted(it) }
                if (a.wrongAccount) Warning("Posted from the wrong account")
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear log?") },
            text = { Text("Deletes every finished attempt with its steps and screenshots. Past days' summaries will be empty. Videos, results and the posting order are not touched.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    app.write {
                        val ids = c.db.attemptDao().finishedIds()
                        c.db.attemptDao().deleteFinished()
                        c.logs.deleteAttempts(ids)
                    }
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun AttemptDetailScreen(attemptId: Long) {
    val c = LocalContainer.current
    val ctx = LocalContext.current
    val attempt by c.db.attemptDao().observe(attemptId).collectAsStateWithLifecycle(null)
    val steps by c.db.stepLogDao().observeForAttempt(attemptId).collectAsStateWithLifecycle(emptyList())
    var message by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            attempt?.let { a ->
                Text("${a.result ?: "running"} · TikTok ${a.appVersion ?: "?"} · rules v${a.rulesVersion ?: "?"}")
                a.reason?.let { Muted(it) }
            }
            message?.let { Muted(it) }
        }
        items(steps, key = { it.id }) { s ->
            InfoCard {
                Text("${s.stepIndex}. ${s.screenId}")
                Muted(s.action)
                s.screenshotPath?.let { path ->
                    val bmp = remember(path) { BitmapFactory.decodeFile(path) }
                    bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 420.dp), contentScale = ContentScale.Fit) }
                }
                s.treePath?.let { path ->
                    TextButton(onClick = {
                        // Copies the screen's element tree to Downloads, for writing or fixing screen rules.
                        val name = "mm-attempt$attemptId-step${s.stepIndex}-${s.screenId}.json"
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, name)
                            put(MediaStore.Downloads.MIME_TYPE, "application/json")
                        }
                        val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        message = if (uri != null) {
                            ctx.contentResolver.openOutputStream(uri)?.use { it.write(File(path).readBytes()) }
                            "Saved $name to Downloads"
                        } else "Could not save to Downloads"
                    }) { Text("Export tree JSON") }
                }
            }
        }
    }
}
