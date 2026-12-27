package app.kotobalens.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.kotobalens.data.OcrQuality
import app.kotobalens.data.Preferences
import app.kotobalens.data.ThemeChoice
import app.kotobalens.translate.ModelKind
import app.kotobalens.ui.ChoiceRow
import app.kotobalens.ui.ModelViewModel
import app.kotobalens.ui.Panel
import app.kotobalens.ui.PanelText
import app.kotobalens.ui.ScreenColumn

@Composable
fun SettingsScreen(
    theme: ThemeChoice,
    onThemeChange: (ThemeChoice) -> Unit,
    preferences: Preferences,
    model: ModelViewModel,
    overlayAllowed: Boolean,
    onAllowOverlay: () -> Unit,
) {
    val context = LocalContext.current
    var quality by remember { mutableStateOf(preferences.ocrQuality) }
    var useContext by remember { mutableStateOf(preferences.useContext) }
    // Read the real permission list from Android, so this page cannot drift from the truth.
    val permissions = remember {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
        info.requestedPermissions.orEmpty()
            // Android libraries add this private, app-only marker. It grants no access to anything.
            .filterNot { it.endsWith(".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") }
            .map { it.removePrefix("android.permission.") }
    }

    ScreenColumn("Settings", "Model, reading, appearance and privacy.") {
        ModelPanel(model)
        Panel {
            Text("Text reading quality", style = MaterialTheme.typography.titleMedium)
            ChoiceRow(OcrQuality.entries, quality, { it.label }) { quality = it; preferences.ocrQuality = it }
            Text(
                "Fast uses less power. Accurate reads small text better but is slower.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Panel {
            Text("Use earlier lines as context", style = MaterialTheme.typography.titleMedium)
            Text(
                "Accurate model only. Can help with pronouns and tone, but is slower. The last three lines are " +
                    "kept in memory only.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Switch(
                useContext,
                { useContext = it; preferences.useContext = it },
                Modifier.semantics { contentDescription = "Use earlier lines as context" },
            )
        }
        Panel {
            Text("Theme", style = MaterialTheme.typography.titleMedium)
            ChoiceRow(ThemeChoice.entries, theme, { it.label }, onThemeChange)
        }
        Panel {
            Text("Floating window", style = MaterialTheme.typography.titleMedium)
            Text(if (overlayAllowed) "Allowed." else "Not allowed yet.")
            if (!overlayAllowed) OutlinedButton(onClick = onAllowOverlay) { Text("Allow") }
        }
        PanelText(
            "Privacy",
            "No account, no advertising, no analytics and no tracking. This app has no internet " +
                "permission, so it cannot send anything.",
        )
        PanelText(
            "Your screen",
            "The screen is captured only while a session you started is running, after Android asks you. " +
                "Pictures are read in memory and thrown away. Stop the session from the floating menu or " +
                "the notification.",
        )
        PanelText(
            "What is saved on this phone",
            "Settings, your glossary, the models you import and the book you are translating, until you " +
                "remove it. History is off unless you turn it on; it keeps text only, and you can delete it all. Uninstalling the app removes everything it saved.",
        )
        PanelText(
            "Limits",
            "Downloading a model needs the internet and is done by your browser, not this app. Some apps " +
                "block screen capture, and some games do not allow floating windows: turn the overlay off " +
                "there. Translations can be wrong.",
        )
        PanelText("Permissions requested", permissions.joinToString("\n").ifEmpty { "None" })
        PanelText(
            "About",
            "Kotoba Lens 0.7.0 (test build).\n" +
                "Translation: Tencent Hy-MT3 (Apache 2.0) and PLaMo 3 Translate (PLaMo Community License).\n" +
                "Text reading: PaddleOCR PP-OCRv6 (Apache 2.0).\n" +
                "Engines: llama.cpp (MIT), ONNX Runtime (MIT).",
        )
    }
}

@Composable
private fun ModelPanel(model: ModelViewModel) {
    LaunchedEffect(Unit) { model.refresh() }
    Panel {
        Text("Translation model", style = MaterialTheme.typography.titleMedium)
        ChoiceRow(ModelKind.entries, model.choice, { it.label }) { model.choose(it) }
        Text(
            "Pick either one at any time, here or in the floating menu. Free storage: ${model.freeMb} MB.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (model.memoryGb < 5.5f) {
            Text(
                "This phone has about ${"%.1f".format(model.memoryGb)} GB of memory. Translation may be " +
                    "slow or close other apps. Close apps you are not using.",
                color = MaterialTheme.colorScheme.error,
            )
        }
        model.progress?.let { progress ->
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text("Copying and checking the model. Keep the app open.")
        }
        model.message?.let { Text(it) }
    }
    ModelKind.entries.forEach { OneModel(model, it) }
}

@Composable
private fun OneModel(model: ModelViewModel, kind: ModelKind) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.import(kind, uri)
    }
    val size = model.sizeMb(kind)

    Panel {
        Text("${kind.label} model", style = MaterialTheme.typography.titleMedium)
        Text(kind.summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(if (size != null) "Installed, $size MB." else "Not installed.")
        if (size == null) {
            Text(
                "1. Download ${kind.recommendedFile} (${kind.download}) with your browser. Use Wi-Fi.\n" +
                    "2. Come back and press Import, then choose that file.\n" +
                    "3. Afterwards you can delete the copy in Downloads.",
            )
            OutlinedButton(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(kind.downloadPage)))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, "No browser found.", Toast.LENGTH_SHORT).show()
                }
            }) { Text("Open download page") }
            Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = model.progress == null) {
                Text("Import ${kind.label} model")
            }
        } else if (confirmDelete) {
            Text("Delete this model? You would need to import it again.")
            TextButton(onClick = { confirmDelete = false; model.delete(kind) }) { Text("Yes, delete") }
            TextButton(onClick = { confirmDelete = false }) { Text("Keep") }
        } else {
            TextButton(onClick = { confirmDelete = true }) { Text("Delete ${kind.label} model") }
        }
    }
}
