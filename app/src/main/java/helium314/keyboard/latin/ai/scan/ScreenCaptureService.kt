// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.app.Activity
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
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
import androidx.core.app.NotificationCompat
import helium314.keyboard.latin.R
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

class ScreenCaptureService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val captured = AtomicBoolean(false)
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var projectionCallback: MediaProjection.Callback? = null

    private val timeoutRunnable = Runnable {
        if (captured.compareAndSet(false, true)) {
            cleanupProjection()
            ScreenScanFloatingService.notifyCaptureFinished(this)
            Toast.makeText(this, R.string.ai_scan_capture_failed, Toast.LENGTH_SHORT).show()
            finishService()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ScreenScanStore.ensureNotificationChannel(this)
        val notification = NotificationCompat.Builder(this, ScreenScanStore.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ai_scan)
            .setContentTitle(getString(R.string.ai_scan))
            .setContentText(getString(R.string.ai_scan_notif_capturing))
            .setOngoing(true)
            .setSilent(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notification)
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (intent == null) null else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        val fromKeyboard = intent?.getBooleanExtra(EXTRA_FROM_KEYBOARD, false) == true

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            ScreenScanFloatingService.notifyCaptureFinished(this)
            finishService()
            return START_NOT_STICKY
        }

        captured.set(false)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(timeoutRunnable, 3_500L)
        // Delay slightly so Android 10 permission dialog fades away completely
        handler.postDelayed({
            beginCapture(resultCode, resultData, fromKeyboard)
        }, 280L)

        return START_NOT_STICKY
    }

    private fun beginCapture(resultCode: Int, resultData: Intent, fromKeyboard: Boolean) {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        val projection = mpm?.getMediaProjection(resultCode, resultData)
        if (projection == null) {
            timeoutRunnable.run()
            return
        }
        mediaProjection = projection
        val (width, height, densityDpi) = resolveScreenMetrics()
        val cb = object : MediaProjection.Callback() {
            override fun onStop() {
                cleanupProjection()
            }
        }
        projectionCallback = cb
        projection.registerCallback(cb, handler)

        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        reader.setOnImageAvailableListener({ imgReader ->
            if (!captured.compareAndSet(false, true)) {
                runCatching { imgReader.acquireLatestImage()?.close() }
                return@setOnImageAvailableListener
            }
            handler.removeCallbacks(timeoutRunnable)
            val bitmap = runCatching {
                val image = imgReader.acquireLatestImage() ?: return@runCatching null
                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val tightStride = width * pixelStride
                    val outBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    if (rowStride == tightStride && buffer.remaining() >= tightStride * height) {
                        outBmp.copyPixelsFromBuffer(buffer)
                    } else {
                        val tightlyPacked = ByteArray(tightStride * height)
                        val rowBuf = ByteArray(rowStride)
                        for (row in 0 until height) {
                            val rem = buffer.remaining()
                            if (rem <= 0) break
                            val toRead = minOf(rowStride, rem)
                            buffer.get(rowBuf, 0, toRead)
                            val copyLen = minOf(tightStride, toRead)
                            System.arraycopy(rowBuf, 0, tightlyPacked, row * tightStride, copyLen)
                        }
                        outBmp.copyPixelsFromBuffer(ByteBuffer.wrap(tightlyPacked))
                    }
                    outBmp
                } finally {
                    image.close()
                }
            }.getOrNull()

            cleanupProjection()
            if (bitmap != null) {
                ScreenScanStore.setBitmap(bitmap, fromKeyboard)
                ScreenScanStore.saveLastCaptureFallback(this, bitmap)
                val overlayIntent = Intent(this, ScreenScanOverlayActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                }
                startActivity(overlayIntent)
            } else {
                ScreenScanFloatingService.notifyCaptureFinished(this)
                Toast.makeText(this, R.string.ai_scan_capture_failed, Toast.LENGTH_SHORT).show()
            }
            finishService()
        }, handler)

        virtualDisplay = projection.createVirtualDisplay(
            "HeliBoardAiScreenScan",
            width,
            height,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )
    }

    private fun resolveScreenMetrics(): Triple<Int, Int, Int> {
        val density = resources.configuration.densityDpi.coerceAtLeast(160)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val bounds = wm.maximumWindowMetrics.bounds
            return Triple(bounds.width().coerceAtLeast(100), bounds.height().coerceAtLeast(100), density)
        }
        val metrics = DisplayMetrics()
        val dm = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        @Suppress("DEPRECATION")
        display?.getRealMetrics(metrics)
        val w = if (metrics.widthPixels > 0) metrics.widthPixels else resources.displayMetrics.widthPixels
        val h = if (metrics.heightPixels > 0) metrics.heightPixels else resources.displayMetrics.heightPixels
        val d = if (metrics.densityDpi > 0) metrics.densityDpi else density
        return Triple(w, h, d)
    }

    private fun cleanupProjection() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.setOnImageAvailableListener(null, null) }
        runCatching { imageReader?.close() }
        imageReader = null
        val cb = projectionCallback
        projectionCallback = null
        if (cb != null) runCatching { mediaProjection?.unregisterCallback(cb) }
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
    }

    private fun finishService() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        cleanupProjection()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_FROM_KEYBOARD = "from_keyboard"
        private const val NOTIF_ID = 43011
    }
}
