package app.kotobalens

import android.app.Application
import app.kotobalens.data.History
import app.kotobalens.data.Preferences
import app.kotobalens.ocr.OcrEngine
import app.kotobalens.translate.HyMtEngine
import app.kotobalens.translate.ModelStore

/** One copy of each engine, shared by the screens and the floating translator. */
class App : Application() {
    val preferences by lazy { Preferences(this) }
    val history by lazy { History(this, preferences) }
    val models by lazy { ModelStore(this) }
    val engine by lazy { HyMtEngine(this, models.file) }
    val translation by lazy { Translation(preferences, OcrEngine(this), engine, history) }
}
