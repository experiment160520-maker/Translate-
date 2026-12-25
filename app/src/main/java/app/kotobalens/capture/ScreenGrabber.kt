package app.kotobalens.capture

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread

/**
 * Receives the screen picture from Android. Only the newest frame is kept, in memory,
 * and nothing is ever written to storage.
 */
class ScreenGrabber(projection: MediaProjection, width: Int, height: Int, private val density: Int) {
    private val thread = HandlerThread("screen").apply { start() }
    private val handler = Handler(thread.looper)
    private val lock = Any()
    private var reader = newReader(width, height)
    private var latest: Image? = null
    private val display: VirtualDisplay = projection.createVirtualDisplay(
        "kotoba-screen", width, height, density,
        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, handler,
    ) ?: error("Android did not create the capture display")

    private fun newReader(width: Int, height: Int): ImageReader {
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
        reader.setOnImageAvailableListener({ source ->
            synchronized(lock) {
                if (source !== this.reader) return@synchronized
                // Release the old frame first so there is always room for the new one.
                latest?.close()
                latest = source.acquireLatestImage()
            }
        }, handler)
        return reader
    }

    fun resize(width: Int, height: Int) {
        synchronized(lock) {
            if (width == reader.width && height == reader.height) return
            latest?.close()
            latest = null
            val old = reader
            reader = newReader(width, height)
            display.resize(width, height, density)
            display.surface = reader.surface
            old.close()
        }
    }

    /** A copy of the newest frame, or null if none has arrived yet. */
    fun snapshot(): Bitmap? = synchronized(lock) {
        val image = latest ?: return null
        val plane = image.planes[0]
        val rowPixels = plane.rowStride / plane.pixelStride
        plane.buffer.rewind()
        val padded = Bitmap.createBitmap(rowPixels, image.height, Bitmap.Config.ARGB_8888)
        padded.copyPixelsFromBuffer(plane.buffer)
        if (rowPixels == image.width) {
            padded
        } else {
            Bitmap.createBitmap(padded, 0, 0, image.width, image.height).also { padded.recycle() }
        }
    }

    fun release() {
        synchronized(lock) {
            display.release()
            latest?.close()
            latest = null
            reader.close()
        }
        thread.quitSafely()
    }
}
