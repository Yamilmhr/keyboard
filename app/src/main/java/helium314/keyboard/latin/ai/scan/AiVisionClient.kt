// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.scan

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.network.AiCallResult
import helium314.keyboard.latin.ai.network.AiTextClient
import helium314.keyboard.latin.ai.security.AiProviderConfig
import helium314.keyboard.latin.ai.security.AiProviderType
import helium314.keyboard.latin.ai.security.ByokKeyStore
import helium314.keyboard.latin.ai.translate.LocalTranslationResult
import helium314.keyboard.latin.ai.translate.PluginLocalTranslationEngine
import helium314.keyboard.latin.ai.voice.AiVoiceClient
import helium314.keyboard.latin.ai.voice.AiVoiceResult
import helium314.keyboard.latin.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

enum class ScanAction { OCR, TRANSLATE, EXPLAIN, ASK_VOICE, SHOPPING_LINKS, IDENTIFY_FOR_SEARCH }

data class GroundedLink(val title: String, val uri: String, val domain: String)

data class DetectedObjectBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val label: String = ""
)

sealed interface VisionResult {
    data class Success(
        val text: String,
        val providerLabel: String,
        val links: List<GroundedLink> = emptyList(),
        val searchQueries: List<String> = emptyList()
    ) : VisionResult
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
            AiProviderType.GEMINI -> {
                val useGrounding = action == ScanAction.SHOPPING_LINKS
                val res = callGeminiVision(config, sysPrompt, userPrompt, b64, audioWavBase64 = null, enableGoogleSearch = useGrounding)
                val finalRes = if (useGrounding && res is VisionResult.Error && res.message.contains("400")) {
                    callGeminiVision(config, sysPrompt, userPrompt, b64, audioWavBase64 = null, enableGoogleSearch = false)
                } else {
                    res
                }
                if (action == ScanAction.SHOPPING_LINKS && finalRes is VisionResult.Success) {
                    extractShoppingQuery(finalRes)
                } else {
                    finalRes
                }
            }
            AiProviderType.CUSTOM_OPENAI, AiProviderType.GROQ -> {
                val res = callOpenAiVision(config, sysPrompt, userPrompt, b64)
                if (action == ScanAction.SHOPPING_LINKS && res is VisionResult.Success) {
                    extractShoppingQuery(res)
                } else {
                    res
                }
            }
        }
    }

    suspend fun analyzeVoiceQuestion(
        context: Context,
        croppedBitmap: Bitmap,
        wavBytes: ByteArray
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
        val imgB64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

        if (config.provider == AiProviderType.GEMINI) {
            val wavB64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
            val sys = "You are a precise multimodal screen-reading AI assistant. Listen to the user's spoken audio question and inspect the attached cropped screen image. Preserve Persian/Farsi ZWNJ half-spaces cleanly."
            val usr = "Listen carefully to the user's spoken question in the attached audio and answer it directly and helpfully based on the cropped screen image. IMPORTANT: Answer in the SAME language the user spoke (write natural RTL Persian/Farsi if they spoke Persian)."
            return@withContext callGeminiVision(config, sys, usr, imgB64, audioWavBase64 = wavB64, enableGoogleSearch = false)
        }

        val voiceClient = AiVoiceClient()
        if (!voiceClient.isConfigured(keyStore)) {
            return@withContext VisionResult.Error("Voice questions require Gemini API key (configured for Vision) or Groq Whisper key in Settings → AI & Translation.")
        }
        when (val transcript = voiceClient.transcribe(keyStore, wavBytes, languageHint = "auto")) {
            is AiVoiceResult.Error -> VisionResult.Error(transcript.message)
            is AiVoiceResult.Success -> {
                val (sysPrompt, userPrompt) = buildPrompts(ScanAction.EXPLAIN, "فارسی", transcript.text)
                callOpenAiVision(config, sysPrompt, userPrompt, imgB64)
            }
        }
    }

    suspend fun translateExtractedText(
        context: Context,
        text: String,
        targetLanguage: String
    ): VisionResult = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext VisionResult.Error("No text to translate.")
        val targetTag = when (targetLanguage) {
            "فارسی" -> "fa"
            "English" -> "en"
            "العربية" -> "ar"
            "Deutsch" -> "de"
            else -> "fa"
        }
        when (val local = PluginLocalTranslationEngine(context).translate(clean, "auto", targetTag)) {
            is LocalTranslationResult.Success -> return@withContext VisionResult.Success(local.text, local.engineName)
            else -> Unit
        }
        val keyStore = ByokKeyStore(context)
        val config = keyStore.getConfig()
        val isIncognito = Settings.getValues()?.mIncognitoModeEnabled == true
        val isLocal = config.baseUrl.contains("127.0.0.1") || config.baseUrl.contains("localhost")
        if (isIncognito && !isLocal) {
            return@withContext VisionResult.Error("Cloud AI requests are paused while keyboard Incognito mode is active.")
        }
        val sys = "You are a precise translator. Preserve line breaks and formatting. Output ONLY the translated plain text."
        val usr = "Translate the following text naturally and accurately into $targetLanguage:\n\n$clean"
        when (val res = AiTextClient().generate(config, sys, usr)) {
            is AiCallResult.Success -> VisionResult.Success(res.text, res.providerLabel)
            is AiCallResult.Error -> VisionResult.Error(res.message)
        }
    }

    suspend fun detectObjects(context: Context, fullBitmap: Bitmap): List<DetectedObjectBox> = withContext(Dispatchers.IO) {
        val keyStore = ByokKeyStore(context)
        val config = resolveVisionConfig(keyStore) ?: return@withContext emptyList()
        val isIncognito = Settings.getValues()?.mIncognitoModeEnabled == true
        val isLocal = config.baseUrl.contains("127.0.0.1") || config.baseUrl.contains("localhost")
        if (isIncognito && !isLocal) return@withContext emptyList()

        val scaled = scaleBitmapIfNeeded(fullBitmap, maxDimension = 1080)
        val jpegBytes = ByteArrayOutputStream().use { baos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            baos.toByteArray()
        }
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val sys = "You are a computer vision object localization assistant. Return ONLY valid JSON with no markdown code fences or prose."
        val usr = "Detect the 1 to 4 most prominent foreground products, objects, or distinct subjects in this image. Return a JSON array where each element has \"box_2d\":[ymin,xmin,ymax,xmax] as integers normalized 0..1000 and \"label\":\"short name\". Exclude tiny UI icons and full-screen backgrounds. Output ONLY the JSON array."
        val res = when (config.provider) {
            AiProviderType.GEMINI -> callGeminiVision(config, sys, usr, b64, audioWavBase64 = null, enableGoogleSearch = false)
            AiProviderType.CUSTOM_OPENAI, AiProviderType.GROQ -> callOpenAiVision(config, sys, usr, b64)
        }
        if (res !is VisionResult.Success) return@withContext emptyList()
        parseDetectedObjectsJson(res.text)
    }

    private fun parseDetectedObjectsJson(raw: String): List<DetectedObjectBox> = runCatching {
        val start = raw.indexOf('[')
        val end = raw.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        val arr = JSONArray(raw.substring(start, end + 1))
        val list = mutableListOf<DetectedObjectBox>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val box = obj.optJSONArray("box_2d") ?: continue
            if (box.length() < 4) continue
            val ymin = (box.optDouble(0, -1.0) / 1000.0).toFloat()
            val xmin = (box.optDouble(1, -1.0) / 1000.0).toFloat()
            val ymax = (box.optDouble(2, -1.0) / 1000.0).toFloat()
            val xmax = (box.optDouble(3, -1.0) / 1000.0).toFloat()
            val l = xmin.coerceIn(0.02f, 0.91f)
            val t = ymin.coerceIn(0.02f, 0.91f)
            val r = xmax.coerceIn((l + 0.05f).coerceAtMost(0.98f), 0.98f)
            val b = ymax.coerceIn((t + 0.05f).coerceAtMost(0.98f), 0.98f)
            val w = r - l
            val h = b - t
            if (w >= 0.06f && h >= 0.06f && !(w > 0.93f && h > 0.93f)) {
                list.add(DetectedObjectBox(l, t, r, b, obj.optString("label", "")))
            }
        }
        list.sortedByDescending { item ->
            val cx = (item.left + item.right) / 2f
            val cy = (item.top + item.bottom) / 2f
            val dist = kotlin.math.hypot((cx - 0.5f).toDouble(), (cy - 0.45f).toDouble())
            val area = ((item.right - item.left) * (item.bottom - item.top)).toDouble()
            area.coerceAtMost(0.45) - dist * 0.65
        }
    }.getOrDefault(emptyList())

    private fun extractShoppingQuery(res: VisionResult.Success): VisionResult.Success {
        val lines = res.text.lines().toMutableList()
        var extractedQuery: String? = null
        val idx = lines.indexOfLast { it.trim().startsWith("SEARCH_QUERY:", ignoreCase = true) }
        if (idx >= 0) {
            extractedQuery = lines[idx].substringAfter(":").trim()
            lines.removeAt(idx)
        }
        val cleanedText = lines.joinToString("\n").trim()
        val queries = buildList {
            if (!extractedQuery.isNullOrBlank()) add(extractedQuery)
            addAll(res.searchQueries)
        }.distinct()
        return res.copy(
            text = cleanedText.ifEmpty { res.text },
            searchQueries = queries
        )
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
                "Extract all visible text from this cropped screen image accurately (supporting Persian/Farsi RTL, Arabic, and English mixed text). Preserve exact numbers, prices, hashtags, handles, and line breaks. Output ONLY the extracted text without markdown code blocks or commentary."
            ScanAction.TRANSLATE ->
                "Read all visible text inside this cropped screen image and translate it naturally and accurately into $targetLanguage. Output ONLY the translated text in plain text without commentary or quotes."
            ScanAction.EXPLAIN, ScanAction.ASK_VOICE -> {
                val q = customQuestion?.trim().orEmpty()
                if (q.isNotEmpty()) {
                    "Answer the user's question directly and clearly based on this cropped screen image. IMPORTANT: Respond in the SAME language as the user's question (write natural RTL Persian/Farsi if the question is in Persian or Arabic). Question: $q"
                } else {
                    "Analyze this cropped screen area (text, UI, photo, product, chart, or message) and explain clearly what it shows or means. Answer in natural Persian if the image contains Persian or Arabic text, or give a concise helpful explanation."
                }
            }
            ScanAction.SHOPPING_LINKS ->
                "Inspect the product in this cropped image closely (visible brand/logo/printed text, exact item type, material like ceramic/glass/steel/plastic, primary & secondary color/finish, pattern or artwork, and shape). Search online for matching products (prioritizing Iranian marketplaces like Torob / Digikala when relevant, plus global stores) and price range. Write a clean summary in Persian (فارسی) describing those exact visual details and shopping options. At the very end on a new line output ONLY: SEARCH_QUERY: <specific 3 to 7 word search query combining type, brand or text, color, material, and distinctive design for store search>"
            ScanAction.IDENTIFY_FOR_SEARCH ->
                "Inspect this image closely and create a specific 3-to-7-word search query capturing the exact brand/text (if visible), object type, material, color, and distinctive pattern or style (for example: 'ماگ سرامیکی سفید طرح گل آبی' or exact product model). Output ONLY the search query."
        }
        return sys to usr
    }

    private fun callGeminiVision(
        config: AiProviderConfig,
        sysPrompt: String,
        userPrompt: String,
        base64Jpeg: String,
        audioWavBase64: String?,
        enableGoogleSearch: Boolean
    ): VisionResult {
        val cleanModel = config.model.trim().removePrefix("models/")
        val endpoint = "${config.baseUrl.trimEnd('/')}/models/$cleanModel:generateContent"
        val userParts = JSONArray()
        if (audioWavBase64 != null) {
            userParts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "audio/wav").put("data", audioWavBase64)))
        }
        userParts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", base64Jpeg)))
        userParts.put(JSONObject().put("text", userPrompt))

        val body = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sysPrompt))))
            put("contents", JSONArray().put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", userParts)
            ))
            if (enableGoogleSearch) {
                put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            }
            put("generationConfig", JSONObject().put("temperature", 0.2))
        }
        val label = if (enableGoogleSearch) "Gemini Search" else if (audioWavBase64 != null) "Gemini Voice" else "Gemini Vision"
        return postJsonRaw(
            endpoint = endpoint,
            payload = body.toString(),
            headers = mapOf("x-goog-api-key" to config.apiKey),
            providerLabel = label
        ) { resp ->
            val root = JSONObject(resp)
            val candidates = root.optJSONArray("candidates") ?: return@postJsonRaw null
            if (candidates.length() == 0) return@postJsonRaw null
            val cand = candidates.getJSONObject(0)
            val parts = cand.optJSONObject("content")?.optJSONArray("parts") ?: return@postJsonRaw null
            val text = buildString {
                for (i in 0 until parts.length()) {
                    append(parts.getJSONObject(i).optString("text", ""))
                }
            }.trim()
            if (text.isEmpty()) return@postJsonRaw null

            val links = mutableListOf<GroundedLink>()
            val queries = mutableListOf<String>()
            cand.optJSONObject("groundingMetadata")?.let { gm ->
                gm.optJSONArray("webSearchQueries")?.let { qArr ->
                    for (i in 0 until qArr.length()) {
                        val q = qArr.optString(i, "").trim()
                        if (q.isNotEmpty()) queries.add(q)
                    }
                }
                val seenUris = LinkedHashSet<String>()
                gm.optJSONArray("groundingChunks")?.let { chunks ->
                    for (i in 0 until chunks.length()) {
                        val web = chunks.optJSONObject(i)?.optJSONObject("web") ?: continue
                        val uri = web.optString("uri", "").trim()
                        val title = web.optString("title", "").trim()
                        val domain = web.optString("domain", "").trim()
                        if (uri.startsWith("http") && seenUris.add(uri)) {
                            links.add(
                                GroundedLink(
                                    title = title.ifEmpty { domain.ifEmpty { uri } },
                                    uri = uri,
                                    domain = domain.ifEmpty { runCatching { URL(uri).host }.getOrDefault("") }
                                )
                            )
                        }
                    }
                }
            }
            VisionResult.Success(text = text, providerLabel = label, links = links, searchQueries = queries)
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
        return postJsonRaw(
            endpoint = endpoint,
            payload = body.toString(),
            headers = headers,
            providerLabel = "Vision AI"
        ) { resp ->
            val choices = JSONObject(resp).optJSONArray("choices") ?: return@postJsonRaw null
            if (choices.length() == 0) return@postJsonRaw null
            val out = choices.getJSONObject(0).optJSONObject("message")?.optString("content", "")?.trim().orEmpty()
            if (out.isEmpty()) null else VisionResult.Success(out, "Vision AI")
        }
    }

    private fun postJsonRaw(
        endpoint: String,
        payload: String,
        headers: Map<String, String>,
        providerLabel: String,
        parseSuccess: (String) -> VisionResult.Success?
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
                parseSuccess(body) ?: VisionResult.Error("Empty response from $providerLabel.")
            }
        } catch (e: Exception) {
            VisionResult.Error(e.localizedMessage ?: "Network error during image analysis.")
        } finally {
            conn.disconnect()
        }
    }
}
