// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.editor

import android.view.inputmethod.ExtractedTextRequest
import helium314.keyboard.latin.RichInputConnection

data class EditorTextSnapshot(
    val text: String,
    val isSelection: Boolean,
    val isEmptyGeneration: Boolean = false,
    val isBeforeCursorContext: Boolean = false,
    val rangeStart: Int = -1,
    val rangeEnd: Int = -1,
    val fallbackCharsBefore: Int = 0,
    val fallbackCharsAfter: Int = 0
)

data class AiUndoRecord(
    val originalText: String,
    val committedText: String,
    val wasAppendOrInsert: Boolean
)

object RichInputConnectionTextHelper {
    private const val MAX_WINDOW = 2500
    private val SENTENCE_ENDS = charArrayOf('.', '!', '?', '؟', '\n')

    fun captureTargetText(connection: RichInputConnection): EditorTextSnapshot? {
        connection.finishComposingText()
        val selected = connection.getSelectedText(0)?.toString()
        if (!selected.isNullOrEmpty()) {
            return EditorTextSnapshot(selected, isSelection = true)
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
                text = full.substring(exactStart, exactEnd),
                isSelection = false,
                rangeStart = offset + exactStart,
                rangeEnd = offset + exactEnd,
                fallbackCharsBefore = (cursor - exactStart).coerceAtLeast(0),
                fallbackCharsAfter = (exactEnd - cursor).coerceAtLeast(0)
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
            text = combined.substring(exactStart, exactEnd),
            isSelection = false,
            fallbackCharsBefore = (cursor - exactStart).coerceAtLeast(0),
            fallbackCharsAfter = (exactEnd - cursor).coerceAtLeast(0)
        )
    }

    fun captureBeforeCursor(connection: RichInputConnection): EditorTextSnapshot? {
        connection.finishComposingText()
        val selected = connection.getSelectedText(0)?.toString()
        if (!selected.isNullOrBlank()) {
            return EditorTextSnapshot(selected, isSelection = true, isBeforeCursorContext = true)
        }
        val before = connection.getTextBeforeCursor(1500, 0)?.toString()?.trimEnd()
        if (before.isNullOrBlank()) return null
        return EditorTextSnapshot(
            text = before,
            isSelection = false,
            isBeforeCursorContext = true,
            fallbackCharsBefore = before.length
        )
    }

    fun captureOrEmptyForAssist(connection: RichInputConnection): EditorTextSnapshot {
        return captureTargetText(connection)
            ?: EditorTextSnapshot(text = "", isSelection = false, isEmptyGeneration = true)
    }

    fun applyReplacement(
        connection: RichInputConnection,
        snapshot: EditorTextSnapshot,
        replacement: String,
        onComposerReset: () -> Unit
    ): AiUndoRecord {
        if (snapshot.isEmptyGeneration || snapshot.isBeforeCursorContext) {
            return applyInsert(connection, snapshot, replacement, onComposerReset)
        }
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
                    if (snapshot.fallbackCharsAfter > 0) {
                        connection.performDeleteSurroundingText(0, snapshot.fallbackCharsAfter)
                    }
                    connection.commitText(replacement, 1)
                }
            }
            onComposerReset()
        } finally {
            connection.endBatchEdit()
        }
        return AiUndoRecord(
            originalText = snapshot.text,
            committedText = replacement,
            wasAppendOrInsert = false
        )
    }

    fun applyInsert(
        connection: RichInputConnection,
        snapshot: EditorTextSnapshot,
        insertion: String,
        onComposerReset: () -> Unit
    ): AiUndoRecord {
        var actualCommitted = insertion
        connection.beginBatchEdit()
        try {
            connection.finishComposingText()
            if (snapshot.isEmptyGeneration) {
                val before = connection.getTextBeforeCursor(1, 0)?.toString().orEmpty()
                val needsSpace = before.isNotEmpty() && !before.last().isWhitespace() &&
                    insertion.isNotEmpty() && !insertion.first().isWhitespace()
                actualCommitted = if (needsSpace) " $insertion" else insertion
                connection.commitText(actualCommitted, 1)
            } else if (snapshot.isSelection) {
                val extracted = connection.getExtractedText(ExtractedTextRequest(), 0)
                if (extracted != null && extracted.selectionEnd >= 0) {
                    val end = extracted.startOffset.coerceAtLeast(0) + maxOf(extracted.selectionStart, extracted.selectionEnd)
                    connection.setSelection(end, end)
                    val prev = connection.getTextBeforeCursor(1, 0)?.toString().orEmpty()
                    val needsSpace = prev.isNotEmpty() && !prev.last().isWhitespace() &&
                        insertion.isNotEmpty() && !insertion.first().isWhitespace()
                    actualCommitted = if (needsSpace) " $insertion" else insertion
                    connection.commitText(actualCommitted, 1)
                } else {
                    actualCommitted = "${snapshot.text} $insertion"
                    connection.commitText(actualCommitted, 1)
                }
            } else {
                val prev = connection.getTextBeforeCursor(1, 0)?.toString().orEmpty()
                val needsSpace = prev.isNotEmpty() && !prev.last().isWhitespace() &&
                    insertion.isNotEmpty() && !insertion.first().isWhitespace()
                actualCommitted = if (needsSpace) " $insertion" else insertion
                connection.commitText(actualCommitted, 1)
            }
            onComposerReset()
        } finally {
            connection.endBatchEdit()
        }
        return AiUndoRecord(
            originalText = snapshot.text,
            committedText = actualCommitted,
            wasAppendOrInsert = true
        )
    }

    fun applyUndo(
        connection: RichInputConnection,
        record: AiUndoRecord,
        onComposerReset: () -> Unit
    ): Boolean {
        if (record.committedText.isEmpty()) return false
        connection.beginBatchEdit()
        try {
            connection.finishComposingText()
            val len = record.committedText.length
            val before = connection.getTextBeforeCursor(len + 8, 0)?.toString().orEmpty()
            if (!before.endsWith(record.committedText)) return false
            connection.deleteTextBeforeCursor(len)
            if (!record.wasAppendOrInsert && record.originalText.isNotEmpty()) {
                connection.commitText(record.originalText, 1)
            }
            onComposerReset()
            return true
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
