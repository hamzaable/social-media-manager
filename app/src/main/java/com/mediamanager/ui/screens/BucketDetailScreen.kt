package com.mediamanager.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mediamanager.data.db.VideoEntity
import com.mediamanager.data.db.ResultKind
import com.mediamanager.data.db.VideoLocation
import com.mediamanager.data.storage.FolderImport
import com.mediamanager.data.storage.FolderVideo
import com.mediamanager.ui.InfoCard
import com.mediamanager.ui.LocalApp
import com.mediamanager.ui.LocalContainer
import com.mediamanager.ui.Muted
import com.mediamanager.ui.VideoThumb
import com.mediamanager.ui.Warning
import com.mediamanager.ui.dayTime
import com.mediamanager.ui.label
import com.mediamanager.ui.write
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.io.File
import java.time.Instant

@Composable
fun BucketDetailScreen(nav: NavController, bucketId: Long) {
    val c = LocalContainer.current
    val app = LocalApp.current
    val bucket by c.db.bucketDao().observe(bucketId).collectAsStateWithLifecycle(null)
    val linked by c.db.accountDao().observeForBucket(bucketId).collectAsStateWithLifecycle(emptyList())
    var tab by remember { mutableIntStateOf(0) }
    val location = VideoLocation.entries[tab]
    val videos by remember(tab) { c.db.videoDao().observeByLocation(bucketId, location) }.collectAsStateWithLifecycle(emptyList())
    var message by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var folderFound by remember { mutableStateOf<Pair<List<FolderVideo>, List<String>>?>(null) }

    // Local copy so a drag moves rows immediately; saved to the database when the drag ends.
    val order = remember { mutableStateListOf<VideoEntity>() }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(videos) {
        if (!dragging) {
            order.clear()
            order.addAll(videos)
        }
    }
    val listState = rememberLazyListState()
    // Header items come first in the list, so only video rows (keys of type Long) can be moved.
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val fromIdx = order.indexOfFirst { it.id == from.key }
        val toIdx = order.indexOfFirst { it.id == to.key }
        if (fromIdx >= 0 && toIdx >= 0) order.add(toIdx, order.removeAt(fromIdx))
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        message = "Copying ${uris.size} video(s)…"
        app.write {
            var added = 0
            var duplicates = 0
            var next = c.db.videoDao().maxSortOrder(bucketId) + 1
            uris.forEach { uri ->
                val imported = runCatching { c.videos.importVideo(bucketId, uri) }.getOrNull() ?: return@forEach
                if (c.db.videoDao().countWithHash(bucketId, imported.contentHash) > 0) {
                    File(app.filesDir, "buckets/$bucketId/queued/${imported.fileName}").delete()
                    duplicates++
                } else {
                    c.db.videoDao().insert(VideoEntity(bucketId = bucketId, fileName = imported.fileName,
                        contentHash = imported.contentHash, addedAt = Instant.now(), sortOrder = next++))
                    added++
                }
            }
            message = "Added $added video(s)" + if (duplicates > 0) ", skipped $duplicates already in this bucket" else ""
            c.replanToday()
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        message = "Reading folder…"
        app.write {
            val found = runCatching { FolderImport.pair(FolderImport.list(app, tree)) }.getOrNull()
            message = if (found == null || found.first.isEmpty()) "No videos found in that folder" else null
            if (found != null && found.first.isNotEmpty()) folderFound = found
        }
    }

    fun importFolder(videos: List<FolderVideo>) {
        app.write {
            var added = 0
            var duplicates = 0
            var failed = 0
            var next = c.db.videoDao().maxSortOrder(bucketId) + 1
            videos.forEachIndexed { i, v ->
                message = "Copying ${i + 1} of ${videos.size}: ${v.name}"
                val imported = runCatching { c.videos.importVideo(bucketId, v.uri) }.getOrNull()
                if (imported == null) { failed++; return@forEachIndexed }
                if (c.db.videoDao().countWithHash(bucketId, imported.contentHash) > 0) {
                    File(app.filesDir, "buckets/$bucketId/queued/${imported.fileName}").delete()
                    duplicates++
                } else {
                    val caption = v.captionUri?.let { runCatching { FolderImport.readCaption(app, it) }.getOrNull() }.orEmpty()
                    c.db.videoDao().insert(VideoEntity(bucketId = bucketId, fileName = imported.fileName,
                        contentHash = imported.contentHash, title = v.name.substringBeforeLast('.'), caption = caption,
                        addedAt = Instant.now(), sortOrder = next++))
                    added++
                }
            }
            message = "Added $added video(s)" +
                (if (duplicates > 0) ", skipped $duplicates already in this bucket" else "") +
                (if (failed > 0) ", $failed could not be copied" else "")
            c.replanToday()
        }
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), state = listState) {
        item(key = "header") {
            Text(bucket?.name ?: "", modifier = Modifier.padding(vertical = 8.dp))
            Muted(if (linked.isEmpty()) "Not linked to any account yet" else "Feeds: " + linked.joinToString { it.expectedHandle })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                Button(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }) { Text("Add videos") }
                OutlinedButton(onClick = { folderPicker.launch(null) }) { Text("Add folder") }
                OutlinedButton(onClick = { renameText = bucket?.name.orEmpty() }) { Text("Rename") }
                OutlinedButton(onClick = { confirmDelete = true }) { Text("Delete bucket") }
            }
            Muted("Videos are copied into the app. The originals in your gallery are not touched; you can delete them.")
            message?.let { Muted(it) }
            PrimaryTabRow(selectedTabIndex = tab, modifier = Modifier.padding(top = 8.dp)) {
                VideoLocation.entries.forEachIndexed { i, l -> Tab(tab == i, { tab = i }, text = { Text(l.name.lowercase().replaceFirstChar { it.uppercase() }) }) }
            }
            if (order.isEmpty()) Muted("No videos here.")
        }
        items(order, key = { it.id }) { v ->
            if (location == VideoLocation.QUEUED) {
                ReorderableItem(reorder, key = v.id) { isDragging ->
                    VideoRow(nav, v, highlighted = isDragging) {
                        IconButton(
                            onClick = {},
                            modifier = Modifier.draggableHandle(
                                onDragStarted = { dragging = true },
                                onDragStopped = {
                                    dragging = false
                                    val updated = order.mapIndexed { i, video -> video.copy(sortOrder = i) }
                                    app.write {
                                        c.db.videoDao().updateAll(updated)
                                        c.replanToday()
                                    }
                                },
                            ),
                        ) { Icon(Icons.Filled.Menu, "Drag to reorder") }
                    }
                }
            } else {
                VideoRow(nav, v, highlighted = false, handle = null)
            }
        }
    }

    folderFound?.let { (videos, orphans) ->
        val withCaption = videos.filter { it.captionUri != null }
        val without = videos.size - withCaption.size
        AlertDialog(
            onDismissRequest = { folderFound = null },
            title = { Text("Add folder") },
            text = {
                Text("${withCaption.size} video(s) with a caption file" +
                    (if (without > 0) "\n$without video(s) without a caption file" else "") +
                    (if (orphans.isNotEmpty()) "\n${orphans.size} caption file(s) without a video (ignored)" else "") +
                    "\n\n\"Title:\" is removed from captions. Videos are added in file-number order.")
            },
            confirmButton = {
                TextButton(enabled = withCaption.isNotEmpty(), onClick = { folderFound = null; importFolder(withCaption) }) {
                    Text("Add ${withCaption.size} with caption")
                }
            },
            dismissButton = {
                Row {
                    if (without > 0) TextButton(onClick = { folderFound = null; importFolder(videos) }) { Text("Add all ${videos.size}") }
                    TextButton(onClick = { folderFound = null }) { Text("Cancel") }
                }
            },
        )
    }

    renameText?.let { name ->
        AlertDialog(
            onDismissRequest = { renameText = null },
            title = { Text("Rename bucket") },
            text = { OutlinedTextField(name, { renameText = it }, label = { Text("Name") }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    bucket?.let { b -> app.write { c.db.bucketDao().update(b.copy(name = name.trim())) } }
                    renameText = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameText = null }) { Text("Cancel") } },
        )
    }

    if (confirmDelete) {
        val blocked = linked.isNotEmpty()
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${bucket?.name ?: "bucket"}?") },
            text = {
                if (blocked) Text("Accounts still post from this bucket: ${linked.joinToString { it.expectedHandle }}. Link them to another bucket first (Accounts → Edit).")
                else Text("This deletes the bucket and every video in it (queued, posted and failed), including the copied files. It can't be undone. The log keeps its history.")
            },
            confirmButton = {
                TextButton(enabled = !blocked, onClick = {
                    confirmDelete = false
                    val b = bucket ?: return@TextButton
                    app.write {
                        val ids = c.db.videoDao().inBucket(b.id).map { it.id }
                        if (ids.isNotEmpty()) c.db.resultDao().deleteForVideos(ids)
                        c.db.videoDao().deleteInBucket(b.id)
                        c.db.bucketDao().delete(b)
                        c.videos.deleteBucketFolder(b.id)
                        c.replanToday()
                    }
                    nav.popBackStack()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun VideoRow(nav: NavController, v: VideoEntity, highlighted: Boolean, handle: (@Composable () -> Unit)?) {
    val c = LocalContainer.current
    val app = LocalApp.current
    val results by remember(v.id) { c.db.resultDao().observeForVideo(v.id) }.collectAsStateWithLifecycle(emptyList())
    Card(
        Modifier.padding(vertical = 4.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = if (highlighted) 8.dp else 0.dp),
    ) {
        Row(Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            VideoThumb(c.videos.file(v), Modifier.clickable { nav.navigate("video/${v.id}") })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).clickable { nav.navigate("video/${v.id}") }) {
                Text(v.label())
                v.caption.lineSequence().firstOrNull()?.takeIf { it.isNotBlank() && v.title.isNotBlank() }?.let { Muted(it) }
                if (v.caption.isBlank() && v.location == VideoLocation.QUEUED) Warning("No caption: tap to add one")
                Muted("Added ${v.addedAt.dayTime()}" + if (v.tags.isNotEmpty()) " · " + v.tags.joinToString(" ") { "#$it" } else "")
                if (results.isNotEmpty()) Muted(results.joinToString { it.result.name.lowercase() })
                if (v.location == VideoLocation.FAILED) {
                    // Clears FAILED results only; accounts that posted it or got "unknown" don't get it again.
                    OutlinedButton(onClick = { app.write { c.requeueToFront(v.id, notOnTikTok = false) } }) { Text("Retry") }
                }
                if (results.any { it.result == ResultKind.UNKNOWN }) {
                    Muted("Unknown: check the TikTok profile. If the video is not there, post it again.")
                    OutlinedButton(onClick = { app.write { c.requeueToFront(v.id, notOnTikTok = true) } }) { Text("Not on TikTok: post again") }
                }
            }
            handle?.invoke()
        }
    }
}
