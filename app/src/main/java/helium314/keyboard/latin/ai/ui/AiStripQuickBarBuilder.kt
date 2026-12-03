// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors

object AiStripQuickBarBuilder {

    private fun readableAccentOn(bgColor: Int, rawAccent: Int, textPrimary: Int): Int {
        if (ColorUtils.calculateContrast(rawAccent, bgColor) >= 3.2) return rawAccent
        val blended = ColorUtils.blendARGB(rawAccent, textPrimary, 0.5f)
        return if (ColorUtils.calculateContrast(blended, bgColor) >= 3.2) blended else textPrimary
    }

    fun buildAutocorrectUndoChipBar(
        context: Context,
        colors: Colors,
        originalWord: String,
        onUndo: () -> Unit,
        onDismiss: () -> Unit
    ): View {
        val density = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * density).toInt()
        val textPrimary = colors.get(ColorType.KEY_TEXT)
        val accent = readableAccentOn(colors.get(ColorType.STRIP_BACKGROUND), colors.get(ColorType.ACTION_KEY_BACKGROUND), textPrimary)
        val strokePx = dp(1.2f).coerceAtLeast(1)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(dp(6f), 0, dp(4f), 0)
        }

        val undoChip = TextView(context).apply {
            text = "↩ " + originalWord
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accent)
            setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
            background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(ColorUtils.setAlphaComponent(accent, 32))
                setStroke(strokePx, ColorUtils.setAlphaComponent(accent, 170))
            }
            setOnClickListener { onUndo() }
        }
        root.addView(undoChip, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val dismissBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            contentDescription = context.getString(android.R.string.cancel)
            background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(ColorUtils.setAlphaComponent(textPrimary, 18))
            }
            setColorFilter(ColorUtils.setAlphaComponent(textPrimary, 185))
            setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
            setOnClickListener { onDismiss() }
        }
        root.addView(dismissBtn, LinearLayout.LayoutParams(dp(36f), dp(36f)).apply {
            marginStart = dp(6f)
        })

        return root
    }

    fun buildUndoChipBar(
        context: Context,
        colors: Colors,
        onUndo: () -> Unit,
        onDismiss: () -> Unit
    ): View {
        val density = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * density).toInt()

        val textPrimary = colors.get(ColorType.KEY_TEXT)
        val accent = readableAccentOn(colors.get(ColorType.STRIP_BACKGROUND), colors.get(ColorType.ACTION_KEY_BACKGROUND), textPrimary)
        val strokePx = dp(1.2f).coerceAtLeast(1)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(dp(6f), 0, dp(4f), 0)
        }

        val undoChip = TextView(context).apply {
            text = context.getString(R.string.ai_undo_chip)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accent)
            setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
            background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(ColorUtils.setAlphaComponent(accent, 32))
                setStroke(strokePx, ColorUtils.setAlphaComponent(accent, 170))
            }
            setOnClickListener { onUndo() }
        }
        root.addView(undoChip, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val dismissBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            contentDescription = context.getString(android.R.string.cancel)
            background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(ColorUtils.setAlphaComponent(textPrimary, 18))
            }
            setColorFilter(ColorUtils.setAlphaComponent(textPrimary, 185))
            setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
            setOnClickListener { onDismiss() }
        }
        root.addView(dismissBtn, LinearLayout.LayoutParams(dp(36f), dp(36f)).apply {
            marginStart = dp(6f)
        })

        return root
    }

    fun buildSelectionQuickBar(
        context: Context,
        colors: Colors,
        isRtl: Boolean,
        onTranslate: () -> Unit,
        onGrammar: () -> Unit,
        onFormal: () -> Unit,
        onExplain: () -> Unit,
        onCopy: () -> Unit,
        onDismiss: () -> Unit
    ): View {
        val density = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * density).toInt()

        val textPrimary = colors.get(ColorType.KEY_TEXT)
        val accent = readableAccentOn(colors.get(ColorType.STRIP_BACKGROUND), colors.get(ColorType.ACTION_KEY_BACKGROUND), textPrimary)
        val keyBg = colors.get(ColorType.KEY_BACKGROUND)
        val subtleBorder = ColorUtils.setAlphaComponent(textPrimary, 40)
        val strokePx = dp(1f).coerceAtLeast(1)

        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = if (isRtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LOCALE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(4f), 0, dp(4f), 0)
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        fun addChip(label: String, emphasized: Boolean = false, action: () -> Unit) {
            val chip = TextView(context).apply {
                text = label
                textSize = 12f
                if (emphasized) setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (emphasized) accent else textPrimary)
                setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
                background = GradientDrawable().apply {
                    cornerRadius = 999f
                    setColor(if (emphasized) ColorUtils.setAlphaComponent(accent, 28) else keyBg)
                    setStroke(strokePx, if (emphasized) ColorUtils.setAlphaComponent(accent, 145) else subtleBorder)
                }
                setOnClickListener { action() }
            }
            row.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(5f)
            })
        }

        addChip(context.getString(R.string.ai_translate), emphasized = true, action = onTranslate)
        addChip(context.getString(R.string.ai_grammar), action = onGrammar)
        addChip(context.getString(R.string.ai_chip_formal), action = onFormal)
        addChip(context.getString(R.string.ai_chip_explain), action = onExplain)
        addChip(context.getString(R.string.ai_copy), action = onCopy)

        scroll.addView(row)
        outer.addView(scroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val dismissBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            contentDescription = context.getString(android.R.string.cancel)
            background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(ColorUtils.setAlphaComponent(textPrimary, 18))
            }
            setColorFilter(ColorUtils.setAlphaComponent(textPrimary, 185))
            setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
            setOnClickListener { onDismiss() }
        }
        outer.addView(dismissBtn, LinearLayout.LayoutParams(dp(36f), dp(36f)).apply {
            marginStart = dp(4f)
            marginEnd = dp(4f)
        })

        return outer
    }
}
