package app.kotobalens.book

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import app.kotobalens.App
import app.kotobalens.MainActivity
import app.kotobalens.R
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** How the book is coming along. */
data class BookState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val error: String? = null,
    /** Lines left in the original language because they could not be translated. */
    val skipped: Int = 0,
)

/** Translates a whole book page by page, also while the app is not on screen. */
class BookService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val app get() = application as App
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (job?.isActive == true) return START_NOT_STICKY
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(ID, notification("Starting…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(ID, notification("Starting…"))
        }
        // Keeps the processor working with the screen off. Released when the service ends.
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kotobalens:book")
            .apply { acquire(6 * 60 * 60 * 1000L) }
        state.value = BookState(running = true)
        job = scope.launch {
            var error: String? = null
            try {
                translate()
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                error = "The phone ran out of memory. Close other apps and press Continue."
            } catch (e: Exception) {
                error = e.message ?: "Translation stopped. Press Continue to try again."
            }
            state.value = state.value.copy(running = false, error = error)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private suspend fun CoroutineScope.translate() {
        val books = app.books
        check(app.engine.isReady) { "The chosen translation model is not installed. Open Settings." }
        val pages = books.pages()
        state.value = BookState(running = true, done = books.done(), total = pages.size)
        var failures = 0
        for ((index, page) in pages.withIndex()) {
            ensureActive()
            if (books.isDone(index)) continue
            getSystemService(NotificationManager::class.java)
                .notify(ID, notification("Page ${index + 1} of ${pages.size}"))
            val original = books.read(page)
            val image = PageRenderer.decode(original)
            val blocks = if (image == null) emptyList() else app.translation.readBlocks(image, manga = true)
            if (image == null || blocks.isEmpty()) {
                books.save(index, page.substringAfterLast('.').lowercase(), original)
            } else {
                val language = app.translation.language(blocks.map { it.text })
                val translations = blocks.mapNotNull { block ->
                    ensureActive()
                    try {
                        val english = app.translation.translate(block.text, language, record = false)
                        failures = 0
                        block.box to english
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // One unreadable line is skipped. Several in a row mean something is wrong.
                        if (++failures >= 3) throw e
                        state.value = state.value.copy(skipped = state.value.skipped + 1)
                        null
                    }
                }
                PageRenderer.draw(image, translations)
                val out = ByteArrayOutputStream()
                image.compress(Bitmap.CompressFormat.JPEG, 90, out)
                books.save(index, "jpg", out.toByteArray())
            }
            image?.recycle()
            state.value = state.value.copy(done = books.done())
        }
    }

    private fun notification(text: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("book", "Book translation", NotificationManager.IMPORTANCE_LOW),
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, BookService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val open = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, "book")
            .setSmallIcon(R.drawable.ic_live)
            .setContentTitle("Translating your book")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
    }

    // Android limits how long this kind of work may run. Finished pages are kept.
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        state.value = state.value.copy(running = false)
        super.onDestroy()
    }

    companion object {
        private const val ID = 2
        private const val ACTION_STOP = "app.kotobalens.STOP_BOOK"

        val state = MutableStateFlow(BookState())

        fun start(context: Context) {
            context.startForegroundService(Intent(context, BookService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BookService::class.java))
        }
    }
}
