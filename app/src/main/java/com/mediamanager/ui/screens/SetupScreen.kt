package com.mediamanager.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediamanager.ui.InfoCard
import com.mediamanager.ui.LocalApp
import com.mediamanager.ui.LocalContainer
import com.mediamanager.ui.Muted
import com.mediamanager.ui.StatusDot
import com.mediamanager.ui.write

@Composable
fun SetupScreen() {
    val c = LocalContainer.current
    val app = LocalApp.current
    val ctx = LocalContext.current
    val settings by c.db.settingsDao().observe().collectAsStateWithLifecycle(null)
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val s = settings ?: return

    // Save the tablet language the first time Setup is opened.
    LaunchedEffect(s.setupLanguage) {
        if (s.setupLanguage == null) app.write { c.db.settingsDao().update(s.copy(setupLanguage = c.setup.currentLanguage())) }
    }
    val checks = remember(tick, s) { c.setup.all(s) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Muted("Posting stays off until every check marked ✗ is fixed. Checks marked ? can't be read by the app: tick them once you've done them.")
        }
        items(checks, key = { it.id }) { check ->
            InfoCard {
                StatusDot(check.ok, check.label)
                if (check.detail.isNotEmpty()) Muted(check.detail)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    when (check.id) {
                        "battery" -> if (check.ok != true) Button(onClick = {
                            ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                        }) { Text("Allow") }
                        "notifications" -> if (check.ok != true) Button(onClick = {
                            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }) { Text("Allow") }
                        "language" -> if (check.ok == false) OutlinedButton(onClick = {
                            app.write { c.db.settingsDao().update(s.copy(setupLanguage = c.setup.currentLanguage())) }
                        }) { Text("Accept current language") }
                        "autoupdate" -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(s.confirmedAutoUpdateOff, { v -> app.write { c.db.settingsDao().update(s.copy(confirmedAutoUpdateOff = v)) } })
                            Text("Done")
                        }
                        "autostart" -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(s.confirmedAutostart, { v -> app.write { c.db.settingsDao().update(s.copy(confirmedAutostart = v)) } })
                            Text("Done")
                        }
                        else -> check.fix?.let { fix ->
                            if (check.ok != true) Button(onClick = { ctx.startActivity(fix) }) { Text("Open settings") }
                        }
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = { tick++ }, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text("Check again") }
        }
    }
}
