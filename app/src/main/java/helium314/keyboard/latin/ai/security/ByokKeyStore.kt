// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.security

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

enum class AiProviderType(val defaultBaseUrl: String, val defaultModel: String) {
    GEMINI("https://generativelanguage.googleapis.com/v1beta", "gemini-3.5-flash-lite"),
    GROQ("https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
    CUSTOM_OPENAI("http://127.0.0.1:11434/v1", "llama3.2")
}

data class AiProviderConfig(val provider: AiProviderType, val apiKey: String, val baseUrl: String, val model: String)

class ByokKeyStore(context: Context) {
    private val prefs: SharedPreferences by lazy {
        val appCtx = context.applicationContext
        createEncryptedPrefs(appCtx).getOrElse {
            appCtx.getSharedPreferences(PREF_FILE_NAME, Context.MODE_PRIVATE).edit().clear().commit()
            createEncryptedPrefs(appCtx).getOrElse {
                appCtx.getSharedPreferences(PREF_FILE_NAME_FALLBACK, Context.MODE_PRIVATE)
            }
        }
    }

    private fun createEncryptedPrefs(appCtx: Context): Result<SharedPreferences> = runCatching {
        val masterKey = MasterKey.Builder(appCtx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            appCtx, PREF_FILE_NAME, masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun getActiveProvider(): AiProviderType =
        runCatching { AiProviderType.valueOf(prefs.getString(KEY_PROVIDER, "") ?: "") }.getOrDefault(AiProviderType.GEMINI)

    fun saveConfig(provider: AiProviderType, apiKey: String, baseUrl: String?, model: String?) {
        prefs.edit {
            putString(KEY_PROVIDER, provider.name)
            putString("key_${provider.name}", apiKey.trim())
            putString("url_${provider.name}", baseUrl?.trim()?.ifBlank { provider.defaultBaseUrl } ?: provider.defaultBaseUrl)
            putString("model_${provider.name}", model?.trim()?.ifBlank { provider.defaultModel } ?: provider.defaultModel)
        }
    }

    fun getConfig(provider: AiProviderType = getActiveProvider()): AiProviderConfig = AiProviderConfig(
        provider = provider,
        apiKey = prefs.getString("key_${provider.name}", "").orEmpty(),
        baseUrl = prefs.getString("url_${provider.name}", provider.defaultBaseUrl).orEmpty(),
        model = prefs.getString("model_${provider.name}", provider.defaultModel).orEmpty()
    )

    companion object {
        private const val KEY_PROVIDER = "active_provider"
        private const val PREF_FILE_NAME = "heliboard_ai_byok"
        private const val PREF_FILE_NAME_FALLBACK = "heliboard_ai_byok_fallback"
    }
}
