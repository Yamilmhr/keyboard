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
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class ScreenScanFloatingService : Service() {
    private var windowManager: WindowManager? = null
    private var bubbleView: ImageView? = null
    private var closeTargetView: ImageView? = null
    private var radialOverlayView: FrameLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private val handler = Handler(Looper.getMainLooper())
    private var isDocked = false
    private var isRadialOpen = false
    private val idleDockRunnable = Runnable { dockToEdge() }

    private data class RadialActionItem(
        val quickAction: ScanQuickAction?,
        val iconRes: Int,
        val labelRes: Int,
        val circleTopColor: Int,
        val circleBottomColor: Int,
        val strokeColor: Int,
        val onClick: () -> Unit
    )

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
        if (bubbleView == null) {
            createBubble()
        } else {
            updateBubbleAppearance()
        }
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

    private fun overlayWindowType(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
    }

    private fun scheduleAutoDock() {
        if (isRadialOpen) return
        handler.removeCallbacks(idleDockRunnable)
        val delay = if (ScreenScanStore.getArmedQuickAction(this) != ScanQuickAction.NONE) 5500L else 3500L
        handler.postDelayed(idleDockRunnable, delay)
    }

    private fun dockToEdge() {
        val v = bubbleView ?: return
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        if (v.visibility != View.VISIBLE || isDocked || isRadialOpen) return
        val density = resources.displayMetrics.density
        val sizePx = lp.width.takeIf { it > 0 } ?: (48 * density).toInt()
        val curW = resources.displayMetrics.widthPixels
        val isLeft = lp.x + sizePx / 2 < curW / 2
        val armed = ScreenScanStore.getArmedQuickAction(this) != ScanQuickAction.NONE
        lp.x = if (isLeft) -(sizePx * if (armed) 0.22f else 0.42f).toInt() else curW - (sizePx * if (armed) 0.78f else 0.58f).toInt()
        isDocked = true
        runCatching { wm.updateViewLayout(v, lp) }
        v.animate().alpha(if (armed) 0.85f else 0.54f).setDuration(260L).start()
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
            val sizePx = lp.width.takeIf { it > 0 } ?: (48 * density).toInt()
            val curW = resources.displayMetrics.widthPixels
            val marginPx = (6 * density).toInt()
            val isLeft = lp.x + sizePx / 2 < curW / 2
            lp.x = if (isLeft) marginPx else (curW - sizePx - marginPx)
            isDocked = false
            runCatching { wm.updateViewLayout(v, lp) }
        }
    }

    private fun styleColorsForAction(action: ScanQuickAction): IntArray = when (action) {
        ScanQuickAction.QUICK_TRANSLATE -> intArrayOf(Color.parseColor("#7D63FF"), Color.parseColor("#4D35BA"))
        ScanQuickAction.QUICK_OCR_COPY -> intArrayOf(Color.parseColor("#4D8EFF"), Color.parseColor("#2A57B8"))
        ScanQuickAction.QUICK_VOICE_ASK -> intArrayOf(Color.parseColor("#38B6A8"), Color.parseColor("#1D7A72"))
        ScanQuickAction.QUICK_LENS_SHOP -> intArrayOf(Color.parseColor("#F58B42"), Color.parseColor("#BF5617"))
        ScanQuickAction.NONE -> intArrayOf(
            Color.parseColor("#8C6EFF"),
            Color.parseColor("#5C42D6"),
            Color.parseColor("#321F8A")
        )
    }

    private fun iconResForAction(action: ScanQuickAction): Int = when (action) {
        ScanQuickAction.QUICK_TRANSLATE -> R.drawable.ic_ai_translate
        ScanQuickAction.QUICK_OCR_COPY -> R.drawable.ic_ai_ocr
        ScanQuickAction.QUICK_VOICE_ASK -> R.drawable.ic_ai_mic
        ScanQuickAction.QUICK_LENS_SHOP -> R.drawable.ic_ai_lens
        ScanQuickAction.NONE -> R.drawable.ic_docker_orb
    }

    private fun labelResForAction(action: ScanQuickAction): Int = when (action) {
        ScanQuickAction.QUICK_TRANSLATE -> R.string.ai_radial_translate
        ScanQuickAction.QUICK_OCR_COPY -> R.string.ai_radial_ocr
        ScanQuickAction.QUICK_VOICE_ASK -> R.string.ai_radial_voice
        ScanQuickAction.QUICK_LENS_SHOP -> R.string.ai_radial_shop
        ScanQuickAction.NONE -> R.string.ai_scan
    }

    private fun updateBubbleAppearance() {
        val v = bubbleView ?: return
        val density = resources.displayMetrics.density
        val armed = ScreenScanStore.getArmedQuickAction(this)
        v.setImageResource(iconResForAction(armed))
        if (armed == ScanQuickAction.NONE) {
            v.clearColorFilter()
            val pad = (9 * density).toInt()
            v.setPadding(pad, pad, pad, pad)
        } else {
            v.setColorFilter(Color.WHITE)
            val pad = (11 * density).toInt()
            v.setPadding(pad, pad, pad, pad)
        }
        val strokeColor = if (armed == ScanQuickAction.NONE) Color.argb(220, 255, 255, 255) else Color.parseColor("#FFE58F")
        val strokeWidth = if (armed == ScanQuickAction.NONE) (1.5f * density).toInt().coerceAtLeast(1) else (2.4f * density).toInt().coerceAtLeast(2)
        v.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            styleColorsForAction(armed)
        ).apply {
            shape = GradientDrawable.OVAL
            setStroke(strokeWidth, strokeColor)
        }
    }

    private fun armQuickScanAction(action: ScanQuickAction) {
        val current = ScreenScanStore.getArmedQuickAction(this)
        closeRadialMenu(instant = true)
        if (current == action) {
            ScreenScanStore.setArmedQuickAction(ScanQuickAction.NONE, applicationContext)
            updateBubbleAppearance()
            Toast.makeText(applicationContext, R.string.ai_scan_arm_cleared, Toast.LENGTH_SHORT).show()
            scheduleAutoDock()
            return
        }
        ScreenScanStore.setArmedQuickAction(action, applicationContext)
        updateBubbleAppearance()
        val actionName = getString(labelResForAction(action))
        val hintRes = if (ScreenScanStore.getDockerTriggerMode(this) == DockerTriggerMode.SECOND_LONG_PRESS) {
            R.string.ai_scan_arm_second_lp_hint
        } else {
            R.string.ai_scan_arm_single_tap_hint
        }
        Toast.makeText(applicationContext, getString(hintRes, actionName), Toast.LENGTH_LONG).show()
        scheduleAutoDock()
    }

    private fun launchQuickScanAction(action: ScanQuickAction) {
        closeRadialMenu(instant = true)
        ScreenScanStore.setArmedQuickAction(ScanQuickAction.NONE, applicationContext)
        updateBubbleAppearance()
        bubbleView?.visibility = View.GONE
        ScreenScanStore.setPendingQuickAction(action, applicationContext)
        handler.postDelayed({
            ScreenScanCaptureCoordinator.startCapture(applicationContext, fromKeyboard = false)
        }, 90L)
    }

    private fun stopFloatingServiceCompletely() {
        closeRadialMenu(instant = true)
        ScreenScanStore.setArmedQuickAction(ScanQuickAction.NONE, applicationContext)
        ScreenScanStore.setFloatingEnabled(applicationContext, false)
        removeOverlayViews()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun openRadialMenu() {
        if (isRadialOpen) return
        val wm = windowManager ?: return
        val lp = layoutParams ?: return
        val bubble = bubbleView ?: return

        isRadialOpen = true
        handler.removeCallbacks(idleDockRunnable)

        val density = resources.displayMetrics.density
        val sizePx = lp.width.takeIf { it > 0 } ?: (48 * density).toInt()
        val curW = resources.displayMetrics.widthPixels
        val curH = resources.displayMetrics.heightPixels

        val cx = (lp.x + sizePx / 2f).coerceIn(28f * density, curW - 28f * density)
        val cy = (lp.y + sizePx / 2f).coerceIn(48f * density, curH - 48f * density)

        val overlayLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        val root = FrameLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(Color.argb(115, 10, 11, 20))
            alpha = 0f
            isClickable = true
            setOnClickListener { closeRadialMenu(instant = false) }
        }

        val armed = ScreenScanStore.getArmedQuickAction(this)
        val hubSizePx = (52 * density).toInt()
        val hubView = ImageView(this).apply {
            setImageResource(iconResForAction(armed))
            if (armed == ScanQuickAction.NONE) {
                val pad = (10 * density).toInt()
                setPadding(pad, pad, pad, pad)
            } else {
                setColorFilter(Color.WHITE)
                val pad = (12 * density).toInt()
                setPadding(pad, pad, pad, pad)
            }
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                styleColorsForAction(armed)
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke(
                    (2f * density).toInt().coerceAtLeast(1),
                    if (armed == ScanQuickAction.NONE) Color.WHITE else Color.parseColor("#FFE58F")
                )
            }
            elevation = 14f * density
            setOnClickListener {
                if (armed != ScanQuickAction.NONE) {
                    ScreenScanStore.setArmedQuickAction(ScanQuickAction.NONE, applicationContext)
                    updateBubbleAppearance()
                    Toast.makeText(applicationContext, R.string.ai_scan_arm_cleared, Toast.LENGTH_SHORT).show()
                }
                closeRadialMenu(instant = false)
            }
        }
        val hubLp = FrameLayout.LayoutParams(hubSizePx, hubSizePx, Gravity.TOP or Gravity.START).apply {
            leftMargin = (cx - hubSizePx / 2f).toInt()
            topMargin = (cy - hubSizePx / 2f).toInt()
        }
        root.addView(hubView, hubLp)

        val actions = listOf(
            RadialActionItem(
                quickAction = ScanQuickAction.QUICK_TRANSLATE,
                iconRes = R.drawable.ic_ai_translate,
                labelRes = R.string.ai_radial_translate,
                circleTopColor = Color.parseColor("#7D63FF"),
                circleBottomColor = Color.parseColor("#4D35BA"),
                strokeColor = Color.argb(220, 224, 214, 255),
                onClick = { armQuickScanAction(ScanQuickAction.QUICK_TRANSLATE) }
            ),
            RadialActionItem(
                quickAction = ScanQuickAction.QUICK_OCR_COPY,
                iconRes = R.drawable.ic_ai_ocr,
                labelRes = R.string.ai_radial_ocr,
                circleTopColor = Color.parseColor("#4D8EFF"),
                circleBottomColor = Color.parseColor("#2A57B8"),
                strokeColor = Color.argb(215, 204, 225, 255),
                onClick = { armQuickScanAction(ScanQuickAction.QUICK_OCR_COPY) }
            ),
            RadialActionItem(
                quickAction = ScanQuickAction.QUICK_VOICE_ASK,
                iconRes = R.drawable.ic_ai_mic,
                labelRes = R.string.ai_radial_voice,
                circleTopColor = Color.parseColor("#38B6A8"),
                circleBottomColor = Color.parseColor("#1D7A72"),
                strokeColor = Color.argb(215, 200, 255, 248),
                onClick = { armQuickScanAction(ScanQuickAction.QUICK_VOICE_ASK) }
            ),
            RadialActionItem(
                quickAction = ScanQuickAction.QUICK_LENS_SHOP,
                iconRes = R.drawable.ic_ai_lens,
                labelRes = R.string.ai_radial_shop,
                circleTopColor = Color.parseColor("#F58B42"),
                circleBottomColor = Color.parseColor("#BF5617"),
                strokeColor = Color.argb(220, 255, 228, 204),
                onClick = { armQuickScanAction(ScanQuickAction.QUICK_LENS_SHOP) }
            ),
            RadialActionItem(
                quickAction = null,
                iconRes = R.drawable.ic_ai_settings,
                labelRes = R.string.ai_radial_settings,
                circleTopColor = Color.parseColor("#424557"),
                circleBottomColor = Color.parseColor("#252734"),
                strokeColor = Color.argb(190, 255, 255, 255),
                onClick = {
                    closeRadialMenu(instant = true)
                    SettingsDestination.navigateTo(SettingsDestination.AiAssistant)
                    runCatching {
                        startActivity(Intent(this@ScreenScanFloatingService, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    scheduleAutoDock()
                }
            ),
            RadialActionItem(
                quickAction = null,
                iconRes = R.drawable.ic_close,
                labelRes = R.string.ai_radial_close,
                circleTopColor = Color.parseColor("#E34E55"),
                circleBottomColor = Color.parseColor("#A3252C"),
                strokeColor = Color.argb(215, 255, 210, 210),
                onClick = { stopFloatingServiceCompletely() }
            )
        )

        val onLeftEdge = cx < curW / 2f
        val startDeg = if (onLeftEdge) -78.0 else 102.0
        val sweepDeg = 156.0
        val radiusPx = (118f * density).coerceAtMost(curW * 0.44f)

        val orbPx = (46 * density).toInt()
        val itemWidthPx = (78 * density).toInt()
        val itemHeightPx = (72 * density).toInt()
        val orbCenterYOffset = orbPx / 2f

        val minX = (10 * density).toInt()
        val maxX = (curW - itemWidthPx - (10 * density).toInt()).coerceAtLeast(minX)
        val minY = (28 * density).toInt()
        val maxY = (curH - itemHeightPx - (22 * density).toInt()).coerceAtLeast(minY)

        val interpolator = OvershootInterpolator(1.22f)
        val count = actions.size
        actions.forEachIndexed { idx, item ->
            val deg = if (count > 1) {
                val fraction = idx.toDouble() / (count - 1).toDouble()
                val mapped = if (onLeftEdge) startDeg + fraction * sweepDeg else (startDeg + sweepDeg) - fraction * sweepDeg
                mapped
            } else 0.0
            val rad = Math.toRadians(deg)
            val rawX = cx + radiusPx * cos(rad).toFloat()
            val rawY = cy + radiusPx * sin(rad).toFloat()

            val targetLeft = (rawX - itemWidthPx / 2f).toInt().coerceIn(minX, maxX)
            val targetTop = (rawY - orbCenterYOffset).toInt().coerceIn(minY, maxY)

            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                isFocusable = false
                setOnClickListener { item.onClick() }
            }

            val isItemArmed = item.quickAction != null && item.quickAction == armed
            val iconBtn = ImageView(this).apply {
                setImageResource(item.iconRes)
                setColorFilter(Color.WHITE)
                val iPad = (11 * density).toInt()
                setPadding(iPad, iPad, iPad, iPad)
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(item.circleTopColor, item.circleBottomColor)
                ).apply {
                    shape = GradientDrawable.OVAL
                    setStroke(
                        if (isItemArmed) (2.5f * density).toInt().coerceAtLeast(2) else (1.5f * density).toInt().coerceAtLeast(1),
                        if (isItemArmed) Color.parseColor("#FFE58F") else item.strokeColor
                    )
                }
                elevation = 10f * density
            }
            container.addView(iconBtn, LinearLayout.LayoutParams(orbPx, orbPx))

            val labelPill = TextView(this).apply {
                text = getString(item.labelRes)
                setTextColor(if (isItemArmed) Color.parseColor("#FFE58F") else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setPadding((6 * density).toInt(), (2 * density).toInt(), (6 * density).toInt(), (2 * density).toInt())
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 999f * density
                    setColor(Color.argb(220, 22, 24, 34))
                    setStroke(
                        (0.8f * density).toInt().coerceAtLeast(1),
                        if (isItemArmed) Color.parseColor("#FFE58F") else Color.argb(70, 255, 255, 255)
                    )
                }
            }
            val labelLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (4 * density).toInt()
            }
            container.addView(labelPill, labelLp)

            val itemLp = FrameLayout.LayoutParams(itemWidthPx, itemHeightPx, Gravity.TOP or Gravity.START).apply {
                leftMargin = targetLeft
                topMargin = targetTop
            }
            root.addView(container, itemLp)

            val startOffsetX = (cx - (targetLeft + itemWidthPx / 2f))
            val startOffsetY = (cy - (targetTop + orbCenterYOffset))
            container.translationX = startOffsetX
            container.translationY = startOffsetY
            container.scaleX = 0.3f
            container.scaleY = 0.3f
            container.alpha = 0f

            container.animate()
                .translationX(0f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setStartDelay(idx * 24L)
                .setDuration(240L)
                .setInterpolator(interpolator)
                .start()
        }

        radialOverlayView = root
        bubble.visibility = View.INVISIBLE
        runCatching { wm.addView(root, overlayLp) }
        root.animate().alpha(1f).setDuration(180L).start()
    }

    private fun closeRadialMenu(instant: Boolean) {
        if (!isRadialOpen && radialOverlayView == null) return
        isRadialOpen = false
        val overlay = radialOverlayView
        radialOverlayView = null
        if (overlay != null) {
            if (instant) {
                runCatching { windowManager?.removeViewImmediate(overlay) }
            } else {
                overlay.animate()
                    .alpha(0f)
                    .setDuration(140L)
                    .withEndAction {
                        runCatching { windowManager?.removeViewImmediate(overlay) }
                    }
                    .start()
            }
        }
        bubbleView?.let { b ->
            if (ScreenScanStore.isFloatingEnabled(this)) {
                b.visibility = View.VISIBLE
                b.alpha = 1f
                updateBubbleAppearance()
                if (!instant) scheduleAutoDock()
            }
        }
    }

    private fun createBubble() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm
        val density = resources.displayMetrics.density
        val sizePx = (48 * density).toInt()
        val closeSizePx = (52 * density).toInt()
        val closeBottomMarginPx = (44 * density).toInt()
        val prefs = prefs()
        val screenW = resources.displayMetrics.widthPixels
        val defaultY = (resources.displayMetrics.heightPixels * 0.42f).toInt()
        val savedLeft = prefs.getBoolean(ScreenScanStore.PREF_FLOATING_LEFT, false)
        val savedY = prefs.getInt(ScreenScanStore.PREF_FLOATING_Y, defaultY)

        val windowType = overlayWindowType()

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
            elevation = 10f * density
            contentDescription = getString(R.string.ai_scan)
        }
        bubbleView = view
        updateBubbleAppearance()

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val dragTouchSlop = maxOf((touchSlop * 2.2f).toInt(), (16f * density).toInt())
        val dismissRadiusPx = 62f * density
        val longPressTimeoutMs = 340L
        var startX = 0
        var startY = 0
        var downRawX = 0f
        var downRawY = 0f
        var moved = false
        var overDismissZone = false
        var longPressTriggered = false

        val longPressRunnable = Runnable {
            if (!moved && !isRadialOpen) {
                longPressTriggered = true
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                val armed = ScreenScanStore.getArmedQuickAction(this@ScreenScanFloatingService)
                val triggerMode = ScreenScanStore.getDockerTriggerMode(this@ScreenScanFloatingService)
                if (armed != ScanQuickAction.NONE && triggerMode == DockerTriggerMode.SECOND_LONG_PRESS) {
                    launchQuickScanAction(armed)
                } else {
                    openRadialMenu()
                }
            }
        }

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
                    longPressTriggered = false
                    handler.removeCallbacks(longPressRunnable)
                    handler.postDelayed(longPressRunnable, longPressTimeoutMs)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (longPressTriggered) return@setOnTouchListener true
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && (abs(dx) > dragTouchSlop || abs(dy) > dragTouchSlop)) {
                        moved = true
                        handler.removeCallbacks(longPressRunnable)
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
                    handler.removeCallbacks(longPressRunnable)
                    closeTarget.visibility = View.GONE
                    closeTarget.background = closeBgNormal
                    closeTarget.scaleX = 1.0f
                    closeTarget.scaleY = 1.0f
                    if (longPressTriggered) {
                        overDismissZone = false
                        return@setOnTouchListener true
                    }
                    if (moved && event.actionMasked == MotionEvent.ACTION_UP && overDismissZone) {
                        stopFloatingServiceCompletely()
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
                        val armed = ScreenScanStore.getArmedQuickAction(this@ScreenScanFloatingService)
                        val triggerMode = ScreenScanStore.getDockerTriggerMode(this@ScreenScanFloatingService)
                        if (armed != ScanQuickAction.NONE) {
                            if (triggerMode == DockerTriggerMode.SINGLE_TAP_WHEN_ARMED) {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                launchQuickScanAction(armed)
                            } else {
                                openRadialMenu()
                            }
                        } else {
                            launchQuickScanAction(ScanQuickAction.NONE)
                        }
                    } else {
                        scheduleAutoDock()
                    }
                    overDismissZone = false
                    true
                }
                else -> false
            }
        }

        isDocked = false
        runCatching { wm.addView(view, lp) }
        scheduleAutoDock()
    }

    private fun removeOverlayViews() {
        handler.removeCallbacks(idleDockRunnable)
        closeRadialMenu(instant = true)
        bubbleView?.let { v -> runCatching { windowManager?.removeViewImmediate(v) } }
        bubbleView = null
        closeTargetView?.let { v -> runCatching { windowManager?.removeViewImmediate(v) } }
        closeTargetView = null
    }

    private fun setBubbleVisible(visible: Boolean) {
        handler.post {
            if (!visible) closeRadialMenu(instant = true)
            bubbleView?.visibility = if (visible) View.VISIBLE else View.GONE
            if (visible) {
                updateBubbleAppearance()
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

        @JvmStatic
        fun refreshBubbleAppearance() {
            activeInstance?.handler?.post {
                activeInstance?.updateBubbleAppearance()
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
