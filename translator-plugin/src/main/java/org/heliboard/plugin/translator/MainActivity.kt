package org.heliboard.plugin.translator

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions

class MainActivity : AppCompatActivity() {
    private lateinit var statusView: TextView
    private lateinit var testResultView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        statusView = TextView(this).apply { textSize = 15f; setPadding(0, 0, 0, 20) }
        val btnFaEn = Button(this).apply { text = "Download Persian + English (~60 MB)"; setOnClickListener { downloadModels(listOf(TranslateLanguage.PERSIAN, TranslateLanguage.ENGLISH)) } }
        val btnDeAr = Button(this).apply { text = "Download German + Arabic"; setOnClickListener { downloadModels(listOf(TranslateLanguage.GERMAN, TranslateLanguage.ARABIC)) } }
        val btnDel = Button(this).apply { text = "Delete German + Arabic Models"; setOnClickListener { deleteModels(listOf(TranslateLanguage.GERMAN, TranslateLanguage.ARABIC)) } }
        val testInput = EditText(this).apply { hint = "متن فارسی برای تست آفلاین بنویسید..."; setText("سلام، فردا ساعت ده جلسه داریم.") }
        testResultView = TextView(this).apply { textSize = 14f; setPadding(0, 12, 0, 0) }
        val btnTest = Button(this).apply { text = "Test Offline (FA -> EN)"; setOnClickListener { runOfflineTest(testInput.text.toString()) } }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (resources.displayMetrics.density * 20).toInt(); setPadding(pad, pad, pad, pad)
            listOf(statusView, btnFaEn, btnDeAr, btnDel, testInput, btnTest, testResultView).forEach(::addView)
        }
        setContentView(ScrollView(this).apply { addView(container) })
        refreshStatus()
    }

    private fun downloadModels(langs: List<String>) {
        statusView.text = "Downloading offline models…"
        val mgr = RemoteModelManager.getInstance(); val cond = DownloadConditions.Builder().build()
        var rem = langs.size
        langs.forEach { lang ->
            mgr.download(TranslateRemoteModel.Builder(lang).build(), cond)
                .addOnSuccessListener { if (--rem == 0) refreshStatus() }
                .addOnFailureListener { statusView.text = "Download failed ($lang): ${it.localizedMessage}" }
        }
    }

    private fun deleteModels(langs: List<String>) {
        val mgr = RemoteModelManager.getInstance(); var rem = langs.size
        langs.forEach { mgr.deleteDownloadedModel(TranslateRemoteModel.Builder(it).build()).addOnCompleteListener { if (--rem == 0) refreshStatus() } }
    }

    private fun runOfflineTest(text: String) {
        val mgr = RemoteModelManager.getInstance()
        mgr.isModelDownloaded(TranslateRemoteModel.Builder(TranslateLanguage.PERSIAN).build()).addOnSuccessListener { fa ->
            mgr.isModelDownloaded(TranslateRemoteModel.Builder(TranslateLanguage.ENGLISH).build()).addOnSuccessListener { en ->
                if (!fa || !en) { testResultView.text = "Please download Persian + English models first."; return@addOnSuccessListener }
                val client = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.PERSIAN).setTargetLanguage(TranslateLanguage.ENGLISH).build())
                client.translate(text)
                    .addOnSuccessListener { client.close(); testResultView.text = "Result: $it" }
                    .addOnFailureListener { client.close(); testResultView.text = "Error: ${it.localizedMessage}" }
            }
        }
    }

    private fun refreshStatus() {
        val mgr = RemoteModelManager.getInstance()
        val pairs = listOf("Persian (fa)" to TranslateLanguage.PERSIAN, "English (en)" to TranslateLanguage.ENGLISH, "German (de)" to TranslateLanguage.GERMAN, "Arabic (ar)" to TranslateLanguage.ARABIC)
        val lines = mutableListOf<String>()
        pairs.forEach { (label, code) ->
            mgr.isModelDownloaded(TranslateRemoteModel.Builder(code).build()).addOnSuccessListener { ok ->
                lines.add("$label: ${if (ok) "Ready (Offline)" else "Not downloaded"}")
                if (lines.size == pairs.size) statusView.text = lines.joinToString("\n")
            }
        }
    }
}
