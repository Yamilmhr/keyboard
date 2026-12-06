// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import helium314.keyboard.latin.R

data class StoreLinkOption(val label: String, val url: String)

object VisualSearchHelper {
    private val LENS_PACKAGES = listOf("com.google.ar.lens", "com.google.android.googlequicksearchbox")
    private const val CHROME_PACKAGE = "com.android.chrome"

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

    fun openUrlInChrome(context: Context, url: String): Boolean {
        val clean = url.trim()
        if (clean.isEmpty()) return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val chromeIntent = Intent(intent).setPackage(CHROME_PACKAGE)
        if (context.packageManager.resolveActivity(chromeIntent, 0) != null) {
            if (runCatching { context.startActivity(chromeIntent) }.isSuccess) return true
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun openGoogleWebSearch(context: Context, query: String): Boolean {
        val clean = query.trim()
        if (clean.isEmpty()) return false
        val url = "https://www.google.com/search?q=${Uri.encode(clean)}"
        return openUrlInChrome(context, url)
    }

    fun buildStoreSearchLinks(query: String): List<StoreLinkOption> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val encoded = Uri.encode(clean)
        val encodedBuy = Uri.encode("خرید قیمت $clean")
        return listOf(
            StoreLinkOption("Google Shopping", "https://www.google.com/search?tbm=shop&q=$encoded"),
            StoreLinkOption("ترب (Torob)", "https://torob.com/search/?query=$encoded"),
            StoreLinkOption("دیجی‌کالا (Digikala)", "https://www.digikala.com/search/?q=$encoded"),
            StoreLinkOption("خرید در گوگل", "https://www.google.com/search?q=$encodedBuy"),
            StoreLinkOption("Amazon", "https://www.amazon.com/s?k=$encoded")
        )
    }

    fun openStoreSearch(context: Context, storeId: String, query: String): Boolean {
        val clean = query.trim()
        if (clean.isEmpty()) return false
        val encoded = Uri.encode(clean)
        val url = when (storeId) {
            "digikala" -> "https://www.digikala.com/search/?q=$encoded"
            "torob" -> "https://torob.com/search/?query=$encoded"
            else -> "https://www.google.com/search?tbm=shop&q=$encoded"
        }
        return openUrlInChrome(context, url)
    }
}
