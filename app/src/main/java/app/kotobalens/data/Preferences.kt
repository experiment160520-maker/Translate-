package app.kotobalens.data

import android.content.Context

enum class ThemeChoice(val label: String) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark")
}

enum class SourceLanguage(val label: String) {
    AUTO("Auto"), JAPANESE("Japanese"), CHINESE("Chinese")
}

/** Turns a saved word back into a choice. Unknown or missing values give the default. */
inline fun <reified T : Enum<T>> choiceFrom(saved: String?, default: T): T =
    enumValues<T>().firstOrNull { it.name == saved } ?: default

/** Small settings, saved only on this phone. No screen text is ever stored here. */
class Preferences(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var theme: ThemeChoice
        get() = choiceFrom(store.getString("theme", null), ThemeChoice.SYSTEM)
        set(value) = store.edit().putString("theme", value.name).apply()

    var sourceLanguage: SourceLanguage
        get() = choiceFrom(store.getString("source", null), SourceLanguage.AUTO)
        set(value) = store.edit().putString("source", value.name).apply()
}
