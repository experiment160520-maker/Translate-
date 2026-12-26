package app.kotobalens.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import android.widget.Toast
import app.kotobalens.App
import app.kotobalens.R
import app.kotobalens.core.Box
import app.kotobalens.core.ChangeDetector
import app.kotobalens.core.Language
import app.kotobalens.core.TextBlock
import app.kotobalens.overlay.Entry
import app.kotobalens.overlay.Overlay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Runs a screen translation session. Capture stops when this service stops. */
class CaptureService : Service(), Overlay.Actions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as App
    private var projection: MediaProjection? = null
    private var grabber: ScreenGrabber? = null
    private var overlay: Overlay? = null

    private var readJob: Job? = null
    private var translateJob: Job? = null
    private var autoJob: Job? = null
    private val changes = ChangeDetector()
    private var lastText = ""
    private var entries = listOf<Entry>()
    // The block being translated right now, so that tapping it again does not start it over.
    private var current = -1
    private var language = Language.JAPANESE

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (projection != null) return START_NOT_STICKY
        val code = intent?.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>(EXTRA_DATA)
        if (code != Activity.RESULT_OK || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            start(code, data)
        } catch (e: Exception) {
            Toast.makeText(this, "Screen translation could not start.", Toast.LENGTH_LONG).show()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun start(code: Int, data: Intent) {
        // Android requires the visible notification before capture may begin.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notification())
        }
        val manager = getSystemService(MediaProjectionManager::class.java)
        val projection = manager.getMediaProjection(code, data) ?: error("No projection")
        this.projection = projection
        projection.registerCallback(object : MediaProjection.Callback() {
            // Called when the user ends sharing, or Android does (for example on screen lock).
            override fun onStop() {
                stopSelf()
            }

            override fun onCapturedContentResize(width: Int, height: Int) {
                grabber?.resize(width, height)
            }
        }, Handler(Looper.getMainLooper()))
        val (width, height) = screenSize()
        grabber = ScreenGrabber(projection, width, height, resources.displayMetrics.densityDpi)
        overlay = Overlay(windowContext(), app.preferences, this).also { it.show() }
        running = true
        instance = this
    }

    private fun windowContext(): Context {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return this
        val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        return createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    }

    private fun screenSize(): Pair<Int, Int> {
        val context = windowContext()
        val manager = context.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = manager.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            manager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val (width, height) = screenSize()
        grabber?.resize(width, height)
        changes.reset()
        overlay?.screenChanged()
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("session", "Translation session", NotificationManager.IMPORTANCE_LOW),
        )
        val stop = PendingIntent.getService(
            this, 0, Intent(this, CaptureService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, "session")
            .setSmallIcon(R.drawable.ic_live)
            .setContentTitle("Screen translation is on")
            .setContentText("The screen is read on this phone only.")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
    }

    // ---- Capturing ----

    /** Takes a picture of the screen with our own windows out of the way. */
    private suspend fun cleanSnapshot(): Bitmap? {
        val overlay = overlay ?: return null
        overlay.setHidden(true)
        try {
            delay(220)
            return grabber?.snapshot()
        } finally {
            overlay.setHidden(false)
        }
    }

    /** Cuts the picture down to the selected region. Returns it with its position on screen. */
    private fun cropToRegion(screen: Bitmap): Pair<Bitmap, Box> {
        val whole = Box(0, 0, screen.width, screen.height)
        val region = app.preferences.region ?: return screen to whole
        val box = Box(
            region.left.coerceIn(0, screen.width - 1),
            region.top.coerceIn(0, screen.height - 1),
            region.right.coerceIn(1, screen.width),
            region.bottom.coerceIn(1, screen.height),
        )
        if (box.width < 32 || box.height < 32) return screen to whole
        return Bitmap.createBitmap(screen, box.left, box.top, box.width, box.height) to box
    }

    private fun isBlack(grid: ByteArray) = grid.all { (it.toInt() and 0xFF) < 8 }

    private fun grid(image: Bitmap): ByteArray {
        val small = Bitmap.createScaledBitmap(image, 90, 160, true)
        val pixels = IntArray(90 * 160)
        small.getPixels(pixels, 0, 90, 0, 0, 90, 160)
        if (small !== image) small.recycle()
        return ByteArray(pixels.size) { i ->
            val p = pixels[i]
            ((Color.red(p) * 30 + Color.green(p) * 59 + Color.blue(p) * 11) / 100).toByte()
        }
    }

    // ---- Tap to translate ----

    override fun translateNow() {
        readJob?.cancel()
        translateJob?.cancel()
        readJob = scope.launch {
            val screen = cleanSnapshot()
            if (screen == null) {
                overlay?.message("No screen picture yet. Try again.")
                return@launch
            }
            val (image, origin) = cropToRegion(screen)
            if (isBlack(grid(image))) {
                overlay?.message("The screen looks black. Some apps block screen capture.")
                return@launch
            }
            overlay?.busy("Reading text…")
            val blocks = guarded { app.translation.readBlocks(image, app.preferences.mangaOrder) } ?: return@launch
            if (blocks.isEmpty()) {
                overlay?.message("No Japanese or Chinese text found.")
                return@launch
            }
            lastText = blocks.joinToString("\n") { it.text }
            present(blocks, origin, markers = true)
        }
    }

    // ---- Automatic mode ----

    override fun setAuto(on: Boolean) {
        autoJob?.cancel()
        autoJob = null
        overlay?.autoChanged(on)
        if (!on) return
        changes.reset()
        lastText = ""
        overlay?.clearMarkers()
        overlay?.message("Automatic mode is on. Waiting for text…")
        autoJob = scope.launch {
            while (isActive) {
                delay(app.preferences.autoSpeed.intervalMs)
                checkScreen()
            }
        }
    }

    private suspend fun checkScreen() {
        if (overlay?.isBusy == true) return
        val screen = grabber?.snapshot() ?: return
        // Paint over our own windows so their text is never read again.
        val paint = Paint().apply { color = Color.GRAY }
        val canvas = Canvas(screen)
        overlay?.coveredAreas()?.forEach { canvas.drawRect(Rect(it.left, it.top, it.right, it.bottom), paint) }
        val (image, origin) = cropToRegion(screen)
        val grid = grid(image)
        if (isBlack(grid) || !changes.shouldProcess(grid)) return

        val blocks = guarded { app.translation.readBlocks(image, app.preferences.mangaOrder) } ?: return
        if (blocks.isEmpty()) return
        val text = blocks.joinToString("\n") { it.text }
        if (text == lastText) return
        lastText = text
        // Newer text replaces whatever was still being translated.
        translateJob?.cancel()
        present(blocks, origin, markers = false)
    }

    // ---- Showing results ----

    private fun present(blocks: List<TextBlock>, origin: Box, markers: Boolean) {
        language = app.translation.language(blocks.map { it.text })
        entries = blocks.mapIndexed { i, block ->
            Entry(i, block.text, block.box.offset(origin.left, origin.top), null, block.lowConfidence)
        }
        overlay?.showEntries(entries, markers && app.preferences.mangaOrder)
        translateRemaining(first = null)
    }

    /** Translates one block at a time so the first result appears as early as possible. */
    private fun translateRemaining(first: Int?, fresh: Boolean = false) {
        translateJob?.cancel()
        translateJob = scope.launch {
            val order = entries.indices.sortedBy { if (it == first) -1 else it }
            for (i in order) {
                val entry = entries.getOrNull(i) ?: continue
                if (entry.english != null) continue
                current = i
                val english = try {
                    app.translation.translate(entry.original, language, fresh && i == first)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Keep the recognized text on the card; it can still be read and copied.
                    overlay?.note(e.message ?: "Translation failed.")
                    return@launch
                }
                entries = entries.map { if (it.index == i) it.copy(english = english) else it }
                overlay?.updateEntry(entries[i])
            }
        }
    }

    /** Runs a step, showing a readable message if it fails. */
    private suspend fun <T> guarded(step: suspend () -> T): T? = try {
        step()
    } catch (e: CancellationException) {
        throw e
    } catch (e: OutOfMemoryError) {
        overlay?.message("The phone ran out of memory. Close other apps and try again.")
        null
    } catch (e: Exception) {
        overlay?.message(e.message ?: "Something went wrong.")
        null
    }

    override fun translateOne(index: Int) {
        overlay?.focus(index)
        val underWay = translateJob?.isActive == true && current == index
        if (entries.getOrNull(index)?.english == null && !underWay) translateRemaining(first = index)
    }

    override fun retranslate(index: Int, correctedText: String?) {
        val entry = entries.getOrNull(index) ?: return
        val updated = entry.copy(original = correctedText ?: entry.original, english = null, unsure = false)
        entries = entries.map { if (it.index == index) updated else it }
        overlay?.updateEntry(updated)
        translateRemaining(first = index, fresh = true)
    }

    override fun regionChanged() {
        changes.reset()
        lastText = ""
    }

    override fun speedNote(): String? =
        app.translation.lastSeconds?.let { "Last line: ${"%.0f".format(it)} s" }

    override fun stopSession() {
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        instance = null
        scope.cancel()
        overlay?.remove()
        overlay = null
        grabber?.release()
        grabber = null
        projection?.stop()
        projection = null
        app.translation.forget()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"
        private const val ACTION_STOP = "app.kotobalens.STOP"

        @Volatile var running = false
            private set

        /** The active session, so the correction window can talk to it. */
        var instance: CaptureService? = null
            private set

        fun start(context: Context, resultCode: Int, data: Intent) {
            context.startForegroundService(
                Intent(context, CaptureService::class.java).putExtra(EXTRA_CODE, resultCode).putExtra(EXTRA_DATA, data),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CaptureService::class.java))
        }
    }
}
