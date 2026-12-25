package app.kotobalens

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import app.kotobalens.capture.CaptureService
import app.kotobalens.data.ThemeChoice
import app.kotobalens.ui.CorrectionDialog
import app.kotobalens.ui.theme.KotobaTheme

/** A small window over the game for fixing a misread character. */
class CorrectionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val index = intent.getIntExtra(EXTRA_INDEX, -1)
        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
        val theme = (application as App).preferences.theme
        setContent {
            val dark = theme == ThemeChoice.DARK || (theme == ThemeChoice.SYSTEM && isSystemInDarkTheme())
            KotobaTheme(dark) {
                CorrectionDialog(
                    initial = text,
                    onSave = {
                        CaptureService.instance?.retranslate(index, it)
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }

    companion object {
        const val EXTRA_INDEX = "index"
        const val EXTRA_TEXT = "text"
    }
}
