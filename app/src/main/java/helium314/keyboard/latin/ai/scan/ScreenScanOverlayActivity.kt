// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.voice.WhisperAudioRecorder
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private enum class DragMode {
    NONE, MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, LEFT, RIGHT, TOP, BOTTOM, DRAW_NEW
}

private data class CropBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

private fun containsRtlChars(text: String): Boolean = text.any { ch ->
    ch in '\u0600'..'\u06FF' ||
        ch in '\u0750'..'\u077F' ||
        ch in '\uFB50'..'\uFDFF' ||
        ch in '\uFE70'..'\uFEFF'
}

class ScreenScanOverlayActivity : ComponentActivity() {
    private var pendingPermissionCallback: ((Boolean) -> Unit)? = null
    private val micPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingPermissionCallback?.invoke(granted)
        pendingPermissionCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = AndroidColor.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = AndroidColor.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val bitmap = ScreenScanStore.getBitmap() ?: ScreenScanStore.loadLastCaptureFallback(this)
        val quickAction = ScreenScanStore.consumeQuickAction(this)
        if (bitmap == null) {
            Toast.makeText(this, R.string.ai_scan_capture_failed, Toast.LENGTH_SHORT).show()
            finishOverlayCleanly()
            return
        }
        val fromKeyboard = ScreenScanStore.launchedFromKeyboard

        setContent {
            Theme {
                ScreenScanOverlayContent(
                    bitmap = bitmap,
                    fromKeyboard = fromKeyboard,
                    quickAction = quickAction,
                    onRequestMicPermission = { cb ->
                        pendingPermissionCallback = cb
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onClose = { finishOverlayCleanly() },
                    onOpenSettings = {
                        SettingsDestination.navigateTo(SettingsDestination.AiAssistant)
                        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finishOverlayCleanly()
                    }
                )
            }
        }
    }

    private fun finishOverlayCleanly() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            finishAndRemoveTask()
        } else {
            finish()
        }
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        pendingPermissionCallback = null
        ScreenScanStore.clearBitmap()
        ScreenScanFloatingService.notifyCaptureFinished(this)
        super.onDestroy()
    }
}

@Composable
private fun ScreenScanOverlayContent(
    bitmap: Bitmap,
    fromKeyboard: Boolean,
    quickAction: ScanQuickAction,
    onRequestMicPermission: ((Boolean) -> Unit) -> Unit,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val visionClient = remember { AiVisionClient() }
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

    val detectionMode = remember { ScreenScanStore.getObjectDetectionMode(context) }
    var userModifiedCrop by remember { mutableStateOf(false) }
    var detectedObjects by remember { mutableStateOf<List<DetectedObjectBox>>(emptyList()) }
    var isDetectingObjects by remember { mutableStateOf(false) }

    var cropBox by remember {
        mutableStateOf(
            when (quickAction) {
                ScanQuickAction.QUICK_TRANSLATE,
                ScanQuickAction.QUICK_OCR_COPY -> CropBox(0.03f, 0.08f, 0.97f, 0.92f)
                ScanQuickAction.QUICK_LENS_SHOP -> CropBox(0.15f, 0.24f, 0.85f, 0.66f)
                else -> CropBox(0.10f, 0.24f, 0.90f, 0.50f)
            }
        )
    }
    var targetLanguage by remember { mutableStateOf(ScreenScanStore.getTargetLanguage(context)) }
    var customQuestion by remember { mutableStateOf("") }

    var isRecordingVoice by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    val audioRecorder = remember { WhisperAudioRecorder { } }
    DisposableEffect(Unit) {
        onDispose { audioRecorder.cancel() }
    }
    LaunchedEffect(isRecordingVoice) {
        if (isRecordingVoice) {
            recordingSeconds = 0
            while (isRecordingVoice) {
                delay(1000L)
                recordingSeconds += 1
            }
        }
    }

    var isLoading by remember { mutableStateOf(false) }
    var autoCopyOcrPending by remember { mutableStateOf(quickAction == ScanQuickAction.QUICK_OCR_COPY) }
    var sheetCollapsed by remember { mutableStateOf(false) }
    var showLanguageDrawer by remember { mutableStateOf(false) }
    var resultText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var providerLabel by remember { mutableStateOf<String?>(null) }
    var lastAction by remember { mutableStateOf<ScanAction?>(null) }
    var lastSearchQuery by remember { mutableStateOf<String?>(null) }
    var resultLinks by remember { mutableStateOf<List<GroundedLink>>(emptyList()) }
    var resultQueries by remember { mutableStateOf<List<String>>(emptyList()) }
    var croppedPreview by remember { mutableStateOf<Bitmap?>(null) }

    fun cropSelectedBitmap(): Bitmap {
        val x = (cropBox.left * bitmap.width).roundToInt().coerceIn(0, (bitmap.width - 2).coerceAtLeast(0))
        val y = (cropBox.top * bitmap.height).roundToInt().coerceIn(0, (bitmap.height - 2).coerceAtLeast(0))
        val w = ((cropBox.right - cropBox.left) * bitmap.width).roundToInt().coerceIn(2, (bitmap.width - x).coerceAtLeast(2))
        val h = ((cropBox.bottom - cropBox.top) * bitmap.height).roundToInt().coerceIn(2, (bitmap.height - y).coerceAtLeast(2))
        return Bitmap.createBitmap(bitmap, x, y, w, h)
    }

    fun applyVisionSuccess(action: ScanAction, res: VisionResult.Success) {
        resultText = res.text
        providerLabel = res.providerLabel
        resultLinks = res.links
        resultQueries = res.searchQueries
        if (action == ScanAction.IDENTIFY_FOR_SEARCH) {
            lastSearchQuery = res.text
            VisualSearchHelper.openGoogleWebSearch(context, res.text)
        } else if (action == ScanAction.SHOPPING_LINKS && res.searchQueries.isNotEmpty()) {
            lastSearchQuery = res.searchQueries.first()
        }
    }

    fun runVision(action: ScanAction, questionOverride: String? = null) {
        if (isRecordingVoice) {
            audioRecorder.cancel()
            isRecordingVoice = false
        }
        val cropped = cropSelectedBitmap()
        croppedPreview = cropped
        lastAction = action
        if (action != ScanAction.OCR) {
            autoCopyOcrPending = false
        }
        lastSearchQuery = null
        resultLinks = emptyList()
        resultQueries = emptyList()
        errorText = null
        resultText = null
        sheetCollapsed = false
        isLoading = true
        scope.launch {
            val res = visionClient.analyze(context, cropped, action, targetLanguage, questionOverride)
            isLoading = false
            when (res) {
                is VisionResult.Success -> applyVisionSuccess(action, res)
                is VisionResult.Error -> errorText = res.message
            }
        }
    }

    fun runStoreQuickSearch(storeId: String) {
        val existingQuery = resultQueries.firstOrNull() ?: lastSearchQuery
        if (!existingQuery.isNullOrBlank()) {
            VisualSearchHelper.openStoreSearch(context, storeId, existingQuery)
            return
        }
        if (isRecordingVoice) {
            audioRecorder.cancel()
            isRecordingVoice = false
        }
        val cropped = cropSelectedBitmap()
        croppedPreview = cropped
        lastAction = ScanAction.SHOPPING_LINKS
        errorText = null
        resultText = null
        sheetCollapsed = false
        isLoading = true
        scope.launch {
            val res = visionClient.analyze(context, cropped, ScanAction.IDENTIFY_FOR_SEARCH, targetLanguage, null)
            isLoading = false
            when (res) {
                is VisionResult.Success -> {
                    val query = res.searchQueries.firstOrNull() ?: res.text
                    lastSearchQuery = query
                    resultText = query
                    providerLabel = res.providerLabel
                    resultQueries = listOf(query)
                    VisualSearchHelper.openStoreSearch(context, storeId, query)
                }
                is VisionResult.Error -> errorText = res.message
            }
        }
    }

    fun runVoiceAskWithAudio(wavBytes: ByteArray) {
        val cropped = cropSelectedBitmap()
        croppedPreview = cropped
        lastAction = ScanAction.ASK_VOICE
        lastSearchQuery = null
        resultLinks = emptyList()
        resultQueries = emptyList()
        errorText = null
        resultText = null
        sheetCollapsed = false
        isLoading = true
        scope.launch {
            val res = visionClient.analyzeVoiceQuestion(context, cropped, wavBytes)
            isLoading = false
            when (res) {
                is VisionResult.Success -> applyVisionSuccess(ScanAction.ASK_VOICE, res)
                is VisionResult.Error -> errorText = res.message
            }
        }
    }

    fun translateCurrentResult(textToTranslate: String) {
        lastAction = ScanAction.TRANSLATE
        errorText = null
        sheetCollapsed = false
        isLoading = true
        scope.launch {
            val res = visionClient.translateExtractedText(context, textToTranslate, targetLanguage)
            isLoading = false
            when (res) {
                is VisionResult.Success -> {
                    resultText = res.text
                    providerLabel = res.providerLabel
                }
                is VisionResult.Error -> errorText = res.message
            }
        }
    }

    fun toggleVoiceRecording() {
        if (isRecordingVoice) {
            val wav = audioRecorder.stop()
            isRecordingVoice = false
            if (wav != null && wav.size > 128) {
                runVoiceAskWithAudio(wav)
            }
            return
        }
        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            if (audioRecorder.start(scope)) {
                isRecordingVoice = true
            } else {
                Toast.makeText(context, R.string.ai_scan_voice_denied, Toast.LENGTH_SHORT).show()
            }
        } else {
            onRequestMicPermission { granted ->
                if (granted) {
                    if (audioRecorder.start(scope)) {
                        isRecordingVoice = true
                    }
                } else {
                    Toast.makeText(context, R.string.ai_scan_voice_denied, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun triggerVisualSearch() {
        val cropped = cropSelectedBitmap()
        croppedPreview = cropped
        if (VisualSearchHelper.openLensDirectly(context, cropped)) {
            return
        }
        Toast.makeText(context, R.string.ai_scan_lens_unavailable, Toast.LENGTH_SHORT).show()
        runVision(ScanAction.IDENTIFY_FOR_SEARCH)
    }

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("MHRBoard Scan", text))
    }

    fun shareResultText(text: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(shareIntent, context.getString(R.string.ai_scan_share))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
    }

    LaunchedEffect(bitmap, quickAction, detectionMode) {
        val shouldDetect = detectionMode != ObjectDetectionMode.MANUAL &&
            quickAction != ScanQuickAction.QUICK_TRANSLATE &&
            quickAction != ScanQuickAction.QUICK_OCR_COPY
        if (shouldDetect) {
            isDetectingObjects = true
            val boxes = ScreenScanObjectDetector.detect(context, bitmap, detectionMode, visionClient)
            isDetectingObjects = false
            detectedObjects = boxes
            if (boxes.isNotEmpty() && !userModifiedCrop) {
                val primary = boxes[0]
                cropBox = CropBox(primary.left, primary.top, primary.right, primary.bottom)
            }
        }
    }

    LaunchedEffect(resultText, lastAction) {
        val out = resultText
        if (autoCopyOcrPending && lastAction == ScanAction.OCR && !out.isNullOrBlank()) {
            autoCopyOcrPending = false
            copyToClipboard(out)
            Toast.makeText(context, R.string.ai_scan_ocr_copied, Toast.LENGTH_SHORT).show()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val canvasWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val canvasHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val hitRadiusPx = with(density) { 26.dp.toPx() }
            val minBoxPx = with(density) { 44.dp.toPx() }

            var activeDrag by remember { mutableStateOf(DragMode.NONE) }
            var savedBoxBeforeNew by remember { mutableStateOf(cropBox) }
            val lassoPoints = remember { mutableStateListOf<Offset>() }

            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(detectedObjects, resultText, isLoading, errorText) {
                        detectTapGestures { pos ->
                            if (isLoading || resultText != null || errorText != null || detectedObjects.isEmpty()) return@detectTapGestures
                            val tapRadius = hitRadiusPx * 1.35f
                            val hit = detectedObjects.minByOrNull { obj ->
                                val ox = ((obj.left + obj.right) / 2f) * canvasWidthPx
                                val oy = ((obj.top + obj.bottom) / 2f) * canvasHeightPx
                                kotlin.math.hypot((pos.x - ox).toDouble(), (pos.y - oy).toDouble())
                            }
                            if (hit != null) {
                                val ox = ((hit.left + hit.right) / 2f) * canvasWidthPx
                                val oy = ((hit.top + hit.bottom) / 2f) * canvasHeightPx
                                if (kotlin.math.hypot((pos.x - ox).toDouble(), (pos.y - oy).toDouble()) <= tapRadius) {
                                    userModifiedCrop = true
                                    cropBox = CropBox(hit.left, hit.top, hit.right, hit.bottom)
                                }
                            }
                        }
                    }
                    .pointerInput(resultText, isLoading, errorText) {
                        detectDragGestures(
                            onDragStart = { pos ->
                                if (isLoading || resultText != null || errorText != null) {
                                    activeDrag = DragMode.NONE
                                    return@detectDragGestures
                                }
                                userModifiedCrop = true
                                val l = cropBox.left * canvasWidthPx
                                val t = cropBox.top * canvasHeightPx
                                val r = cropBox.right * canvasWidthPx
                                val b = cropBox.bottom * canvasHeightPx

                                fun near(a: Offset, x: Float, y: Float) =
                                    abs(a.x - x) <= hitRadiusPx && abs(a.y - y) <= hitRadiusPx

                                activeDrag = when {
                                    near(pos, l, t) -> DragMode.TOP_LEFT
                                    near(pos, r, t) -> DragMode.TOP_RIGHT
                                    near(pos, l, b) -> DragMode.BOTTOM_LEFT
                                    near(pos, r, b) -> DragMode.BOTTOM_RIGHT
                                    abs(pos.x - l) <= hitRadiusPx && pos.y in (t - hitRadiusPx)..(b + hitRadiusPx) -> DragMode.LEFT
                                    abs(pos.x - r) <= hitRadiusPx && pos.y in (t - hitRadiusPx)..(b + hitRadiusPx) -> DragMode.RIGHT
                                    abs(pos.y - t) <= hitRadiusPx && pos.x in (l - hitRadiusPx)..(r + hitRadiusPx) -> DragMode.TOP
                                    abs(pos.y - b) <= hitRadiusPx && pos.x in (l - hitRadiusPx)..(r + hitRadiusPx) -> DragMode.BOTTOM
                                    pos.x in l..r && pos.y in t..b -> DragMode.MOVE
                                    else -> {
                                        savedBoxBeforeNew = cropBox
                                        lassoPoints.clear()
                                        lassoPoints.add(pos)
                                        DragMode.DRAW_NEW
                                    }
                                }
                            },
                            onDragEnd = {
                                if (activeDrag == DragMode.DRAW_NEW) {
                                    val wPx = (cropBox.right - cropBox.left) * canvasWidthPx
                                    val hPx = (cropBox.bottom - cropBox.top) * canvasHeightPx
                                    if (wPx < minBoxPx || hPx < minBoxPx) {
                                        cropBox = savedBoxBeforeNew
                                    }
                                }
                                lassoPoints.clear()
                                activeDrag = DragMode.NONE
                            },
                            onDragCancel = {
                                if (activeDrag == DragMode.DRAW_NEW) {
                                    cropBox = savedBoxBeforeNew
                                }
                                lassoPoints.clear()
                                activeDrag = DragMode.NONE
                            },
                            onDrag = { change, dragAmount ->
                                if (activeDrag == DragMode.NONE) return@detectDragGestures
                                change.consume()
                                val minW = (minBoxPx / canvasWidthPx).coerceAtMost(0.4f)
                                val minH = (minBoxPx / canvasHeightPx).coerceAtMost(0.4f)
                                val dx = dragAmount.x / canvasWidthPx
                                val dy = dragAmount.y / canvasHeightPx

                                cropBox = when (activeDrag) {
                                    DragMode.MOVE -> {
                                        val w = cropBox.right - cropBox.left
                                        val h = cropBox.bottom - cropBox.top
                                        val nl = (cropBox.left + dx).coerceIn(0f, 1f - w)
                                        val nt = (cropBox.top + dy).coerceIn(0f, 1f - h)
                                        CropBox(nl, nt, nl + w, nt + h)
                                    }
                                    DragMode.TOP_LEFT -> cropBox.copy(
                                        left = (cropBox.left + dx).coerceIn(0f, cropBox.right - minW),
                                        top = (cropBox.top + dy).coerceIn(0f, cropBox.bottom - minH)
                                    )
                                    DragMode.TOP_RIGHT -> cropBox.copy(
                                        right = (cropBox.right + dx).coerceIn(cropBox.left + minW, 1f),
                                        top = (cropBox.top + dy).coerceIn(0f, cropBox.bottom - minH)
                                    )
                                    DragMode.BOTTOM_LEFT -> cropBox.copy(
                                        left = (cropBox.left + dx).coerceIn(0f, cropBox.right - minW),
                                        bottom = (cropBox.bottom + dy).coerceIn(cropBox.top + minH, 1f)
                                    )
                                    DragMode.BOTTOM_RIGHT -> cropBox.copy(
                                        right = (cropBox.right + dx).coerceIn(cropBox.left + minW, 1f),
                                        bottom = (cropBox.bottom + dy).coerceIn(cropBox.top + minH, 1f)
                                    )
                                    DragMode.LEFT -> cropBox.copy(left = (cropBox.left + dx).coerceIn(0f, cropBox.right - minW))
                                    DragMode.RIGHT -> cropBox.copy(right = (cropBox.right + dx).coerceIn(cropBox.left + minW, 1f))
                                    DragMode.TOP -> cropBox.copy(top = (cropBox.top + dy).coerceIn(0f, cropBox.bottom - minH))
                                    DragMode.BOTTOM -> cropBox.copy(bottom = (cropBox.bottom + dy).coerceIn(cropBox.top + minH, 1f))
                                    DragMode.DRAW_NEW -> {
                                        val pt = Offset(
                                            change.position.x.coerceIn(0f, canvasWidthPx),
                                            change.position.y.coerceIn(0f, canvasHeightPx)
                                        )
                                        val lastPt = lassoPoints.lastOrNull()
                                        if (lastPt == null || abs(pt.x - lastPt.x) > 4f || abs(pt.y - lastPt.y) > 4f) {
                                            lassoPoints.add(pt)
                                        }
                                        val minX = lassoPoints.minOf { it.x } / canvasWidthPx
                                        val maxX = lassoPoints.maxOf { it.x } / canvasWidthPx
                                        val minY = lassoPoints.minOf { it.y } / canvasHeightPx
                                        val maxY = lassoPoints.maxOf { it.y } / canvasHeightPx
                                        CropBox(minX.coerceIn(0f, 1f), minY.coerceIn(0f, 1f), maxX.coerceIn(0f, 1f), maxY.coerceIn(0f, 1f))
                                    }
                                    DragMode.NONE -> cropBox
                                }
                            }
                        )
                    }
            ) {
                val l = cropBox.left * size.width
                val t = cropBox.top * size.height
                val r = cropBox.right * size.width
                val b = cropBox.bottom * size.height
                val boxRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                val cutoutPath = Path().apply {
                    addRoundRect(RoundRect(left = l, top = t, right = r, bottom = b, cornerRadius = boxRadius))
                }
                clipPath(cutoutPath, clipOp = ClipOp.Difference) {
                    drawRect(color = Color.Black.copy(alpha = 0.68f))
                }

                drawRoundRect(
                    color = Color(0xFFE0DCFF).copy(alpha = 0.40f),
                    topLeft = Offset(l, t),
                    size = Size(r - l, b - t),
                    cornerRadius = boxRadius,
                    style = Stroke(width = 6.dp.toPx())
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(l, t),
                    size = Size(r - l, b - t),
                    cornerRadius = boxRadius,
                    style = Stroke(width = 2.5.dp.toPx())
                )

                val handleLen = 16.dp.toPx().coerceAtMost((r - l) / 3f).coerceAtMost((b - t) / 3f)
                val sw = 3.5.dp.toPx()
                // Crisp White Corner Brackets
                drawLine(Color.White, Offset(l, t), Offset(l + handleLen, t), sw, StrokeCap.Round)
                drawLine(Color.White, Offset(l, t), Offset(l, t + handleLen), sw, StrokeCap.Round)
                drawLine(Color.White, Offset(r, t), Offset(r - handleLen, t), sw, StrokeCap.Round)
                drawLine(Color.White, Offset(r, t), Offset(r, t + handleLen), sw, StrokeCap.Round)
                drawLine(Color.White, Offset(l, b), Offset(l + handleLen, b), sw, StrokeCap.Round)
                drawLine(Color.White, Offset(l, b), Offset(l, b - handleLen), sw, StrokeCap.Round)
                drawLine(Color.White, Offset(r, b), Offset(r - handleLen, b), sw, StrokeCap.Round)
                drawLine(Color.White, Offset(r, b), Offset(r, b - handleLen), sw, StrokeCap.Round)

                // Edge Midpoint Pill Handles
                val midX = (l + r) / 2f
                val midY = (t + b) / 2f
                val edgeBarHalf = 10.dp.toPx().coerceAtMost((r - l) / 5f).coerceAtMost((b - t) / 5f)
                if (edgeBarHalf > 3f) {
                    drawLine(Color.White.copy(alpha = 0.9f), Offset(midX - edgeBarHalf, t), Offset(midX + edgeBarHalf, t), sw, StrokeCap.Round)
                    drawLine(Color.White.copy(alpha = 0.9f), Offset(midX - edgeBarHalf, b), Offset(midX + edgeBarHalf, b), sw, StrokeCap.Round)
                    drawLine(Color.White.copy(alpha = 0.9f), Offset(l, midY - edgeBarHalf), Offset(l, midY + edgeBarHalf), sw, StrokeCap.Round)
                    drawLine(Color.White.copy(alpha = 0.9f), Offset(r, midY - edgeBarHalf), Offset(r, midY + edgeBarHalf), sw, StrokeCap.Round)
                }

                // Glowing Circle / Freehand Lasso Trail
                if (lassoPoints.size >= 2) {
                    val path = Path().apply {
                        moveTo(lassoPoints[0].x, lassoPoints[0].y)
                        for (i in 1 until lassoPoints.size) {
                            lineTo(lassoPoints[i].x, lassoPoints[i].y)
                        }
                    }
                    drawPath(
                        path = path,
                        color = Color(0xFFE0DCFF).copy(alpha = 0.42f),
                        style = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        color = Color.White,
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                // Subtler center pulse dot for multi-object targets (pill selector chips sit cleanly below)
                if (detectedObjects.size > 1 && !isLoading && resultText == null && errorText == null) {
                    detectedObjects.forEach { obj ->
                        val ox = ((obj.left + obj.right) / 2f) * size.width
                        val oy = ((obj.top + obj.bottom) / 2f) * size.height
                        val isCurrent = abs(cropBox.left - obj.left) < 0.02f && abs(cropBox.top - obj.top) < 0.02f
                        drawCircle(
                            color = Color.White.copy(alpha = if (isCurrent) 0.90f else 0.72f),
                            radius = if (isCurrent) 7.dp.toPx() else 5.dp.toPx(),
                            center = Offset(ox, oy)
                        )
                        drawCircle(
                            color = if (isCurrent) Color(0xFF787FE8) else Color(0xFFE8853A),
                            radius = if (isCurrent) 4.5.dp.toPx() else 3.2.dp.toPx(),
                            center = Offset(ox, oy)
                        )
                    }
                }
            }

            // Floating labeled multi-object pill selector bar anchored cleanly beneath cropBox
            if (detectedObjects.size > 1 && !isLoading && resultText == null && errorText == null) {
                val pillY = ((cropBox.bottom * canvasHeightPx) + with(density) { 10.dp.toPx() })
                    .coerceIn(with(density) { 80.dp.toPx() }, (canvasHeightPx * 0.56f))
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset { IntOffset(0, pillY.roundToInt()) }
                        .padding(horizontal = 16.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    detectedObjects.take(5).forEachIndexed { idx, obj ->
                        val isCurrent = abs(cropBox.left - obj.left) < 0.02f && abs(cropBox.top - obj.top) < 0.02f
                        val chipLabel = obj.label.trim().takeIf { it.isNotEmpty() }
                            ?: stringResource(R.string.ai_scan_object_label, idx + 1)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isCurrent) Color(0xFF6E75DF) else Color(0xFFE8853A),
                            border = BorderStroke(
                                width = 1.dp,
                                color = Color.White.copy(alpha = if (isCurrent) 0.55f else 0.25f)
                            ),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    userModifiedCrop = true
                                    cropBox = CropBox(obj.left, obj.top, obj.right, obj.bottom)
                                }
                        ) {
                            Text(
                                text = chipLabel,
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        // Single Frosted Light Top Pill + Optional Object Detection Status Chip
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color(0xFFF3F4FA).copy(alpha = 0.94f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.65f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.ai_scan_pill_title),
                    color = Color(0xFF1A1B26),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text("•", color = Color(0xFF6B6E82), style = MaterialTheme.typography.labelMedium)
                Text(
                    text = stringResource(R.string.ai_scan_full_screen),
                    color = Color(0xFF3E34A8),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            userModifiedCrop = true
                            cropBox = CropBox(0.03f, 0.08f, 0.97f, 0.92f)
                            resultText = null
                            errorText = null
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
                Text("•", color = Color(0xFF6B6E82), style = MaterialTheme.typography.labelMedium)
                Text(
                    text = stringResource(R.string.ai_scan_close_pill),
                    color = Color(0xFF1A1B26),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onClose() }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
        if (isDetectingObjects && resultText == null && errorText == null && !isLoading) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xFF1F202B).copy(alpha = 0.88f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color(0xFF9C8CFF),
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = stringResource(R.string.ai_scan_detecting_objects),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
        }

        // Obsidian-Indigo Mockup v2 Bottom Sheet
        val sheetBg = Color(0xFF171923).copy(alpha = 0.97f)
        val sheetCardBg = Color(0xFF1B1E2C)
        val sheetBtnSecondary = Color(0xFF23273A)
        val sheetBorder = Color(0xFF2B2F44)
        val sheetAccent = Color(0xFF5A61C9)
        val sheetAccentSoft = Color(0xFF787FE8)

        if (sheetCollapsed) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = sheetBg,
                border = BorderStroke(1.5.dp, sheetAccentSoft.copy(alpha = 0.72f)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { sheetCollapsed = false }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_ai_scan),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(
                            if (resultText != null || errorText != null) R.string.ai_scan_show_result
                            else R.string.ai_scan_show_menu
                        ),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        } else {
        Surface(
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            color = sheetBg,
            border = BorderStroke(1.dp, sheetBorder),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Sheet Handle + Language/Re-select Switcher + Collapse Toggle
                var handleDragAccum by remember { mutableStateOf(0f) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragStart = { handleDragAccum = 0f },
                                onDragEnd = { handleDragAccum = 0f },
                                onDragCancel = { handleDragAccum = 0f },
                                onVerticalDrag = { _, dragAmount ->
                                    handleDragAccum += dragAmount
                                    if (handleDragAccum > 36f) {
                                        sheetCollapsed = true
                                        handleDragAccum = 0f
                                    }
                                }
                            )
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = sheetBtnSecondary,
                        border = BorderStroke(1.dp, sheetBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showLanguageDrawer = !showLanguageDrawer }
                    ) {
                        Text(
                            text = "$targetLanguage ▾",
                            color = Color(0xFFD6DAEE),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { sheetCollapsed = true }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF4C5374))
                        )
                    }
                    if (isLoading || resultText != null || errorText != null) {
                        Text(
                            text = stringResource(R.string.ai_scan_recrop),
                            color = sheetAccentSoft,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    resultText = null
                                    errorText = null
                                    resultLinks = emptyList()
                                    resultQueries = emptyList()
                                    isLoading = false
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    } else {
                        Text(
                            text = "▼",
                            color = Color(0xFF9EA5C4),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { sheetCollapsed = true }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                if (showLanguageDrawer && resultText != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("فارسی", "English", "العربية", "Deutsch").forEach { lang ->
                            val isSelected = targetLanguage == lang
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    targetLanguage = lang
                                    ScreenScanStore.setTargetLanguage(context, lang)
                                    showLanguageDrawer = false
                                    translateCurrentResult(resultText.orEmpty())
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = sheetCardBg,
                                    labelColor = Color(0xFFD6DAEE),
                                    selectedContainerColor = sheetAccent,
                                    selectedLabelColor = Color.White
                                ),
                                border = BorderStroke(1.dp, if (isSelected) sheetAccentSoft else sheetBorder),
                                label = { Text(lang, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium) }
                            )
                        }
                    }
                }

                if (isLoading || resultText != null || errorText != null) {
                    when {
                        isLoading -> {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = sheetCardBg,
                                border = BorderStroke(1.dp, sheetBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        color = sheetAccentSoft,
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.5.dp
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = stringResource(
                                            when (lastAction) {
                                                ScanAction.IDENTIFY_FOR_SEARCH -> R.string.ai_scan_identifying_search
                                                ScanAction.ASK_VOICE -> R.string.ai_scan_analyzing_voice
                                                ScanAction.SHOPPING_LINKS -> R.string.ai_scan_searching_shop
                                                else -> R.string.ai_scan_analyzing
                                            }
                                        ),
                                        color = Color(0xFFF1F3FA),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                        errorText != null -> {
                            val err = errorText.orEmpty()
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF281920),
                                border = BorderStroke(1.dp, Color(0xFF6E2F3A)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CompositionLocalProvider(
                                        LocalLayoutDirection provides if (containsRtlChars(err)) LayoutDirection.Rtl else LayoutDirection.Ltr
                                    ) {
                                        Text(
                                            text = err,
                                            color = Color(0xFFFF8A80),
                                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                            textAlign = TextAlign.Start,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = onOpenSettings,
                                            border = BorderStroke(1.dp, sheetBorder),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(stringResource(R.string.ai_settings_btn))
                                        }
                                        Button(
                                            onClick = {
                                                val act = if (lastAction == ScanAction.ASK_VOICE) ScanAction.EXPLAIN else (lastAction ?: ScanAction.OCR)
                                                runVision(act, customQuestion.takeIf { it.isNotBlank() })
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = sheetAccent, contentColor = Color.White),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(stringResource(R.string.ai_retry))
                                        }
                                    }
                                }
                            }
                        }
                        resultText != null -> {
                            val output = resultText.orEmpty()
                            val outDir = if (containsRtlChars(output)) LayoutDirection.Rtl else LayoutDirection.Ltr

                            // Mockup 2 Top Result Card with Thumbnail + Result Text
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = sheetCardBg,
                                border = BorderStroke(1.dp, sheetBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    croppedPreview?.let { thumb ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = Color(0xFF0D0F18),
                                            border = BorderStroke(1.dp, sheetBorder)
                                        ) {
                                            Image(
                                                bitmap = thumb.asImageBitmap(),
                                                contentDescription = null,
                                                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (!providerLabel.isNullOrBlank()) {
                                            Text(
                                                text = providerLabel.orEmpty(),
                                                color = Color(0xFF9EA5C4),
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        SelectionContainer {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 170.dp)
                                                    .verticalScroll(rememberScrollState())
                                            ) {
                                                CompositionLocalProvider(LocalLayoutDirection provides outDir) {
                                                    Text(
                                                        text = output,
                                                        color = Color(0xFFF3F5FC),
                                                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                                        textAlign = TextAlign.Start,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Two Prominent Equal-Width Side-by-Side Primary Pill Buttons: Copy | Insert
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        copyToClipboard(output)
                                        Toast.makeText(context, R.string.ai_copy, Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = sheetAccent, contentColor = Color.White),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                                    modifier = Modifier.weight(1f).height(46.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_ai_copy),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = stringResource(R.string.ai_copy),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                                Button(
                                    onClick = {
                                        copyToClipboard(output)
                                        ScreenScanStore.setPendingInsertText(output)
                                        if (!fromKeyboard) {
                                            Toast.makeText(context, R.string.ai_scan_ready_insert, Toast.LENGTH_SHORT).show()
                                        }
                                        onClose()
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = sheetBtnSecondary, contentColor = Color.White),
                                    border = BorderStroke(1.dp, sheetBorder),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                                    modifier = Modifier.weight(1f).height(46.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_ai_insert),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = stringResource(R.string.ai_insert),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }

                            HorizontalDivider(color = sheetBorder)

                            // Fixed 4-Column Non-Scrolling Icon Row: Translate | Web Search | Lens | Share
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ScanQuickActionIcon(
                                    iconRes = R.drawable.ic_ai_translate,
                                    label = stringResource(R.string.ai_scan_action_translate),
                                    modifier = Modifier.weight(1f),
                                    onClick = { translateCurrentResult(output) }
                                )
                                ScanQuickActionIcon(
                                    iconRes = R.drawable.ic_ai_web,
                                    label = stringResource(R.string.ai_scan_web_search),
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        val q = resultQueries.firstOrNull()
                                            ?: lastSearchQuery
                                            ?: output.lineSequence().firstOrNull().orEmpty().take(120)
                                        VisualSearchHelper.openGoogleWebSearch(context, q)
                                    }
                                )
                                ScanQuickActionIcon(
                                    iconRes = R.drawable.ic_ai_lens,
                                    label = stringResource(R.string.ai_scan_action_lens_short),
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        val thumb = croppedPreview ?: cropSelectedBitmap()
                                        VisualSearchHelper.openLensOrImageShare(context, thumb)
                                    }
                                )
                                ScanQuickActionIcon(
                                    iconRes = R.drawable.ic_share,
                                    label = stringResource(R.string.ai_scan_share),
                                    modifier = Modifier.weight(1f),
                                    onClick = { shareResultText(output) }
                                )
                            }

                            // Clean Store Quick Pills (Digikala | Torob | Google Shop) + Grounded Links
                            val shopQuery = resultQueries.firstOrNull()
                                ?: lastSearchQuery
                                ?: output.lineSequence().firstOrNull().orEmpty().take(90)
                            val storeOptions = remember(shopQuery) {
                                VisualSearchHelper.buildStoreSearchLinks(shopQuery)
                            }
                            if (storeOptions.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    storeOptions.take(3).forEachIndexed { sIdx, store ->
                                        val dotColor = when (sIdx) {
                                            0 -> Color(0xFFE63946)
                                            1 -> Color(0xFFD93025)
                                            else -> sheetAccentSoft
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = sheetCardBg,
                                            border = BorderStroke(1.dp, sheetBorder),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { VisualSearchHelper.openUrlInChrome(context, store.url) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(9.dp)
                                                        .clip(CircleShape)
                                                        .background(dotColor)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = store.label,
                                                    color = Color(0xFFE7EAF6),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (resultLinks.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    resultLinks.take(6).forEach { link ->
                                        OutlinedButton(
                                            onClick = { VisualSearchHelper.openUrlInChrome(context, link.uri) },
                                            border = BorderStroke(1.dp, sheetAccentSoft.copy(alpha = 0.55f)),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = sheetCardBg,
                                                contentColor = Color.White
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = "${link.title.take(26)} ↗",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Optional compact language & quick-prompts drawer (toggled from handle bar)
                    if (showLanguageDrawer) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("فارسی", "English", "العربية", "Deutsch").forEach { lang ->
                                val isSelected = targetLanguage == lang
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        targetLanguage = lang
                                        ScreenScanStore.setTargetLanguage(context, lang)
                                        showLanguageDrawer = false
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = sheetCardBg,
                                        labelColor = Color.White.copy(alpha = 0.85f),
                                        selectedContainerColor = sheetAccent,
                                        selectedLabelColor = Color.White
                                    ),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) sheetAccentSoft else Color.White.copy(alpha = 0.18f)
                                    ),
                                    label = { Text(lang, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium) }
                                )
                            }
                        }
                    }

                    if (quickAction != ScanQuickAction.NONE) {
                        val modeLabelRes = when (quickAction) {
                            ScanQuickAction.QUICK_LENS_SHOP -> R.string.ai_scan_mode_lens
                            ScanQuickAction.QUICK_TRANSLATE -> R.string.ai_scan_mode_translate
                            ScanQuickAction.QUICK_OCR_COPY -> R.string.ai_scan_mode_ocr
                            ScanQuickAction.QUICK_VOICE_ASK -> R.string.ai_scan_mode_voice
                            ScanQuickAction.NONE -> R.string.ai_scan
                        }
                        val confirmBtnColor = when (quickAction) {
                            ScanQuickAction.QUICK_LENS_SHOP -> Color(0xFFF58B42)
                            ScanQuickAction.QUICK_OCR_COPY -> Color(0xFF3E7BFA)
                            ScanQuickAction.QUICK_VOICE_ASK -> Color(0xFF2AA89B)
                            else -> sheetAccent
                        }
                        if (isRecordingVoice) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFF3A1F24),
                                border = BorderStroke(1.dp, Color(0xFFFF6B6B)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${stringResource(R.string.ai_scan_voice_listening)} (00:${recordingSeconds.toString().padStart(2, '0')})",
                                        color = Color(0xFFFF8A80),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = { toggleVoiceRecording() },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935), contentColor = Color.White)
                                    ) {
                                        Text(stringResource(R.string.ai_voice_done))
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = sheetCardBg,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(
                                                when (quickAction) {
                                                    ScanQuickAction.QUICK_LENS_SHOP -> R.drawable.ic_ai_lens
                                                    ScanQuickAction.QUICK_OCR_COPY -> R.drawable.ic_ai_ocr
                                                    ScanQuickAction.QUICK_VOICE_ASK -> R.drawable.ic_ai_mic
                                                    else -> R.drawable.ic_ai_translate
                                                }
                                            ),
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = stringResource(modeLabelRes),
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Button(
                                    onClick = {
                                        when (quickAction) {
                                            ScanQuickAction.QUICK_LENS_SHOP -> triggerVisualSearch()
                                            ScanQuickAction.QUICK_TRANSLATE -> runVision(ScanAction.TRANSLATE)
                                            ScanQuickAction.QUICK_OCR_COPY -> {
                                                autoCopyOcrPending = true
                                                runVision(ScanAction.OCR)
                                            }
                                            ScanQuickAction.QUICK_VOICE_ASK -> toggleVoiceRecording()
                                            ScanQuickAction.NONE -> Unit
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = confirmBtnColor, contentColor = Color.White),
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = stringResource(R.string.ai_scan_confirm_action),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    } else {
                    // 2x2 Mockup Action Tiles (Icon above centered label)
                    val shortLang = when (targetLanguage) {
                        "فارسی" -> "FA"
                        "English" -> "EN"
                        "العربية" -> "AR"
                        "Deutsch" -> "DE"
                        else -> targetLanguage
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ScanTile(
                            iconRes = R.drawable.ic_ai_ocr,
                            label = stringResource(R.string.ai_scan_action_ocr),
                            tileColor = sheetCardBg,
                            modifier = Modifier.weight(1f),
                            onClick = { runVision(ScanAction.OCR) }
                        )
                        ScanTile(
                            iconRes = R.drawable.ic_ai_translate,
                            label = "${stringResource(R.string.ai_scan_action_translate)} → $shortLang",
                            tileColor = sheetCardBg,
                            modifier = Modifier.weight(1f),
                            onClick = { runVision(ScanAction.TRANSLATE) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ScanTile(
                            iconRes = R.drawable.ic_ai_lens,
                            label = stringResource(R.string.ai_scan_action_lens),
                            tileColor = sheetCardBg,
                            modifier = Modifier.weight(1f),
                            onClick = { triggerVisualSearch() }
                        )
                        ScanTile(
                            iconRes = R.drawable.ic_ai_shop,
                            label = stringResource(R.string.ai_scan_action_shop),
                            tileColor = sheetCardBg,
                            modifier = Modifier.weight(1f),
                            onClick = { runVision(ScanAction.SHOPPING_LINKS) }
                        )
                    }

                    // Bright Frosted White Capsule Ask-or-Speak Bar (Mockup Style)
                    val hintStr = stringResource(R.string.ai_scan_ask_hint_capsule)
                    val inputDir = if (containsRtlChars(customQuestion) || (customQuestion.isEmpty() && containsRtlChars(hintStr))) {
                        LayoutDirection.Rtl
                    } else {
                        LayoutDirection.Ltr
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isRecordingVoice) Color(0xFF3A1F24) else Color(0xFFF3F4FA),
                        border = BorderStroke(
                            1.dp,
                            if (isRecordingVoice) Color(0xFFFF6B6B) else Color.White.copy(alpha = 0.7f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isRecordingVoice) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${stringResource(R.string.ai_scan_voice_listening)} (00:${recordingSeconds.toString().padStart(2, '0')})",
                                    color = Color(0xFFFF8A80),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = { toggleVoiceRecording() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935), contentColor = Color.White)
                                ) {
                                    Text(stringResource(R.string.ai_voice_done))
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides inputDir) {
                                    Box(
                                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (customQuestion.isEmpty()) {
                                            Text(
                                                text = hintStr,
                                                color = Color(0xFF5A5D70),
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Start,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        BasicTextField(
                                            value = customQuestion,
                                            onValueChange = { customQuestion = it },
                                            singleLine = true,
                                            cursorBrush = SolidColor(Color(0xFF5D46E8)),
                                            textStyle = LocalTextStyle.current.copy(
                                                color = Color(0xFF1A1B26),
                                                fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                                                textDirection = TextDirection.Content,
                                                textAlign = TextAlign.Start
                                            ),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                            keyboardActions = KeyboardActions(
                                                onSend = {
                                                    if (customQuestion.isNotBlank()) {
                                                        runVision(ScanAction.EXPLAIN, customQuestion)
                                                    }
                                                }
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                                if (customQuestion.isNotBlank()) {
                                    Button(
                                        onClick = { runVision(ScanAction.EXPLAIN, customQuestion) },
                                        shape = RoundedCornerShape(999.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = sheetAccent, contentColor = Color.White),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                    ) {
                                        Text(stringResource(R.string.ai_run), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                IconButton(
                                    onClick = { toggleVoiceRecording() },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_ai_mic),
                                        contentDescription = stringResource(R.string.ai_scan_voice_ask),
                                        tint = Color(0xFF1A1B26),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Bottom Store & Quick Prompt Pills Row (Mockup Style)
                    val quickPrompts = listOf(
                        stringResource(R.string.ai_scan_action_explain) to null,
                        stringResource(R.string.ai_scan_chip_summarize) to stringResource(R.string.ai_scan_chip_summarize),
                        stringResource(R.string.ai_scan_chip_key_points) to stringResource(R.string.ai_scan_chip_key_points),
                        stringResource(R.string.ai_scan_chip_what_product) to stringResource(R.string.ai_scan_chip_what_product),
                        stringResource(R.string.ai_scan_chip_reply) to stringResource(R.string.ai_scan_chip_reply)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "digikala" to stringResource(R.string.ai_scan_store_digikala),
                            "torob" to stringResource(R.string.ai_scan_store_torob),
                            "google" to stringResource(R.string.ai_scan_store_google_shop)
                        ).forEach { (storeId, label) ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = sheetCardBg,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { runStoreQuickSearch(storeId) }
                            ) {
                                Text(
                                    text = label,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                                )
                            }
                        }
                        quickPrompts.forEach { (label, promptOverride) ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = sheetCardBg.copy(alpha = 0.78f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { runVision(ScanAction.EXPLAIN, promptOverride) }
                            ) {
                                Text(
                                    text = label,
                                    color = Color(0xFFD8D6F2),
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ScanQuickActionIcon(
    iconRes: Int,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = Color(0xFFD6DAEE),
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            color = Color(0xFFC2C8E4),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ScanTile(
    iconRes: Int,
    label: String,
    tileColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = tileColor,
        border = BorderStroke(1.dp, Color(0xFF2B2F44)),
        modifier = modifier
            .height(74.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = Color(0xFFF3F5FC),
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                color = Color(0xFFF3F5FC),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
