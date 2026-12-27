package app.kotobalens.translate

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Keeps the translation model. The app has no internet access, so the user downloads the file
 * with a browser and imports it here once.
 */
class ModelStore(private val context: Context, val kind: ModelKind) {
    val file = File(context.filesDir, "models/${kind.fileName}")
    private val partial = File(context.filesDir, "models/${kind.fileName}.part")

    val installed: Boolean get() = file.exists()
    val sizeBytes: Long get() = file.length()
    val freeBytes: Long get() = context.filesDir.usableSpace

    val memoryGb: Float
        get() {
            val info = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
            return info.totalMem / 1_000_000_000f
        }

    /** Copies the chosen file into the app. [progress] goes from 0 to 1. Returns a message. */
    suspend fun import(source: Uri, progress: (Float) -> Unit): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val length = resolver.openFileDescriptor(source, "r")?.use { it.statSize } ?: -1L
        if (length > 0 && freeBytes < length + 200_000_000L) {
            throw TranslationException("Not enough free storage. ${length / 1_000_000} MB plus a little is needed.")
        }
        file.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            val input = resolver.openInputStream(source) ?: throw TranslationException("That file cannot be opened.")
            input.use { stream ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(1 shl 20)
                    var total = 0L
                    var first = true
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = stream.read(buffer)
                        if (read < 0) break
                        if (first) {
                            if (read < 4 || String(buffer, 0, 4) != "GGUF") {
                                throw TranslationException("That is not a model file. Choose the file ending in .gguf.")
                            }
                            if (isFastModel(buffer, read) != (kind == ModelKind.FAST)) {
                                throw TranslationException(
                                    "That file is not for the ${kind.label} model. Choose ${kind.recommendedFile}.",
                                )
                            }
                            first = false
                        }
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        total += read
                        if (length > 0) progress(total.toFloat() / length)
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            file.delete()
            if (!partial.renameTo(file)) throw TranslationException("The model could not be saved.")
            if (hash == KNOWN_Q4_HASH) {
                "Model installed and verified as Tencent's Hy-MT3 (Q4_K_M)."
            } else if (kind == ModelKind.FAST) {
                "Fast model installed."
            } else {
                "Model installed. It is not the exact file this app recommends, so it was not verified."
            }
        } finally {
            partial.delete()
        }
    }

    fun delete() {
        file.delete()
    }

    /** A GGUF file names its design near the start. The Fast model's is a PLaMo design. */
    private fun isFastModel(start: ByteArray, length: Int): Boolean {
        val head = String(start, 0, minOf(length, 4096), Charsets.ISO_8859_1)
        val at = head.indexOf("general.architecture")
        return at >= 0 && head.substring(at, minOf(head.length, at + 48)).contains("plamo")
    }

    companion object {
        private const val KNOWN_Q4_HASH = "bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942"
    }
}
