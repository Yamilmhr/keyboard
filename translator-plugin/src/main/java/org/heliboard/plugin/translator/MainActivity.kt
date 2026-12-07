package org.heliboard.plugin.translator

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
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
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private data class LangPack(val titleEn: String, val titleFa: String, val sizeLabel: String, val code: String)

    private val packs = listOf(
        LangPack("Persian · فارسی", "فارسی · Persian", "30 MB", TranslateLanguage.PERSIAN),
        LangPack("English", "انگلیسی · English", "28 MB", TranslateLanguage.ENGLISH),
        LangPack("German · Deutsch", "آلمانی · Deutsch", "31 MB", TranslateLanguage.GERMAN),
        LangPack("Arabic · العربية", "عربی · العربية", "29 MB", TranslateLanguage.ARABIC)
    )

    private val isFa by lazy { Locale.getDefault().language == "fa" }
    private val badgeViews = mutableMapOf<String, TextView>()
    private val actionButtons = mutableMapOf<String, ImageButton>()
    private lateinit var heroTitleView: TextView
    private lateinit var bannerView: TextView
    private lateinit var testResultView: TextView
    private lateinit var testInputView: EditText
    private lateinit var directionPillView: TextView
    private var faToEn = true

    private val bgColor = 0xFF0D0F18.toInt()
    private val cardColor = 0xFF171923.toInt()
    private val innerCardColor = 0xFF1B1E2C.toInt()
    private val strokeColor = 0xFF2B2F44.toInt()
    private val accentColor = 0xFF6E75DF.toInt()
    private val readyBg = 0xFF93F0A3.toInt()
    private val readyFg = 0xFF0B2913.toInt()
    private val pendingBg = 0xFF23273A.toInt()
    private val pendingFg = 0xFFA8AFC9.toInt()
    private val deleteBg = 0xFF2C1B22.toInt()
    private val deleteStroke = 0xFF5D2A33.toInt()
    private val deleteTint = 0xFFE86B6B.toInt()

    private fun dp(v: Float) = (resources.displayMetrics.density * v).toInt()
    private fun cardBg(fill: Int = cardColor, stroke: Int = strokeColor, radiusDp: Float = 18f) =
        GradientDrawable().apply {
            cornerRadius = resources.displayMetrics.density * radiusDp
            setColor(fill)
            if (stroke != Color.TRANSPARENT) {
                setStroke(dp(1f).coerceAtLeast(1), stroke)
            }
        }

    private fun openMhrBoardHub() {
        val candidates = listOf(
            "helium314.keyboard.latin",
            "helium314.keyboard.latin.debug",
            "org.dslul.openboard.inputmethod.latin"
        )
        for (pkg in candidates) {
            val launch = packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                if (runCatching { startActivity(launch) }.isSuccess) {
                    finish()
                    return
                }
            }
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = 0xFF2D337A.toInt()
            window.navigationBarColor = bgColor
        }

        val outerRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
            layoutDirection = if (isFa) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        // Top Indigo Gradient Header Band matching Mockup 4
        val headerBand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF474FB8.toInt(), 0xFF242857.toInt(), bgColor)
            )
            setPadding(dp(16f), dp(18f), dp(16f), dp(18f))
        }

        val backPill = TextView(this).apply {
            text = if (isFa) "→ بازگشت به هاب MHRBoard" else "← Back to MHRBoard Hub"
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = cardBg(0xCC171923.toInt(), strokeColor, 999f)
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
            setOnClickListener { openMhrBoardHub() }
        }
        headerBand.addView(backPill, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14f) })

        headerBand.addView(TextView(this).apply {
            text = if (isFa) "مترجم آفلاین MHRBoard" else "MHRBoard Offline Translator"
            textSize = 23f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        outerRoot.addView(headerBand, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(8f), dp(16f), dp(24f))
        }

        // Hero Readiness Card
        val heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(cardColor, strokeColor, 20f)
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
        }
        heroTitleView = TextView(this).apply {
            text = if (isFa) "0 از 4 بسته آماده" else "0 / 4 Packs Ready"
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        heroCard.addView(heroTitleView)

        bannerView = TextView(this).apply {
            text = if (isFa) "در حال بررسی بسته‌های آفلاین روی دستگاه…" else "Checking installed offline packs…"
            textSize = 12f
            setTextColor(pendingFg)
            setPadding(0, dp(3f), 0, dp(12f))
        }
        heroCard.addView(bannerView)

        heroCard.addView(Button(this).apply {
            text = if (isFa) "دانلود فارسی + انگلیسی (~۶۰ مگابایت)" else "Download Persian + English (~60 MB)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 13.5f
            setTypeface(typeface, Typeface.BOLD)
            background = cardBg(accentColor, Color.TRANSPARENT, 999f)
            minimumHeight = dp(44f)
            setOnClickListener {
                downloadModels(listOf(TranslateLanguage.PERSIAN, TranslateLanguage.ENGLISH))
            }
        })
        body.addView(heroCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12f) })

        // 2x2 Bento Grid of Offline Language Pack Cards
        packs.chunked(2).forEach { rowPacks ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                weightSum = 2f
            }
            rowPacks.forEachIndexed { colIdx, pack ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = cardBg(cardColor, strokeColor, 18f)
                    setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
                }
                card.addView(TextView(this).apply {
                    val labelTitle = if (isFa) pack.titleFa else pack.titleEn
                    text = "$labelTitle · ${pack.sizeLabel}"
                    textSize = 14f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8f) })

                val badge = TextView(this).apply {
                    text = if (isFa) "بررسی…" else "Checking…"
                    textSize = 11.5f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(pendingFg)
                    background = cardBg(pendingBg, Color.TRANSPARENT, 999f)
                    setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
                }
                badgeViews[pack.code] = badge
                card.addView(badge, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(14f) })

                val footerRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                }
                val actionBtn = ImageButton(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    setImageResource(R.drawable.ic_pack_download)
                    setColorFilter(Color.WHITE)
                    background = cardBg(pendingBg, strokeColor, 999f)
                    setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
                    contentDescription = pack.code
                }
                actionButtons[pack.code] = actionBtn
                footerRow.addView(actionBtn, LinearLayout.LayoutParams(dp(38f), dp(38f)))
                card.addView(footerRow, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ))

                row.addView(card, LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    if (colIdx == 0) marginEnd = dp(10f)
                })
            }
            body.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10f) })
        }

        // Quick Offline Test Card with Bidirectional Swap Pill (FA ⇄ EN)
        val testCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(cardColor, strokeColor, 20f)
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
        }
        val testHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        testHeaderRow.addView(TextView(this).apply {
            text = if (isFa) "تست سریع آفلاین" else "Quick Offline Test"
            textSize = 15.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        directionPillView = TextView(this).apply {
            text = "FA ⇄ EN"
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = cardBg(pendingBg, strokeColor, 999f)
            setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
            setOnClickListener {
                faToEn = !faToEn
                text = if (faToEn) "FA ⇄ EN" else "EN ⇄ FA"
                val cur = testInputView.text.toString().trim()
                if (faToEn && (cur.isEmpty() || cur == "Hello, we have a meeting tomorrow at ten.")) {
                    testInputView.setText("سلام، فردا ساعت ده جلسه داریم.")
                } else if (!faToEn && (cur.isEmpty() || cur == "سلام، فردا ساعت ده جلسه داریم.")) {
                    testInputView.setText("Hello, we have a meeting tomorrow at ten.")
                }
                testResultView.text = ""
            }
        }
        testHeaderRow.addView(directionPillView)
        testCard.addView(testHeaderRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12f) })

        testInputView = EditText(this).apply {
            hint = if (isFa) "متن خود را بنویسید…" else "Enter text to test offline translation…"
            setHintTextColor(0xFF7D84A3.toInt())
            setText("سلام، فردا ساعت ده جلسه داریم.")
            setTextColor(Color.WHITE)
            textSize = 14f
            background = cardBg(bgColor, 0xFF4A517D.toInt(), 14f)
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        }
        testCard.addView(testInputView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10f) })

        testResultView = TextView(this).apply {
            hint = if (isFa) "نتیجه ترجمه اینجا نمایش داده می‌شود" else "Translation output appears here"
            setHintTextColor(0xFF6B7294.toInt())
            textSize = 13.5f
            setTextColor(0xFFE6EAFA.toInt())
            background = cardBg(innerCardColor, strokeColor, 14f)
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            minHeight = dp(44f)
            gravity = Gravity.CENTER_VERTICAL
        }
        testCard.addView(testResultView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12f) })

        testCard.addView(Button(this).apply {
            text = if (isFa) "اجرای تست ترجمه" else "Test Translation"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 13.5f
            setTypeface(typeface, Typeface.BOLD)
            background = cardBg(accentColor, Color.TRANSPARENT, 999f)
            minimumHeight = dp(44f)
            setOnClickListener { runOfflineTest(testInputView.text.toString()) }
        })

        body.addView(testCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4f) })

        outerRoot.addView(body)
        setContentView(ScrollView(this).apply {
            setBackgroundColor(bgColor)
            isFillViewport = true
            addView(outerRoot)
        })
        refreshStatus()
    }

    private fun downloadModels(langs: List<String>) {
        bannerView.text = if (isFa) "در حال دانلود مدل‌های آفلاین…" else "Downloading offline models…"
        val mgr = RemoteModelManager.getInstance()
        val cond = DownloadConditions.Builder().build()
        var rem = langs.size
        langs.forEach { lang ->
            mgr.download(TranslateRemoteModel.Builder(lang).build(), cond)
                .addOnSuccessListener { if (--rem == 0) refreshStatus() }
                .addOnFailureListener {
                    bannerView.text = if (isFa) "خطای دانلود ($lang): ${it.localizedMessage}" else "Download failed ($lang): ${it.localizedMessage}"
                }
        }
    }

    private fun deleteModel(lang: String) {
        bannerView.text = if (isFa) "در حال حذف بسته $lang…" else "Removing $lang pack…"
        RemoteModelManager.getInstance()
            .deleteDownloadedModel(TranslateRemoteModel.Builder(lang).build())
            .addOnCompleteListener { refreshStatus() }
    }

    private fun runOfflineTest(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val mgr = RemoteModelManager.getInstance()
        mgr.isModelDownloaded(TranslateRemoteModel.Builder(TranslateLanguage.PERSIAN).build()).addOnSuccessListener { fa ->
            mgr.isModelDownloaded(TranslateRemoteModel.Builder(TranslateLanguage.ENGLISH).build()).addOnSuccessListener { en ->
                if (!fa || !en) {
                    testResultView.text = if (isFa) "ابتدا بسته‌های فارسی و انگلیسی را دانلود کنید." else "Please download Persian + English packs first."
                    return@addOnSuccessListener
                }
                val src = if (faToEn) TranslateLanguage.PERSIAN else TranslateLanguage.ENGLISH
                val dst = if (faToEn) TranslateLanguage.ENGLISH else TranslateLanguage.PERSIAN
                val client = Translation.getClient(
                    TranslatorOptions.Builder()
                        .setSourceLanguage(src)
                        .setTargetLanguage(dst)
                        .build()
                )
                client.translate(clean)
                    .addOnSuccessListener { client.close(); testResultView.text = it }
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
                    text = if (ok) {
                        if (isFa) "آماده ✓" else "Ready ✓"
                    } else {
                        if (isFa) "دانلود نشده" else "Not downloaded"
                    }
                    setTextColor(if (ok) readyFg else pendingFg)
                    background = cardBg(if (ok) readyBg else pendingBg, Color.TRANSPARENT, 999f)
                }
                actionButtons[pack.code]?.apply {
                    if (ok) {
                        setImageResource(R.drawable.ic_pack_delete)
                        setColorFilter(deleteTint)
                        background = cardBg(deleteBg, deleteStroke, 999f)
                        setOnClickListener { deleteModel(pack.code) }
                    } else {
                        setImageResource(R.drawable.ic_pack_download)
                        setColorFilter(Color.WHITE)
                        background = cardBg(pendingBg, strokeColor, 999f)
                        setOnClickListener { downloadModels(listOf(pack.code)) }
                    }
                }
                if (doneCount == packs.size) {
                    heroTitleView.text = if (isFa) "$readyTotal از ${packs.size} بسته آماده" else "$readyTotal / ${packs.size} Packs Ready"
                    bannerView.text = if (isFa) "ذخیره‌سازی خصوصی روی دستگاه فعال است." else "Private on-device ML Kit models active."
                }
            }
        }
    }
}
