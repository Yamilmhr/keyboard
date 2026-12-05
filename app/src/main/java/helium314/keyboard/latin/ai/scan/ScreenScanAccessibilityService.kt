// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.RequiresApi

class ScreenScanAccessibilityService : AccessibilityService() {
    private var buttonCallback: AccessibilityButtonController.AccessibilityButtonCallback? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            registerAccessibilityButton()
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun registerAccessibilityButton() {
        val cb = object : AccessibilityButtonController.AccessibilityButtonCallback() {
            override fun onClicked(controller: AccessibilityButtonController) {
                ScreenScanCaptureCoordinator.startCapture(this@ScreenScanAccessibilityService, fromKeyboard = false)
            }
        }
        buttonCallback = cb
        runCatching { accessibilityButtonController.registerAccessibilityButtonCallback(cb) }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            buttonCallback?.let { runCatching { accessibilityButtonController.unregisterAccessibilityButtonCallback(it) } }
        }
        buttonCallback = null
        if (instance === this) instance = null
        super.onDestroy()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun captureApi30(fromKeyboard: Boolean, onDone: (Boolean) -> Unit) {
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    val hb = screenshot.hardwareBuffer
                    val wrapped = Bitmap.wrapHardwareBuffer(hb, screenshot.colorSpace)
                    val copy = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                    wrapped?.recycle()
                    hb.close()
                    if (copy != null) {
                        ScreenScanStore.setBitmap(copy, fromKeyboard)
                        ScreenScanStore.saveLastCaptureFallback(this@ScreenScanAccessibilityService, copy)
                        startActivity(Intent(this@ScreenScanAccessibilityService, ScreenScanOverlayActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        })
                        onDone(true)
                    } else {
                        onDone(false)
                    }
                }

                override fun onFailure(errorCode: Int) {
                    onDone(false)
                }
            }
        )
    }

    companion object {
        @Volatile
        private var instance: ScreenScanAccessibilityService? = null

        fun isAvailable(): Boolean = instance != null

        fun tryCapture(fromKeyboard: Boolean, onFallback: () -> Unit): Boolean {
            val svc = instance ?: return false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
            svc.captureApi30(fromKeyboard) { success ->
                if (!success) onFallback()
            }
            return true
        }
    }
}
