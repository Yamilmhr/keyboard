// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.voice

import helium314.keyboard.latin.ai.security.AiProviderType
import helium314.keyboard.latin.ai.security.ByokKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed class AiVoiceResult {
    data class Success(val text: String, val providerLabel: String) : AiVoiceResult()
    data class Error(val message: String) : AiVoiceResult()
}

class AiVoiceClient {
    fun isConfigured(keyStore: ByokKeyStore): Boolean {
        val groqConfig = keyStore.getConfig(AiProviderType.GROQ)
        if (groqConfig.apiKey.isNotBlank()) return true
        val active = keyStore.getActiveProvider()
        val customConfig = keyStore.getConfig(AiProviderType.CUSTOM_OPENAI)
        return active == AiProviderType.CUSTOM_OPENAI &&
            (customConfig.apiKey.isNotBlank() || customConfig.baseUrl.contains("127.0.0.1") || customConfig.baseUrl.contains("localhost"))
    }

    suspend fun transcribe(
        keyStore: ByokKeyStore,
        wavBytes: ByteArray,
        languageHint: String? = null
    ): AiVoiceResult = withContext(Dispatchers.IO) {
        val groqConfig = keyStore.getConfig(AiProviderType.GROQ)
        val customConfig = keyStore.getConfig(AiProviderType.CUSTOM_OPENAI)
        val activeProvider = keyStore.getActiveProvider()

        val (endpoint, apiKey, model, label) = if (groqConfig.apiKey.isNotBlank()) {
            val url = "${groqConfig.baseUrl.trimEnd('/')}/audio/transcriptions"
            Tuple4(url, groqConfig.apiKey, "whisper-large-v3-turbo", "Groq Whisper")
        } else if (activeProvider == AiProviderType.CUSTOM_OPENAI &&
            (customConfig.apiKey.isNotBlank() || customConfig.baseUrl.contains("127.0.0.1") || customConfig.baseUrl.contains("localhost"))
        ) {
            val url = "${customConfig.baseUrl.trimEnd('/')}/audio/transcriptions"
            Tuple4(url, customConfig.apiKey, "whisper-1", "Local / Custom Whisper")
        } else {
            return@withContext AiVoiceResult.Error("Enter your Groq API key in Settings → AI & Translation to enable Whisper voice dictation.")
        }

        try {
            val boundary = "==Boundary==" + System.currentTimeMillis()
            val lineEnd = "\r\n"
            val twoHyphens = "--"

            val url = URL(endpoint)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.doInput = true
            conn.doOutput = true
            conn.useCaches = false
            conn.setRequestProperty("Connection", "Keep-Alive")
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            if (apiKey.isNotBlank()) {
                conn.setRequestProperty("Authorization", "Bearer $apiKey")
            }

            val dos = DataOutputStream(conn.outputStream)

            // model
            dos.writeBytes("$twoHyphens$boundary$lineEnd")
            dos.writeBytes("Content-Disposition: form-data; name=\"model\"$lineEnd$lineEnd")
            dos.writeBytes("$model$lineEnd")

            // response_format
            dos.writeBytes("$twoHyphens$boundary$lineEnd")
            dos.writeBytes("Content-Disposition: form-data; name=\"response_format\"$lineEnd$lineEnd")
            dos.writeBytes("json$lineEnd")

            // language
            if (!languageHint.isNullOrBlank() && languageHint != "auto") {
                val cleanLang = when (languageHint.lowercase()) {
                    "fa", "pes", "per", "fas" -> "fa"
                    "en" -> "en"
                    "ar" -> "ar"
                    "de" -> "de"
                    "fr" -> "fr"
                    "es" -> "es"
                    "tr" -> "tr"
                    else -> languageHint.lowercase().take(2)
                }
                dos.writeBytes("$twoHyphens$boundary$lineEnd")
                dos.writeBytes("Content-Disposition: form-data; name=\"language\"$lineEnd$lineEnd")
                dos.writeBytes("$cleanLang$lineEnd")
            }

            // file
            dos.writeBytes("$twoHyphens$boundary$lineEnd")
            dos.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"audio.wav\"$lineEnd")
            dos.writeBytes("Content-Type: audio/wav$lineEnd$lineEnd")
            dos.write(wavBytes)
            dos.writeBytes(lineEnd)

            // end
            dos.writeBytes("$twoHyphens$boundary$twoHyphens$lineEnd")
            dos.flush()
            dos.close()

            val responseCode = conn.responseCode
            val isSuccess = responseCode in 200..299
            val stream = if (isSuccess) conn.inputStream else conn.errorStream
            val respText = stream?.bufferedReader()?.use(BufferedReader::readText).orEmpty()
            conn.disconnect()

            if (!isSuccess) {
                val errMsg = runCatching { JSONObject(respText).optJSONObject("error")?.optString("message") }.getOrNull()
                    ?: "HTTP $responseCode: $respText"
                return@withContext AiVoiceResult.Error(errMsg)
            }

            val parsedJson = JSONObject(respText)
            val transcribedText = parsedJson.optString("text", "").trim()
            if (transcribedText.isBlank()) {
                return@withContext AiVoiceResult.Error("No speech detected.")
            }
            AiVoiceResult.Success(transcribedText, label)
        } catch (e: Exception) {
            AiVoiceResult.Error(e.localizedMessage ?: "Voice transcription failed.")
        }
    }

    private data class Tuple4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
