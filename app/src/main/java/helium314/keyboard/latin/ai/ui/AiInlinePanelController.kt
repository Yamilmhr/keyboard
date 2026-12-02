// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.ui

import android.os.SystemClock
import helium314.keyboard.latin.RichInputConnection
import helium314.keyboard.latin.ai.editor.AiUndoRecord
import helium314.keyboard.latin.ai.editor.EditorTextSnapshot
import helium314.keyboard.latin.ai.editor.RichInputConnectionTextHelper
import helium314.keyboard.latin.ai.model.AiActionMode
import helium314.keyboard.latin.ai.model.AiAssistOutputType
import helium314.keyboard.latin.ai.model.AiTextSanitizer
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
    data class ReadyPrompt(val mode: AiActionMode, val isEmptyField: Boolean = false) : AiPanelUiState
    data class Loading(val mode: AiActionMode, val sourceText: String, val statusLabel: String) : AiPanelUiState
    data class Streaming(
        val mode: AiActionMode,
        val snapshot: EditorTextSnapshot,
        val partialText: String,
        val statusLabel: String,
        val engineLabel: String
    ) : AiPanelUiState
    data class Preview(
        val mode: AiActionMode,
        val snapshot: EditorTextSnapshot,
        val rawResultText: String,
        val cleanResultText: String,
        val engineLabel: String,
        val outputType: AiAssistOutputType = AiAssistOutputType.REWRITE,
        val stripMarkdownEnabled: Boolean = true,
        val hasMarkdownInRaw: Boolean = false
    ) : AiPanelUiState {
        val activeText: String get() = if (stripMarkdownEnabled) cleanResultText else rawResultText
    }
    data class VoiceRecording(val seconds: Int = 0, val amplitude: Float = 0f) : AiPanelUiState
    data class VoiceTranscribing(val statusLabel: String = "Transcribing with Whisper…") : AiPanelUiState
    data class Error(
        val mode: AiActionMode,
        val snapshot: EditorTextSnapshot?,
        val message: String,
        val showAiFallbackButton: Boolean = false
    ) : AiPanelUiState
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

    fun showIdle(mode: AiActionMode, connection: RichInputConnection? = null) {
        activeJob?.cancel()
        val isEmpty = connection != null && RichInputConnectionTextHelper.captureTargetText(connection) == null
        _uiState.value = AiPanelUiState.ReadyPrompt(mode, isEmptyField = isEmpty)
    }

    fun execute(
        mode: AiActionMode,
        connection: RichInputConnection,
        tone: TonePreset = TonePreset.FORMAL,
        customInstruction: String? = null,
        outputType: AiAssistOutputType = AiAssistOutputType.REWRITE,
        captureBeforeCursor: Boolean = false,
        sourceLang: String = "auto",
        targetLangCode: String = "en",
        targetLangName: String = "English",
        forceAiTranslation: Boolean = false
    ) {
        activeJob?.cancel()

        val snapshot: EditorTextSnapshot? = when {
            captureBeforeCursor -> RichInputConnectionTextHelper.captureBeforeCursor(connection)
            mode == AiActionMode.ASSIST && !customInstruction.isNullOrBlank() ->
                RichInputConnectionTextHelper.captureOrEmptyForAssist(connection)
            else -> RichInputConnectionTextHelper.captureTargetText(connection)
        }

        if (snapshot == null) {
            val msg = when {
                captureBeforeCursor -> "Type something first so AI can continue it."
                mode == AiActionMode.ASSIST -> "Type a prompt to generate new text, or select/type text first."
                else -> "Select text or type a sentence first."
            }
            _uiState.value = AiPanelUiState.Error(mode, null, msg)
            return
        }

        val enginePreviewLabel: String
        activeJob = scope.launch {
            if (mode == AiActionMode.TRANSLATE && !forceAiTranslation) {
                _uiState.value = AiPanelUiState.Loading(mode, snapshot.text, "Translating offline…")
                when (val local = localTranslator.translate(snapshot.text, sourceLang, targetLangCode)) {
                    is LocalTranslationResult.Success -> {
                        emitPreview(mode, snapshot, local.text, local.engineName, outputType)
                        return@launch
                    }
                    is LocalTranslationResult.Unavailable, is LocalTranslationResult.Failed -> {
                        if (!autoFallbackToAiForTranslation()) {
                            val reason = (local as? LocalTranslationResult.Unavailable)?.reason
                                ?: (local as LocalTranslationResult.Failed).reason
                            _uiState.value = AiPanelUiState.Error(mode, snapshot, reason, showAiFallbackButton = true)
                            return@launch
                        }
                    }
                }
            }

            val config = keyStore.getConfig()
            val isLocal = config.provider == AiProviderType.CUSTOM_OPENAI &&
                (config.baseUrl.contains("127.0.0.1") || config.baseUrl.contains("localhost"))
            if (Settings.getValues().mIncognitoModeEnabled && !isLocal) {
                _uiState.value = AiPanelUiState.Error(mode, snapshot, "Cloud AI is disabled in Incognito mode.")
                return@launch
            }

            enginePreviewLabel = "${config.provider.name} · ${config.model}"
            _uiState.value = AiPanelUiState.Loading(mode, snapshot.text, "Connecting to ${config.provider.name}…")

            val systemPrompt = DefaultAiPresets.buildSystemPrompt(
                mode = mode,
                tone = tone,
                customInstruction = customInstruction,
                targetLanguageName = targetLangName,
                outputType = outputType,
                isEmptyGeneration = snapshot.isEmptyGeneration
            )
            val userPayload = DefaultAiPresets.buildUserMessage(
                sourceText = snapshot.text,
                isEmptyGeneration = snapshot.isEmptyGeneration,
                customInstruction = customInstruction
            )

            var lastEmitMs = 0L
            var currentStatus = "Connecting…"
            val res = aiClient.generateStream(
                config = config,
                systemInstruction = systemPrompt,
                userText = userPayload,
                onStatus = { status ->
                    currentStatus = status
                    val cur = _uiState.value
                    if (cur is AiPanelUiState.Loading) {
                        _uiState.value = cur.copy(statusLabel = status)
                    } else if (cur is AiPanelUiState.Streaming) {
                        _uiState.value = cur.copy(statusLabel = status)
                    }
                },
                onPartial = { partial ->
                    val now = SystemClock.uptimeMillis()
                    if (now - lastEmitMs >= 45L) {
                        lastEmitMs = now
                        val cleanPartial = AiTextSanitizer.stripMarkdown(partial)
                        _uiState.value = AiPanelUiState.Streaming(
                            mode = mode,
                            snapshot = snapshot,
                            partialText = cleanPartial.ifBlank { partial },
                            statusLabel = currentStatus,
                            engineLabel = enginePreviewLabel
                        )
                    }
                }
            )

            when (res) {
                is AiCallResult.Success -> emitPreview(mode, snapshot, res.text, res.providerLabel, outputType)
                is AiCallResult.Error -> _uiState.value = AiPanelUiState.Error(mode, snapshot, res.message)
            }
        }
    }

    private fun emitPreview(
        mode: AiActionMode,
        snapshot: EditorTextSnapshot,
        rawText: String,
        engineLabel: String,
        outputType: AiAssistOutputType
    ) {
        val hasMd = AiTextSanitizer.hasMarkdown(rawText)
        val cleaned = if (hasMd) AiTextSanitizer.stripMarkdown(rawText) else rawText.trim()
        _uiState.value = AiPanelUiState.Preview(
            mode = mode,
            snapshot = snapshot,
            rawResultText = rawText.trim(),
            cleanResultText = cleaned,
            engineLabel = engineLabel,
            outputType = outputType,
            stripMarkdownEnabled = true,
            hasMarkdownInRaw = hasMd
        )
    }

    fun toggleStripMarkdown() {
        val state = _uiState.value as? AiPanelUiState.Preview ?: return
        _uiState.value = state.copy(stripMarkdownEnabled = !state.stripMarkdownEnabled)
    }

    fun applyPreview(connection: RichInputConnection, onComposerReset: () -> Unit): AiUndoRecord? {
        val state = _uiState.value as? AiPanelUiState.Preview ?: return null
        val record = RichInputConnectionTextHelper.applyReplacement(connection, state.snapshot, state.activeText, onComposerReset)
        dismiss()
        return record
    }

    fun insertPreview(connection: RichInputConnection, onComposerReset: () -> Unit): AiUndoRecord? {
        val state = _uiState.value as? AiPanelUiState.Preview ?: return null
        val record = RichInputConnectionTextHelper.applyInsert(connection, state.snapshot, state.activeText, onComposerReset)
        dismiss()
        return record
    }

    fun setError(mode: AiActionMode, snapshot: EditorTextSnapshot?, message: String) {
        _uiState.value = AiPanelUiState.Error(mode, snapshot, message)
    }

    fun setVoiceRecording(seconds: Int, amplitude: Float) {
        _uiState.value = AiPanelUiState.VoiceRecording(seconds, amplitude)
    }

    fun setVoiceTranscribing(label: String = "Transcribing with Whisper…") {
        _uiState.value = AiPanelUiState.VoiceTranscribing(label)
    }

    fun showDirectPreview(
        mode: AiActionMode,
        snapshot: EditorTextSnapshot,
        resultText: String,
        engineLabel: String,
        outputType: AiAssistOutputType = AiAssistOutputType.REWRITE
    ) {
        val hasMd = AiTextSanitizer.hasMarkdown(resultText)
        val clean = if (hasMd) AiTextSanitizer.stripMarkdown(resultText) else resultText
        _uiState.value = AiPanelUiState.Preview(
            mode = mode,
            snapshot = snapshot,
            rawResultText = resultText,
            cleanResultText = clean,
            engineLabel = engineLabel,
            outputType = outputType,
            stripMarkdownEnabled = true,
            hasMarkdownInRaw = hasMd
        )
    }

    fun dismiss() {
        activeJob?.cancel()
        activeJob = null
        _uiState.value = AiPanelUiState.Hidden
    }
}
