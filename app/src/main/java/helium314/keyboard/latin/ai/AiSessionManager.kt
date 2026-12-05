// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.RichInputConnection
import helium314.keyboard.latin.ai.editor.AiUndoRecord
import helium314.keyboard.latin.ai.editor.RichInputConnectionTextHelper
import helium314.keyboard.latin.ai.model.AiActionMode
import helium314.keyboard.latin.ai.model.AiAssistOutputType
import helium314.keyboard.latin.ai.model.AiPromptPreset
import helium314.keyboard.latin.ai.model.DefaultAiPresets
import helium314.keyboard.latin.ai.model.TonePreset
import helium314.keyboard.latin.ai.network.AiTextClient
import helium314.keyboard.latin.ai.security.ByokKeyStore
import helium314.keyboard.latin.ai.snippets.SnippetManager
import helium314.keyboard.latin.ai.snippets.TextSnippet
import helium314.keyboard.latin.ai.translate.PluginLocalTranslationEngine
import helium314.keyboard.latin.ai.ui.AiInlinePanelController
import helium314.keyboard.latin.ai.ui.AiInlinePanelView
import helium314.keyboard.latin.ai.ui.AiPanelUiState
import helium314.keyboard.latin.ai.ui.AiStripQuickBarBuilder
import helium314.keyboard.latin.ai.voice.AiVoiceClient
import helium314.keyboard.latin.ai.voice.AiVoiceResult
import helium314.keyboard.latin.ai.voice.VoicePermissionActivity
import helium314.keyboard.latin.ai.voice.WhisperAudioRecorder
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.settings.SettingsValues
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AiSessionManager(
    private val context: Context,
    private val connectionProvider: () -> RichInputConnection,
    private val onReplacementApplied: () -> Unit,
    private val onRestoreNeutralStrip: () -> Unit,
    private val onRevertAutoCorrection: () -> Boolean = { false }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val keyStore = ByokKeyStore(context)
    private val localTranslator = PluginLocalTranslationEngine(context)
    private val aiClient = AiTextClient()
    private val voiceClient = AiVoiceClient()
    private val snippetManager = SnippetManager(context)
    private val controller = AiInlinePanelController(
        scope, keyStore, localTranslator, aiClient,
        autoFallbackToAiForTranslation = { context.prefs().getBoolean(PREF_AI_TRANSLATE_FALLBACK, false) }
    )

    private var activeMode: AiActionMode = AiActionMode.TRANSLATE
    private var lastTone: TonePreset = TonePreset.FORMAL
    private var lastSourceLangCode: String = "auto"
    private var lastTargetLangCode: String = "en"
    private var lastTargetLangName: String = "English"
    private var lastAssistPreset: AiPromptPreset = DefaultAiPresets.assistPresets.first()
    private var lastCustomPrompt: String? = null
    private val promptBuffer = StringBuilder()

    private var pendingUndo: AiUndoRecord? = null
    private var pendingAutocorrectUndo: String? = null
    private var dismissedSelectionSpanKey: String? = null
    private var isShowingAiSelectionStrip: Boolean = false
    private var isShowingUndoStrip: Boolean = false
    private var isShowingAutocorrectUndoStrip: Boolean = false

    private var voiceRecorder: WhisperAudioRecorder? = null
    private var voiceTimerJob: Job? = null
    @Volatile
    private var voiceSeconds: Int = 0
    private var selectedVoiceLang: String = "auto"

    var isPromptCaptureActive: Boolean = false
        private set

    init {
        scope.launch {
            controller.uiState.collect { state ->
                val panel = if (state is AiPanelUiState.Hidden) {
                    KeyboardSwitcher.getInstance().aiInlinePanelViewOrNull
                } else {
                    KeyboardSwitcher.getInstance().ensureAiInlinePanelView()
                } ?: return@collect
                panel.render(activeMode, state)
                panel.updateTranslateDirection(lastSourceLangCode, lastTargetLangCode)
                panel.updatePromptBar(promptBuffer.toString(), isPromptCaptureActive)
            }
        }
    }

    fun isPanelVisible(): Boolean = controller.uiState.value !is AiPanelUiState.Hidden

    fun toggleOrOpen(mode: AiActionMode) {
        val current = controller.uiState.value
        if (current !is AiPanelUiState.Hidden && activeMode == mode) {
            dismiss()
            return
        }
        openMode(mode)
    }

    private fun openMode(mode: AiActionMode) {
        activeMode = mode
        isPromptCaptureActive = false
        pendingAutocorrectUndo = null
        isShowingAiSelectionStrip = false
        val panel = ensurePanelAndCallbacks() ?: return

        when (mode) {
            AiActionMode.ASSIST -> {
                isPromptCaptureActive = true
                panel.updatePromptBar(promptBuffer.toString(), true)
                controller.showIdle(mode, connectionProvider())
            }
            AiActionMode.VOICE -> {
                promptBuffer.clear()
                panel.updatePromptBar("", false)
                startVoiceRecording()
            }
            AiActionMode.SNIPPETS -> {
                promptBuffer.clear()
                panel.updatePromptBar("", false)
                controller.showIdle(mode, connectionProvider())
            }
            else -> {
                promptBuffer.clear()
                panel.updatePromptBar("", false)
                runCurrent(forceAiTranslation = false)
            }
        }
        if (isPanelVisible()) {
            onRestoreNeutralStrip()
        }
    }

    private fun openToneQuickAction(tone: TonePreset) {
        lastTone = tone
        openMode(AiActionMode.TONE)
    }

    private fun openAssistPresetQuickAction(presetId: String) {
        val preset = DefaultAiPresets.assistPresets.firstOrNull { it.id == presetId }
            ?: DefaultAiPresets.assistPresets.first()
        lastAssistPreset = preset
        openMode(AiActionMode.ASSIST)
        runCurrent(forceAiTranslation = false, presetOverride = preset)
    }

    private fun ensurePanelAndCallbacks(): AiInlinePanelView? {
        val panel = KeyboardSwitcher.getInstance().ensureAiInlinePanelView() ?: return null
        panel.setCallbacks(object : AiInlinePanelView.Callbacks {
            override fun onSwitchMode(mode: AiActionMode) = openMode(mode)
            override fun onSelectTone(tone: TonePreset) {
                lastTone = tone
                runCurrent(forceAiTranslation = false)
            }
            override fun onSelectTranslateTarget(langCode: String, langName: String) {
                lastTargetLangCode = langCode
                lastTargetLangName = langName
                runCurrent(forceAiTranslation = false)
            }
            override fun onSwapTranslateDirection() {
                val targetMap = DefaultAiPresets.translateTargets.toMap()
                val oldSrc = lastSourceLangCode
                val oldTarget = lastTargetLangCode
                if (oldSrc == "auto") {
                    lastSourceLangCode = oldTarget
                    lastTargetLangCode = if (oldTarget == "fa") "en" else "fa"
                } else {
                    lastSourceLangCode = oldTarget
                    lastTargetLangCode = oldSrc
                }
                lastTargetLangName = targetMap[lastTargetLangCode] ?: lastTargetLangCode.uppercase()
                ensurePanelAndCallbacks()?.updateTranslateDirection(lastSourceLangCode, lastTargetLangCode)
                runCurrent(forceAiTranslation = false)
            }
            override fun onRunAssistPreset(preset: AiPromptPreset) {
                lastAssistPreset = preset
                runCurrent(forceAiTranslation = false, presetOverride = preset)
            }
            override fun onTogglePromptInput(active: Boolean) {
                isPromptCaptureActive = active
                ensurePanelAndCallbacks()?.updatePromptBar(promptBuffer.toString(), active)
            }
            override fun onClearPromptInput() {
                promptBuffer.clear()
                lastCustomPrompt = null
                ensurePanelAndCallbacks()?.updatePromptBar("", isPromptCaptureActive)
            }
            override fun onRunTypedPrompt() = submitTypedPrompt()
            override fun onToggleMarkdownStrip() = controller.toggleStripMarkdown()
            override fun onRetry(forceAiTranslation: Boolean) {
                if (activeMode == AiActionMode.VOICE) startVoiceRecording() else runCurrent(forceAiTranslation)
            }
            override fun onApplyPreview() {
                isPromptCaptureActive = false
                val record = controller.applyPreview(connectionProvider(), onReplacementApplied)
                if (record != null) {
                    pendingUndo = record
                    pendingAutocorrectUndo = null
                    dismissedSelectionSpanKey = null
                    onRestoreNeutralStrip()
                }
            }
            override fun onInsertPreview() {
                isPromptCaptureActive = false
                val record = controller.insertPreview(connectionProvider(), onReplacementApplied)
                if (record != null) {
                    pendingUndo = record
                    pendingAutocorrectUndo = null
                    dismissedSelectionSpanKey = null
                    onRestoreNeutralStrip()
                }
            }
            override fun onOpenSettings() {
                dismiss()
                SettingsDestination.navigateTo(SettingsDestination.AiAssistant)
                context.startActivity(Intent(context, SettingsActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
            override fun onClose() = dismiss()
            override fun onSelectSnippet(snippet: TextSnippet) {
                val snapshot = RichInputConnectionTextHelper.captureOrEmptyForAssist(connectionProvider())
                val resolved = snippetManager.resolvePlaceholders(snippet.expansion)
                controller.showDirectPreview(
                    mode = AiActionMode.SNIPPETS,
                    snapshot = snapshot,
                    resultText = resolved,
                    engineLabel = "Snippet: ${snippet.shortcut}"
                )
            }
            override fun onSelectVoiceLanguage(langCode: String) {
                selectedVoiceLang = langCode
                context.prefs().edit { putString(PREF_VOICE_LANGUAGE, langCode) }
            }
            override fun onStopVoiceRecording() {
                stopVoiceRecordingAndTranscribe()
            }
        })
        return panel
    }

    fun getExternalStripView(settingsValues: SettingsValues, isRtlLanguage: Boolean): View? {
        if (isPanelVisible()) {
            isShowingUndoStrip = false
            isShowingAutocorrectUndoStrip = false
            isShowingAiSelectionStrip = false
            return null
        }
        val colors = settingsValues.mColors

        if (pendingAutocorrectUndo != null) {
            val orig = pendingAutocorrectUndo.orEmpty()
            isShowingAutocorrectUndoStrip = true
            isShowingUndoStrip = false
            isShowingAiSelectionStrip = false
            return AiStripQuickBarBuilder.buildAutocorrectUndoChipBar(
                context = context,
                colors = colors,
                originalWord = orig,
                onUndo = {
                    pendingAutocorrectUndo = null
                    isShowingAutocorrectUndoStrip = false
                    onRevertAutoCorrection()
                    onRestoreNeutralStrip()
                },
                onDismiss = {
                    pendingAutocorrectUndo = null
                    isShowingAutocorrectUndoStrip = false
                    onRestoreNeutralStrip()
                }
            )
        }
        isShowingAutocorrectUndoStrip = false

        if (pendingUndo != null) {
            isShowingUndoStrip = true
            isShowingAiSelectionStrip = false
            return AiStripQuickBarBuilder.buildUndoChipBar(
                context = context,
                colors = colors,
                onUndo = {
                    val rec = pendingUndo
                    pendingUndo = null
                    isShowingUndoStrip = false
                    if (rec != null) {
                        RichInputConnectionTextHelper.applyUndo(connectionProvider(), rec, onReplacementApplied)
                    }
                    onRestoreNeutralStrip()
                },
                onDismiss = {
                    pendingUndo = null
                    isShowingUndoStrip = false
                    onRestoreNeutralStrip()
                }
            )
        }
        isShowingUndoStrip = false

        val conn = connectionProvider()
        val selStart = conn.expectedSelectionStart
        val selEnd = conn.expectedSelectionEnd
        val selected = conn.getSelectedText(0)?.toString()
        if (!selected.isNullOrBlank()) {
            val spanKey = "$selStart:$selEnd:${selected.length}"
            if (dismissedSelectionSpanKey != spanKey) {
                isShowingAiSelectionStrip = true
                return AiStripQuickBarBuilder.buildSelectionQuickBar(
                    context = context,
                    colors = colors,
                    isRtl = isRtlLanguage,
                    onTranslate = { openMode(AiActionMode.TRANSLATE) },
                    onGrammar = { openMode(AiActionMode.GRAMMAR) },
                    onFormal = { openToneQuickAction(TonePreset.FORMAL) },
                    onExplain = { openAssistPresetQuickAction("explain") },
                    onCopy = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("HeliBoard", selected))
                        dismissedSelectionSpanKey = spanKey
                        isShowingAiSelectionStrip = false
                        onRestoreNeutralStrip()
                    },
                    onDismiss = {
                        dismissedSelectionSpanKey = spanKey
                        isShowingAiSelectionStrip = false
                        onRestoreNeutralStrip()
                    }
                )
            }
        }
        isShowingAiSelectionStrip = false
        return null
    }

    fun onEditorSelectionChanged(newSelStart: Int, newSelEnd: Int, settingsValues: SettingsValues) {
        if (newSelStart == newSelEnd) {
            dismissedSelectionSpanKey = null
            if (isShowingAiSelectionStrip) {
                isShowingAiSelectionStrip = false
                onRestoreNeutralStrip()
            }
        } else if (!isPanelVisible() && !settingsValues.mInputAttributes.mIsPasswordField) {
            onRestoreNeutralStrip()
        }
    }

    fun showAutocorrectUndoChip(originalWord: String) {
        pendingAutocorrectUndo = originalWord
        onRestoreNeutralStrip()
    }

    fun clearPendingUndoOnTyping(event: Event) {
        val code = event.keyCode
        when (code) {
            KeyCode.SHIFT, KeyCode.CAPS_LOCK, KeyCode.ALPHA, KeyCode.SYMBOL, KeyCode.SYMBOL_ALPHA,
            KeyCode.NUMPAD, KeyCode.DPAD, KeyCode.SETTINGS, KeyCode.CTRL, KeyCode.CTRL_LOCK,
            KeyCode.ALT, KeyCode.ALT_LOCK, KeyCode.FN, KeyCode.FN_LOCK,
            KeyCode.AI_GRAMMAR, KeyCode.AI_TONE, KeyCode.AI_TRANSLATE, KeyCode.AI_ASSIST, KeyCode.AI_SNIPPETS, KeyCode.AI_SCREEN_SCAN -> return
        }
        var needsRestore = false
        if (pendingAutocorrectUndo != null) {
            pendingAutocorrectUndo = null
            needsRestore = true
        }
        if (pendingUndo != null) {
            pendingUndo = null
            needsRestore = true
        }
        if (needsRestore) onRestoreNeutralStrip()
    }

    fun interceptKeyEvent(event: Event): Boolean {
        if (!isPanelVisible() || !isPromptCaptureActive) return false
        val cp = event.codePoint
        val code = event.keyCode
        when (code) {
            KeyCode.SHIFT, KeyCode.CAPS_LOCK, KeyCode.ALPHA, KeyCode.SYMBOL, KeyCode.SYMBOL_ALPHA,
            KeyCode.NUMPAD, KeyCode.DPAD, KeyCode.SETTINGS, KeyCode.CTRL, KeyCode.CTRL_LOCK,
            KeyCode.ALT, KeyCode.ALT_LOCK, KeyCode.FN, KeyCode.FN_LOCK,
            KeyCode.AI_GRAMMAR, KeyCode.AI_TONE, KeyCode.AI_TRANSLATE, KeyCode.AI_ASSIST, KeyCode.AI_SNIPPETS, KeyCode.AI_SCREEN_SCAN -> return false
        }
        val panel = KeyboardSwitcher.getInstance().aiInlinePanelViewOrNull
        return when {
            cp == Constants.CODE_ENTER || code == Constants.CODE_ENTER || code == KeyCode.SHIFT_ENTER ||
                code == KeyCode.ACTION_NEXT || code == KeyCode.ACTION_PREVIOUS -> { submitTypedPrompt(); true }
            code == KeyCode.ESCAPE -> { isPromptCaptureActive = false; panel?.updatePromptBar(promptBuffer.toString(), false); true }
            code == KeyCode.DELETE -> {
                if (promptBuffer.isNotEmpty()) {
                    val lastCp = Character.codePointBefore(promptBuffer, promptBuffer.length)
                    promptBuffer.delete(promptBuffer.length - Character.charCount(lastCp), promptBuffer.length)
                    panel?.updatePromptBar(promptBuffer.toString(), true)
                }
                true
            }
            code == KeyCode.DELETE_WORD -> {
                val trimmed = promptBuffer.toString().trimEnd()
                val idx = trimmed.lastIndexOf(' ')
                promptBuffer.setLength(if (idx >= 0) idx + 1 else 0)
                panel?.updatePromptBar(promptBuffer.toString(), true)
                true
            }
            cp == Constants.CODE_SPACE || code == Constants.CODE_SPACE -> {
                promptBuffer.append(' ')
                panel?.updatePromptBar(promptBuffer.toString(), true)
                true
            }
            !event.text.isNullOrEmpty() -> {
                promptBuffer.append(event.text)
                panel?.updatePromptBar(promptBuffer.toString(), true)
                true
            }
            cp > 0 -> {
                promptBuffer.append(StringUtils.newSingleCodePointString(cp))
                panel?.updatePromptBar(promptBuffer.toString(), true)
                true
            }
            else -> false
        }
    }

    private fun submitTypedPrompt() {
        val typed = promptBuffer.toString().trim()
        isPromptCaptureActive = false
        KeyboardSwitcher.getInstance().aiInlinePanelViewOrNull?.updatePromptBar(promptBuffer.toString(), false)
        if (typed.isNotEmpty()) {
            lastCustomPrompt = typed
            runCurrent(false, presetOverride = AiPromptPreset("custom", "Custom", typed, AiAssistOutputType.REWRITE))
        } else {
            lastCustomPrompt = null
            runCurrent(false, presetOverride = lastAssistPreset)
        }
    }

    private fun runCurrent(forceAiTranslation: Boolean, presetOverride: AiPromptPreset? = null) {
        val preset = presetOverride ?: lastAssistPreset
        val instruction = if (activeMode == AiActionMode.ASSIST) {
            lastCustomPrompt?.takeIf { presetOverride == null && it.isNotBlank() } ?: preset.instruction
        } else {
            preset.instruction
        }
        val outType = if (activeMode == AiActionMode.ASSIST) preset.outputType else AiAssistOutputType.REWRITE
        val beforeCursor = activeMode == AiActionMode.ASSIST && preset.captureBeforeCursor
        controller.execute(
            mode = activeMode,
            connection = connectionProvider(),
            tone = lastTone,
            customInstruction = instruction,
            outputType = outType,
            captureBeforeCursor = beforeCursor,
            sourceLang = lastSourceLangCode,
            targetLangCode = lastTargetLangCode,
            targetLangName = lastTargetLangName,
            forceAiTranslation = forceAiTranslation
        )
    }

    fun isWhisperVoiceEnabled(): Boolean =
        context.prefs().getBoolean(PREF_WHISPER_VOICE, true)

    fun startVoiceRecording() {
        if (!voiceClient.isConfigured(keyStore)) {
            controller.setError(
                AiActionMode.VOICE,
                null,
                context.getString(helium314.keyboard.latin.R.string.ai_voice_missing_key)
            )
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            controller.setError(
                AiActionMode.VOICE,
                null,
                context.getString(helium314.keyboard.latin.R.string.ai_voice_permission_required)
            )
            val intent = Intent(context, VoicePermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return
        }
        stopVoiceRecording(discard = true)
        voiceSeconds = 0
        controller.setVoiceRecording(0, 0f)
        val recorder = WhisperAudioRecorder { amp ->
            scope.launch {
                if (voiceRecorder != null) {
                    controller.setVoiceRecording(voiceSeconds, amp)
                }
            }
        }
        voiceRecorder = recorder
        if (recorder.start(scope)) {
            voiceTimerJob = scope.launch {
                while (isActive) {
                    delay(1000L)
                    voiceSeconds++
                    if (voiceRecorder != null) {
                        controller.setVoiceRecording(voiceSeconds, 0f)
                    }
                    if (voiceSeconds >= 60) {
                        stopVoiceRecordingAndTranscribe()
                        break
                    }
                }
            }
        } else {
            voiceRecorder = null
            controller.setError(AiActionMode.VOICE, null, "Failed to initialize microphone.")
        }
    }

    fun stopVoiceRecording(discard: Boolean = false): ByteArray? {
        voiceTimerJob?.cancel()
        voiceTimerJob = null
        val recorder = voiceRecorder ?: return null
        voiceRecorder = null
        val wav = recorder.stop()
        return if (discard) null else wav
    }

    fun stopVoiceRecordingAndTranscribe() {
        val wav = stopVoiceRecording(discard = false)
        if (wav == null || wav.isEmpty()) {
            controller.setError(AiActionMode.VOICE, null, "No audio recorded.")
            return
        }
        controller.setVoiceTranscribing("Transcribing with Whisper…")
        scope.launch {
            val lang = selectedVoiceLang.takeIf { it != "auto" }
                ?: context.prefs().getString(PREF_VOICE_LANGUAGE, null)
            val res = voiceClient.transcribe(keyStore, wav, lang)
            val snapshot = RichInputConnectionTextHelper.captureOrEmptyForAssist(connectionProvider())
            when (res) {
                is AiVoiceResult.Success -> {
                    controller.showDirectPreview(
                        mode = AiActionMode.VOICE,
                        snapshot = snapshot,
                        resultText = res.text,
                        engineLabel = res.providerLabel
                    )
                }
                is AiVoiceResult.Error -> {
                    controller.setError(AiActionMode.VOICE, snapshot, res.message)
                }
            }
        }
    }

    fun dismiss() {
        val wasOpen = isPanelVisible()
        stopVoiceRecording(discard = true)
        isPromptCaptureActive = false
        controller.dismiss()
        KeyboardSwitcher.getInstance().aiInlinePanelViewOrNull?.render(activeMode, AiPanelUiState.Hidden)
        if (wasOpen) onRestoreNeutralStrip()
    }

    fun destroy() {
        pendingUndo = null
        pendingAutocorrectUndo = null
        dismiss()
        scope.cancel()
    }

    companion object {
        const val PREF_AI_TRANSLATE_FALLBACK = "pref_ai_translate_fallback"
        const val PREF_WHISPER_VOICE = "pref_whisper_voice"
        const val PREF_VOICE_LANGUAGE = "pref_voice_language"
    }
}
