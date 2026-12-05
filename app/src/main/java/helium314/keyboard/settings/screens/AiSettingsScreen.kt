// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.AiSessionManager
import helium314.keyboard.latin.ai.network.AiCallResult
import helium314.keyboard.latin.ai.network.AiTextClient
import helium314.keyboard.latin.ai.scan.ScreenScanAccessibilityService
import helium314.keyboard.latin.ai.scan.ScreenScanCaptureCoordinator
import helium314.keyboard.latin.ai.scan.ScreenScanFloatingService
import helium314.keyboard.latin.ai.scan.ScreenScanStore
import helium314.keyboard.latin.ai.security.AiProviderConfig
import helium314.keyboard.latin.ai.security.AiProviderType
import helium314.keyboard.latin.ai.security.ByokKeyStore
import helium314.keyboard.latin.ai.snippets.SnippetManager
import helium314.keyboard.latin.ai.snippets.TextSnippet
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.preferences.SwitchPreference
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

    var pluginInstalled by remember { mutableStateOf(isTranslatorPluginInstalled(context)) }
    var hasOverlayPermission by remember { mutableStateOf(ScreenScanStore.canDrawOverlays(context)) }
    var floatingScanEnabled by remember { mutableStateOf(ScreenScanStore.isFloatingEnabled(context)) }
    var accessibilityScanReady by remember { mutableStateOf(ScreenScanAccessibilityService.isAvailable()) }
    var pendingOverlayEnable by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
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
    var translateFallback by remember { mutableStateOf(prefs.getBoolean(AiSessionManager.PREF_AI_TRANSLATE_FALLBACK, false)) }
    var whisperVoiceEnabled by remember { mutableStateOf(prefs.getBoolean(AiSessionManager.PREF_WHISPER_VOICE, true)) }
    var voiceLanguage by remember { mutableStateOf(prefs.getString(AiSessionManager.PREF_VOICE_LANGUAGE, "auto") ?: "auto") }
    var snippetsAutoExpand by remember { mutableStateOf(prefs.getBoolean(SnippetManager.PREF_AUTO_EXPAND_SNIPPETS, true)) }
    var snippetsList by remember { mutableStateOf(snippetManager.getAllSnippets()) }

    var newSnippetShortcut by remember { mutableStateOf("") }
    var newSnippetExpansion by remember { mutableStateOf("") }
    var newSnippetLabel by remember { mutableStateOf("") }
    var showAddSnippet by remember { mutableStateOf(false) }

    var isTesting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    SearchSettingsScreen(onClickBack = onClickBack, title = stringResource(R.string.settings_screen_ai), settings = emptyList()) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Smart Screen Scan (Circle-to-AI) Card
            ElevatedCard(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ai_scan),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.ai_scan_settings_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                stringResource(R.string.ai_scan_settings_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.ai_scan_floating_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                stringResource(R.string.ai_scan_floating_summary),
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
                                        val intent = Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        runCatching { context.startActivity(intent) }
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
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.ai_scan_set_assistant_btn))
                        }

                        Button(
                            onClick = {
                                ScreenScanCaptureCoordinator.launchDelayed(context, delayMs = 220L, fromKeyboard = false)
                            }
                        ) {
                            Text(stringResource(R.string.ai_scan_test_btn))
                        }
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

            // Whisper Voice Dictation Card
            ElevatedCard(
                shape = RoundedCornerShape(16.dp),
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
                                Text(
                                    stringResource(R.string.pref_whisper_voice_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    stringResource(R.string.pref_whisper_voice_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = whisperVoiceEnabled,
                            onCheckedChange = {
                                whisperVoiceEnabled = it
                                prefs.edit { putBoolean(AiSessionManager.PREF_WHISPER_VOICE, it) }
                            }
                        )
                    }

                    if (whisperVoiceEnabled) {
                        Text(
                            stringResource(R.string.pref_voice_lang_title),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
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
            }

            // Quick Snippets Card
            ElevatedCard(
                shape = RoundedCornerShape(16.dp),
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
                                painter = painterResource(R.drawable.ic_snippets),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    stringResource(R.string.pref_snippets_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    stringResource(R.string.pref_snippets_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = snippetsAutoExpand,
                            onCheckedChange = {
                                snippetsAutoExpand = it
                                prefs.edit { putBoolean(SnippetManager.PREF_AUTO_EXPAND_SNIPPETS, it) }
                            }
                        )
                    }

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
                                    maxLines = 1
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

            // Translator Plugin Status Card
            ElevatedCard(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ai_translate),
                            contentDescription = null,
                            tint = if (pluginInstalled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(stringResource(R.string.ai_offline_plugin_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                stringResource(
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
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.ai_translate_fallback_title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                stringResource(R.string.ai_translate_fallback_summary),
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
                }
            }

            // AI Provider (BYOK) Card
            ElevatedCard(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            statusIsError = false
                            statusMessage = context.getString(R.string.ai_saved_status, activeProvider.name)
                        }) { Text(stringResource(R.string.ai_save)) }

                        OutlinedButton(
                            enabled = !isTesting,
                            onClick = {
                                keyStore.saveConfig(activeProvider, apiKey, baseUrl, model)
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

fun createAiSettings(context: Context) = listOf(
    Setting(context, AiSessionManager.PREF_AI_TRANSLATE_FALLBACK, R.string.ai_translate_fallback_title, R.string.ai_translate_fallback_summary) { SwitchPreference(it, false) }
)
