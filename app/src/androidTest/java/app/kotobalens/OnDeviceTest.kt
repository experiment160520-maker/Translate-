package app.kotobalens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Intent
import android.net.Uri
import app.kotobalens.book.BookService
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kotobalens.core.Language
import app.kotobalens.translate.ModelKind
import app.kotobalens.core.TextBlock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs inside Android (on GitHub's virtual phone) with the real reading and translation engines.
 * The sample pages are computer-drawn, so this is easier than real games and comics.
 */
@RunWith(AndroidJUnit4::class)
class OnDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App

    private fun sample(name: String): Bitmap =
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { BitmapFactory.decodeStream(it)!! }

    private fun read(name: String, manga: Boolean): List<TextBlock> = runBlocking {
        val start = System.currentTimeMillis()
        val blocks = app.translation.readBlocks(sample(name), manga)
        report("$name read in ${System.currentTimeMillis() - start} ms")
        blocks.forEach { report("$name block ${it.box} vertical=${it.vertical} confidence=${it.confidence} ${it.text}") }
        blocks
    }

    private fun report(message: String) {
        Log.i("KOTOBATEST", message)
    }

    @Test
    fun historyIsOffUntilTurnedOn() {
        app.history.clear()
        app.preferences.keepHistory = false
        app.history.add("原文", "original")
        assertTrue(app.history.all().isEmpty())
        app.preferences.keepHistory = true
        app.history.add("原文", "original")
        app.history.add("原文", "again")
        assertTrue(app.history.all().map { it.english } == listOf("again"))
        app.history.clear()
        app.preferences.keepHistory = false
        assertTrue(app.history.all().isEmpty())
    }

    @Test
    fun readsGameDialogue() {
        val text = read("game.png", manga = false).joinToString("") { it.text }
        assertTrue(text, text.contains("今日はいい天気") && text.contains("散歩しませんか"))
    }

    @Test
    fun readsVerticalMangaBubblesRightToLeft() {
        val blocks = read("manga.png", manga = true)
        assertTrue("two bubbles, got ${blocks.size}", blocks.size == 2)
        assertTrue(blocks[0].text, blocks[0].text.contains("お前のことは") && blocks[0].text.contains("忘れない"))
        assertTrue(blocks[1].text, blocks[1].text.contains("逃げて") && blocks[1].text.contains("ください"))
    }

    @Test
    fun readsSimplifiedChinese() {
        val text = read("chinese.png", manga = false).joinToString("") { it.text }
        assertTrue(text, text.contains("图书馆") && text.contains("吃过饭"))
    }

    @Test
    fun translatesAWholeBook() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val previous = app.preferences.model
        app.preferences.model = ModelKind.FAST
        try {
            assumeTrue("The model was not copied to this device", app.engine.isReady)
            val input = File(app.cacheDir, "test.cbz")
            ZipOutputStream(input.outputStream()).use { zip ->
                for ((entry, asset) in listOf("2.png" to "game.png", "10.png" to "manga.png")) {
                    zip.putNextEntry(ZipEntry(entry))
                    instrumentation.context.assets.open(asset).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            app.books.import(Uri.fromFile(input), "test.cbz")
            // Android only lets an app that is on screen start this work.
            instrumentation.startActivitySync(
                Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            BookService.start(app)
            val end = System.currentTimeMillis() + 300_000
            while (app.books.done() < 2 || BookService.state.value.running) {
                assertTrue(BookService.state.value.toString(), System.currentTimeMillis() < end)
                assertTrue(BookService.state.value.error.orEmpty(), BookService.state.value.error == null)
                Thread.sleep(500)
            }
            val output = File(app.cacheDir, "english.cbz")
            app.books.export(Uri.fromFile(output))
            ZipFile(output).use { zip ->
                val names = zip.entries().asSequence().map { it.name }.toList()
                assertTrue(names.toString(), names == listOf("0001.jpg", "0002.jpg"))
                zip.getInputStream(zip.getEntry("0002.jpg")).use { page ->
                    File(app.filesDir, "book-test.jpg").outputStream().use { page.copyTo(it) }
                }
            }
            app.books.discard()
            report("book translated")
        } finally {
            app.preferences.model = previous
        }
    }

    @Test
    fun translatesWithTheAccurateModel() = translatesWith(ModelKind.ACCURATE)

    @Test
    fun translatesWithTheFastModel() = translatesWith(ModelKind.FAST)

    private fun translatesWith(kind: ModelKind) {
        val previous = app.preferences.model
        app.preferences.model = kind
        try {
            assumeTrue("The model was not copied to this device", app.engine.isReady)
            val lines = listOf(
                Language.JAPANESE to "先生、今日はいい天気ですね。",
                Language.JAPANESE to "お前のことは絶対に忘れない",
                Language.JAPANESE to "早く逃げてください",
                Language.CHINESE to "我们明天一起去图书馆吧。",
                Language.CHINESE to "你已经吃过饭了吗？",
            )
            runBlocking {
                for ((language, line) in lines) {
                    val start = System.currentTimeMillis()
                    val english = app.translation.translate(line, language)
                    report("$kind translated in ${System.currentTimeMillis() - start} ms: $line => $english")
                    assertTrue(english, english.any { it in 'a'..'z' } && !english.contains("<|"))
                }
            }
        } finally {
            app.preferences.model = previous
        }
    }
}
