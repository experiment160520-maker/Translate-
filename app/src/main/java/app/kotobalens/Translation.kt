package app.kotobalens

import android.graphics.Bitmap
import app.kotobalens.core.Language
import app.kotobalens.core.LanguageDetector
import app.kotobalens.core.Layout
import app.kotobalens.core.Prompts
import app.kotobalens.core.TextBlock
import app.kotobalens.core.TranslationCache
import app.kotobalens.data.History
import app.kotobalens.data.Preferences
import app.kotobalens.data.SourceLanguage
import app.kotobalens.ocr.OcrEngine
import app.kotobalens.translate.ModelKind
import app.kotobalens.translate.TranslationEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The path from a picture to English: read, group into blocks, translate. */
class Translation(
    private val preferences: Preferences,
    private val ocr: OcrEngine,
    val engine: TranslationEngine,
    private val history: History,
) {
    /** How long the last new line took, to show on the menu. */
    @Volatile var lastSeconds: Float? = null
        private set

    private val cache = TranslationCache()

    // The last few lines, kept in memory only, to help with pronouns and tone.
    private val recent = ArrayDeque<String>()

    suspend fun readBlocks(image: Bitmap, manga: Boolean): List<TextBlock> {
        val lines = ocr.read(image, preferences.ocrQuality)
        return withContext(Dispatchers.Default) {
            // Bubbles are looked for in every mode, so that columns are joined the same way
            // everywhere. [manga] only chooses the reading order.
            val (bubbles, scale) = OcrEngine.grayCopy(image)
            Layout.group(lines, manga, bubbles, scale)
                .filter { LanguageDetector.hasForeignText(it.text) }
        }
    }

    fun language(texts: List<String>): Language = when (preferences.sourceLanguage) {
        SourceLanguage.JAPANESE -> Language.JAPANESE
        SourceLanguage.CHINESE -> Language.CHINESE
        SourceLanguage.AUTO -> LanguageDetector.detect(texts)
    }

    /** [fresh] skips the cache, for "translate again". */
    suspend fun translate(
        text: String,
        language: Language,
        fresh: Boolean = false,
        record: Boolean = true,
    ): String {
        val glossary = preferences.glossary
        val terms = glossary.filter { text.contains(it.source) }
        val model = preferences.model
        val key = "$model|$language|$text|$terms"
        if (!fresh) cache.get(key)?.let { return it }
        val previous = if (model == ModelKind.ACCURATE && preferences.useContext) synchronized(recent) { recent.filter { it != text } } else emptyList()
        val started = System.nanoTime()
        var english = engine.translate(
            if (model == ModelKind.FAST) Prompts.fast(text, glossary)
            else Prompts.translate(text, language, glossary, previous),
        )
        if (previous.isNotEmpty() && Prompts.repeatsInstructions(english)) {
            // Seen on a real phone: try again with the plain instruction.
            english = engine.translate(Prompts.translate(text, language, glossary, emptyList()))
        }
        lastSeconds = (System.nanoTime() - started) / 1_000_000_000f
        // A whole book would push everything else out of the history.
        if (record) history.add(text, english)
        cache.put(key, english)
        synchronized(recent) {
            recent.remove(text)
            recent.addLast(text)
            while (recent.size > 3) recent.removeFirst()
        }
        return english
    }

    fun forget() {
        cache.clear()
        synchronized(recent) { recent.clear() }
    }
}
