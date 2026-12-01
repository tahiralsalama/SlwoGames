package com.slwogames.mobile.capture

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong

class ScreenCaptureEngine(
    private val context: Context,
    private val onFrame: (Bitmap) -> Unit
) {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private val lastEmit = AtomicLong(0L)

    fun start(resultCode: Int, data: Intent, minIntervalMs: Long): Boolean {
        stop()
        val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager ?: return false
        val mp = runCatching { mgr.getMediaProjection(resultCode, data) }.getOrNull() ?: return false
        projection = mp

        val dm = context.resources.displayMetrics
        val scale = if (dm.widthPixels > 1280 || dm.heightPixels > 1280) 0.5f else 1.0f
        val w = (dm.widthPixels * scale).toInt().coerceAtLeast(480)
        val h = (dm.heightPixels * scale).toInt().coerceAtLeast(480)

        val t = HandlerThread("SlwoCapture").apply { start() }
        thread = t
        val handler = Handler(t.looper)

        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        r.setOnImageAvailableListener({ ir ->
            val img = runCatching { ir.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - lastEmit.get() < minIntervalMs) return@setOnImageAvailableListener
                lastEmit.set(now)

                val plane = img.planes.firstOrNull() ?: return@setOnImageAvailableListener
                val buf: ByteBuffer = plane.buffer
                val pad = plane.rowStride - plane.pixelStride * img.width
                val raw = Bitmap.createBitmap(img.width + pad / plane.pixelStride, img.height, Bitmap.Config.ARGB_8888)
                raw.copyPixelsFromBuffer(buf)
                val finalBmp = if (raw.width != img.width) {
                    Bitmap.createBitmap(raw, 0, 0, img.width, img.height).also { raw.recycle() }
                } else raw
                onFrame(finalBmp)
            } finally {
                img.close()
            }
        }, handler)
        reader = r

        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() = stop()
        }, handler)

        display = mp.createVirtualDisplay(
            "SlwoGamesCapture", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, handler
        )
        return true
    }

    fun stop() {
        runCatching { display?.release() }; display = null
        runCatching { reader?.close() }; reader = null
        runCatching { projection?.stop() }; projection = null
        runCatching { thread?.quitSafely() }; thread = null
    }
}
