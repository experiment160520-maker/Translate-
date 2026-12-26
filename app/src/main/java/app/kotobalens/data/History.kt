package app.kotobalens.data

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

data class HistoryItem(val time: Long, val original: String, val english: String)

/**
 * Translations the user chose to keep. Nothing is written unless history is switched on.
 * The file lives in the app's private storage and only holds text, never pictures.
 */
class History(context: Context, private val preferences: Preferences) {
    private val file = File(context.filesDir, "history.json")

    @Synchronized
    fun all(): List<HistoryItem> = runCatching {
        val array = JSONArray(file.readText())
        (0 until array.length()).map {
            val item = array.getJSONObject(it)
            HistoryItem(item.getLong("time"), item.getString("original"), item.getString("english"))
        }
    }.getOrDefault(emptyList())

    /** Newest first. Does nothing while history is off. */
    @Synchronized
    fun add(original: String, english: String) {
        if (!preferences.keepHistory) return
        val kept = all().filterNot { it.original == original }.take(LIMIT - 1)
        val array = JSONArray()
        (listOf(HistoryItem(System.currentTimeMillis(), original, english)) + kept).forEach {
            array.put(JSONObject().put("time", it.time).put("original", it.original).put("english", it.english))
        }
        // A full disk must not break translating.
        runCatching { file.writeText(array.toString()) }
    }

    @Synchronized
    fun clear() {
        file.delete()
    }

    private companion object {
        const val LIMIT = 300
    }
}
