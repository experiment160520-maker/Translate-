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
    onOpenLive: () -> Unit,
    onOpenManga: () -> Unit,
) {
    ScreenColumn("Kotoba Lens", "Japanese and Chinese to English, on your phone.") {
        Panel {
            Text("TRANSLATE FROM", style = MaterialTheme.typography.labelSmall)
            ChoiceRow(SourceLanguage.entries, source, { it.label }, onSourceChange)
            Text("Into English", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Panel {
            Text("Status", style = MaterialTheme.typography.titleMedium)
            Text("Foundation build. Translation is not built yet.")
            Text("Text recognition model: not added (Phase 2)")
            Text("Translation model: not added (Phase 2)")
        }
        Button(
            onClick = {},
            enabled = false,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Start translation (Phase 3)") }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onOpenLive, modifier = Modifier.weight(1f)) { Text("Live modes") }
            OutlinedButton(onClick = onOpenManga, modifier = Modifier.weight(1f)) { Text("Manga") }
        }
    }
}
