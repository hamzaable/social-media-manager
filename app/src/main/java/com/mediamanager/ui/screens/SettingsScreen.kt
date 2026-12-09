package com.mediamanager.ui.screens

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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediamanager.data.SettingSpec
import com.mediamanager.data.SettingsSpec
import com.mediamanager.data.db.Platform
import com.mediamanager.data.db.SettingsEntity
import com.mediamanager.ui.LocalApp
import com.mediamanager.ui.LocalContainer
import com.mediamanager.ui.Muted
import com.mediamanager.ui.TimeField
import com.mediamanager.ui.SectionTitle
import com.mediamanager.ui.Warning
import com.mediamanager.ui.write

@Composable
fun SettingsScreen() {
    val c = LocalContainer.current
    val app = LocalApp.current
    val settings by c.db.settingsDao().observe().collectAsStateWithLifecycle(null)
    val platforms by c.db.platformStateDao().observeAll().collectAsStateWithLifecycle(emptyList())
    val texts = remember { mutableStateMapOf<String, String>() }
    var gapText by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var rulesInfo by remember { mutableStateOf(rulesSummary(c.rules.load(Platform.TIKTOK).let { it.rulesVersion to it.supportedAppVersions })) }
    val s = settings ?: return
    val tiktok = platforms.firstOrNull { it.platform == Platform.TIKTOK }

    LaunchedEffect(s) {
        SettingsSpec.all.forEach { spec -> texts[spec.key] = display(spec, spec.get(s)) }
    }
    LaunchedEffect(tiktok) { tiktok?.let { gapText = it.acrossAccountGapMinutes.toString() } }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val result = c.rules.import(Platform.TIKTOK, uri)
        message = if (result.ok) "Rules imported" + if (result.warnings.isNotEmpty()) ". Warnings: " + result.warnings.joinToString("; ") else ""
        else "Not imported: " + result.errors.joinToString("; ")
        rulesInfo = rulesSummary(c.rules.load(Platform.TIKTOK).let { it.rulesVersion to it.supportedAppVersions })
    }

    val parsed = SettingsSpec.all.associate { spec -> spec.key to parse(spec, texts[spec.key].orEmpty()) }
    val gap = gapText.toIntOrNull()?.takeIf { it in 0..240 }
    val allValid = parsed.values.all { it != null } && gap != null

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Muted("Every number the app uses. The values shown are what's saved; out-of-range values can't be saved.")
            message?.let { Muted(it) }
        }
        SettingsSpec.all.groupBy { it.group }.forEach { (group, specs) ->
            item(key = "g$group") { SectionTitle(group) }
            if (group == "Planning") item(key = "gap") {
                OutlinedTextField(gapText, { gapText = it }, label = { Text("Gap between different TikTok accounts (min, 0–240)") },
                    isError = gap == null, modifier = Modifier.fillMaxWidth(), singleLine = true)
            }
            items(specs, key = { it.key }) { spec ->
                val text = texts[spec.key].orEmpty()
                if (spec.isTime) {
                    TimeField(spec.label, SettingsSpec.parseTime(text) ?: spec.get(s), { texts[spec.key] = SettingsSpec.formatTime(it) },
                        Modifier.fillMaxWidth())
                } else OutlinedTextField(
                    text, { texts[spec.key] = it },
                    label = { Text("${spec.label} (${rangeLabel(spec)})") },
                    isError = parsed[spec.key] == null,
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
            }
        }
        item(key = "lock") {
            SectionTitle("Screen")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(s.lockAfterScheduledPost, { v -> app.write { c.db.settingsDao().update(s.copy(lockAfterScheduledPost = v)) } })
                Text("  Lock the screen when a scheduled post ends")
            }
            Muted("Scheduled posts start with the screen off; this turns it off and locks it again afterwards, whatever the result. Manual runs and dry-runs leave the screen on.")
        }
        item {
            if (!allValid) Warning("Some values are out of range")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                Button(enabled = allValid, onClick = {
                    var updated: SettingsEntity = s
                    SettingsSpec.all.forEach { spec -> updated = spec.set(updated, parsed[spec.key]!!) }
                    app.write {
                        c.db.settingsDao().update(updated)
                        tiktok?.let { c.db.platformStateDao().update(it.copy(acrossAccountGapMinutes = gap!!)) }
                        c.replanToday()
                    }
                    message = "Saved"
                }) { Text("Save") }
                OutlinedButton(onClick = {
                    val defaults = SettingsEntity()
                    var reset: SettingsEntity = s
                    SettingsSpec.all.forEach { spec -> reset = spec.set(reset, spec.get(defaults)) }
                    app.write {
                        c.db.settingsDao().update(reset)
                        tiktok?.let { c.db.platformStateDao().update(it.copy(acrossAccountGapMinutes = 20)) }
                        c.replanToday()
                    }
                    message = "Reset to defaults"
                }) { Text("Reset to defaults") }
            }
            SectionTitle("TikTok screen rules")
            Muted(rulesInfo)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "*/*")) }) { Text("Import rules file") }
                OutlinedButton(onClick = {
                    c.rules.resetToBuiltIn(Platform.TIKTOK)
                    rulesInfo = rulesSummary(c.rules.load(Platform.TIKTOK).let { it.rulesVersion to it.supportedAppVersions })
                    message = "Using built-in rules"
                }) { Text("Use built-in") }
            }
        }
    }
}

private fun rulesSummary(info: Pair<Int, List<String>>) = "Rules v${info.first}, tested on TikTok ${info.second.joinToString()}"

private fun display(spec: SettingSpec, v: Int) = if (spec.isTime) SettingsSpec.formatTime(v) else v.toString()

private fun parse(spec: SettingSpec, text: String): Int? {
    val v = if (spec.isTime) SettingsSpec.parseTime(text) else text.trim().toIntOrNull()
    return v?.takeIf { it in spec.range }
}

private fun rangeLabel(spec: SettingSpec) =
    if (spec.isTime) "HH:mm" else "${spec.range.first}–${spec.range.last}${if (spec.unit.isNotEmpty()) " ${spec.unit}" else ""}"
