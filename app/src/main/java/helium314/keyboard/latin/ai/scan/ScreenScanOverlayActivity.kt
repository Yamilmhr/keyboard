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
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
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
        if (bitmap == null) {
            Toast.makeText(this, R.string.ai_scan_capture_failed, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val fromKeyboard = ScreenScanStore.launchedFromKeyboard

        setContent {
            Theme {
                ScreenScanOverlayContent(
                    bitmap = bitmap,
                    fromKeyboard = fromKeyboard,
                    onRequestMicPermission = { cb ->
                        pendingPermissionCallback = cb
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onClose = { finish() },
                    onOpenSettings = {
                        SettingsDestination.navigateTo(SettingsDestination.AiAssistant)
                        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    }
                )
            }
        }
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
    onRequestMicPermission: ((Boolean) -> Unit) -> Unit,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val visionClient = remember { AiVisionClient() }
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

    var cropBox by remember { mutableStateOf(CropBox(0.10f, 0.24f, 0.90f, 0.50f)) }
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
        lastSearchQuery = null
        resultLinks = emptyList()
        resultQueries = emptyList()
        errorText = null
        resultText = null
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

    fun runVoiceAskWithAudio(wavBytes: ByteArray) {
        val cropped = cropSelectedBitmap()
        croppedPreview = cropped
        lastAction = ScanAction.ASK_VOICE
        lastSearchQuery = null
        resultLinks = emptyList()
        resultQueries = emptyList()
        errorText = null
        resultText = null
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
                    .pointerInput(resultText, isLoading, errorText) {
                        detectDragGestures(
                            onDragStart = { pos ->
                                if (isLoading || resultText != null || errorText != null) {
                                    activeDrag = DragMode.NONE
                                    return@detectDragGestures
                                }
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
                val scrim = Color.Black.copy(alpha = 0.58f)

                drawRect(scrim, topLeft = Offset.Zero, size = Size(size.width, t))
                drawRect(scrim, topLeft = Offset(0f, b), size = Size(size.width, size.height - b))
                drawRect(scrim, topLeft = Offset(0f, t), size = Size(l, b - t))
                drawRect(scrim, topLeft = Offset(r, t), size = Size(size.width - r, b - t))

                drawRect(
                    color = Color.White,
                    topLeft = Offset(l, t),
                    size = Size(r - l, b - t),
                    style = Stroke(width = 2.dp.toPx())
                )

                val handleLen = 18.dp.toPx().coerceAtMost((r - l) / 3f).coerceAtMost((b - t) / 3f)
                val accent = Color(0xFF9C8CFF)
                val sw = 4.dp.toPx()
                // Corner Handles
                drawLine(accent, Offset(l, t), Offset(l + handleLen, t), sw, StrokeCap.Round)
                drawLine(accent, Offset(l, t), Offset(l, t + handleLen), sw, StrokeCap.Round)
                drawLine(accent, Offset(r, t), Offset(r - handleLen, t), sw, StrokeCap.Round)
                drawLine(accent, Offset(r, t), Offset(r, t + handleLen), sw, StrokeCap.Round)
                drawLine(accent, Offset(l, b), Offset(l + handleLen, b), sw, StrokeCap.Round)
                drawLine(accent, Offset(l, b), Offset(l, b - handleLen), sw, StrokeCap.Round)
                drawLine(accent, Offset(r, b), Offset(r - handleLen, b), sw, StrokeCap.Round)
                drawLine(accent, Offset(r, b), Offset(r, b - handleLen), sw, StrokeCap.Round)

                // Edge Midpoint Pill Handles
                val midX = (l + r) / 2f
                val midY = (t + b) / 2f
                val edgeBarHalf = 11.dp.toPx().coerceAtMost((r - l) / 5f).coerceAtMost((b - t) / 5f)
                if (edgeBarHalf > 3f) {
                    drawLine(Color.White, Offset(midX - edgeBarHalf, t), Offset(midX + edgeBarHalf, t), sw, StrokeCap.Round)
                    drawLine(Color.White, Offset(midX - edgeBarHalf, b), Offset(midX + edgeBarHalf, b), sw, StrokeCap.Round)
                    drawLine(Color.White, Offset(l, midY - edgeBarHalf), Offset(l, midY + edgeBarHalf), sw, StrokeCap.Round)
                    drawLine(Color.White, Offset(r, midY - edgeBarHalf), Offset(r, midY + edgeBarHalf), sw, StrokeCap.Round)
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
                        color = Color(0xFF9C8CFF).copy(alpha = 0.45f),
                        style = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        color = Color.White,
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
        }

        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF161622).copy(alpha = 0.85f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(android.R.string.cancel),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF161622).copy(alpha = 0.85f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier.weight(1f, fill = false).padding(horizontal = 6.dp)
            ) {
                Text(
                    text = stringResource(R.string.ai_scan_overlay_hint),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF161622).copy(alpha = 0.85f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
            ) {
                TextButton(
                    onClick = {
                        cropBox = CropBox(0.03f, 0.08f, 0.97f, 0.72f)
                        resultText = null
                        errorText = null
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(stringResource(R.string.ai_scan_full_screen), color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Frosted 2-Stage Bottom Sheet (Controls or Result)
        val sheetBg = Color(0xFF161622).copy(alpha = 0.95f)
        val sheetCardBg = Color(0xFF232336)
        val sheetAccent = Color(0xFF7B61FF)
        val sheetAccentSoft = Color(0xFF9C8CFF)

        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = sheetBg,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Sheet Handle Pill
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f))
                    )
                }

                if (isLoading || resultText != null || errorText != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            croppedPreview?.let { thumb ->
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = null,
                                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            Text(
                                text = providerLabel ?: stringResource(R.string.ai_scan),
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        TextButton(onClick = {
                            resultText = null
                            errorText = null
                            resultLinks = emptyList()
                            resultQueries = emptyList()
                            isLoading = false
                        }) {
                            Text(stringResource(R.string.ai_scan_recrop), color = sheetAccentSoft)
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                    when {
                        isLoading -> {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = sheetAccentSoft,
                                    modifier = Modifier.size(22.dp),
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
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        errorText != null -> {
                            val err = errorText.orEmpty()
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
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                ) {
                                    Text(stringResource(R.string.ai_settings_btn))
                                }
                                Button(
                                    onClick = {
                                        val act = if (lastAction == ScanAction.ASK_VOICE) ScanAction.EXPLAIN else (lastAction ?: ScanAction.OCR)
                                        runVision(act, customQuestion.takeIf { it.isNotBlank() })
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = sheetAccent, contentColor = Color.White)
                                ) {
                                    Text(stringResource(R.string.ai_retry))
                                }
                            }
                        }
                        resultText != null -> {
                            val output = resultText.orEmpty()
                            val outDir = if (containsRtlChars(output)) LayoutDirection.Rtl else LayoutDirection.Ltr

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = sheetCardBg,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                SelectionContainer {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 190.dp)
                                            .verticalScroll(rememberScrollState())
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        CompositionLocalProvider(LocalLayoutDirection provides outDir) {
                                            Text(
                                                text = output,
                                                color = Color.White,
                                                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                                textAlign = TextAlign.Start,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }

                            if (resultLinks.isNotEmpty() || lastAction == ScanAction.SHOPPING_LINKS) {
                                val shopQuery = resultQueries.firstOrNull()
                                    ?: lastSearchQuery
                                    ?: output.lineSequence().firstOrNull().orEmpty().take(90)
                                val storeOptions = remember(shopQuery) {
                                    VisualSearchHelper.buildStoreSearchLinks(shopQuery)
                                }
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                    Text(
                                        text = stringResource(R.string.ai_scan_shop_links_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = sheetAccentSoft,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (resultLinks.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        resultLinks.take(8).forEach { link ->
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
                                if (storeOptions.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        storeOptions.forEach { store ->
                                            FilterChip(
                                                selected = false,
                                                onClick = { VisualSearchHelper.openUrlInChrome(context, store.url) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    containerColor = sheetCardBg,
                                                    labelColor = Color.White
                                                ),
                                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                                label = { Text("${store.label} ↗", style = MaterialTheme.typography.labelMedium) }
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        copyToClipboard(output)
                                        Toast.makeText(context, R.string.ai_copy, Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = sheetAccent, contentColor = Color.White)
                                ) {
                                    Text(stringResource(R.string.ai_copy))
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
                                    colors = ButtonDefaults.buttonColors(containerColor = sheetCardBg, contentColor = Color.White)
                                ) {
                                    Text(stringResource(R.string.ai_insert))
                                }
                                if (lastAction == ScanAction.SHOPPING_LINKS && (resultLinks.isNotEmpty() || resultQueries.isNotEmpty())) {
                                    OutlinedButton(
                                        onClick = {
                                            val firstUrl = resultLinks.firstOrNull()?.uri
                                                ?: "https://www.google.com/search?tbm=shop&q=${android.net.Uri.encode(resultQueries.firstOrNull().orEmpty())}"
                                            VisualSearchHelper.openUrlInChrome(context, firstUrl)
                                        },
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                    ) {
                                        Text(stringResource(R.string.ai_scan_open_chrome))
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { translateCurrentResult(output) },
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                    ) {
                                        Text(stringResource(R.string.ai_scan_translate_result))
                                    }
                                }
                                OutlinedButton(
                                    onClick = { shareResultText(output) },
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                ) {
                                    Text(stringResource(R.string.ai_scan_share))
                                }
                                OutlinedButton(
                                    onClick = {
                                        val q = resultQueries.firstOrNull()
                                            ?: lastSearchQuery
                                            ?: output.lineSequence().firstOrNull().orEmpty().take(120)
                                        VisualSearchHelper.openGoogleWebSearch(context, q)
                                    },
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                ) {
                                    Text(stringResource(R.string.ai_scan_google_web))
                                }
                                OutlinedButton(
                                    onClick = {
                                        val thumb = croppedPreview ?: cropSelectedBitmap()
                                        VisualSearchHelper.openLensOrImageShare(context, thumb)
                                    },
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                ) {
                                    Text(stringResource(R.string.ai_scan_action_lens))
                                }
                            }
                        }
                    }
                } else {
                    // Stage 1: Target Language Row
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
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = sheetCardBg,
                                    labelColor = Color.White.copy(alpha = 0.85f),
                                    selectedContainerColor = sheetAccent,
                                    selectedLabelColor = Color.White
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) sheetAccentSoft else Color.White.copy(alpha = 0.20f)
                                ),
                                label = {
                                    Text(
                                        text = lang,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            )
                        }
                    }

                    // 2x2 Primary Action Grid
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { runVision(ScanAction.OCR) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = sheetAccent, contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.ai_scan_action_ocr),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Button(
                            onClick = { runVision(ScanAction.TRANSLATE) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = sheetAccent, contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "${stringResource(R.string.ai_scan_action_translate)} → $targetLanguage",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { triggerVisualSearch() },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = sheetCardBg,
                                contentColor = Color.White
                            ),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.ai_scan_action_lens),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { runVision(ScanAction.SHOPPING_LINKS) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = sheetCardBg,
                                contentColor = Color.White
                            ),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.ai_scan_action_shop),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Compact Explain + Quick Prompts Row
                    val quickPrompts = listOf(
                        stringResource(R.string.ai_scan_action_explain) to null,
                        stringResource(R.string.ai_scan_chip_summarize) to stringResource(R.string.ai_scan_chip_summarize),
                        stringResource(R.string.ai_scan_chip_key_points) to stringResource(R.string.ai_scan_chip_key_points),
                        stringResource(R.string.ai_scan_chip_what_product) to stringResource(R.string.ai_scan_chip_what_product),
                        stringResource(R.string.ai_scan_chip_reply) to stringResource(R.string.ai_scan_chip_reply)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickPrompts.forEach { (label, promptOverride) ->
                            FilterChip(
                                selected = false,
                                onClick = { runVision(ScanAction.EXPLAIN, promptOverride) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = sheetCardBg.copy(alpha = 0.8f),
                                    labelColor = Color(0xFFD8D6F2)
                                ),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }

                    // Always-Visible Ask-or-Speak Capsule Bar
                    val hintStr = stringResource(R.string.ai_scan_ask_hint_capsule)
                    val inputDir = if (containsRtlChars(customQuestion) || (customQuestion.isEmpty() && containsRtlChars(hintStr))) {
                        LayoutDirection.Rtl
                    } else {
                        LayoutDirection.Ltr
                    }

                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = sheetCardBg,
                        border = BorderStroke(
                            1.dp,
                            if (isRecordingVoice) Color(0xFFFF6B6B) else sheetAccentSoft.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isRecordingVoice) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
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
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = sheetAccent
                                ) {
                                    IconButton(
                                        onClick = { toggleVoiceRecording() },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_ai_mic),
                                            contentDescription = stringResource(R.string.ai_scan_voice_ask),
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                CompositionLocalProvider(LocalLayoutDirection provides inputDir) {
                                    OutlinedTextField(
                                        value = customQuestion,
                                        onValueChange = { customQuestion = it },
                                        placeholder = {
                                            Text(
                                                text = hintStr,
                                                color = Color.White.copy(alpha = 0.55f),
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Start,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        },
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = Color.White,
                                            unfocusedTextColor = Color.White,
                                            cursorColor = sheetAccentSoft,
                                            focusedBorderColor = Color.Transparent,
                                            unfocusedBorderColor = Color.Transparent
                                        ),
                                        textStyle = LocalTextStyle.current.copy(
                                            color = Color.White,
                                            textDirection = TextDirection.Content,
                                            textAlign = TextAlign.Start
                                        ),
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                        keyboardActions = KeyboardActions(
                                            onSend = {
                                                if (customQuestion.isNotBlank()) {
                                                    runVision(ScanAction.EXPLAIN, customQuestion)
                                                }
                                            }
                                        ),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (customQuestion.isNotBlank()) {
                                    Button(
                                        onClick = { runVision(ScanAction.EXPLAIN, customQuestion) },
                                        shape = RoundedCornerShape(18.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = sheetAccent, contentColor = Color.White),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(stringResource(R.string.ai_run), style = MaterialTheme.typography.labelMedium)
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
