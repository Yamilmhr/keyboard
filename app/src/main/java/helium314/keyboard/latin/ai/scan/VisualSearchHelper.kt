// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import helium314.keyboard.latin.R

object VisualSearchHelper {
    private val LENS_PACKAGES = listOf("com.google.ar.lens", "com.google.android.googlequicksearchbox")

    fun openLensDirectly(context: Context, croppedBitmap: Bitmap): Boolean {
        val uri = ScreenScanStore.saveCroppedJpegUri(context, croppedBitmap) ?: return false
        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("scan_crop", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pm = context.packageManager
        for (pkg in LENS_PACKAGES) {
            val targeted = Intent(baseIntent).setPackage(pkg)
            if (pm.resolveActivity(targeted, 0) != null) {
                val ok = runCatching { context.startActivity(targeted) }.isSuccess
                if (ok) return true
            }
        }
        return false
    }

    fun openLensOrImageShare(context: Context, croppedBitmap: Bitmap): Boolean {
        if (openLensDirectly(context, croppedBitmap)) return true
        val uri = ScreenScanStore.saveCroppedJpegUri(context, croppedBitmap) ?: return false
        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("scan_crop", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (context.packageManager.resolveActivity(baseIntent, 0) != null) {
            val chooser = Intent.createChooser(baseIntent, context.getString(R.string.ai_scan_share_lens))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            return runCatching { context.startActivity(chooser) }.isSuccess
        }
        return false
    }

    fun openGoogleWebSearch(context: Context, query: String): Boolean {
        val clean = query.trim()
        if (clean.isEmpty()) return false
        val url = "https://www.google.com/search?q=${Uri.encode(clean)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
