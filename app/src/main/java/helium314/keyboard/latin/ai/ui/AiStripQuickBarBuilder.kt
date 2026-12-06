// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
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

    private fun pillDrawable(density: Float, fillColor: Int, strokeColor: Int, radiusDp: Float = 14f) =
        GradientDrawable().apply {
            cornerRadius = radiusDp * density
            setColor(fillColor)
            setStroke((1.1f * density).toInt().coerceAtLeast(1), strokeColor)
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

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(dp(8f), 0, dp(4f), 0)
        }

        val undoChip = TextView(context).apply {
            text = "↩  $originalWord"
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accent)
            setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
            background = pillDrawable(density, ColorUtils.setAlphaComponent(accent, 30), ColorUtils.setAlphaComponent(accent, 175), 14f)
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
                setColor(ColorUtils.setAlphaComponent(textPrimary, 20))
            }
            setColorFilter(ColorUtils.setAlphaComponent(textPrimary, 190))
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            setOnClickListener { onDismiss() }
        }
        root.addView(dismissBtn, LinearLayout.LayoutParams(dp(32f), dp(32f)).apply {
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

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(dp(8f), 0, dp(4f), 0)
        }

        val undoChip = TextView(context).apply {
            text = context.getString(R.string.ai_undo_chip)
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accent)
            setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
            background = pillDrawable(density, ColorUtils.setAlphaComponent(accent, 30), ColorUtils.setAlphaComponent(accent, 175), 14f)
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
                setColor(ColorUtils.setAlphaComponent(textPrimary, 20))
            }
            setColorFilter(ColorUtils.setAlphaComponent(textPrimary, 190))
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            setOnClickListener { onDismiss() }
        }
        root.addView(dismissBtn, LinearLayout.LayoutParams(dp(32f), dp(32f)).apply {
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
        val subtleBorder = ColorUtils.setAlphaComponent(textPrimary, 42)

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
            setPadding(dp(6f), 0, dp(4f), 0)
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        fun addChip(label: String, iconRes: Int? = null, emphasized: Boolean = false, action: () -> Unit) {
            val fg = if (emphasized) accent else textPrimary
            val chip = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
                background = pillDrawable(
                    density,
                    if (emphasized) ColorUtils.setAlphaComponent(accent, 30) else keyBg,
                    if (emphasized) ColorUtils.setAlphaComponent(accent, 155) else subtleBorder,
                    12f
                )
                setOnClickListener { action() }
            }
            if (iconRes != null) {
                val icon = ImageView(context).apply {
                    setImageResource(iconRes)
                    setColorFilter(fg)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                chip.addView(icon, LinearLayout.LayoutParams(dp(13f), dp(13f)).apply { marginEnd = dp(4f) })
            }
            val tv = TextView(context).apply {
                text = label
                textSize = 12f
                if (emphasized) setTypeface(typeface, Typeface.BOLD)
                setTextColor(fg)
            }
            chip.addView(tv)
            row.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(6f)
            })
        }

        addChip(context.getString(R.string.ai_translate), iconRes = R.drawable.ic_ai_translate, emphasized = true, action = onTranslate)
        addChip(context.getString(R.string.ai_grammar), iconRes = R.drawable.ic_ai_grammar, action = onGrammar)
        addChip(context.getString(R.string.ai_chip_formal), iconRes = R.drawable.ic_ai_tone, action = onFormal)
        addChip(context.getString(R.string.ai_chip_explain), iconRes = R.drawable.ic_ai_assist, action = onExplain)
        addChip(context.getString(R.string.ai_copy), action = onCopy)

        scroll.addView(row)
        outer.addView(scroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val dismissBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            contentDescription = context.getString(android.R.string.cancel)
            background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(ColorUtils.setAlphaComponent(textPrimary, 20))
            }
            setColorFilter(ColorUtils.setAlphaComponent(textPrimary, 190))
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            setOnClickListener { onDismiss() }
        }
        outer.addView(dismissBtn, LinearLayout.LayoutParams(dp(32f), dp(32f)).apply {
            marginStart = dp(4f)
            marginEnd = dp(6f)
        })

        return outer
    }
}
