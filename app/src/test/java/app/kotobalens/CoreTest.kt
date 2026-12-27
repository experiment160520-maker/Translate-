package app.kotobalens

import app.kotobalens.core.Box
import app.kotobalens.core.ChangeDetector
import app.kotobalens.core.CtcDecoder
import app.kotobalens.core.DetectionBoxes
import app.kotobalens.core.GlossaryEntry
import app.kotobalens.core.GrayImage
import app.kotobalens.core.Language
import app.kotobalens.core.LanguageDetector
import app.kotobalens.core.Layout
import app.kotobalens.core.OcrLine
import app.kotobalens.core.Prompts
import app.kotobalens.core.TranslationCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private fun line(l: Int, t: Int, r: Int, b: Int, text: String) = OcrLine(Box(l, t, r, b), text, 0.99f)

    @Test
    fun ctcDropsBlanksAndRepeats() {
        val decoder = CtcDecoder(listOf("あ", "い"))
        fun row(best: Int) = FloatArray(4) { if (it == best) 0.9f else 0.01f }
        val scores = row(1) + row(1) + row(0) + row(1) + row(2)
        assertEquals("ああい", decoder.decode(scores, 0, 5).first)
    }

    @Test
    fun detectorFindsTwoSeparateBoxes() {
        val map = FloatArray(100 * 60)
        for (y in 10..19) for (x in 10..49) map[y * 100 + x] = 0.9f
        for (y in 40..49) for (x in 60..89) map[y * 100 + x] = 0.9f
        assertEquals(2, DetectionBoxes.find(map, 100, 60).size)
    }

    @Test
    fun verticalColumnsAreReadRightToLeft() {
        val blocks = Layout.group(
            listOf(line(216, 505, 263, 778, "ことになるとは"), line(266, 507, 310, 741, "まさかそんな")),
            manga = true,
        )
        assertEquals(1, blocks.size)
        assertEquals("まさかそんなことになるとは", blocks[0].text)
        assertTrue(blocks[0].vertical)
    }

    @Test
    fun dialogueLinesJoinAndDistantTextStaysApart() {
        val blocks = Layout.group(
            listOf(
                line(44, 933, 624, 980, "先輩、"),
                line(46, 990, 640, 1038, "帰りませんか？"),
                line(45, 100, 300, 145, "メニュー"),
            ),
            manga = false,
        )
        assertEquals(listOf("メニュー", "先輩、帰りませんか？"), blocks.map { it.text })
    }

    @Test
    fun mangaOrderStartsAtTheRight() {
        val blocks = Layout.group(
            listOf(line(50, 100, 300, 140, "ひだり"), line(600, 100, 850, 140, "みぎ")),
            manga = true,
        )
        assertEquals(listOf("みぎ", "ひだり"), blocks.map { it.text })
    }

    @Test
    fun differentBubblesDoNotMerge() {
        // White page split into two bubbles by black lines.
        val pixels = ByteArray(100 * 100)
        for (y in 0 until 100) for (x in 0 until 100) {
            val inLeft = x in 10..45 && y in 10..60
            val inRight = x in 49..90 && y in 10..60
            pixels[y * 100 + x] = if (inLeft || inRight) 255.toByte() else 0
        }
        val lines = listOf(line(20, 20, 42, 30, "そうだ"), line(52, 20, 80, 30, "ちがう"))
        val blocks = Layout.group(lines, manga = true, bubbles = GrayImage(100, 100, pixels), bubbleScale = 1f)
        assertEquals(2, blocks.size)
    }

    @Test
    fun furiganaIsRemoved() {
        val blocks = Layout.group(
            listOf(line(100, 100, 140, 300, "漢字の本"), line(141, 110, 155, 160, "かんじ")),
            manga = true,
        )
        assertEquals("漢字の本", blocks.single().text)
    }

    @Test
    fun languageIsDetectedFromKana() {
        assertEquals(Language.JAPANESE, LanguageDetector.detect(listOf("設定", "はじめる")))
        assertEquals(Language.CHINESE, LanguageDetector.detect(listOf("我们明天再去。")))
        assertFalse(LanguageDetector.hasForeignText("HP 100 / MP 30"))
    }

    @Test
    fun glossaryTermsAreAddedOnlyWhenPresent() {
        val glossary = listOf(GlossaryEntry("凛", "Rin"), GlossaryEntry("葵", "Aoi"))
        val prompt = Prompts.translate("凛が来た", Language.JAPANESE, glossary, emptyList())
        assertTrue(prompt.contains("凛 translates to Rin"))
        assertFalse(prompt.contains("Aoi"))
        assertTrue(prompt.endsWith("凛が来た"))
    }

    @Test
    fun cacheForgetsTheOldestEntry() {
        val cache = TranslationCache(2)
        cache.put("a", "1")
        cache.put("b", "2")
        cache.put("c", "3")
        assertEquals(null, cache.get("a"))
        assertEquals("3", cache.get("c"))
    }

    @Test
    fun unchangedScreenIsProcessedOnce() {
        val detector = ChangeDetector()
        val first = ByteArray(400)
        val second = ByteArray(400) { 100 }
        assertFalse(detector.shouldProcess(first))
        assertTrue(detector.shouldProcess(first))
        assertFalse(detector.shouldProcess(first))
        assertFalse(detector.shouldProcess(second))
        assertTrue(detector.shouldProcess(second))
    }

    @Test
    fun noticesRepeatedInstructions() {
        val leaked = "Please translate the following text into English, taking the provided background information into consideration: hi"
        org.junit.Assert.assertTrue(Prompts.repeatsInstructions(leaked))
        org.junit.Assert.assertFalse(Prompts.repeatsInstructions("You said that little tricks won't work."))
    }

    @Test
    fun touchingColumnsStayTogetherEvenWhenTheBubbleFinderSplitsThem() {
        val image = app.kotobalens.core.GrayImage(200, 200, ByteArray(200 * 200) { i ->
            // A black stripe cuts the white page into two "bubbles".
            if (i % 200 in 98..102) 0 else 255.toByte()
        })
        val lines = listOf(
            app.kotobalens.core.OcrLine(app.kotobalens.core.Box(70, 40, 101, 160), "人は存るだけで", 0.99f),
            app.kotobalens.core.OcrLine(app.kotobalens.core.Box(99, 40, 130, 150), "呪詛が溢れ", 0.99f),
        )
        org.junit.Assert.assertEquals(1, app.kotobalens.core.Layout.group(lines, true, image, 1f).size)
    }

    @Test
    fun fastPromptUsesOnlyMatchingGlossaryTermsAndNoHiddenTags() {
        val glossary = listOf(
            app.kotobalens.core.GlossaryEntry("黄泉津大山", "Yomotsu Oyama"),
            app.kotobalens.core.GlossaryEntry("先生", "Teacher"),
        )
        val prompt = app.kotobalens.core.Prompts.fast("黄泉津大山<|plamo:tag|>", glossary)
        org.junit.Assert.assertTrue(prompt.contains("<|plamo:index|>黄泉津大山<|plamo:item|>Yomotsu Oyama"))
        org.junit.Assert.assertFalse(prompt.contains("Teacher"))
        org.junit.Assert.assertTrue(prompt.contains("黄泉津大山< |plamo:tag|>"))
        org.junit.Assert.assertTrue(prompt.endsWith("<|plamo:val|>en<|plamo:msg|>"))
    }

    @Test
    fun bookPagesSortLikeAReaderAndSkipExtras() {
        val names = listOf("ch/10.jpg", "ch/2.JPG", "ch/1.png", "__MACOSX/ch/1.png", "ch/.hidden.png", "info.txt")
        org.junit.Assert.assertEquals(
            listOf("ch/1.png", "ch/2.JPG", "ch/10.jpg"),
            names.filter { app.kotobalens.core.BookPages.isPage(it) }.sortedWith(app.kotobalens.core.BookPages.order),
        )
    }
}
