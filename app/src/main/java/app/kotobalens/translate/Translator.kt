package app.kotobalens.translate

import android.content.Context
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/** The replaceable translation engine. Takes a complete instruction, returns English. */
interface TranslationEngine {
    val isReady: Boolean
    suspend fun translate(instruction: String): String
}

class TranslationException(message: String) : Exception(message)

/** The chosen model running on the phone through llama.cpp. Only one is in memory at a time. */
class LlamaEngine(private val context: Context, private val chosenFile: () -> File) : TranslationEngine {
    // The engine is used from one thread only.
    private val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var handle = 0L
    private var loaded: File? = null
    private var initialised = false
    private val lock = Any()
    @Volatile private var running: Job? = null

    override val isReady: Boolean get() = chosenFile().exists()

    @OptIn(InternalCoroutinesApi::class)
    override suspend fun translate(instruction: String): String = withContext(thread) {
        val modelFile = chosenFile()
        if (!modelFile.exists()) {
            throw TranslationException("The chosen translation model is not installed. Open Settings.")
        }
        currentCoroutineContext().ensureActive()
        if (!initialised) {
            LlamaNative.init(context.applicationInfo.nativeLibraryDir)
            initialised = true
        }
        if (handle != 0L && loaded != modelFile) {
            LlamaNative.free(handle)
            handle = 0L
        }
        if (handle == 0L) {
            loaded = modelFile
            handle = LlamaNative.load(modelFile.absolutePath, threadCount())
            if (handle == 0L) {
                throw TranslationException("The model could not be loaded. Close other apps and try again.")
            }
        }
        val job = currentCoroutineContext().job
        synchronized(lock) {
            running = job
            LlamaNative.setAbort(false)
        }
        // If the request is cancelled, stop the engine between two words.
        val watcher = job.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { cause ->
            if (cause != null) synchronized(lock) { if (running === job) LlamaNative.setAbort(true) }
        }
        val bytes = try {
            LlamaNative.generate(handle, instruction.toByteArray(), 256)
        } finally {
            watcher.dispose()
            synchronized(lock) { running = null }
        }
        currentCoroutineContext().ensureActive()
        if (bytes == null) throw TranslationException("Translation failed. The text may be too long.")
        String(bytes).trim()
    }

    /** Frees the model's memory. */
    suspend fun unload() = withContext(thread) {
        if (handle != 0L) LlamaNative.free(handle)
        handle = 0L
    }

    /** Uses the faster processor cores; the slow ones would hold the others back. */
    private fun threadCount(): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        val speeds = (0 until cores).mapNotNull {
            runCatching {
                File("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq").readText().trim().toLong()
            }.getOrNull()
        }
        val slowest = speeds.minOrNull()
        val fast = speeds.count { it != slowest }
        return (if (fast >= 2) fast else cores / 2).coerceIn(2, 6)
    }
}
