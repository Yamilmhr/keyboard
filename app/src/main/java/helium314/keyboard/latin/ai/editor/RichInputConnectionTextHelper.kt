// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.editor

import android.view.inputmethod.ExtractedTextRequest
import helium314.keyboard.latin.RichInputConnection

data class EditorTextSnapshot(
    val text: String,
    val isSelection: Boolean,
    val rangeStart: Int,
    val rangeEnd: Int,
    val fallbackCharsBefore: Int,
    val fallbackCharsAfter: Int
)

object RichInputConnectionTextHelper {
    private const val MAX_WINDOW = 2500
    private val SENTENCE_ENDS = charArrayOf('.', '!', '?', '؟', '\n')

    fun captureTargetText(connection: RichInputConnection): EditorTextSnapshot? {
        connection.finishComposingText()
        val selected = connection.getSelectedText(0)?.toString()
        if (!selected.isNullOrEmpty()) {
            return EditorTextSnapshot(selected, true, -1, -1, 0, 0)
        }
        val extracted = connection.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted?.text != null && extracted.selectionStart >= 0) {
            val full = extracted.text.toString()
            if (full.isBlank()) return null
            val offset = extracted.startOffset.coerceAtLeast(0)
            val cursor = extracted.selectionStart.coerceIn(0, full.length)
            val (rawStart, rawEnd) = findBounds(full, cursor)
            val slice = full.substring(rawStart, rawEnd)
            if (slice.isBlank()) return null
            val exactStart = rawStart + slice.takeWhile { it.isWhitespace() }.length
            val exactEnd = rawEnd - slice.takeLastWhile { it.isWhitespace() }.length
            return EditorTextSnapshot(
                full.substring(exactStart, exactEnd), false, offset + exactStart, offset + exactEnd,
                (cursor - exactStart).coerceAtLeast(0), (exactEnd - cursor).coerceAtLeast(0)
            )
        }
        val before = connection.getTextBeforeCursor(MAX_WINDOW, 0)?.toString().orEmpty()
        val after = connection.getTextAfterCursor(MAX_WINDOW, 0)?.toString().orEmpty()
        val combined = before + after
        if (combined.isBlank()) return null
        val cursor = before.length
        val (rawStart, rawEnd) = findBounds(combined, cursor)
        val slice = combined.substring(rawStart, rawEnd)
        if (slice.isBlank()) return null
        val exactStart = rawStart + slice.takeWhile { it.isWhitespace() }.length
        val exactEnd = rawEnd - slice.takeLastWhile { it.isWhitespace() }.length
        return EditorTextSnapshot(
            combined.substring(exactStart, exactEnd), false, -1, -1,
            (cursor - exactStart).coerceAtLeast(0), (exactEnd - cursor).coerceAtLeast(0)
        )
    }

    fun applyReplacement(connection: RichInputConnection, snapshot: EditorTextSnapshot, replacement: String, onComposerReset: () -> Unit) {
        connection.beginBatchEdit()
        try {
            connection.finishComposingText()
            when {
                snapshot.isSelection -> connection.commitText(replacement, 1)
                snapshot.rangeStart >= 0 && snapshot.rangeEnd >= snapshot.rangeStart -> {
                    connection.setSelection(snapshot.rangeStart, snapshot.rangeEnd)
                    connection.commitText(replacement, 1)
                }
                else -> {
                    connection.deleteTextBeforeCursor(snapshot.fallbackCharsBefore)
                    if (snapshot.fallbackCharsAfter > 0) connection.performDeleteSurroundingText(0, snapshot.fallbackCharsAfter)
                    connection.commitText(replacement, 1)
                }
            }
            onComposerReset()
        } finally {
            connection.endBatchEdit()
        }
    }

    fun applyInsert(connection: RichInputConnection, snapshot: EditorTextSnapshot, insertion: String, onComposerReset: () -> Unit) {
        connection.beginBatchEdit()
        try {
            connection.finishComposingText()
            if (snapshot.isSelection) {
                val extracted = connection.getExtractedText(ExtractedTextRequest(), 0)
                if (extracted != null && extracted.selectionEnd >= 0) {
                    val end = extracted.startOffset.coerceAtLeast(0) + maxOf(extracted.selectionStart, extracted.selectionEnd)
                    connection.setSelection(end, end)
                    connection.commitText(" $insertion", 1)
                } else {
                    connection.commitText("${snapshot.text} $insertion", 1)
                }
            } else {
                connection.commitText(" $insertion", 1)
            }
            onComposerReset()
        } finally {
            connection.endBatchEdit()
        }
    }

    private fun findBounds(text: String, cursor: Int): Pair<Int, Int> {
        if (text.length <= 240) return 0 to text.length
        var start = cursor
        while (start > 0 && text[start - 1] !in SENTENCE_ENDS) start--
        var end = cursor
        while (end < text.length && text[end] !in SENTENCE_ENDS) end++
        return start to end
    }
}
