package app.kotobalens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import app.kotobalens.capture.CaptureService
import app.kotobalens.data.ThemeChoice
import app.kotobalens.ui.ImageViewModel
import app.kotobalens.ui.ModelViewModel
import app.kotobalens.ui.screens.GlossaryScreen
import app.kotobalens.ui.screens.HistoryScreen
import app.kotobalens.ui.screens.HomeScreen
import app.kotobalens.ui.screens.LiveScreen
import app.kotobalens.ui.screens.MangaScreen
import app.kotobalens.ui.screens.SettingsScreen
import app.kotobalens.ui.theme.KotobaTheme

private enum class Tab(val label: String, @DrawableRes val icon: Int) {
    HOME("Home", R.drawable.ic_home),
    LIVE("Live", R.drawable.ic_live),
    MANGA("Manga", R.drawable.ic_manga),
    GLOSSARY("Glossary", R.drawable.ic_glossary),
    SETTINGS("Settings", R.drawable.ic_settings),
}

class MainActivity : ComponentActivity() {
    private val images: ImageViewModel by viewModels()
    private val model: ModelViewModel by viewModels()

    private var running by mutableStateOf(false)
    private var overlayAllowed by mutableStateOf(false)
    private var askForOverlay by mutableStateOf(false)

    // Android's own "share your screen?" question. Nothing is captured unless the user agrees.
    private val screenConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            CaptureService.start(this, result.resultCode, data)
            running = true
            // Step out of the way so the user can open the game or book.
            moveTaskToBack(true)
        } else {
            Toast.makeText(this, "Screen sharing was not allowed.", Toast.LENGTH_SHORT).show()
        }
    }

    // The notification is only a convenience (it holds a Stop button), so either answer is fine.
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { askForScreen() }

    override fun onResume() {
        super.onResume()
        running = CaptureService.running
        overlayAllowed = Settings.canDrawOverlays(this)
    }

    private fun startOrStop() {
        if (CaptureService.running) {
            CaptureService.stop(this)
            running = false
        } else if (!Settings.canDrawOverlays(this)) {
            askForOverlay = true
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            askForScreen()
        }
    }

    private fun askForScreen() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        screenConsent.launch(
            // The whole screen, so that text positions match where the labels are drawn.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            } else {
                manager.createScreenCaptureIntent()
            },
        )
    }

    private fun openSettings(action: String) {
        startActivity(Intent(action, Uri.parse("package:$packageName")))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = (application as App).preferences

        setContent {
            var theme by remember { mutableStateOf(preferences.theme) }
            var source by remember { mutableStateOf(preferences.sourceLanguage) }
            var speed by remember { mutableStateOf(preferences.autoSpeed) }
            var glossary by remember { mutableStateOf(preferences.glossary) }
            var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
            var showHistory by rememberSaveable { mutableStateOf(false) }

            val dark = when (theme) {
                ThemeChoice.SYSTEM -> isSystemInDarkTheme()
                ThemeChoice.LIGHT -> false
                ThemeChoice.DARK -> true
            }

            // Keep the clock and battery icons readable in both themes.
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }

            // The Back button returns to Home before it leaves the app.
            BackHandler(enabled = tab != Tab.HOME || showHistory) {
                if (showHistory) showHistory = false else tab = Tab.HOME
            }

            KotobaTheme(dark) {
                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            Tab.entries.forEach { item ->
                                NavigationBarItem(
                                    selected = tab == item,
                                    onClick = { tab = item; showHistory = false },
                                    icon = { Icon(painterResource(item.icon), contentDescription = null) },
                                    label = { Text(item.label, maxLines = 1) },
                                )
                            }
                        }
                    },
                ) { insets ->
                    Box(Modifier.padding(insets)) {
                        if (showHistory) {
                            HistoryScreen((application as App).history, preferences)
                        } else Crossfade(targetState = tab, label = "screen") { current ->
                            when (current) {
                                Tab.HOME -> HomeScreen(
                                    source = source,
                                    onSourceChange = { source = it; preferences.sourceLanguage = it },
                                    modelInstalled = model.installed,
                                    overlayAllowed = overlayAllowed,
                                    running = running,
                                    onStartStop = ::startOrStop,
                                    onOpenModel = { tab = Tab.SETTINGS },
                                    onOpenManga = { tab = Tab.MANGA },
                                    onOpenHistory = { showHistory = true },
                                )
                                Tab.LIVE -> LiveScreen(
                                    running = running,
                                    speed = speed,
                                    onSpeed = { speed = it; preferences.autoSpeed = it },
                                    onStartStop = ::startOrStop,
                                )
                                Tab.MANGA -> MangaScreen(images)
                                Tab.GLOSSARY -> GlossaryScreen(glossary) { glossary = it; preferences.glossary = it }
                                Tab.SETTINGS -> SettingsScreen(
                                    theme = theme,
                                    onThemeChange = { theme = it; preferences.theme = it },
                                    preferences = preferences,
                                    model = model,
                                    overlayAllowed = overlayAllowed,
                                    onAllowOverlay = { askForOverlay = true },
                                )
                            }
                        }
                    }
                }

                if (askForOverlay) {
                    AlertDialog(
                        onDismissRequest = { askForOverlay = false },
                        title = { Text("Allow the floating button") },
                        text = {
                            Text(
                                "To show translations over other apps, turn on \"Display over other apps\" " +
                                    "for Kotoba Lens, then come back and press Start.\n\n" +
                                    "If the switch is greyed out: press App info, open the ⋮ menu, choose " +
                                    "\"Allow restricted settings\", then try again.",
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                askForOverlay = false
                                openSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                            }) { Text("Open setting") }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                askForOverlay = false
                                openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            }) { Text("App info") }
                        },
                    )
                }
            }
        }
    }
}
