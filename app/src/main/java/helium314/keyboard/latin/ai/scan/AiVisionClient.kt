// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.security.AiProviderConfig
import helium314.keyboard.latin.ai.security.AiProviderType
import helium314.keyboard.latin.ai.security.ByokKeyStore
import helium314.keyboard.latin.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

enum class ScanAction { OCR, TRANSLATE, EXPLAIN, IDENTIFY_FOR_SEARCH }

sealed interface VisionResult {
    data class Success(val text: String, val providerLabel: String) : VisionResult
    data class Error(val message: String) : VisionResult
}

class AiVisionClient {
    suspend fun analyze(
        context: Context,
        croppedBitmap: Bitmap,
        action: ScanAction,
        targetLanguage: String = "فارسی",
        customQuestion: String? = null
    ): VisionResult = withContext(Dispatchers.IO) {
        val keyStore = ByokKeyStore(context)
        val config = resolveVisionConfig(keyStore)
            ?: return@withContext VisionResult.Error(context.getString(R.string.ai_scan_no_vision_key))

        val isIncognito = Settings.getValues()?.mIncognitoModeEnabled == true
        val isLocal = config.baseUrl.contains("127.0.0.1") || config.baseUrl.contains("localhost")
        if (isIncognito && !isLocal) {
            return@withContext VisionResult.Error("Cloud AI requests are paused while keyboard Incognito mode is active.")
        }

        val scaled = scaleBitmapIfNeeded(croppedBitmap, maxDimension = 1600)
        val jpegBytes = ByteArrayOutputStream().use { baos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, baos)
            baos.toByteArray()
        }
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

        val (sysPrompt, userPrompt) = buildPrompts(action, targetLanguage, customQuestion)
        when (config.provider) {
            AiProviderType.GEMINI -> callGeminiVision(config, sysPrompt, userPrompt, b64)
            AiProviderType.CUSTOM_OPENAI, AiProviderType.GROQ -> callOpenAiVision(config, sysPrompt, userPrompt, b64)
        }
    }

    private fun resolveVisionConfig(keyStore: ByokKeyStore): AiProviderConfig? {
        val active = keyStore.getConfig()
        if (active.provider == AiProviderType.GEMINI && active.apiKey.isNotBlank()) return active
        val gemini = keyStore.getConfig(AiProviderType.GEMINI)
        if (gemini.apiKey.isNotBlank()) return gemini
        if (active.provider == AiProviderType.CUSTOM_OPENAI &&
            (active.apiKey.isNotBlank() || active.baseUrl.contains("127.0.0.1") || active.baseUrl.contains("localhost"))
        ) {
            return active
        }
        return null
    }

    private fun scaleBitmapIfNeeded(src: Bitmap, maxDimension: Int): Bitmap {
        val maxSide = maxOf(src.width, src.height)
        if (maxSide <= maxDimension || maxSide <= 0) return src
        val ratio = maxDimension.toFloat() / maxSide.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(16)
        val h = (src.height * ratio).toInt().coerceAtLeast(16)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun buildPrompts(action: ScanAction, targetLanguage: String, customQuestion: String?): Pair<String, String> {
        val sys = "You are a precise multimodal screen-reading AI assistant. Never invent text not visible in the image. Preserve Persian/Farsi ZWNJ half-spaces and punctuation accurately."
        val usr = when (action) {
            ScanAction.OCR ->
                "Extract all visible text from this cropped screen image accurately (supporting Persian/Farsi RTL, Arabic, and English). Preserve line breaks and clean formatting. Output ONLY the extracted text without markdown code blocks or commentary."
            ScanAction.TRANSLATE ->
                "Read all visible text inside this cropped screen image and translate it naturally and accurately into $targetLanguage. Output ONLY the translated text in plain text without commentary or quotes."
            ScanAction.EXPLAIN -> {
                val q = customQuestion?.trim().orEmpty()
                if (q.isNotEmpty()) {
                    "Answer the user's question directly and clearly based on this cropped screen image. Question: $q"
                } else {
                    "Analyze this cropped screen area (text, UI, photo, product, chart, or message) and explain clearly what it shows or means. Answer in Persian if the image contains Persian or Arabic text, or give a concise helpful explanation."
                }
            }
            ScanAction.IDENTIFY_FOR_SEARCH ->
                "Identify the primary object, product name, brand, person, landmark, or core phrase shown in this image as a concise 2-to-7-word web search query. Output ONLY the search query."
        }
        return sys to usr
    }

    private fun callGeminiVision(config: AiProviderConfig, sysPrompt: String, userPrompt: String, base64Jpeg: String): VisionResult {
        val cleanModel = config.model.trim().removePrefix("models/")
        val endpoint = "${config.baseUrl.trimEnd('/')}/models/$cleanModel:generateContent"
        val body = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sysPrompt))))
            put("contents", JSONArray().put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray()
                        .put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", base64Jpeg)))
                        .put(JSONObject().put("text", userPrompt))
                    )
            ))
            put("generationConfig", JSONObject().put("temperature", 0.2))
        }
        return postJson(
            endpoint = endpoint,
            payload = body.toString(),
            headers = mapOf("x-goog-api-key" to config.apiKey),
            providerLabel = "Gemini Vision"
        ) { resp ->
            val root = JSONObject(resp)
            val candidates = root.optJSONArray("candidates") ?: return@postJson null
            if (candidates.length() == 0) return@postJson null
            val parts = candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: return@postJson null
            buildString {
                for (i in 0 until parts.length()) {
                    append(parts.getJSONObject(i).optString("text", ""))
                }
            }.trim().ifEmpty { null }
        }
    }

    private fun callOpenAiVision(config: AiProviderConfig, sysPrompt: String, userPrompt: String, base64Jpeg: String): VisionResult {
        val endpoint = "${config.baseUrl.trimEnd('/')}/chat/completions"
        val userContent = JSONArray()
            .put(JSONObject().put("type", "text").put("text", userPrompt))
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$base64Jpeg")))
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", sysPrompt))
            .put(JSONObject().put("role", "user").put("content", userContent))
        val body = JSONObject().apply {
            put("model", config.model)
            put("messages", messages)
            put("temperature", 0.2)
        }
        val headers = buildMap {
            if (config.apiKey.isNotBlank()) put("Authorization", "Bearer ${config.apiKey}")
        }
        return postJson(
            endpoint = endpoint,
            payload = body.toString(),
            headers = headers,
            providerLabel = "Vision AI"
        ) { resp ->
            val choices = JSONObject(resp).optJSONArray("choices") ?: return@postJson null
            if (choices.length() == 0) return@postJson null
            choices.getJSONObject(0).optJSONObject("message")?.optString("content", "")?.trim()?.ifEmpty { null }
        }
    }

    private fun postJson(
        endpoint: String,
        payload: String,
        headers: Map<String, String>,
        providerLabel: String,
        extractText: (String) -> String?
    ): VisionResult {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: "HTTP $code: ${body.take(180)}"
                VisionResult.Error(msg)
            } else {
                val out = extractText(body)
                if (out != null) VisionResult.Success(out, providerLabel)
                else VisionResult.Error("Empty response from AI vision provider.")
            }
        } catch (e: Exception) {
            VisionResult.Error(e.localizedMessage ?: "Network error during image analysis.")
        } finally {
            conn.disconnect()
        }
    }
}
