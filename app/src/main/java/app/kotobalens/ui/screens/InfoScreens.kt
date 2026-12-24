package app.kotobalens.ui.screens

import androidx.compose.runtime.Composable
import app.kotobalens.ui.PanelText
import app.kotobalens.ui.ScreenColumn

@Composable
fun LiveScreen() {
    ScreenColumn("Live translation", "Planned for Phase 3. Nothing captures your screen yet.") {
        PanelText("Tap to translate", "Press the floating bubble to translate what is visible.")
        PanelText("Automatic", "Translates again when the text on screen changes.")
        PanelText("Select a region", "Draw a box around a dialogue box or speech bubble.")
    }
}

@Composable
fun MangaScreen() {
    ScreenColumn("Manga and comics", "Open an image and read it bubble by bubble.") {
        PanelText("Coming in Phase 2", "Choose a picture, recognize its text and translate it.")
        PanelText("Coming in Phase 4", "Speech bubble grouping, reading order and vertical text.")
    }
}

@Composable
fun GlossaryScreen() {
    ScreenColumn("Glossary", "Your preferred English for names and recurring words.") {
        PanelText("Coming in Phase 5", "You will save a Japanese or Chinese term with your own translation.")
    }
}
