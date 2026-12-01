// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
import helium314.keyboard.latin.ai.security.AiProviderConfig
import helium314.keyboard.latin.ai.security.AiProviderType
import helium314.keyboard.latin.ai.security.ByokKeyStore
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

    var pluginInstalled by remember { mutableStateOf(isTranslatorPluginInstalled(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                pluginInstalled = isTranslatorPluginInstalled(context)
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
            ElevatedCard(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ai_translate),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Text("Offline Translator Plugin", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (pluginInstalled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = if (pluginInstalled) "Installed" else "Missing",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (pluginInstalled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = if (pluginInstalled)
                            "Offline translation plugin is ready. Open it once to download Persian & English packs."
                        else
                            "Install HeliBoard-Translator-Plugin-debug.apk for private on-device translation without internet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedButton(
                        onClick = {
                            val launch = context.packageManager.getLaunchIntentForPackage(PLUGIN_PACKAGE)
                            if (launch != null) {
                                context.startActivity(launch)
                            } else {
                                statusIsError = true
                                statusMessage = "Offline Translator Plugin APK is not installed on this device."
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (pluginInstalled) "Open Translator & Manage Offline Packs" else "Check Translator Plugin")
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(stringResource(R.string.ai_translate_fallback_title), style = MaterialTheme.typography.bodyLarge)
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
                            Text("AI Provider (BYOK)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Used for Grammar, Tone & AI Assist. Keys stay encrypted on-device.",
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
                                        AiProviderType.CUSTOM_OPENAI -> "Ollama / Custom"
                                    })
                                }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Key (optional for local Ollama)") },
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showApiKey = !showApiKey }) {
                                Text(if (showApiKey) "Hide" else "Show")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("Model") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("Base URL") },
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
                            statusMessage = "Saved securely for ${activeProvider.name}."
                        }) { Text("Save") }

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
                                statusMessage = "Testing connection to ${cfg.model}…"
                                scope.launch {
                                    val res = AiTextClient().generate(cfg, "Connectivity test. Reply with OK.", "ping")
                                    isTesting = false
                                    when (res) {
                                        is AiCallResult.Success -> {
                                            statusIsError = false
                                            statusMessage = "Connected (${res.providerLabel}): ${res.text}"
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
                            Text("Test")
                        }

                        TextButton(onClick = {
                            keyStore.saveConfig(activeProvider, "", activeProvider.defaultBaseUrl, activeProvider.defaultModel)
                            apiKey = ""; baseUrl = activeProvider.defaultBaseUrl; model = activeProvider.defaultModel
                            statusIsError = false
                            statusMessage = "Cleared ${activeProvider.name} credentials."
                        }) { Text("Clear") }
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
