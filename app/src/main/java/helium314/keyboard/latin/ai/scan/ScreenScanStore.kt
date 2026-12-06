// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.prefs
import java.io.File
import java.io.FileOutputStream

enum class ScanQuickAction {
    NONE, QUICK_TRANSLATE, QUICK_OCR_COPY, QUICK_VOICE_ASK, QUICK_LENS_SHOP
}

object ScreenScanStore {
    const val PREF_FLOATING_SCAN = "pref_ai_screen_scan_floating"
    const val PREF_FLOATING_Y = "pref_ai_screen_scan_floating_y"
    const val PREF_FLOATING_LEFT = "pref_ai_screen_scan_floating_left"
    const val PREF_SCAN_TARGET_LANG = "pref_ai_screen_scan_target_lang"
    const val CHANNEL_ID = "ai_screen_scan_channel"

    @Volatile
    private var currentBitmap: Bitmap? = null

    @Volatile
    var launchedFromKeyboard: Boolean = false
        private set

    @Volatile
    private var pendingInsertText: String? = null

    @Volatile
    private var pendingQuickAction: ScanQuickAction = ScanQuickAction.NONE

    @Synchronized
    fun setBitmap(bitmap: Bitmap?, fromKeyboard: Boolean) {
        currentBitmap = bitmap
        launchedFromKeyboard = fromKeyboard
    }

    @Synchronized
    fun getBitmap(): Bitmap? = currentBitmap?.takeIf { !it.isRecycled }

    @Synchronized
    fun clearBitmap() {
        currentBitmap = null
    }

    @Synchronized
    fun setPendingQuickAction(action: ScanQuickAction) {
        pendingQuickAction = action
    }

    @Synchronized
    fun consumeQuickAction(): ScanQuickAction {
        val action = pendingQuickAction
        pendingQuickAction = ScanQuickAction.NONE
        return action
    }

    @JvmStatic
    @Synchronized
    fun setPendingInsertText(text: String?) {
        pendingInsertText = text?.takeIf { it.isNotEmpty() }
    }

    @JvmStatic
    @Synchronized
    fun consumePendingInsertText(): String? {
        val v = pendingInsertText
        pendingInsertText = null
        return v
    }

    fun isFloatingEnabled(context: Context): Boolean =
        context.prefs().getBoolean(PREF_FLOATING_SCAN, false)

    fun setFloatingEnabled(context: Context, enabled: Boolean) {
        context.prefs().edit { putBoolean(PREF_FLOATING_SCAN, enabled) }
    }

    fun getTargetLanguage(context: Context): String =
        context.prefs().getString(PREF_SCAN_TARGET_LANG, "فارسی") ?: "فارسی"

    fun setTargetLanguage(context: Context, lang: String) {
        context.prefs().edit { putString(PREF_SCAN_TARGET_LANG, lang) }
    }

    fun canDrawOverlays(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    fun saveLastCaptureFallback(context: Context, bitmap: Bitmap) {
        runCatching {
            val dir = File(context.cacheDir, "screen_scan").apply { mkdirs() }
            val file = File(dir, "last_capture.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
        }
    }

    fun loadLastCaptureFallback(context: Context): Bitmap? = runCatching {
        val file = File(File(context.cacheDir, "screen_scan"), "last_capture.jpg")
        if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
    }.getOrNull()

    fun saveCroppedJpegUri(context: Context, bitmap: Bitmap): Uri? = runCatching {
        val dir = File(context.cacheDir, "screen_scan").apply { mkdirs() }
        val file = File(dir, "scan_crop_${System.currentTimeMillis()}.jpg")
        dir.listFiles()?.filter { it.name.startsWith("scan_crop_") && it != file }?.forEach { it.delete() }
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        FileProvider.getUriForFile(context, "${context.packageName}.screenscan.fileprovider", file)
    }.getOrNull()

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.ai_scan_notif_channel),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    setShowBadge(false)
                    enableLights(false)
                    enableVibration(false)
                    setSound(null, null)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }
}
