// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.translate

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed interface LocalTranslationResult {
    data class Success(val text: String, val engineName: String) : LocalTranslationResult
    data class Unavailable(val reason: String) : LocalTranslationResult
    data class Failed(val reason: String) : LocalTranslationResult
}

interface LocalTranslationEngine {
    suspend fun translate(text: String, sourceLang: String, targetLang: String): LocalTranslationResult
}

class PluginLocalTranslationEngine(
    private val context: Context,
    private val pluginPackage: String = "org.heliboard.plugin.translator",
    private val pluginService: String = "org.heliboard.plugin.translator.LocalTranslateService"
) : LocalTranslationEngine {
    override suspend fun translate(text: String, sourceLang: String, targetLang: String): LocalTranslationResult {
        val serviceIntent = Intent().setComponent(ComponentName(pluginPackage, pluginService))
        if (context.packageManager.resolveService(serviceIntent, 0) == null) {
            return LocalTranslationResult.Unavailable("Offline translator plugin is not installed.")
        }
        return withTimeoutOrNull(8_000L) {
            suspendCancellableCoroutine { cont ->
                var isBound = false
                val conn = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                        val replyToMessenger = Messenger(Handler(context.mainLooper) { msg ->
                            val out = msg.data.getString("translated_text")
                            val err = msg.data.getString("error")
                            if (isBound) { runCatching { context.unbindService(this) }; isBound = false }
                            if (cont.isActive) {
                                cont.resume(
                                    if (!out.isNullOrEmpty()) LocalTranslationResult.Success(out, "Offline Plugin")
                                    else LocalTranslationResult.Failed(err ?: "Offline translation failed.")
                                )
                            }
                            true
                        })
                        val msg = Message.obtain(null, 1).apply {
                            replyTo = replyToMessenger
                            data = Bundle().apply {
                                putString("text", text); putString("source_lang", sourceLang); putString("target_lang", targetLang)
                            }
                        }
                        runCatching { Messenger(service).send(msg) }.onFailure {
                            if (cont.isActive) cont.resume(LocalTranslationResult.Failed("Plugin IPC error."))
                        }
                    }
                    override fun onServiceDisconnected(name: ComponentName?) {
                        if (cont.isActive) cont.resume(LocalTranslationResult.Failed("Plugin disconnected."))
                    }
                }
                isBound = context.bindService(serviceIntent, conn, Context.BIND_AUTO_CREATE)
                if (!isBound && cont.isActive) cont.resume(LocalTranslationResult.Unavailable("Unable to bind offline translator plugin."))
                cont.invokeOnCancellation { if (isBound) runCatching { context.unbindService(conn) } }
            }
        } ?: LocalTranslationResult.Failed("Offline translation timed out.")
    }
}
