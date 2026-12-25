package app.kotobalens.core

/** Remembers recent translations in memory only, so repeated lines are instant. */
class TranslationCache(private val capacity: Int = 300) {
    private val map = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > capacity
    }

    @Synchronized fun get(key: String): String? = map[key]
    @Synchronized fun put(key: String, value: String) { map[key] = value }
    @Synchronized fun clear() = map.clear()
}
