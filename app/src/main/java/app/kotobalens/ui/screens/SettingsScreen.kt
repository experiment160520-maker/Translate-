package app.kotobalens.ui.screens

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.kotobalens.data.ThemeChoice
import app.kotobalens.ui.ChoiceRow
import app.kotobalens.ui.Panel
import app.kotobalens.ui.PanelText
import app.kotobalens.ui.ScreenColumn

@Composable
fun SettingsScreen(theme: ThemeChoice, onThemeChange: (ThemeChoice) -> Unit) {
    val context = LocalContext.current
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
    }

    ScreenColumn("Settings", "Appearance and privacy.") {
        Panel {
            Text("Theme", style = MaterialTheme.typography.titleMedium)
            ChoiceRow(ThemeChoice.entries, theme, { it.label }, onThemeChange)
        }
        PanelText(
            "Permissions requested",
            if (permissions.isEmpty()) "None. This build cannot use the internet or see your screen."
            else permissions.joinToString("\n"),
        )
        PanelText(
            "Privacy",
            "This build reads no screen content and sends nothing. It saves only your theme and language choice.",
        )
        PanelText("About", "Kotoba Lens 0.1.0, foundation build.")
    }
}
