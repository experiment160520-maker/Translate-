package app.kotobalens.core

/** A preferred translation saved by the user. */
data class GlossaryEntry(val source: String, val english: String)

/** Builds the instruction given to Hy-MT3, following the templates in Tencent's README. */
object Prompts {
    /** True when the model repeated its instructions instead of only translating. */
    fun repeatsInstructions(english: String): Boolean =
        INSTRUCTION_WORDS.any { english.contains(it, ignoreCase = true) }

    private val INSTRUCTION_WORDS = listOf(
        "translate the following", "background information", "[source text]", "additional explanation",
    )

    /** The Fast model (PLaMo 3 Translate) has its own format, written out as its makers publish it. */
    fun fast(text: String, glossary: List<GlossaryEntry>): String = buildString {
        fun clean(value: String) = value.replace("<|", "< |")
        append("<|plamo:tag|>dataset<|plamo:msg|>translation")
        val terms = glossary.filter { it.source.isNotBlank() && text.contains(it.source) }.take(20)
        if (terms.isNotEmpty()) {
            append("<|plamo:tag|>glossary")
            terms.forEach {
                append("<|plamo:index|>").append(clean(it.source)).append("<|plamo:item|>").append(clean(it.english))
            }
        }
        append("<|plamo:tag|>input<|plamo:msg|>").append(clean(text))
        append("<|plamo:tag|>output<|plamo:key|>lang<|plamo:val|>en<|plamo:msg|>")
    }

    fun translate(
        text: String,
        language: Language,
        glossary: List<GlossaryEntry>,
        previousLines: List<String>,
    ): String {
        val terms = glossary.filter { it.source.isNotBlank() && text.contains(it.source) }.take(20)
        return when {
            terms.isNotEmpty() -> buildString {
                append("Reference the following translations:\n")
                terms.forEach { append(it.source).append(" translates to ").append(it.english).append('\n') }
                append("\nTranslate the following text into English. Note that you must ONLY output ")
                append("the translated result without any additional explanation:\n\n")
                append(text)
            }
            previousLines.isNotEmpty() -> buildString {
                append("[Background Information]\n")
                append("Earlier ${language.englishName} lines from the same story:\n")
                previousLines.forEach { append(it).append('\n') }
                append("\nPlease translate the following text into English, taking the provided background ")
                append("information into consideration.\n\n[Source Text]\n")
                append(text)
            }
            else ->
                "Translate the following text into English. Note that you should only output " +
                    "the translated result without any additional explanation:\n\n$text"
        }
    }
}
