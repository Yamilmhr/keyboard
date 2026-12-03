// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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

class AiProcessTextActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            finish()
            return
        }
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

    var activeAction by remember { mutableStateOf(ProcessAction.TRANSLATE) }
    var targetLang by remember { mutableStateOf(DefaultAiPresets.translateTargets.first()) }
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
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        ElevatedCard(
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ai_assist),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.ai_assist),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (engineBadge.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = engineBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.ai_settings_btn)) }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProcessAction.entries.forEach { action ->
                        FilterChip(
                            selected = activeAction == action,
                            onClick = { activeAction = action },
                            label = { Text(stringResource(action.labelRes)) }
                        )
                    }
                }

                if (activeAction == ProcessAction.TRANSLATE) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DefaultAiPresets.translateTargets.forEach { pair ->
                            FilterChip(
                                selected = targetLang.first == pair.first,
                                onClick = { targetLang = pair },
                                label = { Text(pair.second) }
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .padding(12.dp)
                            .heightIn(min = 64.dp, max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isLoading) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (errorMessage != null) {
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else if (displayOutput.isNotEmpty()) {
                            Text(
                                text = displayOutput,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                if (hasMd && !isLoading) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { stripMarkdown = !stripMarkdown }) {
                            Text(stringResource(if (stripMarkdown) R.string.ai_plain_text_on else R.string.ai_markdown_raw))
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
                    if (showFallbackBtn) {
                        OutlinedButton(onClick = { runAction(forceAi = true) }) {
                            Text(stringResource(R.string.ai_use_cloud_fallback))
                        }
                    }
                    OutlinedButton(onClick = { runAction(false) }) {
                        Text(stringResource(R.string.ai_retry))
                    }
                    if (displayOutput.isNotEmpty()) {
                        OutlinedButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("HeliBoard AI", displayOutput))
                            copiedNotice = true
                        }) {
                            Text(if (copiedNotice) "✓" else stringResource(R.string.ai_copy))
                        }
                        if (!isReadOnly && activeAction != ProcessAction.EXPLAIN) {
                            Button(onClick = { onReplace(displayOutput) }) {
                                Text(stringResource(R.string.ai_replace))
                            }
                        }
                    }
                }
            }
        }
    }
}
