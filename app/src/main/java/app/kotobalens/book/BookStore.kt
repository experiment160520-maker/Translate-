package app.kotobalens.book

import android.content.Context
import android.net.Uri
import app.kotobalens.core.BookPages
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * The one book being worked on, kept in the app's private storage so that translation can
 * continue after an interruption. The user's own file is only read.
 */
class BookStore(private val context: Context) {
    private val folder = File(context.filesDir, "book")
    private val source = File(folder, "source.zip")
    private val title = File(folder, "name.txt")
    private val output = File(folder, "pages")

    val name: String? get() = if (source.exists() && title.exists()) title.readText() else null

    /** Page names inside the ZIP, in reading order. */
    fun pages(): List<String> = open().use { zip ->
        zip.entries().asSequence().filter { !it.isDirectory && BookPages.isPage(it.name) }
            .map { it.name }.sortedWith(BookPages.order).toList()
    }

    // ISO-8859-1 accepts any bytes, so Japanese file names in old ZIP files cannot break reading.
    private fun open() = ZipFile(source, Charsets.ISO_8859_1)

    /** Copies the chosen book in, replacing any earlier one. */
    fun import(uri: Uri, displayName: String) {
        discard()
        folder.mkdirs()
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("That file cannot be opened.")
            input.use { stream -> source.outputStream().use { stream.copyTo(it) } }
            val count = try {
                pages().size
            } catch (e: Exception) {
                error("This is not a ZIP or CBZ file. RAR, CBR and PDF are not supported yet.")
            }
            check(count in 1..MAX_PAGES) { if (count == 0) "No pictures were found inside." else "Too many pages." }
            title.writeText(displayName)
        } catch (e: Exception) {
            discard()
            throw e
        }
    }

    fun read(page: String): ByteArray = open().use { zip ->
        zip.getInputStream(zip.getEntry(page)).use { limited(it) }
    }

    private fun limited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return out.toByteArray()
            check(out.size() + count <= MAX_PAGE_BYTES) { "A page in this book is too large." }
            out.write(buffer, 0, count)
        }
    }

    private fun finished(): List<File> = output.listFiles().orEmpty().filter { it.extension != "part" }

    fun done(): Int = finished().size

    fun isDone(index: Int): Boolean = finished().any { it.nameWithoutExtension == number(index) }

    /** Saves a finished page. A half-written page is never counted. */
    fun save(index: Int, extension: String, bytes: ByteArray) {
        output.mkdirs()
        val part = File(output, "${number(index)}.part")
        part.writeBytes(bytes)
        check(part.renameTo(File(output, "${number(index)}.$extension"))) { "A page could not be saved." }
    }

    private fun number(index: Int) = "%04d".format(index + 1)

    /** Writes the finished pages as a CBZ, which is an ordinary ZIP of pictures. */
    fun export(uri: Uri) {
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("That place cannot be written to.")
        ZipOutputStream(stream.buffered()).use { zip ->
            finished().sortedBy { it.name }.forEach { page ->
                zip.putNextEntry(ZipEntry(page.name))
                page.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun discard() {
        folder.deleteRecursively()
    }

    private companion object {
        const val MAX_PAGES = 1000
        const val MAX_PAGE_BYTES = 40 * 1024 * 1024
    }
}
