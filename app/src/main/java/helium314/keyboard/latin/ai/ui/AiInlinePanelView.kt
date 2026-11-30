// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.isVisible
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.model.AiActionMode
import helium314.keyboard.latin.ai.model.DefaultAiPresets
import helium314.keyboard.latin.ai.model.TonePreset
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings

class MaxHeightScrollView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : ScrollView(context, attrs, defStyleAttr) {
    private val maxHeightPx = (resources.displayMetrics.density * 96f).toInt()
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST))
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
        fun onRunAssistPreset(instruction: String)
        fun onTogglePromptInput(active: Boolean)
        fun onClearPromptInput()
        fun onRunTypedPrompt()
        fun onRetry(forceAiTranslation: Boolean)
        fun onApplyPreview()
        fun onInsertPreview()
        fun onOpenSettings()
        fun onClose()
    }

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
    private lateinit var loadingText: TextView
    private lateinit var previewScroll: ScrollView
    private lateinit var previewText: TextView
    private lateinit var errorText: TextView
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
    private var latestCleanResult: String = ""

    override fun onFinishInflate() {
        super.onFinishInflate()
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
        loadingText = findViewById(R.id.ai_loading_text)
        previewScroll = findViewById(R.id.ai_preview_scroll)
        previewText = findViewById(R.id.ai_preview_text)
        errorText = findViewById(R.id.ai_error_text)
        btnFallbackAi = findViewById(R.id.ai_btn_fallback_ai)
        btnRetry = findViewById(R.id.ai_btn_retry)
        btnCopy = findViewById(R.id.ai_btn_copy)
        btnInsert = findViewById(R.id.ai_btn_insert)
        btnApply = findViewById(R.id.ai_btn_apply)

        findViewById<ImageButton>(R.id.ai_btn_close).setOnClickListener { callbacks?.onClose() }
        findViewById<ImageButton>(R.id.ai_btn_settings).setOnClickListener { callbacks?.onOpenSettings() }
        btnApply.setOnClickListener { callbacks?.onApplyPreview() }
        btnInsert.setOnClickListener { callbacks?.onInsertPreview() }
        btnRetry.setOnClickListener { callbacks?.onRetry(false) }
        btnFallbackAi.setOnClickListener { callbacks?.onRetry(true) }
        customPromptDisplay.setOnClickListener { callbacks?.onTogglePromptInput(!promptCaptureActive) }
        btnClearPrompt.setOnClickListener { callbacks?.onClearPromptInput() }
        btnRunPrompt.setOnClickListener { callbacks?.onRunTypedPrompt() }
        btnCopy.setOnClickListener {
            if (latestCleanResult.isNotEmpty()) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("HeliBoard AI", latestCleanResult))
            }
        }
    }

    fun setCallbacks(cb: Callbacks) { callbacks = cb }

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
        val accent = colors.get(ColorType.SUGGESTION_AUTO_CORRECT)
        val strokeWidth = (resources.displayMetrics.density * if (promptCaptureActive) 1.5f else 1f).toInt()
        customPromptRow.background = GradientDrawable().apply {
            cornerRadius = resources.displayMetrics.density * 8f
            setColor(colors.get(ColorType.KEY_BACKGROUND))
            setStroke(strokeWidth, if (promptCaptureActive) accent else (textPrimary and 0x33FFFFFF))
        }
        if (promptText.isEmpty()) {
            customPromptDisplay.text = context.getString(if (promptCaptureActive) R.string.ai_typing_prompt_active else R.string.ai_custom_prompt_hint)
            customPromptDisplay.setTextColor(if (promptCaptureActive) accent else (textPrimary and 0x80FFFFFF.toInt()))
        } else {
            customPromptDisplay.text = if (promptCaptureActive) "$promptText|" else promptText
            customPromptDisplay.setTextColor(textPrimary)
        }
    }

    fun applyThemeColors() {
        val colors = Settings.getValues().mColors
        val textPrimary = colors.get(ColorType.KEY_TEXT)
        val accent = colors.get(ColorType.SUGGESTION_AUTO_CORRECT)
        setBackgroundColor(colors.get(ColorType.STRIP_BACKGROUND))
        resultCard.background = GradientDrawable().apply {
            cornerRadius = resources.displayMetrics.density * 8f
            setColor(colors.get(ColorType.KEY_BACKGROUND))
        }
        titleText.setTextColor(textPrimary); engineBadge.setTextColor(textPrimary)
        loadingText.setTextColor(textPrimary); previewText.setTextColor(textPrimary)
        errorText.setTextColor(0xFFE57373.toInt())
        btnApply.setTextColor(accent); btnInsert.setTextColor(accent)
        btnFallbackAi.setTextColor(accent); btnRunPrompt.setTextColor(accent)
        btnClearPrompt.setTextColor(textPrimary); btnRetry.setTextColor(textPrimary); btnCopy.setTextColor(textPrimary)
        colors.setColor(findViewById<ImageButton>(R.id.ai_btn_close), ColorType.TOOL_BAR_KEY)
        colors.setColor(findViewById<ImageButton>(R.id.ai_btn_settings), ColorType.TOOL_BAR_KEY)
        refreshPromptBarVisuals()
    }

    fun render(mode: AiActionMode, state: AiPanelUiState) {
        if (state is AiPanelUiState.Hidden) { isVisible = false; currentMode = null; return }
        isVisible = true; applyThemeColors()
        if (currentMode != mode) { currentMode = mode; rebuildModeTabs(mode); rebuildPresets(mode) }
        titleText.text = context.getString(when (mode) {
            AiActionMode.GRAMMAR -> R.string.ai_grammar; AiActionMode.TONE -> R.string.ai_tone
            AiActionMode.TRANSLATE -> R.string.ai_translate; AiActionMode.ASSIST -> R.string.ai_assist
        })
        customPromptRow.isVisible = (mode == AiActionMode.ASSIST)
        when (state) {
            is AiPanelUiState.ReadyPrompt -> {
                latestCleanResult = ""; resultCard.isVisible = false
                btnApply.isVisible = false; btnInsert.isVisible = false; btnCopy.isVisible = false
                btnFallbackAi.isVisible = false; btnRetry.isVisible = false; engineBadge.text = ""
            }
            is AiPanelUiState.Loading -> {
                latestCleanResult = ""; resultCard.isVisible = true; loadingRow.isVisible = true
                loadingText.text = state.statusLabel; previewScroll.isVisible = false; errorText.isVisible = false
                btnApply.isVisible = false; btnInsert.isVisible = false; btnCopy.isVisible = false
                btnFallbackAi.isVisible = false; btnRetry.isVisible = false; engineBadge.text = ""
            }
            is AiPanelUiState.Preview -> {
                latestCleanResult = state.resultText; resultCard.isVisible = true; loadingRow.isVisible = false
                previewScroll.isVisible = true
                previewText.text = if (mode == AiActionMode.GRAMMAR) WordDiffFormatter.format(state.snapshot.text, state.resultText) else state.resultText
                errorText.isVisible = false; btnApply.isVisible = true; btnInsert.isVisible = true
                btnCopy.isVisible = true; btnRetry.isVisible = true; btnFallbackAi.isVisible = false
                engineBadge.text = state.engineLabel
            }
            is AiPanelUiState.Error -> {
                latestCleanResult = ""; resultCard.isVisible = true; loadingRow.isVisible = false
                previewScroll.isVisible = false; errorText.isVisible = true; errorText.text = state.message
                btnApply.isVisible = false; btnInsert.isVisible = false; btnCopy.isVisible = false
                btnRetry.isVisible = true; btnFallbackAi.isVisible = state.showAiFallbackButton; engineBadge.text = ""
            }
            AiPanelUiState.Hidden -> Unit
        }
    }

    private fun rebuildModeTabs(active: AiActionMode) {
        modeTabsContainer.removeAllViews()
        listOf(
            AiActionMode.TRANSLATE to context.getString(R.string.ai_translate),
            AiActionMode.GRAMMAR to context.getString(R.string.ai_grammar),
            AiActionMode.TONE to context.getString(R.string.ai_tone),
            AiActionMode.ASSIST to context.getString(R.string.ai_assist)
        ).forEach { (tabMode, label) ->
            addChip(modeTabsContainer, label, tabMode == active, bold = (tabMode == active)) {
                if (tabMode != currentMode) callbacks?.onSwitchMode(tabMode)
            }
        }
    }

    private fun rebuildPresets(mode: AiActionMode) {
        presetsContainer.removeAllViews()
        when (mode) {
            AiActionMode.GRAMMAR -> presetsScroll.isVisible = false
            AiActionMode.TONE -> {
                presetsScroll.isVisible = true
                TonePreset.entries.forEach { tone ->
                    addChip(presetsContainer, tone.label, tone == selectedTone) {
                        selectedTone = tone; rebuildPresets(mode); callbacks?.onSelectTone(tone)
                    }
                }
            }
            AiActionMode.TRANSLATE -> {
                presetsScroll.isVisible = true
                val srcLabel = if (selectedSourceCode == "auto") "Auto" else selectedSourceCode.uppercase()
                addChip(presetsContainer, "$srcLabel ↔ ${selectedLangCode.uppercase()}", selected = false, bold = true) {
                    callbacks?.onSwapTranslateDirection()
                }
                DefaultAiPresets.translateTargets.forEach { (code, name) ->
                    addChip(presetsContainer, name, code == selectedLangCode) {
                        selectedLangCode = code; rebuildPresets(mode); callbacks?.onSelectTranslateTarget(code, name)
                    }
                }
            }
            AiActionMode.ASSIST -> {
                presetsScroll.isVisible = true
                DefaultAiPresets.assistPresets.forEach { preset ->
                    addChip(presetsContainer, preset.label, preset.id == selectedAssistId) {
                        selectedAssistId = preset.id; rebuildPresets(mode); callbacks?.onRunAssistPreset(preset.instruction)
                    }
                }
            }
        }
    }

    private fun addChip(parent: LinearLayout, label: String, selected: Boolean, bold: Boolean = false, onClick: () -> Unit) {
        val colors = Settings.getValues().mColors
        val chip = TextView(context).apply {
            text = label; textSize = 12f
            if (bold) setTypeface(typeface, Typeface.BOLD)
            val hPad = (resources.displayMetrics.density * 10).toInt(); val vPad = (resources.displayMetrics.density * 5).toInt()
            setPadding(hPad, vPad, hPad, vPad); setTextColor(colors.get(ColorType.KEY_TEXT))
            background = GradientDrawable().apply {
                cornerRadius = resources.displayMetrics.density * 14f
                setColor(if (selected) colors.get(ColorType.TOOL_BAR_KEY_ENABLED_BACKGROUND) else colors.get(ColorType.KEY_BACKGROUND))
            }
            setOnClickListener { onClick() }
        }
        parent.addView(chip, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginEnd = (resources.displayMetrics.density * 6).toInt()
        })
    }
}
