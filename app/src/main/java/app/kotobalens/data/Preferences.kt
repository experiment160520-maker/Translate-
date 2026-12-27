package app.kotobalens.data

import android.content.Context
import app.kotobalens.core.Box
import app.kotobalens.core.GlossaryEntry
import app.kotobalens.translate.ModelKind
import org.json.JSONArray
import org.json.JSONObject

enum class ThemeChoice(val label: String) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark")
}

enum class SourceLanguage(val label: String) {
    AUTO("Auto"), JAPANESE("Japanese"), CHINESE("Chinese")
}

/** How large a copy of the picture the text finder looks at. */
enum class OcrQuality(val label: String, val shortSide: Int, val longSide: Int) {
    FAST("Fast", 544, 1600), BALANCED("Balanced", 736, 2208), ACCURATE("Accurate", 960, 2560)
}

/** How often automatic mode looks for a change. */
enum class AutoSpeed(val label: String, val intervalMs: Long) {
    SAVER("Battery saver", 1500), BALANCED("Balanced", 800), FAST("Fast", 450)
}

/** Turns a saved word back into a choice. Unknown or missing values give the default. */
inline fun <reified T : Enum<T>> choiceFrom(saved: String?, default: T): T =
    enumValues<T>().firstOrNull { it.name == saved } ?: default

/** Settings, saved only on this phone. Screen text is never stored here. */
class Preferences(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun put(key: String, value: String) = store.edit().putString(key, value).apply()

    var model: ModelKind
        get() = choiceFrom(store.getString("model", null), ModelKind.ACCURATE)
        set(value) = put("model", value.name)

    var theme: ThemeChoice
        get() = choiceFrom(store.getString("theme", null), ThemeChoice.SYSTEM)
        set(value) = put("theme", value.name)

    var sourceLanguage: SourceLanguage
        get() = choiceFrom(store.getString("source", null), SourceLanguage.AUTO)
        set(value) = put("source", value.name)

    var ocrQuality: OcrQuality
        get() = choiceFrom(store.getString("quality", null), OcrQuality.BALANCED)
        set(value) = put("quality", value.name)

    var autoSpeed: AutoSpeed
        get() = choiceFrom(store.getString("speed", null), AutoSpeed.BALANCED)
        set(value) = put("speed", value.name)

    var useContext: Boolean
        get() = store.getBoolean("context", false)
        set(value) = store.edit().putBoolean("context", value).apply()

    /** Draw translations on top of the original text instead of in a list. */
    var onPage: Boolean
        get() = store.getBoolean("onPage", true)
        set(value) = store.edit().putBoolean("onPage", value).apply()

    var keepHistory: Boolean
        get() = store.getBoolean("history", false)
        set(value) = store.edit().putBoolean("history", value).apply()

    var mangaOrder: Boolean
        get() = store.getBoolean("manga", false)
        set(value) = store.edit().putBoolean("manga", value).apply()

    var overlayOpacity: Float
        get() = store.getFloat("opacity", 0.95f)
        set(value) = store.edit().putFloat("opacity", value).apply()

    var overlayTextSize: Float
        get() = store.getFloat("textSize", 15f)
        set(value) = store.edit().putFloat("textSize", value).apply()

    var overlayLocked: Boolean
        get() = store.getBoolean("locked", false)
        set(value) = store.edit().putBoolean("locked", value).apply()

    var overlayExpanded: Boolean
        get() = store.getBoolean("expanded", false)
        set(value) = store.edit().putBoolean("expanded", value).apply()

    /** The part of the screen to translate, or null for all of it. */
    var region: Box?
        get() = store.getString("region", null)?.split(',')?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 4 }?.let { Box(it[0], it[1], it[2], it[3]) }
        set(value) = if (value == null) {
            store.edit().remove("region").apply()
        } else {
            put("region", "${value.left},${value.top},${value.right},${value.bottom}")
        }

    var glossary: List<GlossaryEntry>
        get() {
            val array = JSONArray(store.getString("glossary", "[]"))
            return (0 until array.length()).map {
                val item = array.getJSONObject(it)
                GlossaryEntry(item.getString("source"), item.getString("english"))
            }
        }
        set(value) {
            val array = JSONArray()
            value.forEach { array.put(JSONObject().put("source", it.source).put("english", it.english)) }
            put("glossary", array.toString())
        }
}
