// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.ui

import helium314.keyboard.latin.RichInputConnection
import helium314.keyboard.latin.ai.editor.EditorTextSnapshot
import helium314.keyboard.latin.ai.editor.RichInputConnectionTextHelper
import helium314.keyboard.latin.ai.model.AiActionMode
import helium314.keyboard.latin.ai.model.DefaultAiPresets
import helium314.keyboard.latin.ai.model.TonePreset
import helium314.keyboard.latin.ai.network.AiCallResult
import helium314.keyboard.latin.ai.network.AiTextClient
import helium314.keyboard.latin.ai.security.AiProviderType
import helium314.keyboard.latin.ai.security.ByokKeyStore
import helium314.keyboard.latin.ai.translate.LocalTranslationEngine
import helium314.keyboard.latin.ai.translate.LocalTranslationResult
import helium314.keyboard.latin.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AiPanelUiState {
    data object Hidden : AiPanelUiState
    data class ReadyPrompt(val mode: AiActionMode) : AiPanelUiState
    data class Loading(val mode: AiActionMode, val sourceText: String, val statusLabel: String) : AiPanelUiState
    data class Preview(val mode: AiActionMode, val snapshot: EditorTextSnapshot, val resultText: String, val engineLabel: String) : AiPanelUiState
    data class Error(val mode: AiActionMode, val snapshot: EditorTextSnapshot?, val message: String, val showAiFallbackButton: Boolean = false) : AiPanelUiState
}

class AiInlinePanelController(
    private val scope: CoroutineScope,
    private val keyStore: ByokKeyStore,
    private val localTranslator: LocalTranslationEngine,
    private val aiClient: AiTextClient,
    private val autoFallbackToAiForTranslation: () -> Boolean
) {
    private val _uiState = MutableStateFlow<AiPanelUiState>(AiPanelUiState.Hidden)
    val uiState: StateFlow<AiPanelUiState> = _uiState.asStateFlow()
    private var activeJob: Job? = null

    fun showIdle(mode: AiActionMode) { activeJob?.cancel(); _uiState.value = AiPanelUiState.ReadyPrompt(mode) }

    fun execute(
        mode: AiActionMode, connection: RichInputConnection, tone: TonePreset = TonePreset.FORMAL,
        customInstruction: String? = null, sourceLang: String = "auto", targetLangCode: String = "en",
        targetLangName: String = "English", forceAiTranslation: Boolean = false
    ) {
        activeJob?.cancel()
        val snapshot = RichInputConnectionTextHelper.captureTargetText(connection)
        if (snapshot == null) {
            _uiState.value = AiPanelUiState.Error(mode, null, "Select text or type a sentence first.")
            return
        }
        activeJob = scope.launch {
            if (mode == AiActionMode.TRANSLATE && !forceAiTranslation) {
                _uiState.value = AiPanelUiState.Loading(mode, snapshot.text, "Translating offline…")
                when (val local = localTranslator.translate(snapshot.text, sourceLang, targetLangCode)) {
                    is LocalTranslationResult.Success -> {
                        _uiState.value = AiPanelUiState.Preview(mode, snapshot, local.text, local.engineName)
                        return@launch
                    }
                    is LocalTranslationResult.Unavailable, is LocalTranslationResult.Failed -> {
                        if (!autoFallbackToAiForTranslation()) {
                            val reason = (local as? LocalTranslationResult.Unavailable)?.reason ?: (local as LocalTranslationResult.Failed).reason
                            _uiState.value = AiPanelUiState.Error(mode, snapshot, reason, showAiFallbackButton = true)
                            return@launch
                        }
                    }
                }
            }
            val config = keyStore.getConfig()
            val isLocal = config.provider == AiProviderType.CUSTOM_OPENAI && (config.baseUrl.contains("127.0.0.1") || config.baseUrl.contains("localhost"))
            if (Settings.getValues().mIncognitoModeEnabled && !isLocal) {
                _uiState.value = AiPanelUiState.Error(mode, snapshot, "Cloud AI is disabled in Incognito mode.")
                return@launch
            }
            _uiState.value = AiPanelUiState.Loading(mode, snapshot.text, "Running ${config.provider.name}…")
            val prompt = DefaultAiPresets.buildSystemPrompt(mode, tone, customInstruction, targetLangName)
            when (val res = aiClient.generate(config, prompt, snapshot.text)) {
                is AiCallResult.Success -> _uiState.value = AiPanelUiState.Preview(mode, snapshot, res.text, res.providerLabel)
                is AiCallResult.Error -> _uiState.value = AiPanelUiState.Error(mode, snapshot, res.message)
            }
        }
    }

    fun applyPreview(connection: RichInputConnection, onComposerReset: () -> Unit): Boolean {
        val state = _uiState.value as? AiPanelUiState.Preview ?: return false
        RichInputConnectionTextHelper.applyReplacement(connection, state.snapshot, state.resultText, onComposerReset)
        dismiss(); return true
    }

    fun insertPreview(connection: RichInputConnection, onComposerReset: () -> Unit): Boolean {
        val state = _uiState.value as? AiPanelUiState.Preview ?: return false
        RichInputConnectionTextHelper.applyInsert(connection, state.snapshot, state.resultText, onComposerReset)
        dismiss(); return true
    }

    fun dismiss() { activeJob?.cancel(); activeJob = null; _uiState.value = AiPanelUiState.Hidden }
}
