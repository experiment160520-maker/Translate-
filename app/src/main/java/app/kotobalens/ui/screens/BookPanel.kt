package app.kotobalens.ui.screens

import android.Manifest
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.kotobalens.App
import app.kotobalens.book.BookService
import app.kotobalens.ui.Panel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Translate a whole ZIP or CBZ and save a copy that any comic reader can open. */
@Composable
fun BookPanel() {
    val context = LocalContext.current
    val books = (context.applicationContext as App).books
    val state by BookService.state.collectAsState()
    val scope = rememberCoroutineScope()
    var changes by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }

    LaunchedEffect(changes, state) {
        withContext(Dispatchers.IO) {
            name = books.name
            done = if (name == null) 0 else books.done()
            total = if (name == null) 0 else runCatching { books.pages().size }.getOrDefault(0)
        }
    }

    fun run(label: String, finished: String?, work: () -> Unit) {
        busy = label
        message = null
        scope.launch {
            message = try {
                withContext(Dispatchers.IO) { work() }
                finished
            } catch (e: Exception) {
                e.message ?: "That did not work."
            }
            busy = null
            changes++
        }
    }

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        BookService.start(context)
    }
    fun start() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            BookService.start(context)
        }
    }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            run("Copying the book…", null) {
                val displayName = context.contentResolver
                    .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                BookService.state.value = app.kotobalens.book.BookState()
                books.import(uri, displayName ?: "book.cbz")
            }
        }
    }
    val save = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) run("Saving…", "Saved. Open it with any comic reader.") { books.export(uri) }
    }

    Panel {
        Text("Translate a whole book", style = MaterialTheme.typography.titleMedium)
        val title = name
        val working = busy
        if (working != null) {
            Text(working)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else if (title == null) {
            Text(
                "Choose a ZIP or CBZ. You get a new CBZ with English on the pages. Your file is not changed.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { open.launch(arrayOf("*/*")) }) { Text("Choose ZIP or CBZ") }
        } else {
            Text("$title: $done of $total pages done.")
            if (total > 0) LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
            if (state.running) {
                Text(
                    "You can leave the app. Keep the phone charged; this takes a while.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { BookService.stop(context) }) { Text("Stop") }
            } else {
                if (total > 0 && done >= total) {
                    Button(onClick = { save.launch(title.substringBeforeLast('.') + " English.cbz") }) {
                        Text("Save translated CBZ")
                    }
                } else {
                    Button(onClick = { start() }) { Text(if (done == 0) "Start translating" else "Continue") }
                }
                TextButton(onClick = { run("Removing…", null) { books.discard() } }) {
                    Text("Remove from the app")
                }
            }
        }
        if (state.skipped > 0) Text("${state.skipped} lines could not be translated and were left as they were.")
        (state.error ?: message)?.let { Text(it) }
    }
}
