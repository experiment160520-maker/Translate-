package app.kotobalens.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.kotobalens.App
import app.kotobalens.core.Box
import app.kotobalens.core.TextBlock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ImageEntry(val box: Box, val original: String, val english: String?, val unsure: Boolean)

/** State of the picture screen. The picture stays in memory and is never saved. */
class ImageViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App

    var image by mutableStateOf<Bitmap?>(null)
        private set
    val entries = mutableStateListOf<ImageEntry>()
    var status by mutableStateOf("Choose a screenshot or comic page.")
        private set
    var working by mutableStateOf(false)
        private set
    var manga by mutableStateOf(app.preferences.mangaOrder)
        private set

    private var job: Job? = null

    fun open(uri: Uri) = run("Opening the picture…") {
        val bitmap = withContext(Dispatchers.IO) { decode(uri) }
        entries.clear()
        app.translation.forget()
        image = bitmap
        readWholePicture()
    }

    fun changeManga(on: Boolean) {
        manga = on
        app.preferences.mangaOrder = on
        if (image != null) run("Reading text…") {
            entries.clear()
            readWholePicture()
        }
    }

    private suspend fun readWholePicture() {
        val bitmap = image ?: return
        status = "Reading text…"
        add(app.translation.readBlocks(bitmap, manga), 0, 0)
        status = if (entries.isEmpty()) {
            "No Japanese or Chinese text found. Try Select area around the text."
        } else {
            "${entries.size} text areas found. Tap one, or translate all."
        }
    }

    private fun add(blocks: List<TextBlock>, dx: Int, dy: Int) {
        blocks.forEach { entries.add(ImageEntry(it.box.offset(dx, dy), it.text, null, it.lowConfidence)) }
    }

    /** Reads only the part the user drew a rectangle around. */
    fun readArea(area: Box) = run("Reading the selected area…") {
        val bitmap = image ?: return@run
        val left = area.left.coerceIn(0, bitmap.width - 1)
        val top = area.top.coerceIn(0, bitmap.height - 1)
        val width = (area.right.coerceIn(0, bitmap.width) - left)
        val height = (area.bottom.coerceIn(0, bitmap.height) - top)
        if (width < 16 || height < 16) {
            status = "That area is too small."
            return@run
        }
        val crop = Bitmap.createBitmap(bitmap, left, top, width, height)
        val blocks = app.translation.readBlocks(crop, manga)
        if (blocks.isEmpty()) {
            status = "No text found in that area."
            return@run
        }
        val first = entries.size
        add(blocks, left, top)
        translateIndices((first until entries.size).toList(), fresh = false)
    }

    fun translate(index: Int, fresh: Boolean = false) = run("Translating…") {
        translateIndices(listOf(index), fresh)
    }

    fun translateAll() = run("Translating…") {
        translateIndices(entries.indices.filter { entries[it].english == null }, fresh = false)
    }

    fun correct(index: Int, text: String) {
        val entry = entries.getOrNull(index) ?: return
        entries[index] = entry.copy(original = text, english = null, unsure = false)
        translate(index, fresh = true)
    }

    fun stop() {
        job?.cancel()
        working = false
        status = "Stopped."
    }

    private suspend fun translateIndices(indices: List<Int>, fresh: Boolean) {
        val language = app.translation.language(entries.map { it.original })
        indices.forEachIndexed { n, i ->
            status = "Translating ${n + 1} of ${indices.size}… (the first one also loads the model)"
            val english = app.translation.translate(entries[i].original, language, fresh)
            entries[i] = entries[i].copy(english = english)
        }
        status = "Done."
    }

    /** Runs one task at a time; a new one replaces the old one. */
    private fun run(message: String, task: suspend () -> Unit) {
        job?.cancel()
        status = message
        working = true
        job = viewModelScope.launch {
            try {
                task()
                working = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                status = "The phone ran out of memory. Try a smaller picture."
                working = false
            } catch (e: Exception) {
                status = e.message ?: "Something went wrong."
                working = false
            }
        }
    }

    private fun decode(uri: Uri): Bitmap {
        val resolver = getApplication<App>().contentResolver
        val limit = 3200
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val largest = maxOf(info.size.width, info.size.height)
                if (largest > limit) {
                    decoder.setTargetSize(info.size.width * limit / largest, info.size.height * limit / largest)
                }
            }.copy(Bitmap.Config.ARGB_8888, false)
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options()
        options.inSampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > limit) options.inSampleSize *= 2
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("That picture cannot be opened.")
    }
}
