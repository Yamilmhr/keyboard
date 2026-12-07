// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.ui

import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan

data class WordDiffResult(
    val formatted: CharSequence,
    val changeCount: Int,
    val hasChanges: Boolean
)

object WordDiffFormatter {
    private val DEL_BG = Color.parseColor("#FFFF8B7D")
    private val DEL_FG = Color.parseColor("#FF2B0906")
    private val ADD_BG = Color.parseColor("#FF93F0A3")
    private val ADD_FG = Color.parseColor("#FF0B2913")

    fun format(original: String, corrected: String): CharSequence =
        formatDetailed(original, corrected).formatted

    fun formatDetailed(original: String, corrected: String): WordDiffResult {
        if (original == corrected) return WordDiffResult(corrected, 0, hasChanges = false)
        val trimmedOrig = original.trim()
        val trimmedNew = corrected.trim()
        val oldTokens = trimmedOrig.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val newTokens = trimmedNew.split(Regex("\\s+")).filter { it.isNotEmpty() }

        // Character-level fallback for space-less scripts or single-word typo edits
        if (oldTokens.size <= 1 && newTokens.size <= 1 && trimmedOrig.length <= 160 && trimmedNew.length <= 160) {
            return formatCharDiff(trimmedOrig, trimmedNew)
        }
        if (oldTokens.size > 140 || newTokens.size > 140) {
            return WordDiffResult(corrected, 1, hasChanges = true)
        }

        val m = oldTokens.size
        val n = newTokens.size
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (oldTokens[i] == newTokens[j]) 1 + dp[i + 1][j + 1]
                else maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }

        val sb = SpannableStringBuilder()
        var i = 0
        var j = 0
        var changes = 0

        fun add(tok: String, spans: List<Any> = emptyList()) {
            if (sb.isNotEmpty()) sb.append(' ')
            val s = sb.length
            sb.append(tok)
            val e = sb.length
            spans.forEach { sb.setSpan(it, s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }

        while (i < m && j < n) {
            when {
                oldTokens[i] == newTokens[j] -> {
                    add(newTokens[j])
                    i++; j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    changes++
                    add(
                        oldTokens[i++],
                        listOf(StrikethroughSpan(), BackgroundColorSpan(DEL_BG), ForegroundColorSpan(DEL_FG))
                    )
                }
                else -> {
                    changes++
                    add(
                        newTokens[j++],
                        listOf(StyleSpan(Typeface.BOLD), BackgroundColorSpan(ADD_BG), ForegroundColorSpan(ADD_FG))
                    )
                }
            }
        }
        while (i < m) {
            changes++
            add(
                oldTokens[i++],
                listOf(StrikethroughSpan(), BackgroundColorSpan(DEL_BG), ForegroundColorSpan(DEL_FG))
            )
        }
        while (j < n) {
            changes++
            add(
                newTokens[j++],
                listOf(StyleSpan(Typeface.BOLD), BackgroundColorSpan(ADD_BG), ForegroundColorSpan(ADD_FG))
            )
        }
        return WordDiffResult(sb, changes, hasChanges = changes > 0)
    }

    private fun formatCharDiff(orig: String, corr: String): WordDiffResult {
        val m = orig.length
        val n = corr.length
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (orig[i] == corr[j]) 1 + dp[i + 1][j + 1]
                else maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
        val sb = SpannableStringBuilder()
        var i = 0
        var j = 0
        var changes = 0
        while (i < m && j < n) {
            if (orig[i] == corr[j]) {
                sb.append(corr[j])
                i++; j++
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                val start = sb.length
                while (i < m && (j >= n || (orig[i] != corr[j] && dp[i + 1][j] >= dp[i][j + 1]))) {
                    sb.append(orig[i++])
                }
                val end = sb.length
                sb.setSpan(StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(BackgroundColorSpan(DEL_BG), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(ForegroundColorSpan(DEL_FG), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                changes++
            } else {
                val start = sb.length
                while (j < n && (i >= m || (orig[i] != corr[j] && dp[i][j + 1] > dp[i + 1][j]))) {
                    sb.append(corr[j++])
                }
                val end = sb.length
                sb.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(BackgroundColorSpan(ADD_BG), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(ForegroundColorSpan(ADD_FG), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                changes++
            }
        }
        if (i < m) {
            val start = sb.length
            sb.append(orig.substring(i))
            val end = sb.length
            sb.setSpan(StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(BackgroundColorSpan(DEL_BG), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(ForegroundColorSpan(DEL_FG), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            changes++
        }
        if (j < n) {
            val start = sb.length
            sb.append(corr.substring(j))
            val end = sb.length
            sb.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(BackgroundColorSpan(ADD_BG), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(ForegroundColorSpan(ADD_FG), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            changes++
        }
        return WordDiffResult(sb, changes, hasChanges = changes > 0)
    }
}
