package com.mediamanager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mediamanager.data.db.AccountEntity
import com.mediamanager.ui.LocalApp
import com.mediamanager.ui.LocalContainer
import com.mediamanager.ui.Muted
import com.mediamanager.ui.TimeField
import com.mediamanager.ui.Warning
import com.mediamanager.ui.write

@Composable
fun AccountEditScreen(nav: NavController, accountId: Long) {
    val c = LocalContainer.current
    val app = LocalApp.current
    val buckets by c.db.bucketDao().observeAll().collectAsStateWithLifecycle(emptyList())
    val settings by c.db.settingsDao().observe().collectAsStateWithLifecycle(null)
    var existing by remember { mutableStateOf<AccountEntity?>(null) }
    var handle by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var bucketId by remember { mutableStateOf<Long?>(null) }
    var perDay by remember { mutableStateOf("3") }
    var fromM by remember { mutableStateOf(9 * 60) }
    var toM by remember { mutableStateOf(22 * 60) }
    var gap by remember { mutableStateOf("90") }
    var enabled by remember { mutableStateOf(true) }
    var bucketMenu by remember { mutableStateOf(false) }

    LaunchedEffect(accountId) {
        if (accountId != 0L) c.db.accountDao().get(accountId)?.let { a ->
            existing = a
            handle = a.expectedHandle
            displayName = a.expectedDisplayName
            bucketId = a.bucketId
            perDay = a.postsPerDay.toString()
            fromM = a.activeFromMinute
            toM = a.activeToMinute
            gap = a.minGapMinutes.toString()
            enabled = a.enabled
        }
    }
    val s = settings
    val perDayN = perDay.toIntOrNull()
    val gapN = gap.toIntOrNull()
    val errors = buildList {
        if (handle.isBlank()) add("Enter the handle shown on the TikTok profile, e.g. @name")
        if (bucketId == null && buckets.isNotEmpty()) add("Choose a bucket")
        if (perDayN == null || perDayN < 1) add("Posts per day must be 1 or more")
        if (gapN == null || gapN < 1) add("Gap must be 1 minute or more")
        if (toM <= fromM) add("Active hours must end after they start (same day)")
    }
    val warnings = buildList {
        if (s != null && perDayN != null && perDayN > s.postsPerDayWarnAbove) add("More than ${s.postsPerDayWarnAbove} posts a day looks automated")
        if (s != null && gapN != null && gapN < s.minGapWarnBelowMinutes) add("A gap under ${s.minGapWarnBelowMinutes} minutes looks automated")
    }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(handle, { handle = it }, label = { Text("Handle on profile tab (e.g. @demo_first12)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(displayName, { displayName = it }, label = { Text("Display name in \"Video posted!\" banner (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Muted("The handle is checked before every post. The display name is checked after posting; leave it blank to skip that check.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { bucketMenu = true }) { Text("Bucket: " + (buckets.firstOrNull { it.id == bucketId }?.name ?: "choose")) }
            DropdownMenu(bucketMenu, { bucketMenu = false }) {
                buckets.forEach { b -> DropdownMenuItem(text = { Text(b.name) }, onClick = { bucketId = b.id; bucketMenu = false }) }
            }
        }
        OutlinedTextField(perDay, { perDay = it }, label = { Text("Posts per day") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeField("Active from", fromM, { fromM = it }, Modifier.weight(1f))
            TimeField("Active to", toM, { toM = it }, Modifier.weight(1f))
        }
        OutlinedTextField(gap, { gap = it }, label = { Text("Minimum gap between posts (minutes)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(enabled, { enabled = it })
            Text("  Enabled")
        }
        errors.forEach { Warning(it) }
        warnings.forEach { Warning(it) }
        Button(enabled = errors.isEmpty(), onClick = {
            val base = existing ?: AccountEntity(expectedHandle = "", bucketId = bucketId!!)
            val updated = base.copy(
                expectedHandle = handle.trim().let { if (it.startsWith("@")) it else "@$it" },
                expectedDisplayName = displayName.trim(),
                bucketId = bucketId!!,
                postsPerDay = perDayN!!,
                activeFromMinute = fromM,
                activeToMinute = toM,
                minGapMinutes = gapN!!,
                enabled = enabled,
            )
            app.write {
                if (existing == null) c.db.accountDao().insert(updated) else c.db.accountDao().update(updated)
                c.replanToday()
            }
            nav.popBackStack()
        }) { Text("Save") }
    }
}
