// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.ui

import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan

object WordDiffFormatter {
    private val DEL_COLOR = Color.parseColor("#E57373")
    private val ADD_COLOR = Color.parseColor("#66BB6A")

    fun format(original: String, corrected: String): CharSequence {
        if (original == corrected) return corrected
        val oldTokens = original.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val newTokens = corrected.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (oldTokens.size > 120 || newTokens.size > 120) return corrected
        val m = oldTokens.size; val n = newTokens.size
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) for (j in n - 1 downTo 0) {
            dp[i][j] = if (oldTokens[i] == newTokens[j]) 1 + dp[i + 1][j + 1] else maxOf(dp[i + 1][j], dp[i][j + 1])
        }
        val sb = SpannableStringBuilder(); var i = 0; var j = 0
        fun add(tok: String, spans: List<Any> = emptyList()) {
            if (sb.isNotEmpty()) sb.append(' ')
            val s = sb.length; sb.append(tok); val e = sb.length
            spans.forEach { sb.setSpan(it, s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }
        while (i < m && j < n) when {
            oldTokens[i] == newTokens[j] -> { add(newTokens[j]); i++; j++ }
            dp[i + 1][j] >= dp[i][j + 1] -> add(oldTokens[i++], listOf(StrikethroughSpan(), ForegroundColorSpan(DEL_COLOR)))
            else -> add(newTokens[j++], listOf(StyleSpan(Typeface.BOLD), ForegroundColorSpan(ADD_COLOR)))
        }
        while (i < m) add(oldTokens[i++], listOf(StrikethroughSpan(), ForegroundColorSpan(DEL_COLOR)))
        while (j < n) add(newTokens[j++], listOf(StyleSpan(Typeface.BOLD), ForegroundColorSpan(ADD_COLOR)))
        return sb
    }
}
