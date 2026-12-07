// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.hypot

object ScreenScanObjectDetector {
    suspend fun detect(
        context: Context,
        fullBitmap: Bitmap,
        mode: ObjectDetectionMode,
        visionClient: AiVisionClient
    ): List<DetectedObjectBox> = when (mode) {
        ObjectDetectionMode.MANUAL -> emptyList()
        ObjectDetectionMode.GEMINI_AI -> runCatching { visionClient.detectObjects(context, fullBitmap) }.getOrDefault(emptyList())
        ObjectDetectionMode.MLKIT_OFFLINE -> detectWithMlKit(fullBitmap)
    }

    private suspend fun detectWithMlKit(fullBitmap: Bitmap): List<DetectedObjectBox> = withContext(Dispatchers.Default) {
        val maxSide = maxOf(fullBitmap.width, fullBitmap.height)
        val scaled = if (maxSide > 1080 && maxSide > 0) {
            val ratio = 1080f / maxSide.toFloat()
            val w = (fullBitmap.width * ratio).toInt().coerceAtLeast(32)
            val h = (fullBitmap.height * ratio).toInt().coerceAtLeast(32)
            Bitmap.createScaledBitmap(fullBitmap, w, h, true)
        } else {
            fullBitmap
        }
        val imgW = scaled.width.toFloat().coerceAtLeast(1f)
        val imgH = scaled.height.toFloat().coerceAtLeast(1f)

        suspendCancellableCoroutine { cont ->
            val options = ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
                .enableMultipleObjects()
                .enableClassification()
                .build()
            val detector = ObjectDetection.getClient(options)
            cont.invokeOnCancellation {
                runCatching { detector.close() }
            }
            val inputImage = InputImage.fromBitmap(scaled, 0)
            detector.process(inputImage)
                .addOnSuccessListener { results ->
                    runCatching { detector.close() }
                    val boxes = results.mapNotNull { obj ->
                        val rect = obj.boundingBox
                        val l = (rect.left / imgW).coerceIn(0.02f, 0.91f)
                        val t = (rect.top / imgH).coerceIn(0.02f, 0.91f)
                        val r = (rect.right / imgW).coerceIn((l + 0.05f).coerceAtMost(0.98f), 0.98f)
                        val b = (rect.bottom / imgH).coerceIn((t + 0.05f).coerceAtMost(0.98f), 0.98f)
                        val w = r - l
                        val h = b - t
                        if (w >= 0.06f && h >= 0.06f && !(w > 0.93f && h > 0.93f)) {
                            DetectedObjectBox(l, t, r, b, obj.labels.firstOrNull()?.text.orEmpty())
                        } else {
                            null
                        }
                    }.sortedByDescending { item ->
                        val cx = (item.left + item.right) / 2f
                        val cy = (item.top + item.bottom) / 2f
                        val dist = hypot((cx - 0.5f).toDouble(), (cy - 0.45f).toDouble())
                        val area = ((item.right - item.left) * (item.bottom - item.top)).toDouble()
                        area.coerceAtMost(0.45) - dist * 0.65
                    }
                    if (cont.isActive) cont.resume(boxes)
                }
                .addOnFailureListener {
                    runCatching { detector.close() }
                    if (cont.isActive) cont.resume(emptyList())
                }
        }
    }
}
