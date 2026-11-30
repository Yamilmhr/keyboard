// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai

import android.content.Context
import android.content.Intent
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.RichInputConnection
import helium314.keyboard.latin.ai.model.AiActionMode
import helium314.keyboard.latin.ai.model.DefaultAiPresets
import helium314.keyboard.latin.ai.model.TonePreset
import helium314.keyboard.latin.ai.network.AiTextClient
import helium314.keyboard.latin.ai.security.ByokKeyStore
import helium314.keyboard.latin.ai.translate.PluginLocalTranslationEngine
import helium314.keyboard.latin.ai.ui.AiInlinePanelController
import helium314.keyboard.latin.ai.ui.AiInlinePanelView
import helium314.keyboard.latin.ai.ui.AiPanelUiState
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AiSessionManager(
    private val context: Context,
    private val connectionProvider: () -> RichInputConnection,
    private val onReplacementApplied: () -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val keyStore = ByokKeyStore(context)
    private val localTranslator = PluginLocalTranslationEngine(context)
    private val aiClient = AiTextClient()
    private val controller = AiInlinePanelController(
        scope, keyStore, localTranslator, aiClient,
        autoFallbackToAiForTranslation = { context.prefs().getBoolean(PREF_AI_TRANSLATE_FALLBACK, false) }
    )

    private var activeMode: AiActionMode = AiActionMode.TRANSLATE
    private var lastTone: TonePreset = TonePreset.FORMAL
    private var lastSourceLangCode: String = "auto"
    private var lastTargetLangCode: String = "en"
    private var lastTargetLangName: String = "English"
    private var lastAssistPreset: String = DefaultAiPresets.assistPresets.first().instruction
    private val promptBuffer = StringBuilder()
    var isPromptCaptureActive: Boolean = false
        private set

    init {
        scope.launch {
            controller.uiState.collect { state ->
                val panel = KeyboardSwitcher.getInstance().aiInlinePanelViewOrNull ?: return@collect
                panel.render(activeMode, state)
                panel.updateTranslateDirection(lastSourceLangCode, lastTargetLangCode)
                panel.updatePromptBar(promptBuffer.toString(), isPromptCaptureActive)
            }
        }
    }

    fun toggleOrOpen(mode: AiActionMode) {
        val current = controller.uiState.value
        if (current !is AiPanelUiState.Hidden && activeMode == mode) { dismiss(); return }
        openMode(mode)
    }

    private fun openMode(mode: AiActionMode) {
        activeMode = mode; isPromptCaptureActive = false
        val panel = KeyboardSwitcher.getInstance().ensureAiInlinePanelView() ?: return
        panel.setCallbacks(object : AiInlinePanelView.Callbacks {
            override fun onSwitchMode(mode: AiActionMode) = openMode(mode)
            override fun onSelectTone(tone: TonePreset) { isPromptCaptureActive = false; lastTone = tone; runCurrent(false, null) }
            override fun onSelectTranslateTarget(langCode: String, langName: String) {
                isPromptCaptureActive = false; lastSourceLangCode = "auto"; lastTargetLangCode = langCode; lastTargetLangName = langName; runCurrent(false, null)
            }
            override fun onSwapTranslateDirection() {
                isPromptCaptureActive = false
                val curSrc = if (lastSourceLangCode == "auto") (if (lastTargetLangCode == "fa") "en" else "fa") else lastSourceLangCode
                lastSourceLangCode = lastTargetLangCode; lastTargetLangCode = curSrc
                lastTargetLangName = DefaultAiPresets.translateTargets.firstOrNull { it.first == curSrc }?.second ?: if (curSrc == "fa") "فارسی" else "English"
                panel.updateTranslateDirection(lastSourceLangCode, lastTargetLangCode); runCurrent(false, null)
            }
            override fun onRunAssistPreset(instruction: String) {
                isPromptCaptureActive = false; lastAssistPreset = instruction
                panel.updatePromptBar(promptBuffer.toString(), false); runCurrent(false, instruction)
            }
            override fun onTogglePromptInput(active: Boolean) { isPromptCaptureActive = active; panel.updatePromptBar(promptBuffer.toString(), active) }
            override fun onClearPromptInput() { promptBuffer.clear(); panel.updatePromptBar("", isPromptCaptureActive) }
            override fun onRunTypedPrompt() = submitTypedPrompt()
            override fun onRetry(forceAiTranslation: Boolean) = runCurrent(forceAiTranslation, promptBuffer.toString().takeIf { it.isNotBlank() } ?: lastAssistPreset)
            override fun onApplyPreview() { isPromptCaptureActive = false; controller.applyPreview(connectionProvider(), onReplacementApplied) }
            override fun onInsertPreview() { isPromptCaptureActive = false; controller.insertPreview(connectionProvider(), onReplacementApplied) }
            override fun onOpenSettings() {
                dismiss()
                context.startActivity(Intent(context, SettingsActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                SettingsDestination.navigateTo(SettingsDestination.AiAssistant)
            }
            override fun onClose() = dismiss()
        })
        if (mode == AiActionMode.ASSIST) {
            isPromptCaptureActive = true; panel.updatePromptBar(promptBuffer.toString(), true); controller.showIdle(mode)
        } else runCurrent(false, null)
    }

    fun interceptKeyEvent(event: Event): Boolean {
        if (!isPromptCaptureActive || activeMode != AiActionMode.ASSIST) return false
        val code = event.keyCode; val cp = event.codePoint
        when (code) {
            KeyCode.SHIFT, KeyCode.CAPS_LOCK, KeyCode.ALPHA, KeyCode.SYMBOL, KeyCode.SYMBOL_ALPHA,
            KeyCode.NUMPAD, KeyCode.DPAD, KeyCode.LANGUAGE_SWITCH, KeyCode.SETTINGS,
            KeyCode.AI_GRAMMAR, KeyCode.AI_TONE, KeyCode.AI_TRANSLATE, KeyCode.AI_ASSIST,
            KeyCode.TOGGLE_ONE_HANDED_MODE, KeyCode.SPLIT_LAYOUT, KeyCode.TOGGLE_FLOATING_WINDOW,
            KeyCode.CTRL, KeyCode.CTRL_LOCK, KeyCode.ALT, KeyCode.ALT_LOCK, KeyCode.FN, KeyCode.FN_LOCK -> return false
        }
        val panel = KeyboardSwitcher.getInstance().aiInlinePanelViewOrNull
        return when {
            cp == Constants.CODE_ENTER || code == Constants.CODE_ENTER || code == KeyCode.SHIFT_ENTER || code == KeyCode.ACTION_NEXT || code == KeyCode.ACTION_PREVIOUS -> { submitTypedPrompt(); true }
            code == KeyCode.ESCAPE -> { isPromptCaptureActive = false; panel?.updatePromptBar(promptBuffer.toString(), false); true }
            code == KeyCode.DELETE -> {
                if (promptBuffer.isNotEmpty()) {
                    val lastCp = Character.codePointBefore(promptBuffer, promptBuffer.length)
                    promptBuffer.delete(promptBuffer.length - Character.charCount(lastCp), promptBuffer.length)
                    panel?.updatePromptBar(promptBuffer.toString(), true)
                }; true
            }
            code == KeyCode.DELETE_WORD -> {
                val trimmed = promptBuffer.toString().trimEnd(); val idx = trimmed.lastIndexOf(' ')
                promptBuffer.setLength(if (idx >= 0) idx + 1 else 0); panel?.updatePromptBar(promptBuffer.toString(), true); true
            }
            cp == Constants.CODE_SPACE || code == Constants.CODE_SPACE -> { promptBuffer.append(' '); panel?.updatePromptBar(promptBuffer.toString(), true); true }
            !event.text.isNullOrEmpty() -> { promptBuffer.append(event.text); panel?.updatePromptBar(promptBuffer.toString(), true); true }
            cp > 0 -> { promptBuffer.append(StringUtils.newSingleCodePointString(cp)); panel?.updatePromptBar(promptBuffer.toString(), true); true }
            else -> false
        }
    }

    private fun submitTypedPrompt() {
        val effective = promptBuffer.toString().trim().ifBlank { lastAssistPreset }
        isPromptCaptureActive = false
        KeyboardSwitcher.getInstance().aiInlinePanelViewOrNull?.updatePromptBar(promptBuffer.toString(), false)
        runCurrent(false, effective)
    }

    private fun runCurrent(forceAiTranslation: Boolean, customPrompt: String?) {
        controller.execute(activeMode, connectionProvider(), lastTone, customPrompt ?: lastAssistPreset, lastSourceLangCode, lastTargetLangCode, lastTargetLangName, forceAiTranslation)
    }

    fun dismiss() { isPromptCaptureActive = false; controller.dismiss(); KeyboardSwitcher.getInstance().aiInlinePanelViewOrNull?.render(activeMode, AiPanelUiState.Hidden) }
    fun destroy() { dismiss(); scope.cancel() }
    companion object { const val PREF_AI_TRANSLATE_FALLBACK = "pref_ai_translate_fallback" }
}
