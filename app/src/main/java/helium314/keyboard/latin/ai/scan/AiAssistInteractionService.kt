// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.view.View

class AiAssistInteractionService : VoiceInteractionService()

class AiAssistSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = AiAssistSession(this)
}

class AiAssistRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        listener?.error(SpeechRecognizer.ERROR_CLIENT)
    }

    override fun onCancel(listener: Callback?) = Unit
    override fun onStopListening(listener: Callback?) = Unit
}

class AiAssistSession(context: android.content.Context) : VoiceInteractionSession(context) {
    private val handler = Handler(Looper.getMainLooper())
    private var handledScreenshot = false

    private val fallbackRunnable = Runnable {
        if (!handledScreenshot) {
            handledScreenshot = true
            ScreenScanCaptureCoordinator.startCapture(context.applicationContext, fromKeyboard = false)
            finish()
        }
    }

    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        setUiEnabled(false)
    }

    override fun onCreateContentView(): View = View(context)

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        handledScreenshot = false
        ScreenScanFloatingService.notifyCaptureStarted()
        handler.removeCallbacks(fallbackRunnable)
        handler.postDelayed(fallbackRunnable, 700L)
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        handler.removeCallbacks(fallbackRunnable)
        if (handledScreenshot) return
        handledScreenshot = true

        val copy = screenshot?.copy(Bitmap.Config.ARGB_8888, false)
        if (copy != null) {
            ScreenScanStore.setBitmap(copy, fromKeyboard = false)
            ScreenScanStore.saveLastCaptureFallback(context, copy)
            val intent = Intent(context, ScreenScanOverlayActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                runCatching { startAssistantActivity(intent) }.onFailure { context.startActivity(intent) }
            } else {
                context.startActivity(intent)
            }
        } else {
            ScreenScanCaptureCoordinator.startCapture(context.applicationContext, fromKeyboard = false)
        }
        finish()
    }

    override fun onHide() {
        handler.removeCallbacks(fallbackRunnable)
        super.onHide()
    }
}
