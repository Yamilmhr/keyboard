// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.network

import helium314.keyboard.latin.ai.security.AiProviderConfig
import helium314.keyboard.latin.ai.security.AiProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

sealed interface AiCallResult {
    data class Success(val text: String, val providerLabel: String) : AiCallResult
    data class Error(val message: String) : AiCallResult
}

class AiTextClient {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable private data class GeminiRequest(val systemInstruction: GeminiContent, val contents: List<GeminiContent>, val generationConfig: GeminiGenConfig = GeminiGenConfig())
    @Serializable private data class GeminiContent(val role: String? = null, val parts: List<GeminiPart>)
    @Serializable private data class GeminiPart(val text: String)
    @Serializable private data class GeminiGenConfig(val temperature: Double = 0.25)
    @Serializable private data class GeminiResponse(val candidates: List<GeminiCandidate> = emptyList())
    @Serializable private data class GeminiCandidate(val content: GeminiContent? = null)
    @Serializable private data class OpenAiRequest(val model: String, val messages: List<OpenAiMessage>, val temperature: Double = 0.25)
    @Serializable private data class OpenAiMessage(val role: String, val content: String)
    @Serializable private data class OpenAiResponse(val choices: List<OpenAiChoice> = emptyList())
    @Serializable private data class OpenAiChoice(val message: OpenAiMessage? = null)

    suspend fun generate(config: AiProviderConfig, systemInstruction: String, userText: String): AiCallResult = withContext(Dispatchers.IO) {
        if (config.provider != AiProviderType.CUSTOM_OPENAI && config.apiKey.isBlank()) {
            return@withContext AiCallResult.Error("Missing ${config.provider.name} API key in AI Settings.")
        }
        val (endpoint, payload, headers) = when (config.provider) {
            AiProviderType.GEMINI -> Triple(
                "${config.baseUrl.trimEnd('/')}/models/${config.model}:generateContent",
                json.encodeToString(GeminiRequest(GeminiContent(parts = listOf(GeminiPart(systemInstruction))), listOf(GeminiContent("user", listOf(GeminiPart(userText)))))),
                mapOf("x-goog-api-key" to config.apiKey)
            )
            AiProviderType.GROQ, AiProviderType.CUSTOM_OPENAI -> Triple(
                "${config.baseUrl.trimEnd('/')}/chat/completions",
                json.encodeToString(OpenAiRequest(config.model, listOf(OpenAiMessage("system", systemInstruction), OpenAiMessage("user", userText)))),
                if (config.apiKey.isNotBlank()) mapOf("Authorization" to "Bearer ${config.apiKey}") else emptyMap()
            )
        }
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 10_000; readTimeout = 25_000; useCaches = false; doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                return@withContext AiCallResult.Error(when (code) { 401, 403 -> "Invalid API key ($code)."; 429 -> "Rate limit reached (429)."; else -> "Request failed ($code)." })
            }
            val output = when (config.provider) {
                AiProviderType.GEMINI -> json.decodeFromString<GeminiResponse>(raw).candidates.firstOrNull()?.content?.parts?.firstOrNull()?.text
                AiProviderType.GROQ, AiProviderType.CUSTOM_OPENAI -> json.decodeFromString<OpenAiResponse>(raw).choices.firstOrNull()?.message?.content
            }?.trim()
            if (output.isNullOrEmpty()) AiCallResult.Error("Model returned an empty response.")
            else AiCallResult.Success(output, "${config.provider.name} · ${config.model}")
        } catch (e: IOException) {
            AiCallResult.Error(e.localizedMessage ?: "Network error.")
        } catch (_: Exception) {
            AiCallResult.Error("Malformed response from provider.")
        } finally {
            conn?.disconnect()
        }
    }
}
