// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.content.Context
import android.content.Intent
import android.os.Build

object ScreenScanCaptureCoordinator {
    @JvmStatic
    fun startCapture(context: Context, fromKeyboard: Boolean) {
        val appCtx = context.applicationContext
        ScreenScanFloatingService.notifyCaptureStarted()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && ScreenScanAccessibilityService.isAvailable()) {
            val started = ScreenScanAccessibilityService.tryCapture(fromKeyboard) {
                launchMediaProjection(appCtx, fromKeyboard)
            }
            if (started) return
        }
        launchMediaProjection(appCtx, fromKeyboard)
    }

    @JvmStatic
    fun launchDelayed(context: Context, delayMs: Long, fromKeyboard: Boolean) {
        ScreenScanFloatingService.notifyCaptureStarted()
        val intent = Intent(context, ScreenScanTrampolineActivity::class.java).apply {
            putExtra(ScreenScanTrampolineActivity.EXTRA_DELAY_MS, delayMs)
            putExtra(ScreenScanTrampolineActivity.EXTRA_FROM_KEYBOARD, fromKeyboard)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        context.startActivity(intent)
    }

    private fun launchMediaProjection(context: Context, fromKeyboard: Boolean) {
        val intent = Intent(context, ScreenCapturePermissionActivity::class.java).apply {
            putExtra(ScreenCapturePermissionActivity.EXTRA_FROM_KEYBOARD, fromKeyboard)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        context.startActivity(intent)
    }
}
