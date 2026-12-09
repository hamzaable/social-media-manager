package com.mediamanager.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mediamanager.AppContainer
import com.mediamanager.MediaManagerApp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("no container") }
val LocalApp = staticCompositionLocalOf<MediaManagerApp> { error("no app") }

private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
private val dateTimeFmt = DateTimeFormatter.ofPattern("dd MMM HH:mm")

fun Instant.hhmm(): String = timeFmt.format(atZone(ZoneId.systemDefault()))
fun Instant.dayTime(): String = dateTimeFmt.format(atZone(ZoneId.systemDefault()))

/** Runs a database write on the app scope, so leaving the screen doesn't cancel it. */
fun MediaManagerApp.write(block: suspend () -> Unit) {
    appScope.launch { block() }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
}

@Composable
fun InfoCard(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable
fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Warning(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

@Composable
fun StatusDot(ok: Boolean?, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val (mark, color) = when (ok) {
            true -> "✓" to Color(0xFF2E7D32)
            false -> "✗" to MaterialTheme.colorScheme.error
            null -> "?" to MaterialTheme.colorScheme.onSurfaceVariant
        }
        Text(mark, color = color, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}
