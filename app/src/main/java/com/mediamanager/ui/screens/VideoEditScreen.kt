package com.mediamanager.ui.screens

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.mediamanager.posting.PostingService
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mediamanager.automation.CaptionBuilder
import com.mediamanager.data.db.Platform
import com.mediamanager.ui.LocalApp
import com.mediamanager.ui.LocalContainer
import com.mediamanager.ui.Muted
import com.mediamanager.ui.SectionTitle
import com.mediamanager.ui.Warning
import com.mediamanager.ui.write
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun VideoEditScreen(nav: NavController, videoId: Long) {
    val c = LocalContainer.current
    val app = LocalApp.current
    val video by c.db.videoDao().observe(videoId).collectAsStateWithLifecycle(null)
    val results by c.db.resultDao().observeForVideo(videoId).collectAsStateWithLifecycle(emptyList())
    val accounts by c.db.accountDao().observeAll().collectAsStateWithLifecycle(emptyList())
    var title by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var pickAccount by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val v = video ?: return
    LaunchedEffect(v.id) {
        if (!loaded) {
            title = v.title
            caption = v.caption
            tags = v.tags.joinToString(" ")
            loaded = true
        }
    }
    val thumb by produceState<Bitmap?>(null, v.id, v.location) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                MediaMetadataRetriever().use { r ->
                    r.setDataSource(c.videos.file(v).absolutePath)
                    r.getFrameAtTime(1_000_000)
                }
            }.getOrNull()
        }
    }
    val tagList = tags.split(' ', ',', '\n').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }
    val limit = remember { c.rules.load(Platform.TIKTOK).captionMaxLength }
    val length = CaptionBuilder.tiktok(caption, tagList).length
    val tooLong = length > limit

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().height(220.dp), contentScale = ContentScale.Fit) }
        OutlinedTextField(title, { title = it }, label = { Text("Title (not used on TikTok)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(caption, { caption = it }, label = { Text("Caption") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
        OutlinedTextField(tags, { tags = it }, label = { Text("Tags (space or comma separated, # optional)") }, modifier = Modifier.fillMaxWidth())
        if (tooLong) Warning("TikTok text is $length characters; the limit is $limit") else Muted("TikTok text: $length / $limit characters")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !tooLong, onClick = {
                app.write { c.db.videoDao().update(v.copy(title = title.trim(), caption = caption.trim(), tags = tagList)) }
                nav.popBackStack()
            }) { Text("Save") }
            OutlinedButton(onClick = { pickAccount = true }) { Text("Post now") }
            OutlinedButton(onClick = { confirmRemove = true }) { Text("Remove video") }
        }
        SectionTitle("Results per account")
        if (results.isEmpty()) Muted("Not posted to any account yet")
        val byId = accounts.associateBy { it.id }
        results.forEach { r -> Text("${byId[r.accountId]?.expectedHandle ?: "account ${r.accountId}"}: ${r.result.name.lowercase()}") }
        Muted("Folder: ${v.location.name.lowercase()}")
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove video?") },
            text = {
                Text("The video file and its results are deleted from this app. Videos already on TikTok stay there." +
                    if (results.isNotEmpty()) "\n\nIf you add the same file again later, the app will not know it was posted." else "")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    app.write {
                        c.db.resultDao().deleteForVideos(listOf(v.id))
                        c.videos.delete(v)
                        c.db.videoDao().delete(v)
                        c.replanToday()
                    }
                    nav.popBackStack()
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }

    if (pickAccount) {
        val resultFor = results.associateBy { it.accountId }
        AlertDialog(
            onDismissRequest = { pickAccount = false },
            title = { Text("Post now to which account?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (accounts.isEmpty()) Muted("No accounts yet. Add one on the Accounts tab.")
                    Muted("Saves any caption changes first. TikTok opens right away; don't touch the tablet until it is done.")
                    accounts.forEach { a ->
                        val done = resultFor[a.id]
                        TextButton(enabled = done == null && !tooLong, onClick = {
                            pickAccount = false
                            app.write {
                                c.db.videoDao().update(v.copy(title = title.trim(), caption = caption.trim(), tags = tagList))
                                ContextCompat.startForegroundService(ctx, PostingService.videoIntent(ctx, a.id, v.id))
                            }
                        }) {
                            Text(a.expectedHandle + (done?.let { " (already ${it.result.name.lowercase()})" } ?: ""))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pickAccount = false }) { Text("Cancel") } },
        )
    }
}
