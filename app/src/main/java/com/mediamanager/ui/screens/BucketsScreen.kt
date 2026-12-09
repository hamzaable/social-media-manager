package com.mediamanager.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mediamanager.data.db.BucketEntity
import com.mediamanager.ui.InfoCard
import com.mediamanager.ui.LocalApp
import com.mediamanager.ui.LocalContainer
import com.mediamanager.ui.Muted
import com.mediamanager.ui.write
import java.time.Instant

@Composable
fun BucketsScreen(nav: NavController) {
    val c = LocalContainer.current
    val app = LocalApp.current
    val buckets by c.db.bucketDao().observeAll().collectAsStateWithLifecycle(emptyList())
    val counts by c.db.bucketDao().observeCounts().collectAsStateWithLifecycle(emptyList())
    val byBucket = counts.associateBy { it.bucketId }
    var newName by remember { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Button(onClick = { newName = "" }, modifier = Modifier.padding(vertical = 8.dp)) { Text("New bucket") }
            if (buckets.isEmpty()) Muted("A bucket is a group of videos. Link it to one or more accounts on the Accounts tab.")
        }
        items(buckets, key = { it.id }) { b ->
            val n = byBucket[b.id]
            InfoCard {
                Text(b.name, modifier = Modifier.clickable { nav.navigate("bucket/${b.id}") }.padding(vertical = 4.dp))
                Muted("Queued ${n?.queued ?: 0} · Posted ${n?.posted ?: 0} · Failed ${n?.failed ?: 0}")
                TextButton(onClick = { nav.navigate("bucket/${b.id}") }) { Text("Open") }
            }
        }
    }

    newName?.let { name ->
        AlertDialog(
            onDismissRequest = { newName = null },
            title = { Text("New bucket") },
            text = { OutlinedTextField(name, { newName = it }, label = { Text("Name") }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    app.write { c.db.bucketDao().insert(BucketEntity(name = name.trim(), createdAt = Instant.now())) }
                    newName = null
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { newName = null }) { Text("Cancel") } },
        )
    }
}
