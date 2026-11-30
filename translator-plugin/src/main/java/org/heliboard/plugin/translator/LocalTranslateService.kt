package org.heliboard.plugin.translator

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions

class LocalTranslateService : Service() {
    private val incomingMessenger = Messenger(IncomingHandler(Looper.getMainLooper()))
    override fun onBind(intent: Intent?): IBinder = incomingMessenger.binder

    private inner class IncomingHandler(looper: Looper) : Handler(looper) {
        override fun handleMessage(msg: Message) {
            val replyTo = msg.replyTo ?: return
            val text = msg.data.getString("text").orEmpty().trim()
            val rawSource = msg.data.getString("source_lang") ?: "auto"
            val rawTarget = msg.data.getString("target_lang") ?: "en"
            if (text.isEmpty()) { sendReply(replyTo, null, "Empty text."); return }
            val sourceTag = resolveSourceLang(text, rawSource)
            val targetTag = mapLang(rawTarget)
            if (sourceTag == null || targetTag == null) { sendReply(replyTo, null, "Unsupported language pair ($rawSource -> $rawTarget)."); return }
            val finalTarget = if (sourceTag == targetTag) (if (sourceTag == TranslateLanguage.PERSIAN) TranslateLanguage.ENGLISH else TranslateLanguage.PERSIAN) else targetTag

            ensureDownloaded(sourceTag, finalTarget) { ok, err ->
                if (!ok) { sendReply(replyTo, null, err ?: "Open HeliBoard Offline Translator to download models."); return@ensureDownloaded }
                val client = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(sourceTag).setTargetLanguage(finalTarget).build())
                client.translate(text)
                    .addOnSuccessListener { client.close(); sendReply(replyTo, it, null) }
                    .addOnFailureListener { client.close(); sendReply(replyTo, null, it.localizedMessage ?: "Offline translation failed.") }
            }
        }
    }

    private fun ensureDownloaded(src: String, dst: String, cb: (Boolean, String?) -> Unit) {
        val mgr = RemoteModelManager.getInstance()
        mgr.isModelDownloaded(TranslateRemoteModel.Builder(src).build()).addOnSuccessListener { hasSrc ->
            if (!hasSrc) { cb(false, "Download '$src' offline pack in Translator app."); return@addOnSuccessListener }
            mgr.isModelDownloaded(TranslateRemoteModel.Builder(dst).build()).addOnSuccessListener { hasDst ->
                if (!hasDst) cb(false, "Download '$dst' offline pack in Translator app.") else cb(true, null)
            }.addOnFailureListener { cb(false, it.localizedMessage) }
        }.addOnFailureListener { cb(false, it.localizedMessage) }
    }

    private fun resolveSourceLang(text: String, raw: String): String? {
        if (raw != "auto") return mapLang(raw)
        val hasArabic = text.any { it in '\u0600'..'\u06FF' || it in '\uFB50'..'\uFEFF' }
        return if (hasArabic) TranslateLanguage.PERSIAN else TranslateLanguage.ENGLISH
    }

    private fun mapLang(code: String): String? = when (code.lowercase()) {
        "fa" -> TranslateLanguage.PERSIAN; "en" -> TranslateLanguage.ENGLISH; "de" -> TranslateLanguage.GERMAN
        "ar" -> TranslateLanguage.ARABIC; "fr" -> TranslateLanguage.FRENCH; "es" -> TranslateLanguage.SPANISH
        "tr" -> TranslateLanguage.TURKISH; else -> TranslateLanguage.fromLanguageTag(code)
    }

    private fun sendReply(replyTo: Messenger, translated: String?, error: String?) {
        val reply = Message.obtain(null, 1).apply {
            data = Bundle().apply {
                if (translated != null) putString("translated_text", translated)
                if (error != null) putString("error", error)
            }
        }
        runCatching { replyTo.send(reply) }
    }
}
