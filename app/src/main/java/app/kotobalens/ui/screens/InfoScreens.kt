package app.kotobalens.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.kotobalens.data.AutoSpeed
import app.kotobalens.ui.ChoiceRow
import app.kotobalens.ui.Panel
import app.kotobalens.ui.PanelText
import app.kotobalens.ui.ScreenColumn

@Composable
fun LiveScreen(running: Boolean, speed: AutoSpeed, onSpeed: (AutoSpeed) -> Unit, onStartStop: () -> Unit) {
    ScreenColumn("Live translation", "A floating bubble that translates whatever is on screen.") {
        Button(onClick = onStartStop, modifier = Modifier.fillMaxWidth()) {
            Text(if (running) "Stop" else "Start")
        }
        PanelText("Tap the bubble", "Translates what is visible right now.")
        PanelText(
            "Hold the bubble",
            "Opens the menu: automatic mode, select an area, manga mode, text size, see-through, lock and stop.",
        )
        PanelText(
            "If the screen looks black",
            "Some apps block screen capture. This app does not try to get around that. " +
                "Turn the translator off in games whose rules forbid overlays.",
        )
        Panel {
            Text("Automatic mode checks for changes")
            ChoiceRow(AutoSpeed.entries, speed, { it.label }, onSpeed)
        }
    }
}
