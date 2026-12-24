package app.kotobalens

import app.kotobalens.data.SourceLanguage
import app.kotobalens.data.choiceFrom
import org.junit.Assert.assertEquals
import org.junit.Test

class PreferencesTest {
    @Test
    fun savedChoiceIsRestored() {
        assertEquals(SourceLanguage.CHINESE, choiceFrom("CHINESE", SourceLanguage.AUTO))
    }

    @Test
    fun missingOrBrokenValueFallsBackToDefault() {
        assertEquals(SourceLanguage.AUTO, choiceFrom(null, SourceLanguage.AUTO))
        assertEquals(SourceLanguage.AUTO, choiceFrom("KLINGON", SourceLanguage.AUTO))
    }
}
