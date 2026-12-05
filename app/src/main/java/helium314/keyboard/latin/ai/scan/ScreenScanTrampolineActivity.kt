// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper

class ScreenScanTrampolineActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isAssist = intent?.action == Intent.ACTION_ASSIST
        val delayMs = intent?.getLongExtra(EXTRA_DELAY_MS, if (isAssist) 120L else 360L) ?: 360L
        val fromKeyboard = intent?.getBooleanExtra(EXTRA_FROM_KEYBOARD, false) == true
        handler.postDelayed({
            ScreenScanCaptureCoordinator.startCapture(applicationContext, fromKeyboard)
            finish()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }, delayMs.coerceIn(0L, 1200L))
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_DELAY_MS = "delay_ms"
        const val EXTRA_FROM_KEYBOARD = "from_keyboard"
    }
}
