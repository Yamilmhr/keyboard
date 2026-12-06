// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.model.AiActionMode
import helium314.keyboard.latin.ai.model.AiAssistOutputType
import helium314.keyboard.latin.ai.model.AiPromptPreset
import helium314.keyboard.latin.ai.model.DefaultAiPresets
import helium314.keyboard.latin.ai.model.TonePreset
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import java.util.Locale
import kotlin.math.sin

class MaxHeightScrollView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : ScrollView(context, attrs, defStyleAttr) {
    private val maxHeightPx = (resources.displayMetrics.density * 110f).toInt()
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST))
    }
}

class VoiceWaveformView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val barCount = 16
    private val bars = FloatArray(barCount) { 0.22f }
    private val barRect = RectF()
    private var tick = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF8C7DFF.toInt()
    }

    fun setAccentColor(color: Int) {
        paint.color = color
    }

    fun pushAmplitude(amplitude: Float) {
        tick += 0.55f
        val norm = amplitude.coerceIn(0.10f, 1.0f)
        for (i in 0 until barCount - 1) {
            bars[i] = bars[i + 1] * 0.92f
        }
        val wave = 0.22f * kotlin.math.abs(sin(tick.toDouble())).toFloat()
        bars[barCount - 1] = (norm * 0.85f + wave).coerceIn(0.14f, 1.0f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val slotW = w / barCount
        val barW = (slotW * 0.52f).coerceAtLeast(3f)
        val radius = barW / 2f
        val midY = h / 2f
        for (i in 0 until barCount) {
            val barH = (h * bars[i]).coerceIn(barW, h)
            val cx = i * slotW + slotW / 2f
            barRect.set(cx - barW / 2f, midY - barH / 2f, cx + barW / 2f, midY + barH / 2f)
            canvas.drawRoundRect(barRect, radius, radius, paint)
        }
    }
}

class AiInlinePanelView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    interface Callbacks {
        fun onSwitchMode(mode: AiActionMode)
        fun onSelectTone(tone: TonePreset)
        fun onSelectTranslateTarget(langCode: String, langName: String)
        fun onSwapTranslateDirection()
        fun onRunAssistPreset(preset: AiPromptPreset)
        fun onTogglePromptInput(active: Boolean)
        fun onClearPromptInput()
        fun onRunTypedPrompt()
        fun onToggleMarkdownStrip()
        fun onRetry(forceAiTranslation: Boolean)
        fun onApplyPreview()
        fun onInsertPreview()
        fun onOpenSettings()
        fun onClose()
        fun onSelectSnippet(snippet: helium314.keyboard.latin.ai.snippets.TextSnippet)
        fun onSelectVoiceLanguage(langCode: String)
        fun onStopVoiceRecording()
    }

    private lateinit var topDivider: View
    private lateinit var headerIcon: ImageView
    private lateinit var titleText: TextView
    private lateinit var engineBadge: TextView
    private lateinit var modeTabsContainer: LinearLayout
    private lateinit var presetsContainer: LinearLayout
    private lateinit var presetsScroll: View
    private lateinit var customPromptRow: LinearLayout
    private lateinit var customPromptDisplay: TextView
    private lateinit var btnClearPrompt: Button
    private lateinit var btnRunPrompt: Button
    private lateinit var resultCard: LinearLayout
    private lateinit var loadingRow: View
    private lateinit var loadingProgress: ProgressBar
    private lateinit var voiceWaveform: VoiceWaveformView
    private lateinit var loadingText: TextView
    private lateinit var metaRow: View
    private lateinit var diffSummary: TextView
    private lateinit var btnMarkdownToggle: TextView
    private lateinit var previewScroll: ScrollView
    private lateinit var previewText: TextView
    private lateinit var errorText: TextView
    private lateinit var actionsScroll: View
    private lateinit var btnFallbackAi: Button
    private lateinit var btnRetry: Button
    private lateinit var btnCopy: Button
    private lateinit var btnInsert: Button
    private lateinit var btnApply: Button

    private var callbacks: Callbacks? = null
    private var currentMode: AiActionMode? = null
    private var selectedTone: TonePreset = TonePreset.FORMAL
    private var selectedSourceCode: String = "auto"
    private var selectedLangCode: String = "en"
    private var selectedAssistId: String = DefaultAiPresets.assistPresets.first().id
    private var promptCaptureActive: Boolean = false
    private var promptText: String = ""
    private var isEmptyFieldHint: Boolean = false
    private var latestCleanResult: String = ""
    private var wasStreaming: Boolean = false
    private var isRecordingVoice: Boolean = false
    private var selectedVoiceLang: String = "auto"

    private fun dp(value: Float): Float = resources.displayMetrics.density * value
    private fun dpInt(value: Float): Int = dp(value).toInt()
    private fun contrastOn(bgColor: Int): Int = if (ColorUtils.calculateLuminance(bgColor) > 0.52) Color.parseColor("#181825") else Color.WHITE
    private fun readableAccentOn(bgColor: Int, rawAccent: Int, textPrimary: Int): Int {
        if (ColorUtils.calculateContrast(rawAccent, bgColor) >= 3.2) return rawAccent
        val blended = ColorUtils.blendARGB(rawAccent, textPrimary, 0.5f)
        return if (ColorUtils.calculateContrast(blended, bgColor) >= 3.2) blended else textPrimary
    }

    private fun pillDrawable(fillColor: Int, strokeColor: Int = Color.TRANSPARENT, strokePx: Int = 0, radiusDp: Float = 999f) =
        GradientDrawable().apply {
            cornerRadius = dp(radiusDp)
            setColor(fillColor)
            if (strokePx > 0) setStroke(strokePx, strokeColor)
        }

    override fun onFinishInflate() {
        super.onFinishInflate()
        topDivider = findViewById(R.id.ai_top_divider)
        headerIcon = findViewById(R.id.ai_header_icon)
        titleText = findViewById(R.id.ai_panel_title)
        engineBadge = findViewById(R.id.ai_engine_badge)
        modeTabsContainer = findViewById(R.id.ai_mode_tabs_container)
        presetsScroll = findViewById(R.id.ai_presets_scroll)
        presetsContainer = findViewById(R.id.ai_presets_container)
        customPromptRow = findViewById(R.id.ai_custom_prompt_row)
        customPromptDisplay = findViewById(R.id.ai_custom_prompt_display)
        btnClearPrompt = findViewById(R.id.ai_btn_clear_prompt)
        btnRunPrompt = findViewById(R.id.ai_btn_run_prompt)
        resultCard = findViewById(R.id.ai_result_card)
        loadingRow = findViewById(R.id.ai_loading_row)
        loadingProgress = findViewById(R.id.ai_loading_progress)
        voiceWaveform = findViewById(R.id.ai_voice_waveform)
        loadingText = findViewById(R.id.ai_loading_text)
        metaRow = findViewById(R.id.ai_meta_row)
        diffSummary = findViewById(R.id.ai_diff_summary)
        btnMarkdownToggle = findViewById(R.id.ai_btn_markdown_toggle)
        previewScroll = findViewById(R.id.ai_preview_scroll)
        previewText = findViewById(R.id.ai_preview_text)
        errorText = findViewById(R.id.ai_error_text)
        actionsScroll = findViewById(R.id.ai_actions_scroll)
        btnFallbackAi = findViewById(R.id.ai_btn_fallback_ai)
        btnRetry = findViewById(R.id.ai_btn_retry)
        btnCopy = findViewById(R.id.ai_btn_copy)
        btnInsert = findViewById(R.id.ai_btn_insert)
        btnApply = findViewById(R.id.ai_btn_apply)

        findViewById<ImageButton>(R.id.ai_btn_close).setOnClickListener { callbacks?.onClose() }
        findViewById<ImageButton>(R.id.ai_btn_settings).setOnClickListener { callbacks?.onOpenSettings() }
        btnApply.setOnClickListener {
            if (isRecordingVoice) {
                callbacks?.onStopVoiceRecording()
            } else {
                callbacks?.onApplyPreview()
            }
        }
        btnInsert.setOnClickListener { callbacks?.onInsertPreview() }
        btnRetry.setOnClickListener { callbacks?.onRetry(false) }
        btnFallbackAi.setOnClickListener { callbacks?.onRetry(true) }
        btnMarkdownToggle.setOnClickListener { callbacks?.onToggleMarkdownStrip() }
        customPromptDisplay.setOnClickListener { callbacks?.onTogglePromptInput(!promptCaptureActive) }
        btnClearPrompt.setOnClickListener { callbacks?.onClearPromptInput() }
        btnRunPrompt.setOnClickListener { callbacks?.onRunTypedPrompt() }
        btnCopy.setOnClickListener {
            if (latestCleanResult.isNotEmpty()) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("MHRBoard AI", latestCleanResult))
                btnCopy.text = "✓"
                btnCopy.postDelayed({ btnCopy.text = context.getString(R.string.ai_copy) }, 1200L)
            }
        }
    }

    fun setCallbacks(cb: Callbacks) { callbacks = cb }

    fun setSelectedAssistId(presetId: String) {
        selectedAssistId = presetId
        if (currentMode == AiActionMode.ASSIST) rebuildPresets(AiActionMode.ASSIST)
    }

    fun setSelectedTone(tone: TonePreset) {
        selectedTone = tone
        if (currentMode == AiActionMode.TONE) rebuildPresets(AiActionMode.TONE)
    }

    fun updateTranslateDirection(sourceCode: String, targetCode: String) {
        selectedSourceCode = sourceCode; selectedLangCode = targetCode
        if (currentMode == AiActionMode.TRANSLATE) rebuildPresets(AiActionMode.TRANSLATE)
    }

    fun updatePromptBar(text: String, captureActive: Boolean) {
        promptText = text; promptCaptureActive = captureActive
        btnClearPrompt.isVisible = text.isNotEmpty()
        refreshPromptBarVisuals()
    }

    private fun refreshPromptBarVisuals() {
        val colors = Settings.getValues().mColors
        val textPrimary = colors.get(ColorType.KEY_TEXT)
        val accent = readableAccentOn(colors.get(ColorType.STRIP_BACKGROUND), colors.get(ColorType.ACTION_KEY_BACKGROUND), textPrimary)
        val strokePx = dpInt(if (promptCaptureActive) 1.5f else 1f).coerceAtLeast(1)
        val strokeCol = if (promptCaptureActive) accent else ColorUtils.setAlphaComponent(textPrimary, 42)
        customPromptRow.background = pillDrawable(colors.get(ColorType.KEY_BACKGROUND), strokeCol, strokePx, 12f)
        if (promptText.isEmpty()) {
            val hintRes = when {
                promptCaptureActive && isEmptyFieldHint -> R.string.ai_typing_generate_prompt_active
                promptCaptureActive -> R.string.ai_typing_prompt_active
                isEmptyFieldHint -> R.string.ai_generate_prompt_hint
                else -> R.string.ai_custom_prompt_hint
            }
            customPromptDisplay.text = context.getString(hintRes)
            customPromptDisplay.setTextColor(if (promptCaptureActive) accent else ColorUtils.setAlphaComponent(textPrimary, 145))
        } else {
            customPromptDisplay.text = if (promptCaptureActive) "$promptText|" else promptText
            customPromptDisplay.setTextColor(textPrimary)
        }
    }

    fun applyThemeColors() {
        val colors = Settings.getValues().mColors
        val textPrimary = colors.get(ColorType.KEY_TEXT)
        val solidAccent = colors.get(ColorType.ACTION_KEY_BACKGROUND)
        val accent = readableAccentOn(colors.get(ColorType.STRIP_BACKGROUND), solidAccent, textPrimary)
        val cardFill = colors.get(ColorType.KEY_BACKGROUND)
        val subtleBorder = ColorUtils.setAlphaComponent(textPrimary, 36)
        val stroke1dp = dpInt(1f).coerceAtLeast(1)

        setBackgroundColor(colors.get(ColorType.STRIP_BACKGROUND))
        topDivider.setBackgroundColor(ColorUtils.setAlphaComponent(textPrimary, 24))
        headerIcon.setColorFilter(accent)

        resultCard.background = pillDrawable(cardFill, subtleBorder, stroke1dp, 14f)
        titleText.setTextColor(textPrimary)
        loadingText.setTextColor(ColorUtils.setAlphaComponent(textPrimary, 210))
        loadingProgress.indeterminateTintList = ColorStateList.valueOf(accent)
        diffSummary.setTextColor(ColorUtils.setAlphaComponent(textPrimary, 170))
        previewText.setTextColor(textPrimary)
        errorText.setTextColor(0xFFE57373.toInt())

        val onSolidAccent = contrastOn(solidAccent)
        btnApply.background = pillDrawable(solidAccent)
        btnApply.setTextColor(onSolidAccent)
        btnRunPrompt.background = pillDrawable(solidAccent)
        btnRunPrompt.setTextColor(onSolidAccent)

        btnInsert.background = pillDrawable(cardFill, ColorUtils.setAlphaComponent(accent, 140), stroke1dp)
        btnInsert.setTextColor(accent)

        btnFallbackAi.background = pillDrawable(ColorUtils.setAlphaComponent(accent, 28), accent, stroke1dp)
        btnFallbackAi.setTextColor(accent)

        btnCopy.background = pillDrawable(cardFill, subtleBorder, stroke1dp)
        btnCopy.setTextColor(textPrimary)

        btnRetry.background = pillDrawable(cardFill, subtleBorder, stroke1dp)
        btnRetry.setTextColor(textPrimary)

        btnClearPrompt.background = pillDrawable(Color.TRANSPARENT, subtleBorder, stroke1dp)
        btnClearPrompt.setTextColor(ColorUtils.setAlphaComponent(textPrimary, 200))

        colors.setColor(findViewById<ImageButton>(R.id.ai_btn_close), ColorType.TOOL_BAR_KEY)
        colors.setColor(findViewById<ImageButton>(R.id.ai_btn_settings), ColorType.TOOL_BAR_KEY)
        refreshPromptBarVisuals()
    }

    private fun styleActionButtons(primaryTarget: Button?) {
        val colors = Settings.getValues().mColors
        val textPrimary = colors.get(ColorType.KEY_TEXT)
        val solidAccent = colors.get(ColorType.ACTION_KEY_BACKGROUND)
        val accent = readableAccentOn(colors.get(ColorType.STRIP_BACKGROUND), solidAccent, textPrimary)
        val cardFill = colors.get(ColorType.KEY_BACKGROUND)
        val subtleBorder = ColorUtils.setAlphaComponent(textPrimary, 36)
        val stroke1dp = dpInt(1f).coerceAtLeast(1)
        val onSolidAccent = contrastOn(solidAccent)

        listOf(btnApply, btnInsert, btnCopy).forEach { btn ->
            when (btn) {
                primaryTarget -> {
                    btn.background = pillDrawable(solidAccent)
                    btn.setTextColor(onSolidAccent)
                }
                btnInsert -> {
                    btn.background = pillDrawable(cardFill, ColorUtils.setAlphaComponent(accent, 140), stroke1dp)
                    btn.setTextColor(accent)
                }
                else -> {
                    btn.background = pillDrawable(cardFill, subtleBorder, stroke1dp)
                    btn.setTextColor(textPrimary)
                }
            }
        }
    }

    private fun styleEngineBadge(label: String) {
        if (label.isBlank()) {
            engineBadge.isVisible = false
            return
        }
        val colors = Settings.getValues().mColors
        val stripBg = colors.get(ColorType.STRIP_BACKGROUND)
        val isDark = ColorUtils.calculateLuminance(stripBg) < 0.45
        val isOffline = label.contains("Offline", ignoreCase = true)
        val badgeText = if (isOffline) (if (isDark) 0xFF81C784.toInt() else 0xFF2E7D32.toInt())
        else readableAccentOn(stripBg, colors.get(ColorType.ACTION_KEY_BACKGROUND), colors.get(ColorType.KEY_TEXT))
        val badgeBg = ColorUtils.setAlphaComponent(badgeText, 32)
        engineBadge.isVisible = true
        engineBadge.text = label
        engineBadge.setTextColor(badgeText)
        engineBadge.background = pillDrawable(badgeBg, ColorUtils.setAlphaComponent(badgeText, 80), dpInt(1f).coerceAtLeast(1))
    }

    private fun styleMarkdownToggle(stripEnabled: Boolean) {
        val colors = Settings.getValues().mColors
        val textPrimary = colors.get(ColorType.KEY_TEXT)
        val accent = readableAccentOn(colors.get(ColorType.STRIP_BACKGROUND), colors.get(ColorType.ACTION_KEY_BACKGROUND), textPrimary)
        btnMarkdownToggle.text = context.getString(
            if (stripEnabled) R.string.ai_plain_text_on else R.string.ai_markdown_raw
        )
        btnMarkdownToggle.setTextColor(if (stripEnabled) accent else ColorUtils.setAlphaComponent(textPrimary, 190))
        btnMarkdownToggle.background = pillDrawable(
            if (stripEnabled) ColorUtils.setAlphaComponent(accent, 28) else Color.TRANSPARENT,
            if (stripEnabled) ColorUtils.setAlphaComponent(accent, 120) else ColorUtils.setAlphaComponent(textPrimary, 50),
            dpInt(1f).coerceAtLeast(1)
        )
    }

    fun render(mode: AiActionMode, state: AiPanelUiState) {
        if (state is AiPanelUiState.Hidden) {
            animate().cancel()
            isVisible = false
            alpha = 1f
            translationY = 0f
            currentMode = null
            wasStreaming = false
            return
        }
        val isNowStreaming = state is AiPanelUiState.Streaming
        val wasHidden = !isVisible
        isVisible = true
        if (wasHidden) {
            animate().cancel()
            alpha = 0f
            translationY = dp(16f)
            animate().alpha(1f).translationY(0f).setDuration(180L).setInterpolator(DecelerateInterpolator()).start()
        } else if (!(wasStreaming && isNowStreaming)) {
            TransitionManager.beginDelayedTransition(this, AutoTransition().apply { duration = 120L })
        }
        wasStreaming = isNowStreaming

        applyThemeColors()
        if (currentMode != mode) {
            currentMode = mode
            rebuildModeTabs(mode)
            rebuildPresets(mode)
        }
        titleText.text = context.getString(
            when (mode) {
                AiActionMode.GRAMMAR -> R.string.ai_grammar
                AiActionMode.TONE -> R.string.ai_tone
                AiActionMode.TRANSLATE -> R.string.ai_translate
                AiActionMode.ASSIST -> R.string.ai_assist
                AiActionMode.SNIPPETS -> R.string.toolbar_snippets
                AiActionMode.VOICE -> R.string.pref_whisper_voice_title
            }
        )
        customPromptRow.isVisible = (mode == AiActionMode.ASSIST)

        val activeColors = Settings.getValues().mColors
        val activeAccent = readableAccentOn(
            activeColors.get(ColorType.STRIP_BACKGROUND),
            activeColors.get(ColorType.ACTION_KEY_BACKGROUND),
            activeColors.get(ColorType.KEY_TEXT)
        )

        when (state) {
            is AiPanelUiState.VoiceRecording -> {
                isRecordingVoice = true
                resultCard.isVisible = true
                resultCard.background = pillDrawable(
                    ColorUtils.setAlphaComponent(activeAccent, 22),
                    ColorUtils.setAlphaComponent(activeAccent, 185),
                    dpInt(1.5f).coerceAtLeast(1),
                    14f
                )
                loadingRow.isVisible = true
                loadingProgress.isVisible = false
                voiceWaveform.isVisible = true
                voiceWaveform.setAccentColor(activeAccent)
                voiceWaveform.pushAmplitude(state.amplitude)
                loadingText.text = String.format(Locale.US, "00:%02d", state.seconds)
                loadingText.setTextColor(activeAccent)
                metaRow.isVisible = false
                previewScroll.isVisible = false
                errorText.isVisible = false
                actionsScroll.isVisible = true
                btnApply.isVisible = true
                btnApply.text = context.getString(R.string.ai_voice_done) + " ✓"
                btnRetry.isVisible = false
                btnInsert.isVisible = false
                btnCopy.isVisible = false
                btnFallbackAi.isVisible = false
                styleActionButtons(btnApply)
                styleEngineBadge(context.getString(R.string.ai_engine_whisper))
            }
            is AiPanelUiState.VoiceTranscribing -> {
                isRecordingVoice = false
                resultCard.isVisible = true
                loadingRow.isVisible = true
                loadingProgress.isVisible = true
                voiceWaveform.isVisible = false
                loadingText.text = state.statusLabel
                metaRow.isVisible = false
                previewScroll.isVisible = false
                errorText.isVisible = false
                actionsScroll.isVisible = false
                styleEngineBadge(context.getString(R.string.ai_engine_whisper))
            }
            is AiPanelUiState.ReadyPrompt -> {
                isRecordingVoice = false
                btnApply.text = context.getString(R.string.ai_replace)
                isEmptyFieldHint = state.isEmptyField
                refreshPromptBarVisuals()
                latestCleanResult = ""
                resultCard.isVisible = false
                loadingProgress.isVisible = true
                voiceWaveform.isVisible = false
                metaRow.isVisible = false
                actionsScroll.isVisible = false
                btnApply.isVisible = false; btnInsert.isVisible = false; btnCopy.isVisible = false
                btnFallbackAi.isVisible = false; btnRetry.isVisible = false
                styleEngineBadge("")
            }
            is AiPanelUiState.Loading -> {
                isEmptyFieldHint = false
                latestCleanResult = ""
                resultCard.isVisible = true
                loadingRow.isVisible = true
                loadingProgress.isVisible = true
                voiceWaveform.isVisible = false
                loadingText.text = state.statusLabel
                metaRow.isVisible = false
                previewScroll.isVisible = false
                errorText.isVisible = false
                actionsScroll.isVisible = false
                btnApply.isVisible = false; btnInsert.isVisible = false; btnCopy.isVisible = false
                btnFallbackAi.isVisible = false; btnRetry.isVisible = false
                styleEngineBadge("")
            }
            is AiPanelUiState.Streaming -> {
                latestCleanResult = state.partialText
                resultCard.isVisible = true
                resultCard.background = pillDrawable(
                    activeColors.get(ColorType.KEY_BACKGROUND),
                    ColorUtils.setAlphaComponent(activeAccent, 165),
                    dpInt(1.5f).coerceAtLeast(1),
                    14f
                )
                loadingRow.isVisible = true
                loadingProgress.isVisible = true
                voiceWaveform.isVisible = false
                loadingText.text = state.statusLabel
                metaRow.isVisible = false
                previewScroll.isVisible = true
                previewText.text = state.partialText
                previewScroll.post { previewScroll.fullScroll(View.FOCUS_DOWN) }
                errorText.isVisible = false
                actionsScroll.isVisible = false
                btnApply.isVisible = false; btnInsert.isVisible = false; btnCopy.isVisible = false
                btnFallbackAi.isVisible = false; btnRetry.isVisible = false
                styleEngineBadge(state.engineLabel)
            }
            is AiPanelUiState.Preview -> {
                isRecordingVoice = false
                btnApply.text = context.getString(R.string.ai_replace)
                val activeText = state.activeText
                latestCleanResult = activeText
                resultCard.isVisible = true
                loadingRow.isVisible = false
                voiceWaveform.isVisible = false
                previewScroll.isVisible = true
                errorText.isVisible = false
                actionsScroll.isVisible = true

                var summaryLabel = ""
                if (mode == AiActionMode.GRAMMAR && !state.snapshot.isEmptyGeneration) {
                    val diff = WordDiffFormatter.formatDetailed(state.snapshot.text, activeText)
                    previewText.text = diff.formatted
                    summaryLabel = if (diff.hasChanges) {
                        resources.getQuantityString(R.plurals.ai_changes_count, diff.changeCount, diff.changeCount)
                    } else {
                        context.getString(R.string.ai_no_changes)
                    }
                } else {
                    previewText.text = activeText
                    summaryLabel = when {
                        state.snapshot.isEmptyGeneration -> context.getString(R.string.ai_generated_label)
                        state.outputType == AiAssistOutputType.APPEND -> context.getString(R.string.ai_continuation_label)
                        state.outputType == AiAssistOutputType.PROSE -> context.getString(R.string.ai_explanation_label)
                        else -> ""
                    }
                }

                metaRow.isVisible = summaryLabel.isNotEmpty() || state.hasMarkdownInRaw
                diffSummary.text = summaryLabel
                btnMarkdownToggle.isVisible = state.hasMarkdownInRaw
                if (state.hasMarkdownInRaw) styleMarkdownToggle(state.stripMarkdownEnabled)

                val allowReplace = !state.snapshot.isEmptyGeneration &&
                    state.outputType == AiAssistOutputType.REWRITE
                btnApply.isVisible = allowReplace
                btnInsert.isVisible = true
                btnInsert.text = context.getString(
                    if (state.outputType == AiAssistOutputType.APPEND) R.string.ai_append else R.string.ai_insert
                )
                btnCopy.isVisible = true
                btnCopy.text = context.getString(R.string.ai_copy)
                btnRetry.isVisible = true
                btnFallbackAi.isVisible = false

                val primaryBtn = when {
                    allowReplace -> btnApply
                    state.outputType == AiAssistOutputType.PROSE -> btnCopy
                    else -> btnInsert
                }
                styleActionButtons(primaryBtn)
                styleEngineBadge(state.engineLabel)
            }
            is AiPanelUiState.Error -> {
                isRecordingVoice = false
                btnApply.text = context.getString(R.string.ai_replace)
                latestCleanResult = ""
                resultCard.isVisible = true
                loadingRow.isVisible = false
                voiceWaveform.isVisible = false
                metaRow.isVisible = false
                previewScroll.isVisible = false
                errorText.isVisible = true
                errorText.text = state.message
                actionsScroll.isVisible = true
                btnApply.isVisible = false; btnInsert.isVisible = false; btnCopy.isVisible = false
                btnRetry.isVisible = true; btnFallbackAi.isVisible = state.showAiFallbackButton
                styleEngineBadge("")
            }
            AiPanelUiState.Hidden -> Unit
        }
    }

    private fun rebuildModeTabs(active: AiActionMode) {
        modeTabsContainer.removeAllViews()
        data class ModeTab(val mode: AiActionMode, val iconRes: Int, val labelRes: Int)
        listOf(
            ModeTab(AiActionMode.TRANSLATE, R.drawable.ic_ai_translate, R.string.ai_translate),
            ModeTab(AiActionMode.GRAMMAR, R.drawable.ic_ai_grammar, R.string.ai_grammar),
            ModeTab(AiActionMode.TONE, R.drawable.ic_ai_tone, R.string.ai_tone),
            ModeTab(AiActionMode.ASSIST, R.drawable.ic_ai_assist, R.string.ai_tab_assist),
            ModeTab(AiActionMode.SNIPPETS, R.drawable.ic_snippets, R.string.toolbar_snippets),
            ModeTab(AiActionMode.VOICE, R.drawable.ic_ai_mic, R.string.ai_tab_voice)
        ).forEach { tab ->
            addModeTab(modeTabsContainer, tab.iconRes, context.getString(tab.labelRes), selected = (tab.mode == active)) {
                if (tab.mode != currentMode) callbacks?.onSwitchMode(tab.mode)
            }
        }
    }

    private fun addModeTab(
        parent: LinearLayout,
        iconRes: Int,
        label: String,
        selected: Boolean,
        onClick: () -> Unit
    ) {
        val colors = Settings.getValues().mColors
        val textPrimary = colors.get(ColorType.KEY_TEXT)
        val accent = readableAccentOn(colors.get(ColorType.STRIP_BACKGROUND), colors.get(ColorType.ACTION_KEY_BACKGROUND), textPrimary)
        val fgColor = if (selected) accent else ColorUtils.setAlphaComponent(textPrimary, 215)
        val fillColor = if (selected) ColorUtils.setAlphaComponent(accent, 34) else colors.get(ColorType.KEY_BACKGROUND)
        val strokeColor = if (selected) accent else ColorUtils.setAlphaComponent(textPrimary, 34)
        val strokePx = dpInt(if (selected) 1.4f else 1f).coerceAtLeast(1)

        val pill = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpInt(10f), dpInt(5f), dpInt(10f), dpInt(5f))
            background = pillDrawable(fillColor, strokeColor, strokePx, 14f)
            contentDescription = label
            setOnClickListener { onClick() }
        }
        val icon = ImageView(context).apply {
            setImageResource(iconRes)
            setColorFilter(fgColor)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        pill.addView(icon, LayoutParams(dpInt(14f), dpInt(14f)).apply { marginEnd = dpInt(5f) })
        val tv = TextView(context).apply {
            text = label
            textSize = 11.5f
            maxLines = 1
            if (selected) setTypeface(typeface, Typeface.BOLD)
            setTextColor(fgColor)
        }
        pill.addView(tv, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        parent.addView(pill, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dpInt(6f)
        })
    }

    private fun rebuildPresets(mode: AiActionMode) {
        presetsContainer.removeAllViews()
        when (mode) {
            AiActionMode.GRAMMAR -> presetsScroll.isVisible = false
            AiActionMode.TONE -> {
                presetsScroll.isVisible = true
                TonePreset.entries.forEach { tone ->
                    addChip(presetsContainer, tone.label, selected = (tone == selectedTone)) {
                        selectedTone = tone; rebuildPresets(mode); callbacks?.onSelectTone(tone)
                    }
                }
            }
            AiActionMode.TRANSLATE -> {
                presetsScroll.isVisible = true
                val srcLabel = if (selectedSourceCode == "auto") "Auto" else selectedSourceCode.uppercase()
                addChip(presetsContainer, "$srcLabel ⇄ ${selectedLangCode.uppercase()}", selected = false, bold = true, accentOutline = true) {
                    callbacks?.onSwapTranslateDirection()
                }
                DefaultAiPresets.translateTargets.forEach { (code, name) ->
                    addChip(presetsContainer, name, selected = (code == selectedLangCode)) {
                        selectedLangCode = code; rebuildPresets(mode); callbacks?.onSelectTranslateTarget(code, name)
                    }
                }
            }
            AiActionMode.ASSIST -> {
                presetsScroll.isVisible = true
                DefaultAiPresets.assistPresets.forEach { preset ->
                    addChip(presetsContainer, preset.label, selected = (preset.id == selectedAssistId)) {
                        selectedAssistId = preset.id; rebuildPresets(mode); callbacks?.onRunAssistPreset(preset)
                    }
                }
            }
            AiActionMode.SNIPPETS -> {
                presetsScroll.isVisible = true
                val snippets = helium314.keyboard.latin.ai.snippets.SnippetManager(context).getAllSnippets()
                snippets.forEach { s ->
                    addChip(presetsContainer, s.label.ifBlank { s.shortcut }, selected = false) {
                        callbacks?.onSelectSnippet(s)
                    }
                }
            }
            AiActionMode.VOICE -> {
                presetsScroll.isVisible = true
                listOf("auto" to "Auto", "fa" to "فارسی", "en" to "English").forEach { (code, name) ->
                    addChip(presetsContainer, name, selected = (code == selectedVoiceLang)) {
                        selectedVoiceLang = code
                        callbacks?.onSelectVoiceLanguage(code)
                        rebuildPresets(AiActionMode.VOICE)
                    }
                }
            }
        }
    }

    private fun addChip(
        parent: LinearLayout,
        label: String,
        selected: Boolean,
        bold: Boolean = false,
        accentOutline: Boolean = false,
        onClick: () -> Unit
    ) {
        val colors = Settings.getValues().mColors
        val textPrimary = colors.get(ColorType.KEY_TEXT)
        val accent = readableAccentOn(colors.get(ColorType.STRIP_BACKGROUND), colors.get(ColorType.ACTION_KEY_BACKGROUND), textPrimary)
        val fillColor = when {
            selected -> ColorUtils.setAlphaComponent(accent, 38)
            accentOutline -> ColorUtils.setAlphaComponent(accent, 18)
            else -> colors.get(ColorType.KEY_BACKGROUND)
        }
        val strokeColor = when {
            selected -> accent
            accentOutline -> ColorUtils.setAlphaComponent(accent, 150)
            else -> ColorUtils.setAlphaComponent(textPrimary, 36)
        }
        val strokePx = dpInt(if (selected) 1.4f else 1f).coerceAtLeast(1)
        val chip = TextView(context).apply {
            text = label
            textSize = 12f
            if (bold || selected) setTypeface(typeface, Typeface.BOLD)
            setPadding(dpInt(12f), dpInt(6f), dpInt(12f), dpInt(6f))
            setTextColor(if (selected || accentOutline) accent else textPrimary)
            background = pillDrawable(fillColor, strokeColor, strokePx, 18f)
            setOnClickListener { onClick() }
        }
        parent.addView(chip, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dpInt(6f)
        })
    }
}
