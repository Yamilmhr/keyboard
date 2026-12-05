// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class DragMode {
    NONE, MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, LEFT, RIGHT, TOP, BOTTOM, DRAW_NEW
}

private data class CropBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

class ScreenScanOverlayActivity : ComponentActivity() {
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
        ScreenScanStore.clearBitmap()
        ScreenScanFloatingService.notifyCaptureFinished(this)
        super.onDestroy()
    }
}

@Composable
private fun ScreenScanOverlayContent(
    bitmap: Bitmap,
    fromKeyboard: Boolean,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val visionClient = remember { AiVisionClient() }
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

    var cropBox by remember { mutableStateOf(CropBox(0.10f, 0.28f, 0.90f, 0.56f)) }
    var targetLanguage by remember { mutableStateOf("فارسی") }
    var customQuestion by remember { mutableStateOf("") }
    var showQuestionInput by remember { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(false) }
    var resultText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var providerLabel by remember { mutableStateOf<String?>(null) }
    var lastAction by remember { mutableStateOf<ScanAction?>(null) }
    var lastSearchQuery by remember { mutableStateOf<String?>(null) }
    var croppedPreview by remember { mutableStateOf<Bitmap?>(null) }

    fun cropSelectedBitmap(): Bitmap {
        val x = (cropBox.left * bitmap.width).roundToInt().coerceIn(0, (bitmap.width - 2).coerceAtLeast(0))
        val y = (cropBox.top * bitmap.height).roundToInt().coerceIn(0, (bitmap.height - 2).coerceAtLeast(0))
        val w = ((cropBox.right - cropBox.left) * bitmap.width).roundToInt().coerceIn(2, (bitmap.width - x).coerceAtLeast(2))
        val h = ((cropBox.bottom - cropBox.top) * bitmap.height).roundToInt().coerceIn(2, (bitmap.height - y).coerceAtLeast(2))
        return Bitmap.createBitmap(bitmap, x, y, w, h)
    }

    fun runVision(action: ScanAction, questionOverride: String? = null) {
        val cropped = cropSelectedBitmap()
        croppedPreview = cropped
        lastAction = action
        lastSearchQuery = null
        errorText = null
        resultText = null
        isLoading = true
        scope.launch {
            val res = visionClient.analyze(context, cropped, action, targetLanguage, questionOverride)
            isLoading = false
            when (res) {
                is VisionResult.Success -> {
                    resultText = res.text
                    providerLabel = res.providerLabel
                    if (action == ScanAction.IDENTIFY_FOR_SEARCH) {
                        lastSearchQuery = res.text
                        VisualSearchHelper.openGoogleWebSearch(context, res.text)
                    }
                }
                is VisionResult.Error -> {
                    errorText = res.message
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
        cm?.setPrimaryClip(ClipData.newPlainText("HeliBoard AI Scan", text))
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val canvasWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val canvasHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val hitRadiusPx = with(density) { 26.dp.toPx() }
            val minBoxPx = with(density) { 44.dp.toPx() }

            var activeDrag by remember { mutableStateOf(DragMode.NONE) }
            var drawAnchor by remember { mutableStateOf(Offset.Zero) }
            var savedBoxBeforeNew by remember { mutableStateOf(cropBox) }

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
                                        drawAnchor = pos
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
                                activeDrag = DragMode.NONE
                            },
                            onDragCancel = {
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
                                        val ax = (drawAnchor.x / canvasWidthPx).coerceIn(0f, 1f)
                                        val ay = (drawAnchor.y / canvasHeightPx).coerceIn(0f, 1f)
                                        val cx = (change.position.x / canvasWidthPx).coerceIn(0f, 1f)
                                        val cy = (change.position.y / canvasHeightPx).coerceIn(0f, 1f)
                                        CropBox(min(ax, cx), min(ay, cy), max(ax, cx), max(ay, cy))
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
                // Top-Left
                drawLine(accent, Offset(l, t), Offset(l + handleLen, t), sw)
                drawLine(accent, Offset(l, t), Offset(l, t + handleLen), sw)
                // Top-Right
                drawLine(accent, Offset(r, t), Offset(r - handleLen, t), sw)
                drawLine(accent, Offset(r, t), Offset(r, t + handleLen), sw)
                // Bottom-Left
                drawLine(accent, Offset(l, b), Offset(l + handleLen, b), sw)
                drawLine(accent, Offset(l, b), Offset(l, b - handleLen), sw)
                // Bottom-Right
                drawLine(accent, Offset(r, b), Offset(r - handleLen, b), sw)
                drawLine(accent, Offset(r, b), Offset(r, b - handleLen), sw)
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
                color = Color.Black.copy(alpha = 0.65f)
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
                color = Color.Black.copy(alpha = 0.65f),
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
                color = Color.Black.copy(alpha = 0.65f)
            ) {
                TextButton(
                    onClick = {
                        cropBox = CropBox(0.03f, 0.08f, 0.97f, 0.84f)
                        resultText = null
                        errorText = null
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(stringResource(R.string.ai_scan_full_screen), color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Bottom Controls or Result Sheet
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isLoading || resultText != null || errorText != null) {
                ElevatedCard(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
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
                                        modifier = Modifier.size(38.dp),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                                Text(
                                    text = providerLabel ?: stringResource(R.string.ai_scan),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            TextButton(onClick = {
                                resultText = null
                                errorText = null
                                isLoading = false
                            }) {
                                Text(stringResource(R.string.ai_scan_recrop))
                            }
                        }

                        HorizontalDivider()

                        when {
                            isLoading -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        stringResource(
                                            if (lastAction == ScanAction.IDENTIFY_FOR_SEARCH) R.string.ai_scan_identifying_search
                                            else R.string.ai_scan_analyzing
                                        ),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                            errorText != null -> {
                                Text(
                                    text = errorText.orEmpty(),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = onOpenSettings) {
                                        Text(stringResource(R.string.ai_settings_btn))
                                    }
                                    Button(onClick = { runVision(lastAction ?: ScanAction.OCR, customQuestion.takeIf { it.isNotBlank() }) }) {
                                        Text(stringResource(R.string.ai_retry))
                                    }
                                }
                            }
                            resultText != null -> {
                                val output = resultText.orEmpty()
                                SelectionContainer {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 220.dp)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        Text(
                                            text = output,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(onClick = {
                                        copyToClipboard(output)
                                        Toast.makeText(context, R.string.ai_copy, Toast.LENGTH_SHORT).show()
                                    }) {
                                        Text(stringResource(R.string.ai_copy))
                                    }
                                    Button(onClick = {
                                        copyToClipboard(output)
                                        ScreenScanStore.setPendingInsertText(output)
                                        if (!fromKeyboard) {
                                            Toast.makeText(context, R.string.ai_scan_ready_insert, Toast.LENGTH_SHORT).show()
                                        }
                                        onClose()
                                    }) {
                                        Text(stringResource(R.string.ai_insert))
                                    }
                                    OutlinedButton(onClick = {
                                        val q = lastSearchQuery ?: output.lineSequence().firstOrNull().orEmpty().take(120)
                                        VisualSearchHelper.openGoogleWebSearch(context, q)
                                    }) {
                                        Text(stringResource(R.string.ai_scan_google_web))
                                    }
                                    OutlinedButton(onClick = {
                                        val thumb = croppedPreview ?: cropSelectedBitmap()
                                        VisualSearchHelper.openLensOrImageShare(context, thumb)
                                    }) {
                                        Text(stringResource(R.string.ai_scan_action_lens))
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (showQuestionInput) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = customQuestion,
                                onValueChange = { customQuestion = it },
                                placeholder = { Text(stringResource(R.string.ai_scan_question_hint)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { runVision(ScanAction.EXPLAIN, customQuestion) },
                                enabled = customQuestion.isNotBlank()
                            ) {
                                Text(stringResource(R.string.ai_run))
                            }
                        }
                    }
                }

                // Target translation language bar
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("فارسی", "English", "العربية", "Deutsch").forEach { lang ->
                        FilterChip(
                            selected = targetLanguage == lang,
                            onClick = { targetLanguage = lang },
                            label = { Text(lang) }
                        )
                    }
                }

                // Primary Scan Action Bar
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(onClick = { runVision(ScanAction.OCR) }) {
                            Text(stringResource(R.string.ai_scan_action_ocr))
                        }
                        Button(onClick = { runVision(ScanAction.TRANSLATE) }) {
                            Text("${stringResource(R.string.ai_scan_action_translate)} → $targetLanguage")
                        }
                        OutlinedButton(onClick = {
                            if (!showQuestionInput) {
                                showQuestionInput = true
                            } else {
                                runVision(ScanAction.EXPLAIN, customQuestion.takeIf { it.isNotBlank() })
                            }
                        }) {
                            Text(stringResource(R.string.ai_scan_action_explain))
                        }
                        OutlinedButton(onClick = { triggerVisualSearch() }) {
                            Text(stringResource(R.string.ai_scan_action_lens))
                        }
                    }
                }
            }
        }
    }
}
