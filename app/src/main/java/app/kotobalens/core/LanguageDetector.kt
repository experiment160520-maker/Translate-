package app.kotobalens.core

object LanguageDetector {
    private fun isKana(c: Char) = c.code in 0x3041..0x30FF && c != '・' && c != 'ー'
    private fun isHan(c: Char) = c.code in 0x3400..0x9FFF || c.code in 0xF900..0xFAFF

    /** True when the text has something to translate (not only English, numbers or symbols). */
    fun hasForeignText(text: String) = text.any { isKana(it) || isHan(it) }

    /**
     * Kana only exists in Japanese. Text made only of Chinese characters could be either,
     * so it follows the rest of the screen, and counts as Chinese when there is no kana at all.
     */
    fun detect(screenText: List<String>): Language =
        if (screenText.any { line -> line.any(::isKana) }) Language.JAPANESE else Language.CHINESE
}
