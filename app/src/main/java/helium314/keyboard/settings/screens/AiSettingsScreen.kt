// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.AiSessionManager
import helium314.keyboard.latin.ai.security.AiProviderType
import helium314.keyboard.latin.ai.security.ByokKeyStore
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.preferences.SwitchPreference

@Composable
fun AiSettingsScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    val keyStore = remember { ByokKeyStore(context) }
    val prefs = remember { context.prefs() }
    var activeProvider by remember { mutableStateOf(keyStore.getActiveProvider()) }
    var apiKey by remember(activeProvider) { mutableStateOf(keyStore.getConfig(activeProvider).apiKey) }
    var baseUrl by remember(activeProvider) { mutableStateOf(keyStore.getConfig(activeProvider).baseUrl) }
    var model by remember(activeProvider) { mutableStateOf(keyStore.getConfig(activeProvider).model) }
    var translateFallback by remember { mutableStateOf(prefs.getBoolean(AiSessionManager.PREF_AI_TRANSLATE_FALLBACK, false)) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    SearchSettingsScreen(onClickBack = onClickBack, title = stringResource(R.string.settings_screen_ai), settings = emptyList()) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("AI Provider (BYOK)", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiProviderType.entries.forEach { provider ->
                    FilterChip(
                        selected = activeProvider == provider,
                        onClick = {
                            activeProvider = provider
                            val cfg = keyStore.getConfig(provider)
                            apiKey = cfg.apiKey; baseUrl = cfg.baseUrl; model = cfg.model; statusMessage = null
                        },
                        label = { Text(when (provider) { AiProviderType.GEMINI -> "Gemini"; AiProviderType.GROQ -> "Groq"; AiProviderType.CUSTOM_OPENAI -> "Ollama / Custom" }) }
                    )
                }
            }
            OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("API Key (optional for local Ollama)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(R.string.ai_translate_fallback_title), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.ai_translate_fallback_summary), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = translateFallback, onCheckedChange = { translateFallback = it; prefs.edit { putBoolean(AiSessionManager.PREF_AI_TRANSLATE_FALLBACK, it) } })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { keyStore.saveConfig(activeProvider, apiKey, baseUrl, model); statusMessage = "Saved securely for ${activeProvider.name}." }) { Text("Save") }
                OutlinedButton(onClick = {
                    keyStore.saveConfig(activeProvider, "", activeProvider.defaultBaseUrl, activeProvider.defaultModel)
                    apiKey = ""; baseUrl = activeProvider.defaultBaseUrl; model = activeProvider.defaultModel
                    statusMessage = "Cleared ${activeProvider.name} credentials."
                }) { Text("Clear Key") }
            }
            statusMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

fun createAiSettings(context: Context) = listOf(
    Setting(context, AiSessionManager.PREF_AI_TRANSLATE_FALLBACK, R.string.ai_translate_fallback_title, R.string.ai_translate_fallback_summary) { SwitchPreference(it, false) }
)
