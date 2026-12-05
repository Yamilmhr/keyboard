// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.network

import helium314.keyboard.latin.ai.security.AiProviderConfig
import helium314.keyboard.latin.ai.security.AiProviderType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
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

    @Serializable private data class GeminiRequest(
        val systemInstruction: GeminiContent,
        val contents: List<GeminiContent>,
        val generationConfig: GeminiGenConfig = GeminiGenConfig()
    )
    @Serializable private data class GeminiContent(val role: String? = null, val parts: List<GeminiPart>)
    @Serializable private data class GeminiPart(val text: String)
    @Serializable private data class GeminiGenConfig(val temperature: Double = 0.25)
    @Serializable private data class GeminiResponse(val candidates: List<GeminiCandidate> = emptyList())
    @Serializable private data class GeminiCandidate(val content: GeminiContent? = null)

    @Serializable private data class OpenAiRequest(
        val model: String,
        val messages: List<OpenAiMessage>,
        val temperature: Double = 0.25,
        val stream: Boolean = false
    )
    @Serializable private data class OpenAiMessage(val role: String, val content: String)
    @Serializable private data class OpenAiDelta(val content: String? = null)
    @Serializable private data class OpenAiResponse(val choices: List<OpenAiChoice> = emptyList())
    @Serializable private data class OpenAiChoice(val message: OpenAiMessage? = null, val delta: OpenAiDelta? = null)

    suspend fun generate(config: AiProviderConfig, systemInstruction: String, userText: String): AiCallResult =
        withContext(Dispatchers.IO) {
            executeRequest(config, systemInstruction, userText, streaming = false, onStatus = {}, onPartial = {})
        }

    suspend fun generateStream(
        config: AiProviderConfig,
        systemInstruction: String,
        userText: String,
        onStatus: (String) -> Unit,
        onPartial: (String) -> Unit
    ): AiCallResult = withContext(Dispatchers.IO) {
        executeRequest(config, systemInstruction, userText, streaming = true, onStatus = onStatus, onPartial = onPartial)
    }

    private suspend fun executeRequest(
        config: AiProviderConfig,
        systemInstruction: String,
        userText: String,
        streaming: Boolean,
        onStatus: (String) -> Unit,
        onPartial: (String) -> Unit
    ): AiCallResult {
        if (config.provider != AiProviderType.CUSTOM_OPENAI && config.apiKey.isBlank()) {
            return AiCallResult.Error("Missing ${config.provider.name} API key in AI Settings.")
        }
        val (endpoint, payload, headers) = when (config.provider) {
            AiProviderType.GEMINI -> {
                val cleanModel = config.model.trim().removePrefix("models/")
                Triple(
                    if (streaming) "${config.baseUrl.trimEnd('/')}/models/$cleanModel:streamGenerateContent?alt=sse"
                    else "${config.baseUrl.trimEnd('/')}/models/$cleanModel:generateContent",
                    json.encodeToString(
                        GeminiRequest(
                            GeminiContent(parts = listOf(GeminiPart(systemInstruction))),
                            listOf(GeminiContent("user", listOf(GeminiPart(userText))))
                        )
                    ),
                    mapOf("x-goog-api-key" to config.apiKey)
                )
            }
            AiProviderType.GROQ, AiProviderType.CUSTOM_OPENAI -> Triple(
                "${config.baseUrl.trimEnd('/')}/chat/completions",
                json.encodeToString(
                    OpenAiRequest(
                        model = config.model,
                        messages = listOf(OpenAiMessage("system", systemInstruction), OpenAiMessage("user", userText)),
                        stream = streaming
                    )
                ),
                if (config.apiKey.isNotBlank()) mapOf("Authorization" to "Bearer ${config.apiKey}") else emptyMap()
            )
        }

        var conn: HttpURLConnection? = null
        try {
            onStatus("Connecting…")
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = if (streaming) 45_000 else 25_000
                useCaches = false
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (streaming) setRequestProperty("Accept", "text/event-stream")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val rawErr = runCatching { conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } }.getOrNull().orEmpty()
                val detail = extractErrorMessage(rawErr)
                return AiCallResult.Error(
                    when (code) {
                        401, 403 -> detail ?: "Invalid API key ($code)."
                        429 -> detail ?: "Rate limit reached (429)."
                        else -> detail?.let { "Request failed ($code): $it" } ?: "Request failed ($code)."
                    }
                )
            }

            val contentType = conn.contentType?.lowercase().orEmpty()
            val isSse = streaming && (contentType.contains("event-stream") || contentType.contains("ndjson") || contentType.contains("stream"))

            val output = if (streaming) {
                readStreamingOrFallback(conn, config.provider, isSse, onStatus, onPartial)
            } else {
                val raw = conn.inputStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                parseSingleResponse(config.provider, raw)
            }?.trim()

            return if (output.isNullOrEmpty()) AiCallResult.Error("Model returned an empty response.")
            else AiCallResult.Success(output, "${config.provider.name} · ${config.model}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            return AiCallResult.Error(e.localizedMessage ?: "Network error.")
        } catch (_: Exception) {
            return AiCallResult.Error("Malformed response from provider.")
        } finally {
            conn?.disconnect()
        }
    }

    private suspend fun readStreamingOrFallback(
        conn: HttpURLConnection,
        provider: AiProviderType,
        expectSse: Boolean,
        onStatus: (String) -> Unit,
        onPartial: (String) -> Unit
    ): String? {
        val reader = conn.inputStream?.bufferedReader(Charsets.UTF_8) ?: return null
        val acc = StringBuilder()
        val nonSseBuffer = StringBuilder()
        var startedGenerating = false
        var sawStreamFrame = expectSse

        reader.use { br ->
            while (currentCoroutineContext().isActive) {
                val line = br.readLine() ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith(":")) continue

                if (trimmed.startsWith("data:")) {
                    sawStreamFrame = true
                    val data = trimmed.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val chunk = extractDeltaChunk(provider, data)
                    if (!chunk.isNullOrEmpty()) {
                        if (!startedGenerating) {
                            startedGenerating = true
                            onStatus("Generating…")
                        }
                        acc.append(chunk)
                        onPartial(acc.toString())
                    }
                } else if (!sawStreamFrame) {
                    nonSseBuffer.append(line).append('\n')
                    // Handle raw NDJSON streaming (e.g. some Ollama/OpenAI proxies)
                    if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                        val ndChunk = extractDeltaChunk(provider, trimmed)
                        if (!ndChunk.isNullOrEmpty()) {
                            sawStreamFrame = true
                            if (!startedGenerating) {
                                startedGenerating = true
                                onStatus("Generating…")
                            }
                            acc.append(ndChunk)
                            onPartial(acc.toString())
                        }
                    }
                }
            }
        }

        if (acc.isNotEmpty()) return acc.toString()
        val rawBody = nonSseBuffer.toString().trim()
        return if (rawBody.isNotEmpty()) parseSingleResponse(provider, rawBody) else null
    }

    private fun extractDeltaChunk(provider: AiProviderType, jsonPayload: String): String? = runCatching {
        when (provider) {
            AiProviderType.GEMINI -> {
                val resp = json.decodeFromString<GeminiResponse>(jsonPayload)
                resp.candidates.firstOrNull()?.content?.parts?.joinToString("") { it.text }
            }
            AiProviderType.GROQ, AiProviderType.CUSTOM_OPENAI -> {
                val resp = json.decodeFromString<OpenAiResponse>(jsonPayload)
                val choice = resp.choices.firstOrNull()
                choice?.delta?.content ?: choice?.message?.content
            }
        }
    }.getOrNull()

    private fun extractErrorMessage(raw: String): String? = runCatching {
        if (raw.isBlank()) return null
        val trimmed = raw.trim()
        val msg = if (trimmed.startsWith("{")) {
            val obj = org.json.JSONObject(trimmed)
            obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
        } else null
        msg?.replace(Regex("\\s+"), " ")?.trim()?.take(180)
    }.getOrNull()

    private fun parseSingleResponse(provider: AiProviderType, raw: String): String? = when (provider) {
        AiProviderType.GEMINI -> json.decodeFromString<GeminiResponse>(raw).candidates.firstOrNull()?.content?.parts?.firstOrNull()?.text
        AiProviderType.GROQ, AiProviderType.CUSTOM_OPENAI -> json.decodeFromString<OpenAiResponse>(raw).choices.firstOrNull()?.message?.content
    }
}
