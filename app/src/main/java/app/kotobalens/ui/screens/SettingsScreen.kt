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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.kotobalens.data.OcrQuality
import app.kotobalens.data.Preferences
import app.kotobalens.data.ThemeChoice
import app.kotobalens.translate.ModelStore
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
                "Can help with pronouns and tone, but is slower. The last three lines are kept in memory only.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Switch(useContext, { useContext = it; preferences.useContext = it })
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
            "This app has no internet permission, so it cannot send anything. Pictures of the screen " +
                "are read in memory and thrown away. Your settings and glossary stay on this phone. " +
                "Downloading the model is done by your browser, not by this app.",
        )
        PanelText("Permissions requested", permissions.joinToString("\n").ifEmpty { "None" })
        PanelText(
            "About",
            "Kotoba Lens 0.5.0 (test build).\n" +
                "Translation: Tencent Hy-MT3 (Apache 2.0).\n" +
                "Text reading: PaddleOCR PP-OCRv6 (Apache 2.0).\n" +
                "Engines: llama.cpp (MIT), ONNX Runtime (MIT).",
        )
    }
}

@Composable
private fun ModelPanel(model: ModelViewModel) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.import(uri)
    }

    Panel {
        Text("Translation model", style = MaterialTheme.typography.titleMedium)
        Text(if (model.installed) "Installed, ${model.sizeMb} MB." else "Not installed. Translation needs it.")
        Text("Free storage: ${model.freeMb} MB.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (model.memoryGb < 5.5f) {
            Text(
                "This phone has about ${"%.1f".format(model.memoryGb)} GB of memory. Translation may be " +
                    "slow or close other apps. Close apps you are not using.",
                color = MaterialTheme.colorScheme.error,
            )
        }
        val progress = model.progress
        if (progress != null) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text("Copying and checking the model. Keep the app open.")
        } else if (!model.installed) {
            Text(
                "1. Download ${ModelStore.RECOMMENDED_FILE} (about 1.35 GB) with your browser. " +
                    "Use Wi-Fi.\n2. Come back and press Import, then choose that file.\n" +
                    "3. Afterwards you can delete the copy in Downloads.",
            )
            OutlinedButton(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ModelStore.DOWNLOAD_PAGE)))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, "No browser found.", Toast.LENGTH_SHORT).show()
                }
            }) { Text("Open download page") }
            Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Import model file") }
        } else if (confirmDelete) {
            Text("Delete the model? You would need to import it again.")
            TextButton(onClick = { confirmDelete = false; model.delete() }) { Text("Yes, delete") }
            TextButton(onClick = { confirmDelete = false }) { Text("Keep") }
        } else {
            TextButton(onClick = { confirmDelete = true }) { Text("Delete model") }
        }
        model.message?.let { Text(it) }
    }
}
