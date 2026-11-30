// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.model

enum class AiActionMode { GRAMMAR, TONE, TRANSLATE, ASSIST }

enum class TonePreset(val id: String, val label: String, val instruction: String) {
    FORMAL("formal", "Formal", "Rewrite in a polite, formal, professional tone."),
    CASUAL("casual", "Casual", "Rewrite in a relaxed, natural conversational tone."),
    FRIENDLY("friendly", "Friendly", "Rewrite in a warm, friendly tone."),
    SHORT("short", "Short", "Rewrite concisely while keeping the core meaning.")
}

data class AiPromptPreset(val id: String, val label: String, val instruction: String)

object DefaultAiPresets {
    val assistPresets = listOf(
        AiPromptPreset("clarify", "Clarify", "Improve clarity and flow while preserving language and meaning."),
        AiPromptPreset("expand", "Expand", "Expand briefly into a clear, well-structured message."),
        AiPromptPreset("reply", "Polite Reply", "Write a polite, concise reply to this message."),
        AiPromptPreset("bullets", "Bullets", "Summarize into concise bullet points.")
    )
    val translateTargets = listOf("en" to "English", "fa" to "فارسی", "de" to "Deutsch", "ar" to "العربية")

    fun buildSystemPrompt(mode: AiActionMode, tone: TonePreset, customInstruction: String?, targetLanguageName: String?): String = buildString {
        appendLine("You are an inline keyboard writing assistant.")
        appendLine("Return ONLY the final transformed text. No quotes, no markdown fences, no commentary.")
        appendLine("Preserve the original language (including Persian/Farsi ZWNJ half-spaces) unless translation is requested.")
        when (mode) {
            AiActionMode.GRAMMAR -> append("Task: Fix spelling, grammar, and punctuation minimally while keeping the author's voice.")
            AiActionMode.TONE -> append("Task: ${tone.instruction}")
            AiActionMode.TRANSLATE -> append("Task: Translate naturally and accurately into ${targetLanguageName ?: "English"}.")
            AiActionMode.ASSIST -> append("Task: ${customInstruction?.takeIf { it.isNotBlank() } ?: "Improve clarity and phrasing."}")
        }
    }
}
