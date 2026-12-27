package app.kotobalens

import app.kotobalens.book.BookStore
import android.app.Application
import app.kotobalens.data.History
import app.kotobalens.data.Preferences
import app.kotobalens.ocr.OcrEngine
import app.kotobalens.translate.LlamaEngine
import app.kotobalens.translate.ModelKind
import app.kotobalens.translate.ModelStore

/** One copy of each engine, shared by the screens and the floating translator. */
class App : Application() {
    val books by lazy { BookStore(this) }
    val preferences by lazy { Preferences(this) }
    val history by lazy { History(this, preferences) }
    private val stores by lazy { ModelKind.entries.associateWith { ModelStore(this, it) } }
    fun models(kind: ModelKind): ModelStore = stores.getValue(kind)
    val engine by lazy { LlamaEngine(this) { models(preferences.model).file } }
    val translation by lazy { Translation(preferences, OcrEngine(this), engine, history) }
}
