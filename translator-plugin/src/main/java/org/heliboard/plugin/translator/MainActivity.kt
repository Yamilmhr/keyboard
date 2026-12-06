package org.heliboard.plugin.translator

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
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
    private data class LangPack(val title: String, val subtitle: String, val code: String)

    private val packs = listOf(
        LangPack("Persian · فارسی", "fa", TranslateLanguage.PERSIAN),
        LangPack("English", "en", TranslateLanguage.ENGLISH),
        LangPack("German · Deutsch", "de", TranslateLanguage.GERMAN),
        LangPack("Arabic · العربية", "ar", TranslateLanguage.ARABIC)
    )

    private val badgeViews = mutableMapOf<String, TextView>()
    private val actionButtons = mutableMapOf<String, Button>()
    private lateinit var bannerView: TextView
    private lateinit var testResultView: TextView

    private val bgColor = 0xFF0E1018.toInt()
    private val cardColor = 0xFF181C2B.toInt()
    private val strokeColor = 0xFF2D334D.toInt()
    private val accentColor = 0xFF7B61FF.toInt()
    private val readyBg = 0xFF193C2B.toInt()
    private val readyFg = 0xFF6FE3A1.toInt()
    private val pendingBg = 0xFF252A3D.toInt()
    private val pendingFg = 0xFFB0B7D1.toInt()

    private fun dp(v: Float) = (resources.displayMetrics.density * v).toInt()
    private fun cardBg(fill: Int = cardColor, stroke: Int = strokeColor, radiusDp: Float = 18f) =
        GradientDrawable().apply {
            cornerRadius = resources.displayMetrics.density * radiusDp
            setColor(fill)
            setStroke(dp(1f).coerceAtLeast(1), stroke)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = bgColor
            window.navigationBarColor = bgColor
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
            setPadding(dp(16f), dp(20f), dp(16f), dp(24f))
        }

        // Hero Header Card
        val heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(0xFF1E1B3A.toInt(), 0xFF4C3F99.toInt(), 20f)
            setPadding(dp(18f), dp(18f), dp(18f), dp(18f))
        }
        heroCard.addView(TextView(this).apply {
            text = "MHRBoard Offline Translator"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        heroCard.addView(TextView(this).apply {
            text = "Private on-device translation packs powered by ML Kit"
            textSize = 13f
            setTextColor(0xFFC4BFEF.toInt())
            setPadding(0, dp(4f), 0, dp(14f))
        })
        bannerView = TextView(this).apply {
            text = "Checking installed language packs…"
            textSize = 12f
            setTextColor(0xFFD6D8EC.toInt())
            setPadding(0, 0, 0, dp(12f))
        }
        heroCard.addView(bannerView)
        heroCard.addView(Button(this).apply {
            text = "Download Persian + English Pack (~60 MB)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            background = cardBg(accentColor, accentColor, 14f)
            setOnClickListener {
                downloadModels(listOf(TranslateLanguage.PERSIAN, TranslateLanguage.ENGLISH))
            }
        })
        root.addView(heroCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(16f) })

        // Language Pack Cards
        packs.forEach { pack ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = cardBg()
                setPadding(dp(16f), dp(14f), dp(14f), dp(14f))
            }
            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            infoCol.addView(TextView(this).apply {
                text = pack.title
                textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            val badge = TextView(this).apply {
                text = "Checking…"
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(pendingFg)
                background = cardBg(pendingBg, Color.TRANSPARENT, 999f)
                setPadding(dp(9f), dp(3f), dp(9f), dp(3f))
            }
            badgeViews[pack.code] = badge
            infoCol.addView(badge, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6f) })

            card.addView(infoCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val btn = Button(this).apply {
                text = "Download"
                isAllCaps = false
                textSize = 12f
                minWidth = 0
                minHeight = 0
                setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
                setTextColor(Color.WHITE)
                background = cardBg(accentColor, accentColor, 12f)
            }
            actionButtons[pack.code] = btn
            card.addView(btn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(10f) })

            root.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10f) })
        }

        // Offline Test Card
        val testCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
        }
        testCard.addView(TextView(this).apply {
            text = "Instant Offline Test (FA → EN)"
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(10f))
        })
        val testInput = EditText(this).apply {
            hint = "متن فارسی برای تست آفلاین بنویسید…"
            setHintTextColor(0xFF7D84A3.toInt())
            setText("سلام، فردا ساعت ده جلسه داریم.")
            setTextColor(Color.WHITE)
            textSize = 14f
            background = cardBg(0xFF111420.toInt(), strokeColor, 12f)
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        }
        testCard.addView(testInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10f) })

        testCard.addView(Button(this).apply {
            text = "Test Offline Translation"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            background = cardBg(accentColor, accentColor, 12f)
            setOnClickListener { runOfflineTest(testInput.text.toString()) }
        })

        testResultView = TextView(this).apply {
            textSize = 13.5f
            setTextColor(0xFFD6D8EC.toInt())
            setPadding(0, dp(12f), 0, 0)
        }
        testCard.addView(testResultView)

        root.addView(testCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6f) })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(bgColor)
            addView(root)
        })
        refreshStatus()
    }

    private fun downloadModels(langs: List<String>) {
        bannerView.text = "Downloading offline models…"
        val mgr = RemoteModelManager.getInstance()
        val cond = DownloadConditions.Builder().build()
        var rem = langs.size
        langs.forEach { lang ->
            mgr.download(TranslateRemoteModel.Builder(lang).build(), cond)
                .addOnSuccessListener { if (--rem == 0) refreshStatus() }
                .addOnFailureListener { bannerView.text = "Download failed ($lang): ${it.localizedMessage}" }
        }
    }

    private fun deleteModel(lang: String) {
        bannerView.text = "Removing $lang model…"
        RemoteModelManager.getInstance()
            .deleteDownloadedModel(TranslateRemoteModel.Builder(lang).build())
            .addOnCompleteListener { refreshStatus() }
    }

    private fun runOfflineTest(text: String) {
        val mgr = RemoteModelManager.getInstance()
        mgr.isModelDownloaded(TranslateRemoteModel.Builder(TranslateLanguage.PERSIAN).build()).addOnSuccessListener { fa ->
            mgr.isModelDownloaded(TranslateRemoteModel.Builder(TranslateLanguage.ENGLISH).build()).addOnSuccessListener { en ->
                if (!fa || !en) {
                    testResultView.text = "Please download Persian + English models first."
                    return@addOnSuccessListener
                }
                val client = Translation.getClient(
                    TranslatorOptions.Builder()
                        .setSourceLanguage(TranslateLanguage.PERSIAN)
                        .setTargetLanguage(TranslateLanguage.ENGLISH)
                        .build()
                )
                client.translate(text)
                    .addOnSuccessListener { client.close(); testResultView.text = "Result: $it" }
                    .addOnFailureListener { client.close(); testResultView.text = "Error: ${it.localizedMessage}" }
            }
        }
    }

    private fun refreshStatus() {
        val mgr = RemoteModelManager.getInstance()
        var doneCount = 0
        var readyTotal = 0
        packs.forEach { pack ->
            mgr.isModelDownloaded(TranslateRemoteModel.Builder(pack.code).build()).addOnSuccessListener { ok ->
                doneCount++
                if (ok) readyTotal++
                badgeViews[pack.code]?.apply {
                    text = if (ok) "Ready ✓" else "Not downloaded"
                    setTextColor(if (ok) readyFg else pendingFg)
                    background = cardBg(if (ok) readyBg else pendingBg, Color.TRANSPARENT, 999f)
                }
                actionButtons[pack.code]?.apply {
                    if (ok) {
                        text = "Delete"
                        setTextColor(0xFFFF8A80.toInt())
                        background = cardBg(0xFF281920.toInt(), 0xFF6E2F3A.toInt(), 12f)
                        setOnClickListener { deleteModel(pack.code) }
                    } else {
                        text = "Download"
                        setTextColor(Color.WHITE)
                        background = cardBg(accentColor, accentColor, 12f)
                        setOnClickListener { downloadModels(listOf(pack.code)) }
                    }
                }
                if (doneCount == packs.size) {
                    bannerView.text = "$readyTotal of ${packs.size} offline language packs ready on device."
                }
            }
        }
    }
}
