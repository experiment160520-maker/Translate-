package app.kotobalens

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import app.kotobalens.data.Preferences
import app.kotobalens.data.ThemeChoice
import app.kotobalens.ui.screens.GlossaryScreen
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = Preferences(applicationContext)

        setContent {
            var theme by remember { mutableStateOf(preferences.theme) }
            var source by remember { mutableStateOf(preferences.sourceLanguage) }
            var tab by rememberSaveable { mutableStateOf(Tab.HOME) }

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
            BackHandler(enabled = tab != Tab.HOME) { tab = Tab.HOME }

            KotobaTheme(dark) {
                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            Tab.entries.forEach { item ->
                                NavigationBarItem(
                                    selected = tab == item,
                                    onClick = { tab = item },
                                    icon = { Icon(painterResource(item.icon), contentDescription = null) },
                                    label = { Text(item.label, maxLines = 1) },
                                )
                            }
                        }
                    },
                ) { insets ->
                    Box(Modifier.padding(insets)) {
                        Crossfade(targetState = tab, label = "screen") { current ->
                            when (current) {
                                Tab.HOME -> HomeScreen(
                                    source = source,
                                    onSourceChange = { source = it; preferences.sourceLanguage = it },
                                    onOpenLive = { tab = Tab.LIVE },
                                    onOpenManga = { tab = Tab.MANGA },
                                )
                                Tab.LIVE -> LiveScreen()
                                Tab.MANGA -> MangaScreen()
                                Tab.GLOSSARY -> GlossaryScreen()
                                Tab.SETTINGS -> SettingsScreen(theme) { theme = it; preferences.theme = it }
                            }
                        }
                    }
                }
            }
        }
    }
}
