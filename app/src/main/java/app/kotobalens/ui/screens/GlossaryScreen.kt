package app.kotobalens.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.kotobalens.core.GlossaryEntry
import app.kotobalens.ui.Panel
import app.kotobalens.ui.ScreenColumn

@Composable
fun GlossaryScreen(entries: List<GlossaryEntry>, onChange: (List<GlossaryEntry>) -> Unit) {
    var source by rememberSaveable { mutableStateOf("") }
    var english by rememberSaveable { mutableStateOf("") }
    ScreenColumn("Glossary", "Your preferred English for names and recurring words.") {
        Panel {
            OutlinedTextField(
                source, { source = it }, label = { Text("Japanese or Chinese") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                english, { english = it }, label = { Text("English") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Button(
                enabled = source.isNotBlank() && english.isNotBlank(),
                onClick = {
                    val entry = GlossaryEntry(source.trim(), english.trim())
                    onChange(entries.filter { it.source != entry.source } + entry)
                    source = ""
                    english = ""
                },
            ) { Text("Save word") }
        }
        entries.forEach { entry ->
            Panel {
                Text("${entry.source}  →  ${entry.english}")
                TextButton(onClick = { onChange(entries - entry) }) { Text("Delete") }
            }
        }
    }
}
