package app.kotobalens.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.kotobalens.data.History
import app.kotobalens.data.Preferences
import app.kotobalens.ui.Panel
import app.kotobalens.ui.ScreenColumn

@Composable
fun HistoryScreen(history: History, preferences: Preferences) {
    val context = LocalContext.current
    var keep by remember { mutableStateOf(preferences.keepHistory) }
    var items by remember { mutableStateOf(history.all()) }
    var confirm by remember { mutableStateOf(false) }

    ScreenColumn("History", "Off unless you turn it on. Kept on this phone only.") {
        Panel {
            Text("Keep translation history", style = MaterialTheme.typography.titleMedium)
            Text(
                "Saves the text of up to 300 translations, never pictures. Turning this off stops new " +
                    "entries; use Delete all to remove old ones.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Switch(keep, { keep = it; preferences.keepHistory = it })
        }
        if (items.isEmpty()) {
            Text("Nothing saved.")
        } else if (confirm) {
            Text("Delete all saved translations?")
            TextButton(onClick = { history.clear(); items = emptyList(); confirm = false }) { Text("Yes, delete") }
            TextButton(onClick = { confirm = false }) { Text("Keep") }
        } else {
            OutlinedButton(onClick = { confirm = true }) { Text("Delete all") }
        }
        items.forEach { item ->
            Panel {
                Text(item.english, style = MaterialTheme.typography.bodyLarge)
                Text(item.original, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("text", item.original + "\n" + item.english))
                    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                }) { Text("Copy") }
            }
        }
    }
}
