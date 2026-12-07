// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import helium314.keyboard.compat.locale
import helium314.keyboard.latin.InputAttributes
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.AiSessionManager
import helium314.keyboard.latin.ai.model.AiActionMode
import helium314.keyboard.latin.ai.model.AiAssistOutputType
import helium314.keyboard.latin.ai.model.AiTextSanitizer
import helium314.keyboard.latin.ai.model.DefaultAiPresets
import helium314.keyboard.latin.ai.model.TonePreset
import helium314.keyboard.latin.ai.network.AiCallResult
import helium314.keyboard.latin.ai.network.AiTextClient
import helium314.keyboard.latin.ai.security.AiProviderType
import helium314.keyboard.latin.ai.security.ByokKeyStore
import helium314.keyboard.latin.ai.translate.LocalTranslationResult
import helium314.keyboard.latin.ai.translate.PluginLocalTranslationEngine
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private enum class ProcessAction(val labelRes: Int) {
    TRANSLATE(R.string.ai_translate),
    GRAMMAR(R.string.ai_grammar),
    FORMAL(R.string.ai_chip_formal),
    EXPLAIN(R.string.ai_chip_explain)
}

private fun hasRtlChars(text: String): Boolean = text.any { ch ->
    ch in '\u0600'..'\u06FF' ||
        ch in '\u0750'..'\u077F' ||
        ch in '\uFB50'..'\uFDFF' ||
        ch in '\uFE70'..'\uFEFF'
}

class AiProcessTextActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            finish()
            return
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = AndroidColor.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = AndroidColor.TRANSPARENT
        if (Settings.getValues() == null) {
            val attrs = InputAttributes(EditorInfo(), false, packageName)
            Settings.getInstance().loadSettings(this, resources.configuration.locale(), attrs)
        }
        val sourceText = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim().orEmpty()
        val isReadOnly = intent?.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true) ?: true

        if (sourceText.isEmpty()) {
            finish()
            return
        }

        setContent {
            Theme {
                ProcessTextSheet(
                    sourceText = sourceText,
                    isReadOnly = isReadOnly,
                    onReplace = { replacement ->
                        setResult(Activity.RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, replacement))
                        finish()
                    },
                    onOpenSettings = {
                        SettingsDestination.navigateTo(SettingsDestination.AiAssistant)
                        startActivity(Intent(this, SettingsActivity::class.java))
                        finish()
                    },
                    onDismiss = { finish() }
                )
            }
        }
    }
}

@Composable
private fun ProcessTextSheet(
    sourceText: String,
    isReadOnly: Boolean,
    onReplace: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyStore = remember { ByokKeyStore(context) }
    val localTranslator = remember { PluginLocalTranslationEngine(context) }
    val aiClient = remember { AiTextClient() }

    val sheetBg = Color(0xFF171923)
    val shellBg = Color(0xFF11131E)
    val cardBg = Color(0xFF0D0F18)
    val cardBorder = Color(0xFF2B2F44)
    val accentIndigo = Color(0xFF6E75DF)
    val mintBg = Color(0xFF93F0A3)
    val mintFg = Color(0xFF0B2913)
    val textPrimary = Color(0xFFF3F5FC)
    val textMuted = Color(0xFF8C93B2)

    val sourceIsRtl = remember(sourceText) { hasRtlChars(sourceText) }
    var activeAction by remember { mutableStateOf(ProcessAction.TRANSLATE) }
    var targetLang by remember {
        mutableStateOf(
            if (sourceIsRtl) {
                DefaultAiPresets.translateTargets.firstOrNull { it.first == "en" }
                    ?: DefaultAiPresets.translateTargets.first()
            } else {
                DefaultAiPresets.translateTargets.first()
            }
        )
    }
    var showTargetPicker by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var engineBadge by remember { mutableStateOf("") }
    var rawOutput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showFallbackBtn by remember { mutableStateOf(false) }
    var stripMarkdown by remember { mutableStateOf(true) }
    var copiedNotice by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    fun runAction(forceAi: Boolean = false) {
        activeJob?.cancel()
        activeJob = scope.launch {
            isLoading = true
            errorMessage = null
            showFallbackBtn = false
            rawOutput = ""
            engineBadge = ""
            copiedNotice = false

            if (activeAction == ProcessAction.TRANSLATE && !forceAi) {
                statusText = "Translating offline…"
                when (val local = localTranslator.translate(sourceText, "auto", targetLang.first)) {
                    is LocalTranslationResult.Success -> {
                        rawOutput = local.text
                        engineBadge = local.engineName
                        isLoading = false
                        return@launch
                    }
                    is LocalTranslationResult.Unavailable, is LocalTranslationResult.Failed -> {
                        val autoFallback = context.prefs().getBoolean(AiSessionManager.PREF_AI_TRANSLATE_FALLBACK, false)
                        if (!autoFallback) {
                            errorMessage = (local as? LocalTranslationResult.Unavailable)?.reason
                                ?: (local as LocalTranslationResult.Failed).reason
                            showFallbackBtn = true
                            isLoading = false
                            return@launch
                        }
                    }
                }
            }

            val config = keyStore.getConfig()
            val isLocal = config.provider == AiProviderType.CUSTOM_OPENAI &&
                (config.baseUrl.contains("127.0.0.1") || config.baseUrl.contains("localhost"))
            if (Settings.getValues()?.mIncognitoModeEnabled == true && !isLocal) {
                errorMessage = "Cloud AI is disabled in Incognito mode."
                isLoading = false
                return@launch
            }

            engineBadge = "${config.provider.name} · ${config.model}"
            statusText = "Connecting to ${config.provider.name}…"
            val (mode, outType, customInstr) = when (activeAction) {
                ProcessAction.TRANSLATE -> Triple(AiActionMode.TRANSLATE, AiAssistOutputType.REWRITE, null)
                ProcessAction.GRAMMAR -> Triple(AiActionMode.GRAMMAR, AiAssistOutputType.REWRITE, null)
                ProcessAction.FORMAL -> Triple(AiActionMode.TONE, AiAssistOutputType.REWRITE, null)
                ProcessAction.EXPLAIN -> Triple(AiActionMode.ASSIST, AiAssistOutputType.PROSE, "Explain or summarize this text clearly and concisely.")
            }
            val systemPrompt = DefaultAiPresets.buildSystemPrompt(
                mode = mode,
                tone = TonePreset.FORMAL,
                customInstruction = customInstr,
                targetLanguageName = targetLang.second,
                outputType = outType
            )
            val userMsg = DefaultAiPresets.buildUserMessage(sourceText, isEmptyGeneration = false, customInstruction = null)
            val res = aiClient.generateStream(
                config = config,
                systemInstruction = systemPrompt,
                userText = userMsg,
                onStatus = { statusText = it },
                onPartial = { rawOutput = it }
            )
            isLoading = false
            when (res) {
                is AiCallResult.Success -> rawOutput = res.text
                is AiCallResult.Error -> errorMessage = res.message
            }
        }
    }

    LaunchedEffect(activeAction, targetLang) {
        runAction(false)
    }

    val hasMd = remember(rawOutput) { AiTextSanitizer.hasMarkdown(rawOutput) }
    val displayOutput = remember(rawOutput, stripMarkdown, hasMd) {
        if (stripMarkdown && hasMd) AiTextSanitizer.stripMarkdown(rawOutput) else rawOutput
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            color = sheetBg,
            border = BorderStroke(1.dp, cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        ) {
            Column(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Drag Handle
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(width = 38.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF4C5374))
                    )
                }

                // Header Row: AI Icon + MHRBoard AI + Engine Mint Badge + Settings Icon
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF1D3B32),
                            border = BorderStroke(1.dp, mintBg.copy(alpha = 0.4f)),
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_ai_assist),
                                    contentDescription = null,
                                    tint = mintBg,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.ai_processtext_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = textPrimary
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (engineBadge.isNotEmpty()) {
                            val isOfflineBadge = engineBadge.contains("ML Kit", ignoreCase = true) ||
                                engineBadge.contains("Offline", ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isOfflineBadge) mintBg else Color(0xFF23273A),
                                border = if (isOfflineBadge) null else BorderStroke(1.dp, cardBorder)
                            ) {
                                Text(
                                    text = engineBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isOfflineBadge) mintFg else Color(0xFFA7ADFF),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ai_settings),
                                contentDescription = stringResource(R.string.ai_settings_btn),
                                tint = textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Fixed 4-Tab Non-Scrolling Segmented Control
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = shellBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        ProcessAction.entries.forEach { action ->
                            val selected = activeAction == action
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) accentIndigo else Color.Transparent)
                                    .clickable { activeAction = action }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(action.labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color.White else Color(0xFFA8AFC9),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Interactive Language Swap Pill Bar (in Translate mode)
                if (activeAction == ProcessAction.TRANSLATE) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val detectedSourceName = if (sourceIsRtl) "فارسی" else "English"
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = shellBg,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { showTargetPicker = !showTargetPicker }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = detectedSourceName,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFD6DAEE)
                                    )
                                    Icon(
                                        painter = painterResource(R.drawable.ic_ai_swap),
                                        contentDescription = null,
                                        tint = Color(0xFF787FE8),
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable {
                                                val list = DefaultAiPresets.translateTargets
                                                val curIdx = list.indexOfFirst { it.first == targetLang.first }
                                                targetLang = list[(curIdx + 1) % list.size]
                                            }
                                    )
                                    Text(
                                        text = "${targetLang.second} ▾",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        if (showTargetPicker) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DefaultAiPresets.translateTargets.forEach { pair ->
                                    val sel = targetLang.first == pair.first
                                    FilterChip(
                                        selected = sel,
                                        onClick = {
                                            targetLang = pair
                                            showTargetPicker = false
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = shellBg,
                                            labelColor = Color(0xFFD6DAEE),
                                            selectedContainerColor = accentIndigo,
                                            selectedLabelColor = Color.White
                                        ),
                                        border = BorderStroke(1.dp, if (sel) Color(0xFF787FE8) else cardBorder),
                                        label = { Text(pair.second) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Dual Comparison Card: Muted Original Snippet + Hairline Divider + Translation/Output
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides if (sourceIsRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                            Text(
                                text = sourceText,
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                color = textMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        HorizontalDivider(color = cardBorder)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 72.dp, max = 210.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (isLoading && displayOutput.isEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(vertical = 8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = Color(0xFF787FE8),
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(statusText, style = MaterialTheme.typography.bodySmall, color = textMuted)
                                }
                            }
                            if (errorMessage != null) {
                                val err = errorMessage.orEmpty()
                                CompositionLocalProvider(LocalLayoutDirection provides if (hasRtlChars(err)) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                                    Text(
                                        text = err,
                                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                        color = Color(0xFFFF8B7D),
                                        textAlign = TextAlign.Start,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            } else if (displayOutput.isNotEmpty()) {
                                CompositionLocalProvider(LocalLayoutDirection provides if (hasRtlChars(displayOutput)) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                                    Text(
                                        text = displayOutput,
                                        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                                        color = textPrimary,
                                        textAlign = TextAlign.Start,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }

                if (hasMd && !isLoading) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { stripMarkdown = !stripMarkdown }) {
                            Text(
                                text = stringResource(if (stripMarkdown) R.string.ai_plain_text_on else R.string.ai_markdown_raw),
                                color = Color(0xFFA7ADFF)
                            )
                        }
                    }
                }

                // Clean Bottom Action Row: Retry | Copy | [Fallback AI] ... [Replace Pill]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { runAction(false) },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFC2C8E4))
                    ) {
                        Text(stringResource(R.string.ai_retry), fontWeight = FontWeight.SemiBold)
                    }
                    if (displayOutput.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("MHRBoard AI", displayOutput))
                                copiedNotice = true
                            },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = if (copiedNotice) mintBg else Color(0xFFC2C8E4)
                            )
                        ) {
                            Text(
                                text = if (copiedNotice) "✓" else stringResource(R.string.ai_copy),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (showFallbackBtn) {
                        OutlinedButton(
                            onClick = { runAction(forceAi = true) },
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, Color(0xFF787FE8)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFA7ADFF)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(stringResource(R.string.ai_use_cloud_fallback), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (displayOutput.isNotEmpty() && !isReadOnly && activeAction != ProcessAction.EXPLAIN) {
                        Button(
                            onClick = { onReplace(displayOutput) },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accentIndigo, contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                            modifier = Modifier.height(42.dp)
                        ) {
                            Text(stringResource(R.string.ai_replace), fontWeight = FontWeight.Bold)
                        }
                    } else if (displayOutput.isNotEmpty()) {
                        Button(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("MHRBoard AI", displayOutput))
                                onDismiss()
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accentIndigo, contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                            modifier = Modifier.height(42.dp)
                        ) {
                            Text(stringResource(R.string.ai_copy), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
