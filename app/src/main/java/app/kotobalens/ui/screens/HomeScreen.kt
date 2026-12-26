package app.kotobalens.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kotobalens.data.SourceLanguage
import app.kotobalens.ui.ChoiceRow
import app.kotobalens.ui.Panel
import app.kotobalens.ui.ScreenColumn

@Composable
fun HomeScreen(
    source: SourceLanguage,
    onSourceChange: (SourceLanguage) -> Unit,
    modelInstalled: Boolean,
    overlayAllowed: Boolean,
    running: Boolean,
    onStartStop: () -> Unit,
    onOpenModel: () -> Unit,
    onOpenManga: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    ScreenColumn("Kotoba Lens", "Japanese and Chinese to English, on your phone.") {
        Panel {
            Text("TRANSLATE FROM", style = MaterialTheme.typography.labelSmall)
            ChoiceRow(SourceLanguage.entries, source, { it.label }, onSourceChange)
            Text("Into English", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(onClick = onStartStop, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(if (running) "Stop screen translation" else "Start screen translation")
        }
        Panel {
            Text("Status", style = MaterialTheme.typography.titleMedium)
            Text(if (running) "Screen translation is running." else "Screen translation is off.")
            Text("Text reading: ready, Japanese and Chinese")
            Text(if (modelInstalled) "Translation model: installed" else "Translation model: not installed yet")
            Text(if (overlayAllowed) "Floating window: allowed" else "Floating window: not allowed yet")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!modelInstalled) {
                OutlinedButton(onClick = onOpenModel, modifier = Modifier.weight(1f)) { Text("Add model") }
            }
            OutlinedButton(onClick = onOpenManga, modifier = Modifier.weight(1f)) { Text("Translate a picture") }
        }
        OutlinedButton(onClick = onOpenHistory, modifier = Modifier.fillMaxWidth()) { Text("History") }
    }
}
