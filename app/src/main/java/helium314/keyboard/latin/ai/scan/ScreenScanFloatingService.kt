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
import kotlin.math.hypot

class ScreenScanFloatingService : Service() {
    private var windowManager: WindowManager? = null
    private var bubbleView: ImageView? = null
    private var closeTargetView: ImageView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private val handler = Handler(Looper.getMainLooper())
    private var isDocked = false
    private val idleDockRunnable = Runnable { dockToEdge() }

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

    private fun scheduleAutoDock() {
        handler.removeCallbacks(idleDockRunnable)
        handler.postDelayed(idleDockRunnable, 3500L)
    }

    private fun dockToEdge() {
        val v = bubbleView ?: return
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        if (v.visibility != View.VISIBLE || isDocked) return
        val density = resources.displayMetrics.density
        val sizePx = lp.width.takeIf { it > 0 } ?: (46 * density).toInt()
        val curW = resources.displayMetrics.widthPixels
        val isLeft = lp.x + sizePx / 2 < curW / 2
        lp.x = if (isLeft) -(sizePx * 0.42f).toInt() else curW - (sizePx * 0.58f).toInt()
        isDocked = true
        runCatching { wm.updateViewLayout(v, lp) }
        v.animate().alpha(0.54f).setDuration(260L).start()
    }

    private fun wakeFromDock() {
        handler.removeCallbacks(idleDockRunnable)
        val v = bubbleView ?: return
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        v.animate().cancel()
        v.alpha = 1f
        if (isDocked) {
            val density = resources.displayMetrics.density
            val sizePx = lp.width.takeIf { it > 0 } ?: (46 * density).toInt()
            val curW = resources.displayMetrics.widthPixels
            val marginPx = (6 * density).toInt()
            val isLeft = lp.x + sizePx / 2 < curW / 2
            lp.x = if (isLeft) marginPx else (curW - sizePx - marginPx)
            isDocked = false
            runCatching { wm.updateViewLayout(v, lp) }
        }
    }

    private fun createBubble() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm
        val density = resources.displayMetrics.density
        val sizePx = (46 * density).toInt()
        val closeSizePx = (52 * density).toInt()
        val closeBottomMarginPx = (44 * density).toInt()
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

        val closeLp = WindowManager.LayoutParams(
            closeSizePx,
            closeSizePx,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = closeBottomMarginPx
        }
        val closeBgNormal = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(200, 32, 32, 38))
            setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.argb(180, 255, 255, 255))
        }
        val closeBgHover = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(235, 215, 42, 42))
            setStroke((2f * density).toInt().coerceAtLeast(1), Color.WHITE)
        }
        val closeTarget = ImageView(this).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Color.WHITE)
            val cPad = (13 * density).toInt()
            setPadding(cPad, cPad, cPad, cPad)
            background = closeBgNormal
            elevation = 8f * density
            visibility = View.GONE
            contentDescription = getString(R.string.ai_scan_drop_to_close)
        }
        closeTargetView = closeTarget
        runCatching { wm.addView(closeTarget, closeLp) }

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
                setColor(Color.argb(228, 92, 74, 210))
                setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.argb(200, 255, 255, 255))
            }
            elevation = 8f * density
            contentDescription = getString(R.string.ai_scan)
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val dismissRadiusPx = 62f * density
        var startX = 0
        var startY = 0
        var downRawX = 0f
        var downRawY = 0f
        var moved = false
        var overDismissZone = false

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    wakeFromDock()
                    startX = lp.x
                    startY = lp.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    moved = false
                    overDismissZone = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        moved = true
                        closeTarget.visibility = View.VISIBLE
                    }
                    if (moved) {
                        val curW = resources.displayMetrics.widthPixels
                        val curH = resources.displayMetrics.heightPixels
                        lp.x = (startX + dx.toInt()).coerceIn(0, (curW - sizePx).coerceAtLeast(0))
                        lp.y = (startY + dy.toInt()).coerceIn((24 * density).toInt(), (curH - sizePx - (12 * density).toInt()).coerceAtLeast(0))
                        runCatching { wm.updateViewLayout(v, lp) }

                        val bCx = lp.x + sizePx / 2f
                        val bCy = lp.y + sizePx / 2f
                        val cCx = curW / 2f
                        val cCy = curH - closeBottomMarginPx - closeSizePx / 2f
                        val nowOver = hypot((bCx - cCx).toDouble(), (bCy - cCy).toDouble()) <= dismissRadiusPx
                        if (nowOver != overDismissZone) {
                            overDismissZone = nowOver
                            closeTarget.background = if (nowOver) closeBgHover else closeBgNormal
                            closeTarget.scaleX = if (nowOver) 1.2f else 1.0f
                            closeTarget.scaleY = if (nowOver) 1.2f else 1.0f
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    closeTarget.visibility = View.GONE
                    closeTarget.background = closeBgNormal
                    closeTarget.scaleX = 1.0f
                    closeTarget.scaleY = 1.0f
                    if (moved && event.actionMasked == MotionEvent.ACTION_UP && overDismissZone) {
                        ScreenScanStore.setFloatingEnabled(applicationContext, false)
                        removeOverlayViews()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            stopForeground(STOP_FOREGROUND_REMOVE)
                        } else {
                            @Suppress("DEPRECATION")
                            stopForeground(true)
                        }
                        stopSelf()
                    } else if (moved) {
                        val curW = resources.displayMetrics.widthPixels
                        val snapLeft = lp.x + sizePx / 2 < curW / 2
                        lp.x = if (snapLeft) (6 * density).toInt() else (curW - sizePx - (6 * density).toInt())
                        runCatching { wm.updateViewLayout(v, lp) }
                        prefs.edit {
                            putBoolean(ScreenScanStore.PREF_FLOATING_LEFT, snapLeft)
                            putInt(ScreenScanStore.PREF_FLOATING_Y, lp.y)
                        }
                        scheduleAutoDock()
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        v.visibility = View.GONE
                        handler.postDelayed({
                            ScreenScanCaptureCoordinator.startCapture(applicationContext, fromKeyboard = false)
                        }, 90L)
                    } else {
                        scheduleAutoDock()
                    }
                    overDismissZone = false
                    true
                }
                else -> false
            }
        }

        bubbleView = view
        isDocked = false
        runCatching { wm.addView(view, lp) }
        scheduleAutoDock()
    }

    private fun removeOverlayViews() {
        handler.removeCallbacks(idleDockRunnable)
        bubbleView?.let { v -> runCatching { windowManager?.removeViewImmediate(v) } }
        bubbleView = null
        closeTargetView?.let { v -> runCatching { windowManager?.removeViewImmediate(v) } }
        closeTargetView = null
    }

    private fun setBubbleVisible(visible: Boolean) {
        handler.post {
            bubbleView?.visibility = if (visible) View.VISIBLE else View.GONE
            if (visible) {
                wakeFromDock()
                scheduleAutoDock()
            } else {
                handler.removeCallbacks(idleDockRunnable)
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        removeOverlayViews()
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
