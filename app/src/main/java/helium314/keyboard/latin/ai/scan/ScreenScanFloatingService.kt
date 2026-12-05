// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.prefs
import kotlin.math.abs

class ScreenScanFloatingService : Service() {
    private var windowManager: WindowManager? = null
    private var bubbleView: ImageView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        startAsForeground()
        if (ScreenScanStore.canDrawOverlays(this)) {
            createBubble()
        } else {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!ScreenScanStore.isFloatingEnabled(this) || !ScreenScanStore.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        startAsForeground()
        if (bubbleView == null) createBubble()
        return START_STICKY
    }

    private fun startAsForeground() {
        ScreenScanStore.ensureNotificationChannel(this)
        val notification = NotificationCompat.Builder(this, ScreenScanStore.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ai_scan)
            .setContentTitle(getString(R.string.ai_scan))
            .setContentText(getString(R.string.ai_scan_notif_floating))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun createBubble() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm
        val density = resources.displayMetrics.density
        val sizePx = (46 * density).toInt()
        val prefs = prefs()
        val screenW = resources.displayMetrics.widthPixels
        val defaultY = (resources.displayMetrics.heightPixels * 0.42f).toInt()
        val savedLeft = prefs.getBoolean(ScreenScanStore.PREF_FLOATING_LEFT, false)
        val savedY = prefs.getInt(ScreenScanStore.PREF_FLOATING_Y, defaultY)

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val lp = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (savedLeft) (6 * density).toInt() else (screenW - sizePx - (6 * density).toInt())
            y = savedY
        }
        layoutParams = lp

        val view = ImageView(this).apply {
            setImageResource(R.drawable.ic_ai_scan)
            setColorFilter(Color.WHITE)
            val pad = (11 * density).toInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(215, 76, 62, 168))
                setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.argb(170, 255, 255, 255))
            }
            elevation = 8f * density
            contentDescription = getString(R.string.ai_scan)
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0
        var startY = 0
        var downRawX = 0f
        var downRawY = 0f
        var moved = false

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x
                    startY = lp.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        moved = true
                    }
                    if (moved) {
                        val curW = resources.displayMetrics.widthPixels
                        val curH = resources.displayMetrics.heightPixels
                        lp.x = (startX + dx.toInt()).coerceIn(0, (curW - sizePx).coerceAtLeast(0))
                        lp.y = (startY + dy.toInt()).coerceIn((32 * density).toInt(), (curH - sizePx - (48 * density).toInt()).coerceAtLeast(0))
                        runCatching { wm.updateViewLayout(v, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (moved) {
                        val curW = resources.displayMetrics.widthPixels
                        val snapLeft = lp.x + sizePx / 2 < curW / 2
                        lp.x = if (snapLeft) (6 * density).toInt() else (curW - sizePx - (6 * density).toInt())
                        runCatching { wm.updateViewLayout(v, lp) }
                        prefs.edit {
                            putBoolean(ScreenScanStore.PREF_FLOATING_LEFT, snapLeft)
                            putInt(ScreenScanStore.PREF_FLOATING_Y, lp.y)
                        }
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        v.visibility = View.GONE
                        handler.postDelayed({
                            ScreenScanCaptureCoordinator.startCapture(applicationContext, fromKeyboard = false)
                        }, 90L)
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = view
        runCatching { wm.addView(view, lp) }
    }

    private fun setBubbleVisible(visible: Boolean) {
        handler.post {
            bubbleView?.visibility = if (visible) View.VISIBLE else View.GONE
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        bubbleView?.let { v -> runCatching { windowManager?.removeViewImmediate(v) } }
        bubbleView = null
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
    }

    companion object {
        private const val NOTIF_ID = 43013

        @Volatile
        private var activeInstance: ScreenScanFloatingService? = null

        @JvmStatic
        fun syncServiceState(context: Context) {
            val appCtx = context.applicationContext
            val enabled = ScreenScanStore.isFloatingEnabled(appCtx) && ScreenScanStore.canDrawOverlays(appCtx)
            if (enabled) {
                runCatching {
                    ContextCompat.startForegroundService(appCtx, Intent(appCtx, ScreenScanFloatingService::class.java))
                }
            } else {
                runCatching { appCtx.stopService(Intent(appCtx, ScreenScanFloatingService::class.java)) }
            }
        }

        fun notifyCaptureStarted() {
            activeInstance?.setBubbleVisible(false)
        }

        fun notifyCaptureFinished(context: Context) {
            if (activeInstance != null) {
                activeInstance?.setBubbleVisible(true)
            } else if (ScreenScanStore.isFloatingEnabled(context) && ScreenScanStore.canDrawOverlays(context)) {
                syncServiceState(context)
            }
        }
    }
}
