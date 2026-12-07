// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.AiSessionManager
import helium314.keyboard.latin.ai.network.AiCallResult
import helium314.keyboard.latin.ai.network.AiTextClient
import helium314.keyboard.latin.ai.scan.DockerTriggerMode
import helium314.keyboard.latin.ai.scan.ObjectDetectionMode
import helium314.keyboard.latin.ai.scan.ScreenScanAccessibilityService
import helium314.keyboard.latin.ai.scan.ScreenScanCaptureCoordinator
import helium314.keyboard.latin.ai.scan.ScreenScanFloatingService
import helium314.keyboard.latin.ai.scan.ScreenScanStore
import helium314.keyboard.latin.ai.security.AiProviderConfig
import helium314.keyboard.latin.ai.security.AiProviderType
import helium314.keyboard.latin.ai.security.ByokKeyStore
import helium314.keyboard.latin.ai.snippets.SnippetManager
import helium314.keyboard.latin.utils.UncachedInputMethodManagerUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.preferences.SwitchPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PLUGIN_PACKAGE = "org.heliboard.plugin.translator"
private const val PLUGIN_SERVICE = "org.heliboard.plugin.translator.LocalTranslateService"

private fun isTranslatorPluginInstalled(context: Context): Boolean {
    val intent = Intent().setComponent(ComponentName(PLUGIN_PACKAGE, PLUGIN_SERVICE))
    return context.packageManager.resolveService(intent, 0) != null
}

@Composable
fun AiSettingsScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val keyStore = remember { ByokKeyStore(context) }
    val prefs = remember { context.prefs() }
    val snippetManager = remember { SnippetManager(context) }
    val imm = remember { context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager }

    var imeEnabled by remember { mutableStateOf(UncachedInputMethodManagerUtils.isThisImeEnabled(context, imm)) }
    var imeCurrent by remember { mutableStateOf(UncachedInputMethodManagerUtils.isThisImeCurrent(context, imm)) }
    var pluginInstalled by remember { mutableStateOf(isTranslatorPluginInstalled(context)) }
    var hasOverlayPermission by remember { mutableStateOf(ScreenScanStore.canDrawOverlays(context)) }
    var floatingScanEnabled by remember { mutableStateOf(ScreenScanStore.isFloatingEnabled(context)) }
    var accessibilityScanReady by remember { mutableStateOf(ScreenScanAccessibilityService.isAvailable()) }
    var pendingOverlayEnable by remember { mutableStateOf(false) }
    var dockerTriggerMode by remember { mutableStateOf(ScreenScanStore.getDockerTriggerMode(context)) }
    var objectDetectionMode by remember { mutableStateOf(ScreenScanStore.getObjectDetectionMode(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                imeEnabled = UncachedInputMethodManagerUtils.isThisImeEnabled(context, imm)
                imeCurrent = UncachedInputMethodManagerUtils.isThisImeCurrent(context, imm)
                pluginInstalled = isTranslatorPluginInstalled(context)
                hasOverlayPermission = ScreenScanStore.canDrawOverlays(context)
                accessibilityScanReady = ScreenScanAccessibilityService.isAvailable()
                if (pendingOverlayEnable && hasOverlayPermission) {
                    pendingOverlayEnable = false
                    floatingScanEnabled = true
                    ScreenScanStore.setFloatingEnabled(context, true)
                    ScreenScanFloatingService.syncServiceState(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var activeProvider by remember { mutableStateOf(keyStore.getActiveProvider()) }
    var apiKey by remember(activeProvider) { mutableStateOf(keyStore.getConfig(activeProvider).apiKey) }
    var baseUrl by remember(activeProvider) { mutableStateOf(keyStore.getConfig(activeProvider).baseUrl) }
    var model by remember(activeProvider) { mutableStateOf(keyStore.getConfig(activeProvider).model) }
    var showApiKey by remember { mutableStateOf(false) }
    var savedHasAnyKey by remember {
        mutableStateOf(
            AiProviderType.entries.any { keyStore.getConfig(it).apiKey.isNotBlank() }
        )
    }

    var translateFallback by remember { mutableStateOf(prefs.getBoolean(AiSessionManager.PREF_AI_TRANSLATE_FALLBACK, false)) }
    var whisperVoiceEnabled by remember { mutableStateOf(prefs.getBoolean(AiSessionManager.PREF_WHISPER_VOICE, true)) }
    var voiceLanguage by remember { mutableStateOf(prefs.getString(AiSessionManager.PREF_VOICE_LANGUAGE, "auto") ?: "auto") }
    var snippetsAutoExpand by remember { mutableStateOf(prefs.getBoolean(SnippetManager.PREF_AUTO_EXPAND_SNIPPETS, true)) }
    var snippetsList by remember { mutableStateOf(snippetManager.getAllSnippets()) }

    var expandScanDetails by remember { mutableStateOf(false) }
    var expandSnippetsDrawer by remember { mutableStateOf(false) }
    var newSnippetShortcut by remember { mutableStateOf("") }
    var newSnippetExpansion by remember { mutableStateOf("") }
    var newSnippetLabel by remember { mutableStateOf("") }
    var showAddSnippet by remember { mutableStateOf(false) }

    var isTesting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    val step1Ready = imeEnabled && imeCurrent
    val step2Ready = (hasOverlayPermission && floatingScanEnabled) || accessibilityScanReady
    val step3Ready = savedHasAnyKey || pluginInstalled
    val readinessCount = listOf(step1Ready, step2Ready, step3Ready).count { it }

    SearchSettingsScreen(onClickBack = onClickBack, title = stringResource(R.string.settings_screen_ai), settings = emptyList()) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. 3-Step System Readiness / Onboarding Card
            ElevatedCard(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ai_assist),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.ai_hub_readiness_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (readinessCount == 3) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "$readinessCount / 3",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (readinessCount == 3) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    ReadinessStepRow(
                        title = stringResource(R.string.ai_hub_step_keyboard),
                        subtitle = when {
                            step1Ready -> stringResource(R.string.ai_hub_step_keyboard_ok)
                            !imeEnabled -> stringResource(R.string.ai_hub_step_keyboard_enable)
                            else -> stringResource(R.string.ai_hub_step_keyboard_select)
                        },
                        done = step1Ready,
                        onClick = {
                            if (!imeEnabled) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            } else if (!imeCurrent) {
                                runCatching { imm.showInputMethodPicker() }
                                scope.launch {
                                    repeat(12) {
                                        delay(300L)
                                        imeEnabled = UncachedInputMethodManagerUtils.isThisImeEnabled(context, imm)
                                        imeCurrent = UncachedInputMethodManagerUtils.isThisImeCurrent(context, imm)
                                        if (imeCurrent) return@launch
                                    }
                                }
                            }
                        }
                    )

                    ReadinessStepRow(
                        title = stringResource(R.string.ai_hub_step_scan),
                        subtitle = if (step2Ready) stringResource(R.string.ai_hub_step_scan_ok)
                        else stringResource(R.string.ai_hub_step_scan_tap),
                        done = step2Ready,
                        onClick = {
                            if (!ScreenScanStore.canDrawOverlays(context)) {
                                pendingOverlayEnable = true
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                Uri.parse("package:${context.packageName}")
                                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                }
                            } else {
                                val next = !floatingScanEnabled
                                floatingScanEnabled = next
                                ScreenScanStore.setFloatingEnabled(context, next)
                                ScreenScanFloatingService.syncServiceState(context)
                            }
                        }
                    )

                    ReadinessStepRow(
                        title = stringResource(R.string.ai_hub_step_engine),
                        subtitle = if (step3Ready) {
                            val badge = buildList {
                                if (savedHasAnyKey) add(activeProvider.name)
                                if (pluginInstalled) add("Offline")
                            }.joinToString(" + ")
                            stringResource(R.string.ai_hub_step_engine_ok, badge)
                        } else {
                            stringResource(R.string.ai_hub_step_engine_tap)
                        },
                        done = step3Ready,
                        onClick = {
                            if (pluginInstalled) {
                                context.packageManager.getLaunchIntentForPackage(PLUGIN_PACKAGE)?.let { launch ->
                                    runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                }
                            }
                        }
                    )
                }
            }

            // 2. Full-Width Stacked Studio Cards
            Text(
                text = stringResource(R.string.ai_hub_bento_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            // Studio Card 1: Screen Scan
            ElevatedCard(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ai_scan),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.ai_scan),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.ai_scan_floating_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = floatingScanEnabled && hasOverlayPermission,
                            onCheckedChange = { enable ->
                                if (enable && !ScreenScanStore.canDrawOverlays(context)) {
                                    pendingOverlayEnable = true
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                        runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                    Uri.parse("package:${context.packageName}")
                                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    }
                                } else {
                                    floatingScanEnabled = enable
                                    ScreenScanStore.setFloatingEnabled(context, enable)
                                    ScreenScanFloatingService.syncServiceState(context)
                                }
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                ScreenScanCaptureCoordinator.launchDelayed(context, delayMs = 220L, fromKeyboard = false)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.ai_scan_test_btn))
                        }
                        OutlinedButton(onClick = { expandScanDetails = !expandScanDetails }) {
                            Text(if (expandScanDetails) "▲" else "▼")
                        }
                    }
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.ai_scan_trigger_mode_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = dockerTriggerMode == DockerTriggerMode.SECOND_LONG_PRESS,
                            onClick = {
                                dockerTriggerMode = DockerTriggerMode.SECOND_LONG_PRESS
                                ScreenScanStore.setDockerTriggerMode(context, DockerTriggerMode.SECOND_LONG_PRESS)
                                ScreenScanFloatingService.refreshBubbleAppearance()
                            },
                            label = { Text(stringResource(R.string.ai_scan_trigger_second_lp)) }
                        )
                        FilterChip(
                            selected = dockerTriggerMode == DockerTriggerMode.SINGLE_TAP_WHEN_ARMED,
                            onClick = {
                                dockerTriggerMode = DockerTriggerMode.SINGLE_TAP_WHEN_ARMED
                                ScreenScanStore.setDockerTriggerMode(context, DockerTriggerMode.SINGLE_TAP_WHEN_ARMED)
                                ScreenScanFloatingService.refreshBubbleAppearance()
                            },
                            label = { Text(stringResource(R.string.ai_scan_trigger_single_tap)) }
                        )
                    }
                    Text(
                        text = stringResource(R.string.ai_scan_object_mode_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = objectDetectionMode == ObjectDetectionMode.MLKIT_OFFLINE,
                            onClick = {
                                objectDetectionMode = ObjectDetectionMode.MLKIT_OFFLINE
                                ScreenScanStore.setObjectDetectionMode(context, ObjectDetectionMode.MLKIT_OFFLINE)
                            },
                            label = { Text(stringResource(R.string.ai_scan_object_mlkit)) }
                        )
                        FilterChip(
                            selected = objectDetectionMode == ObjectDetectionMode.GEMINI_AI,
                            onClick = {
                                objectDetectionMode = ObjectDetectionMode.GEMINI_AI
                                ScreenScanStore.setObjectDetectionMode(context, ObjectDetectionMode.GEMINI_AI)
                            },
                            label = { Text(stringResource(R.string.ai_scan_object_gemini)) }
                        )
                        FilterChip(
                            selected = objectDetectionMode == ObjectDetectionMode.MANUAL,
                            onClick = {
                                objectDetectionMode = ObjectDetectionMode.MANUAL
                                ScreenScanStore.setObjectDetectionMode(context, ObjectDetectionMode.MANUAL)
                            },
                            label = { Text(stringResource(R.string.ai_scan_object_manual)) }
                        )
                    }
                }
            }

            if (expandScanDetails) {
                ElevatedCard(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                val assistIntent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                val launched = runCatching { context.startActivity(assistIntent) }.isSuccess
                                if (!launched) {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.ai_scan_set_assistant_btn))
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    stringResource(
                                        if (accessibilityScanReady) R.string.ai_scan_accessibility_active_btn
                                        else R.string.ai_scan_accessibility_enable_btn
                                    )
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.ai_scan_tips_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Studio Card 2: Whisper Voice Dictation
            ElevatedCard(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ai_mic),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.pref_whisper_voice_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.pref_whisper_voice_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = whisperVoiceEnabled,
                            onCheckedChange = {
                                whisperVoiceEnabled = it
                                prefs.edit { putBoolean(AiSessionManager.PREF_WHISPER_VOICE, it) }
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("auto" to "Auto", "fa" to "فارسی", "en" to "English", "ar" to "العربية").forEach { (code, name) ->
                            FilterChip(
                                selected = voiceLanguage == code,
                                onClick = {
                                    voiceLanguage = code
                                    prefs.edit { putString(AiSessionManager.PREF_VOICE_LANGUAGE, code) }
                                },
                                label = { Text(name) }
                            )
                        }
                    }
                }
            }

            // Studio Card 3: Offline Translator Plugin
            ElevatedCard(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ai_translate),
                            contentDescription = null,
                            tint = if (pluginInstalled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.ai_offline_plugin_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(
                                    if (pluginInstalled) R.string.ai_offline_plugin_active
                                    else R.string.ai_offline_plugin_missing
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.ai_translate_fallback_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.ai_translate_fallback_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = translateFallback,
                            onCheckedChange = {
                                translateFallback = it
                                prefs.edit { putBoolean(AiSessionManager.PREF_AI_TRANSLATE_FALLBACK, it) }
                            }
                        )
                    }
                    if (pluginInstalled) {
                        OutlinedButton(
                            onClick = {
                                context.packageManager.getLaunchIntentForPackage(PLUGIN_PACKAGE)?.let { launch ->
                                    runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${stringResource(R.string.ai_hub_open_translator)} ↗")
                        }
                    }
                }
            }

            // Studio Card 4: Quick Snippets
            ElevatedCard(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_snippets),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.pref_snippets_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${stringResource(R.string.ai_hub_snippets_count, snippetsList.size)} · ${stringResource(R.string.pref_snippets_auto_expand)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = snippetsAutoExpand,
                            onCheckedChange = {
                                snippetsAutoExpand = it
                                prefs.edit { putBoolean(SnippetManager.PREF_AUTO_EXPAND_SNIPPETS, it) }
                            }
                        )
                    }
                    OutlinedButton(
                        onClick = { expandSnippetsDrawer = !expandSnippetsDrawer },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("${stringResource(R.string.snippets)} (${snippetsList.size}) ${if (expandSnippetsDrawer) "▲" else "▼"}")
                    }
                }
            }

            // Expandable Snippets Manager Drawer
            if (expandSnippetsDrawer) {
                ElevatedCard(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            stringResource(R.string.snippet_placeholders_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )

                        snippetsList.forEach { s ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${s.label} (${s.shortcut})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        s.expansion,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(onClick = {
                                    snippetManager.deleteSnippet(s.id)
                                    snippetsList = snippetManager.getAllSnippets()
                                }) {
                                    Text(stringResource(R.string.snippet_delete), color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }

                        if (showAddSnippet) {
                            HorizontalDivider()
                            OutlinedTextField(
                                value = newSnippetShortcut,
                                onValueChange = { newSnippetShortcut = it },
                                label = { Text(stringResource(R.string.snippet_shortcut_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newSnippetExpansion,
                                onValueChange = { newSnippetExpansion = it },
                                label = { Text(stringResource(R.string.snippet_expansion_hint)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newSnippetLabel,
                                onValueChange = { newSnippetLabel = it },
                                label = { Text(stringResource(R.string.snippet_label_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    if (newSnippetShortcut.isNotBlank() && newSnippetExpansion.isNotBlank()) {
                                        snippetManager.addSnippet(newSnippetShortcut, newSnippetExpansion, newSnippetLabel)
                                        snippetsList = snippetManager.getAllSnippets()
                                        newSnippetShortcut = ""
                                        newSnippetExpansion = ""
                                        newSnippetLabel = ""
                                        showAddSnippet = false
                                    }
                                }) {
                                    Text(stringResource(R.string.ai_add))
                                }
                                TextButton(onClick = { showAddSnippet = false }) {
                                    Text(stringResource(android.R.string.cancel))
                                }
                            }
                        } else {
                            OutlinedButton(onClick = { showAddSnippet = true }) {
                                Text(stringResource(R.string.snippet_add))
                            }
                        }
                    }
                }
            }

            // 3. Compact AI Engine (BYOK) Card
            ElevatedCard(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                            Icon(
                                painter = painterResource(R.drawable.ic_ai_assist),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(stringResource(R.string.ai_byok_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    stringResource(R.string.ai_byok_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (apiKey.isNotBlank()) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = stringResource(
                                    if (apiKey.isNotBlank()) R.string.ai_hub_configured
                                    else R.string.ai_hub_key_needed
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (apiKey.isNotBlank()) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AiProviderType.entries.forEach { provider ->
                            FilterChip(
                                selected = activeProvider == provider,
                                onClick = {
                                    activeProvider = provider
                                    val cfg = keyStore.getConfig(provider)
                                    apiKey = cfg.apiKey; baseUrl = cfg.baseUrl; model = cfg.model
                                    statusMessage = null; statusIsError = false
                                },
                                label = {
                                    Text(when (provider) {
                                        AiProviderType.GEMINI -> "Gemini"
                                        AiProviderType.GROQ -> "Groq"
                                        AiProviderType.CUSTOM_OPENAI -> stringResource(R.string.ai_provider_custom)
                                    })
                                }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(stringResource(R.string.ai_api_key_label)) },
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showApiKey = !showApiKey }) {
                                Text(stringResource(if (showApiKey) R.string.ai_hide else R.string.ai_show))
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text(stringResource(R.string.ai_model_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text(stringResource(R.string.ai_base_url_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(onClick = {
                            keyStore.saveConfig(activeProvider, apiKey, baseUrl, model)
                            savedHasAnyKey = AiProviderType.entries.any { keyStore.getConfig(it).apiKey.isNotBlank() }
                            statusIsError = false
                            statusMessage = context.getString(R.string.ai_saved_status, activeProvider.name)
                        }) { Text(stringResource(R.string.ai_save)) }

                        OutlinedButton(
                            enabled = !isTesting,
                            onClick = {
                                keyStore.saveConfig(activeProvider, apiKey, baseUrl, model)
                                savedHasAnyKey = AiProviderType.entries.any { keyStore.getConfig(it).apiKey.isNotBlank() }
                                val cfg = AiProviderConfig(
                                    provider = activeProvider,
                                    apiKey = apiKey.trim(),
                                    baseUrl = baseUrl.trim().ifBlank { activeProvider.defaultBaseUrl },
                                    model = model.trim().ifBlank { activeProvider.defaultModel }
                                )
                                isTesting = true
                                statusIsError = false
                                statusMessage = context.getString(R.string.ai_testing_status, cfg.model)
                                scope.launch {
                                    val res = AiTextClient().generate(cfg, "Connectivity test. Reply with OK.", "ping")
                                    isTesting = false
                                    when (res) {
                                        is AiCallResult.Success -> {
                                            statusIsError = false
                                            statusMessage = "${res.providerLabel}: ${res.text}"
                                        }
                                        is AiCallResult.Error -> {
                                            statusIsError = true
                                            statusMessage = res.message
                                        }
                                    }
                                }
                            }
                        ) {
                            if (isTesting) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(stringResource(R.string.ai_test))
                        }

                        TextButton(onClick = {
                            keyStore.saveConfig(activeProvider, "", activeProvider.defaultBaseUrl, activeProvider.defaultModel)
                            apiKey = ""; baseUrl = activeProvider.defaultBaseUrl; model = activeProvider.defaultModel
                            savedHasAnyKey = AiProviderType.entries.any { keyStore.getConfig(it).apiKey.isNotBlank() }
                            statusIsError = false
                            statusMessage = context.getString(R.string.ai_cleared_status, activeProvider.name)
                        }) { Text(stringResource(R.string.ai_clear)) }
                    }

                    statusMessage?.let { msg ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (statusIsError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (statusIsError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ReadinessStepRow(
    title: String,
    subtitle: String,
    done: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (done) MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (done) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(26.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (done) {
                        Icon(
                            painter = painterResource(R.drawable.ic_setup_check),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_left),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp).rotate(180f)
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

fun createAiSettings(context: Context) = listOf(
    Setting(context, AiSessionManager.PREF_AI_TRANSLATE_FALLBACK, R.string.ai_translate_fallback_title, R.string.ai_translate_fallback_summary) { SwitchPreference(it, false) }
)
