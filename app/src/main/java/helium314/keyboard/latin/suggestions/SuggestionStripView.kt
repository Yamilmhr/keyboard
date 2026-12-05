/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package helium314.keyboard.latin.suggestions

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.widget.ImageView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.DrawableCompat
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.GestureDetector.SimpleOnGestureListener
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.View.OnLongClickListener
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.DebugSettings
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.addPinnedKey
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.removeFirst
import helium314.keyboard.latin.utils.removePinnedKey
import helium314.keyboard.latin.utils.setToolbarButtonsActivatedStateOnPrefChange
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.min
import androidx.core.view.isGone
import helium314.keyboard.latin.utils.onClickToolbarKey
import helium314.keyboard.latin.utils.onLongClickToolbarKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("InflateParams")
class SuggestionStripView(context: Context, attrs: AttributeSet?, defStyle: Int) :
    RelativeLayout(context, attrs, defStyle), View.OnClickListener, OnLongClickListener, OnSharedPreferenceChangeListener {

    /** Construct a [SuggestionStripView] for showing suggestions to be picked by the user. */
    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, R.attr.suggestionStripViewStyle)

    interface Listener {
        fun pickSuggestionManually(word: SuggestedWordInfo?)
        fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean)
        fun removeSuggestion(word: String?)
        fun removeExternalSuggestions()
        fun onSwipeDownOnToolbar()
    }

    private val moreSuggestionsContainer: View
    private val wordViews = ArrayList<TextView>()
    private val debugInfoViews = ArrayList<TextView>()
    private val dividerViews = ArrayList<View>()

    init {
        val inflater = LayoutInflater.from(context)
        inflater.inflate(R.layout.suggestions_strip, this)
        moreSuggestionsContainer = inflater.inflate(R.layout.more_suggestions, null)

        val colors = Settings.getValues().mColors
        colors.setBackground(this, ColorType.STRIP_BACKGROUND)
        repeat(SuggestedWords.MAX_SUGGESTIONS) {
            val word = TextView(context, null, R.attr.suggestionWordStyle)
            word.contentDescription = resources.getString(R.string.spoken_empty_suggestion)
            word.setOnClickListener(this)
            word.setOnLongClickListener(this)
            colors.setBackground(word, ColorType.STRIP_BACKGROUND)
            wordViews.add(word)
            val divider = inflater.inflate(R.layout.suggestion_divider, null)
            dividerViews.add(divider)
            val info = TextView(context, null, R.attr.suggestionWordStyle)
            info.setTextColor(colors.get(ColorType.KEY_TEXT))
            info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, DEBUG_INFO_TEXT_SIZE_IN_DIP)
            debugInfoViews.add(info)
        }

        DEBUG_SUGGESTIONS = context.prefs().getBoolean(DebugSettings.PREF_SHOW_SUGGESTION_INFOS, Defaults.PREF_SHOW_SUGGESTION_INFOS)
    }

    // toolbar views, drawables and setup
    private val toolbar: ViewGroup = findViewById(R.id.toolbar)
    private val toolbarContainer: View = findViewById(R.id.toolbar_container)
    private val pinnedKeys: ViewGroup = findViewById(R.id.pinned_keys)
    private val suggestionsStrip: ViewGroup = findViewById(R.id.suggestions_strip)
    private val toolbarExpandKey = findViewById<ImageButton>(R.id.suggestions_strip_toolbar_key)
    private val incognitoIcon = KeyboardIconsSet.instance.getNewDrawable(ToolbarKey.INCOGNITO.name, context)
    private val toolbarArrowIcon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_TOOLBAR_KEY, context)
    private val defaultToolbarBackground: Drawable = toolbarExpandKey.background
    private val enabledToolKeyBackground = GradientDrawable()
    private var direction = 1 // 1 if LTR, -1 if RTL
    private var suggestedWords = SuggestedWords.emptyInstance
    private var isExternalSuggestionVisible = false // Required to disable the more suggestions if other suggestions are visible

    private val toolbarKeyLayoutParams = LinearLayout.LayoutParams(
        resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width),
        LinearLayout.LayoutParams.MATCH_PARENT
    )

    init {
        val colors = Settings.getValues().mColors

        // expand key
        // weird way of setting size (default is config_suggestions_strip_edge_key_width)
        // but better not change it or people will complain
        val toolbarHeight = min(toolbarExpandKey.layoutParams.height, resources.getDimension(R.dimen.config_suggestions_strip_height).toInt())
        toolbarExpandKey.layoutParams.height = toolbarHeight
        toolbarExpandKey.layoutParams.width = toolbarHeight // we want it square
        colors.setBackground(toolbarExpandKey, ColorType.STRIP_BACKGROUND) // necessary because background is re-used for defaultToolbarBackground
        colors.setColor(toolbarExpandKey, ColorType.TOOL_BAR_EXPAND_KEY)
        colors.setColor(toolbarExpandKey.background, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND)

        // background indicator for pinned keys
        val color = colors.get(ColorType.TOOL_BAR_KEY_ENABLED_BACKGROUND) or -0x1000000 // ignore alpha (in Java this is more readable 0xFF000000)
        enabledToolKeyBackground.colors = intArrayOf(color, Color.TRANSPARENT)
        enabledToolKeyBackground.gradientType = GradientDrawable.RADIAL_GRADIENT
        enabledToolKeyBackground.gradientRadius = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height) / 2.1f

        val mToolbarMode = if (isGone) ToolbarMode.HIDDEN else Settings.getValues().mToolbarMode
        if (mToolbarMode == ToolbarMode.TOOLBAR_KEYS) {
            setToolbarVisibility(true)
        }

        val pinnedKeysList = getPinnedToolbarKeys(context.prefs())
        val pinnedKeySet = pinnedKeysList.toSet()
        // toolbar keys setup (no need to hide them any more when locked, because then suggestion strip is gone anyway
        var seenAiInToolbar = false
        var addedDividerInToolbar = false
        for (key in getEnabledToolbarKeys(context.prefs())) {
            if (isAiBadgeKey(key)) {
                seenAiInToolbar = true
            } else if (seenAiInToolbar && !addedDividerInToolbar) {
                toolbar.addView(createToolbarDividerView(colors))
                addedDividerInToolbar = true
            }
            val button = createToolbarKey(context, key)
            button.layoutParams = createToolbarButtonLayoutParams(inToolbar = true)
            setupKey(button, colors, pinnedKeySet.contains(key) && Settings.getValues().mQuickPinToolbarKeys)
            toolbar.addView(button)
        }
        var seenAiInPinned = false
        var addedDividerInPinned = false
        for (pinnedKey in pinnedKeysList) {
            if (isAiBadgeKey(pinnedKey)) {
                seenAiInPinned = true
            } else if (seenAiInPinned && !addedDividerInPinned) {
                pinnedKeys.addView(createToolbarDividerView(colors))
                addedDividerInPinned = true
            }
            val button = createToolbarKey(context, pinnedKey)
            button.layoutParams = createToolbarButtonLayoutParams(inToolbar = false)
            setupKey(button, colors, false)
            pinnedKeys.addView(button)
        }
        toolbarContainer.doOnNextLayout {
            // set min with of the toolbar so the weight of the toolbar keys actually does something
            // todo: results in requestLayout() improperly called by android.widget.LinearLayout during layout: running second layout pass
            toolbar.minimumWidth = toolbarContainer.width
        }

        updateKeys()
    }

    private lateinit var listener: Listener
    private var startIndexOfMoreSuggestions = 0
    private val layoutHelper = SuggestionStripLayoutHelper(context, attrs, defStyle, wordViews, dividerViews, debugInfoViews)
    private val moreSuggestionsView = moreSuggestionsContainer.findViewById<MoreSuggestionsView>(R.id.more_suggestions_view).apply {
        val slidingListener = object : SimpleOnGestureListener() {
            override fun onScroll(down: MotionEvent?, me: MotionEvent, deltaX: Float, deltaY: Float): Boolean {
                if (down == null) return false
                val dy = me.y - down.y
                val dx = me.x - down.x

                if (Settings.getValues().mToolbarSwipeDownToHide && dy > 50.dpToPx(resources) && abs(dy) > abs(dx)) {
                    listener.onSwipeDownOnToolbar()
                    return true
                }

                return if (!isExternalSuggestionVisible && toolbarContainer.visibility != VISIBLE && deltaY > 0 && dy < (-10).dpToPx(resources)) showMoreSuggestions()
                else false
            }
        }
        gestureDetector = GestureDetector(context, slidingListener)
    }

    // public stuff

    val isShowingMoreSuggestionPanel get() = moreSuggestionsView.isShowingInParent

    /** A connection back to the input method. */
    fun setListener(newListener: Listener, inputView: View) {
        listener = newListener
        moreSuggestionsView.listener = newListener
        moreSuggestionsView.mainKeyboardView = inputView.findViewById(R.id.keyboard_view)
    }

    fun setRtl(isRtlLanguage: Boolean) {
        val newLayoutDirection: Int
        if (!Settings.getValues().mVarToolbarDirection)
            newLayoutDirection = LAYOUT_DIRECTION_LOCALE
        else {
            newLayoutDirection = if (isRtlLanguage) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR
            direction = if (isRtlLanguage) -1 else 1
            toolbarExpandKey.scaleX = (if (toolbarContainer.visibility != VISIBLE) 1f else -1f) * direction
        }
        layoutDirection = newLayoutDirection
        suggestionsStrip.layoutDirection = newLayoutDirection
    }

    fun setToolbarVisibility(toolbarVisible: Boolean) {
        pinnedKeys.isVisible = !toolbarVisible && !isExternalSuggestionVisible
        suggestionsStrip.isVisible = !toolbarVisible
        toolbarContainer.isVisible = toolbarVisible

        if (DEBUG_SUGGESTIONS) {
            for (view in debugInfoViews) {
                view.visibility = suggestionsStrip.visibility
            }
        }

        toolbarExpandKey.scaleX = (if (toolbarVisible) -1f else 1f) * direction
        refreshPinnedKeysLayout()
    }

    fun setSuggestions(suggestions: SuggestedWords, isRtlLanguage: Boolean) {
        clear()
        setRtl(isRtlLanguage)
        suggestedWords = suggestions
        refreshPinnedKeysLayout()
        layoutHelper.setStripWidthOverride(computeSuggestionsStripWidth(!suggestedWords.isEmpty()))
        startIndexOfMoreSuggestions = layoutHelper.layoutAndReturnStartIndexOfMoreSuggestions(
            context, suggestedWords, suggestionsStrip, this
        )
        isExternalSuggestionVisible = false
        updateKeys()
    }

    fun setExternalSuggestionView(view: View?, addCloseButton: Boolean) {
        clear()
        isExternalSuggestionVisible = true

        if (addCloseButton) {
            val wrapper = LinearLayout(context)
            suggestionsStrip.doOnNextLayout {
                wrapper.layoutParams = LinearLayout.LayoutParams(suggestionsStrip.width - 30.dpToPx(resources), LayoutParams.MATCH_PARENT)
            }
            wrapper.addView(view)
            suggestionsStrip.addView(wrapper)

            val closeButton = createToolbarKey(context, ToolbarKey.CLOSE_HISTORY)
            closeButton.layoutParams = toolbarKeyLayoutParams
            setupKey(closeButton, Settings.getValues().mColors)
            closeButton.setOnClickListener {
                listener.removeExternalSuggestions()
            }
            suggestionsStrip.addView(closeButton)
        } else {
            suggestionsStrip.addView(view)
        }

        pinnedKeys.isVisible = false
        if (Settings.getValues().mAutoHideToolbar) setToolbarVisibility(false)
        else refreshPinnedKeysLayout()
    }

    fun setMoreSuggestionsHeight(remainingHeight: Int) {
        layoutHelper.setMoreSuggestionsHeight(remainingHeight)
    }

    fun dismissMoreSuggestionsPanel() {
        moreSuggestionsView.dismissPopupKeysPanel()
    }

    // overrides: necessarily public, but not used from outside

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        setToolbarButtonsActivatedStateOnPrefChange(pinnedKeys, key)
        setToolbarButtonsActivatedStateOnPrefChange(toolbar, key)
        if (key == Settings.PREF_ALWAYS_INCOGNITO_MODE)
            GlobalScope.launch { delay(10); withContext(Dispatchers.Main) { updateKeys() } }
    }

    override fun onVisibilityChanged(view: View, visibility: Int) {
        super.onVisibilityChanged(view, visibility)
        // workaround for a bug with inline suggestions views that just keep showing up otherwise, https://github.com/HeliBorg/HeliBoard/pull/386
        if (view === this)
            suggestionsStrip.visibility = visibility
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        dismissMoreSuggestionsPanel()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Called by the framework when the size is known. Show the important notice if applicable.
        // This may be overridden by showing suggestions later, if applicable.
    }

    override fun dispatchPopulateAccessibilityEvent(event: AccessibilityEvent): Boolean {
        // Don't populate accessibility event with suggested words and voice key.
        return true
    }

    override fun onInterceptTouchEvent(motionEvent: MotionEvent): Boolean {
        // Detecting sliding up finger to show MoreSuggestionsView.
        return moreSuggestionsView.shouldInterceptTouchEvent(motionEvent)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(motionEvent: MotionEvent): Boolean {
        moreSuggestionsView.touchEvent(motionEvent)
        return true
    }

    override fun onClick(view: View) {
        val tag = view.tag
        if (tag is ToolbarKey) {
            onClickToolbarKey(view) { listener.onCodeInput(it, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false) }
            return
        }
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
        if (view === toolbarExpandKey) {
            setToolbarVisibility(toolbarContainer.visibility != VISIBLE)
        }

        // tag for word views is set in SuggestionStripLayoutHelper (setupWordViewsTextAndColor, layoutPunctuationSuggestions)
        if (tag is Int) {
            if (tag >= suggestedWords.size) {
                return
            }
            val wordInfo = suggestedWords.getInfo(tag)
            listener.pickSuggestionManually(wordInfo)
        }
    }

    override fun onLongClick(view: View): Boolean {
        if (view.tag is ToolbarKey) {
            onLongClickToolbarKey(view)
            return true
        }
        AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
        return if (view is TextView && wordViews.contains(view)) {
            onLongClickSuggestion(view)
        } else {
            showMoreSuggestions()
        }
    }

    // actually private stuff

    private fun onLongClickToolbarKey(view: View) {
        val tag = view.tag as? ToolbarKey ?: return
        if (!Settings.getValues().mQuickPinToolbarKeys || view.parent === pinnedKeys) {
            onLongClickToolbarKey(view) { code, isRepeat -> listener.onCodeInput(code, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, isRepeat) }
        } else if (view.parent === toolbar) {
            AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
            val pinnedKeyView = pinnedKeys.findViewWithTag<View>(tag)
            val toolbarBtn = toolbar.findViewWithTag<View>(tag) as? ImageButton
            if (pinnedKeyView == null) {
                addKeyToPinnedKeys(tag)
                if (toolbarBtn != null) applyToolbarKeyStyle(toolbarBtn, Settings.getValues().mColors, true)
                addPinnedKey(context.prefs(), tag)
            } else {
                removePinnedKey(context.prefs(), tag)
                if (toolbarBtn != null) applyToolbarKeyStyle(toolbarBtn, Settings.getValues().mColors, false)
                pinnedKeys.removeView(pinnedKeyView)
            }
            refreshPinnedKeysLayout()
        }
    }

    @SuppressLint("ClickableViewAccessibility") // no need for View#performClick, we only return false mostly anyway
    private fun onLongClickSuggestion(wordView: TextView): Boolean {
        var showIcon = true
        if (wordView.tag is Int) {
            val index = wordView.tag as Int
            val type = suggestedWords.getInfo(index).sourceDict
            if (type == Dictionary.DICTIONARY_USER_TYPED || type == Dictionary.DICTIONARY_HARDCODED)
                showIcon = false
        }
        if (showIcon) {
            val icon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_BIN, context)!!
            Settings.getValues().mColors.setColor(icon, ColorType.REMOVE_SUGGESTION_ICON)
            val w = icon.intrinsicWidth
            val h = icon.intrinsicHeight
            wordView.setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
            wordView.ellipsize = TextUtils.TruncateAt.END
            val downOk = AtomicBoolean(false)
            wordView.setOnTouchListener { _, motionEvent ->
                if (motionEvent.action == MotionEvent.ACTION_UP && downOk.get()) {
                    val x = motionEvent.x
                    val y = motionEvent.y
                    if (0 < x && x < w && 0 < y && y < h) {
                        removeSuggestion(wordView)
                        wordView.cancelLongPress()
                        wordView.isPressed = false
                        return@setOnTouchListener true
                    }
                } else if (motionEvent.action == MotionEvent.ACTION_DOWN) {
                    val x = motionEvent.x
                    val y = motionEvent.y
                    if (0 < x && x < w && 0 < y && y < h) {
                        downOk.set(true)
                    }
                }
                false
            }
        }
        if (DebugFlags.DEBUG_ENABLED && (isShowingMoreSuggestionPanel || !showMoreSuggestions())) {
            showSourceDict(wordView)
            return true
        }
        return showMoreSuggestions()
    }

    private fun showMoreSuggestions(): Boolean {
        if (suggestedWords.size <= startIndexOfMoreSuggestions) {
            return false
        }
        if (!moreSuggestionsView.show(
                suggestedWords, startIndexOfMoreSuggestions, moreSuggestionsContainer, layoutHelper, this
        ))
            return false
        for (i in 0..<startIndexOfMoreSuggestions) {
            wordViews[i].isPressed = false
        }
        return true
    }

    private fun showSourceDict(wordView: TextView) {
        val word = wordView.text.toString()
        val index = wordView.tag as? Int ?: return
        val suggestedWords = suggestedWords
        if (index >= suggestedWords.size) return
        val info = suggestedWords.getInfo(index)
        if (info.word != word) return

        if (isShowingMoreSuggestionPanel) {
            moreSuggestionsView.dismissPopupKeysPanel()
        }
        var text = info.sourceDict.mDictType + ":" + info.sourceDict.mLocale
        if (index == 1 && suggestedWords.typedWordInfo != null && suggestedWords.typedWordInfo.sourceDict.mDictType != Dictionary.TYPE_USER_TYPED) {
            val dict = suggestedWords.typedWordInfo.sourceDict
            text += "\n${suggestedWords.typedWordInfo.word}: ${dict.mDictType}:${dict.mLocale}"
        }
        KeyboardSwitcher.getInstance().showToast(text, true)
    }

    private fun removeSuggestion(wordView: TextView) {
        val word = wordView.text.toString()
        listener.removeSuggestion(word)
        moreSuggestionsView.dismissPopupKeysPanel()
        // show suggestions, but without the removed word
        val newSuggestedWords = SuggestedWords(
            suggestedWords.filter { it.word != word },
            suggestedWords.rawSuggestions?.filter { it.word != word },
            suggestedWords.typedWordInfo, suggestedWords.typedWordValid, suggestedWords.willAutoCorrect,
            suggestedWords.isObsoleteSuggestions, suggestedWords.inputStyle, suggestedWords.sequenceNumber
        )
        setSuggestions(newSuggestedWords, direction != 1)
        suggestionsStrip.isVisible = true

        // Show the toolbar if no suggestions are left and the "Auto show toolbar" setting is enabled
        if (this.suggestedWords.isEmpty() && Settings.getValues().mAutoShowToolbar) {
            setToolbarVisibility(true)
        }
    }

    private fun clear() {
        suggestionsStrip.removeAllViews()
        if (DEBUG_SUGGESTIONS) removeAllDebugInfoViews()
        if (!toolbarContainer.isVisible)
            suggestionsStrip.isVisible = true
        dismissMoreSuggestionsPanel()
        for (word in wordViews) {
            word.setOnTouchListener(null)
        }
    }

    private fun removeAllDebugInfoViews() {
        for (debugInfoView in debugInfoViews) {
            val parent = debugInfoView.parent
            if (parent is ViewGroup) {
                parent.removeView(debugInfoView)
            }
        }
    }

    fun updateVoiceKey() {
        val show = Settings.getValues().mShowsVoiceInputKey
        toolbar.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = show
        pinnedKeys.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = show
        refreshPinnedKeysLayout()
    }

    private fun updateKeys() {
        updateVoiceKey()
        val settingsValues = Settings.getValues()

        val toolbarIsExpandable = settingsValues.mToolbarMode == ToolbarMode.EXPANDABLE
        if (settingsValues.mIncognitoModeEnabled) {
            toolbarExpandKey.setImageDrawable(incognitoIcon)
            toolbarExpandKey.isVisible = true
        } else {
            toolbarExpandKey.setImageDrawable(toolbarArrowIcon)
            toolbarExpandKey.isVisible = toolbarIsExpandable
        }

        toolbarExpandKey.setOnClickListener(if (!toolbarIsExpandable) null else this)
        pinnedKeys.visibility = suggestionsStrip.visibility
        isExternalSuggestionVisible = false
        refreshPinnedKeysLayout()
    }

    private fun addKeyToPinnedKeys(pinnedKey: ToolbarKey) {
        val original = toolbar.findViewWithTag<ImageButton>(pinnedKey) ?: return
        // copy the original key to a new ImageButton
        val copy = ImageButton(context, null, R.attr.suggestionWordStyle)
        copy.tag = pinnedKey
        copy.scaleType = original.scaleType
        copy.scaleX = original.scaleX
        copy.scaleY = original.scaleY
        copy.contentDescription = original.contentDescription
        copy.setImageDrawable(KeyboardIconsSet.instance.getNewDrawable(pinnedKey.name, context) ?: original.drawable)
        copy.layoutParams = createToolbarButtonLayoutParams(inToolbar = false)
        copy.isActivated = original.isActivated
        setupKey(copy, Settings.getValues().mColors, false)
        pinnedKeys.addView(copy)
    }

    private fun setupKey(view: ImageButton, colors: Colors, isPinnedInToolbar: Boolean = false) {
        view.setOnClickListener(this)
        view.setOnLongClickListener(this)
        applyToolbarKeyStyle(view, colors, isPinnedInToolbar)
    }

    private fun isAiBadgeKey(key: ToolbarKey): Boolean =
        key == ToolbarKey.AI_SCAN || key == ToolbarKey.AI_GRAMMAR || key == ToolbarKey.AI_ASSIST ||
            key == ToolbarKey.AI_TONE || key == ToolbarKey.AI_TRANSLATE

    private fun isAccentBadgeKey(key: ToolbarKey): Boolean =
        isAiBadgeKey(key) || key == ToolbarKey.VOICE

    private fun createToolbarButtonLayoutParams(inToolbar: Boolean): LinearLayout.LayoutParams {
        return if (inToolbar) {
            val lp = LinearLayout.LayoutParams(48.dpToPx(resources), LinearLayout.LayoutParams.MATCH_PARENT)
            val m = 2.dpToPx(resources)
            lp.setMargins(m, 0, m, 0)
            lp
        } else {
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
    }

    private fun createToolbarDividerView(colors: Colors): View {
        val divider = View(context)
        divider.tag = "ai_divider"
        val widthPx = (1.5f * resources.displayMetrics.density).toInt().coerceAtLeast(2)
        val lp = LinearLayout.LayoutParams(widthPx, 24.dpToPx(resources))
        lp.gravity = Gravity.CENTER_VERTICAL
        val m = 4.dpToPx(resources)
        lp.setMargins(m, 0, m, 0)
        divider.layoutParams = lp
        divider.setBackgroundColor(ColorUtils.setAlphaComponent(colors.get(ColorType.KEY_TEXT), 105))
        return divider
    }

    private fun createBadgeLayerDrawable(fillColor: Int, strokeColor: Int): Drawable {
        val sizePx = 36.dpToPx(resources)
        val radiusPx = 10.dpToPx(resources).toFloat()
        val strokePx = if (strokeColor != Color.TRANSPARENT) 1.dpToPx(resources).coerceAtLeast(1) else 0
        return object : GradientDrawable() {
            init {
                shape = RECTANGLE
                cornerRadius = radiusPx
                setColor(fillColor)
                if (strokePx > 0) setStroke(strokePx, strokeColor)
            }
            override fun setBounds(left: Int, top: Int, right: Int, bottom: Int) {
                val w = (right - left).coerceAtMost(sizePx)
                val h = (bottom - top).coerceAtMost(sizePx)
                val cx = (left + right) / 2
                val cy = (top + bottom) / 2
                super.setBounds(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
            }
        }
    }

    private fun createBadgeStateDrawable(fillColor: Int, pressedColor: Int, strokeColor: Int): StateListDrawable {
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), createBadgeLayerDrawable(pressedColor, strokeColor))
            addState(intArrayOf(), createBadgeLayerDrawable(fillColor, strokeColor))
        }
    }

    private fun applyToolbarKeyStyle(view: ImageButton, colors: Colors, isPinnedInToolbar: Boolean) {
        val key = view.tag as? ToolbarKey
        val stripHeight = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height)
        val padH = 6.dpToPx(resources)
        if (key != null && isAccentBadgeKey(key)) {
            val accentColor = colors.get(ColorType.ACTION_KEY_BACKGROUND)
            val fgColor = if (ColorUtils.calculateLuminance(accentColor) > 0.52) Color.parseColor("#181825") else Color.WHITE
            val pressedColor = ColorUtils.blendARGB(accentColor, fgColor, 0.22f)
            val strokeColor = if (isPinnedInToolbar) ColorUtils.setAlphaComponent(fgColor, 180) else Color.TRANSPARENT
            view.background = createBadgeStateDrawable(accentColor, pressedColor, strokeColor)
            view.drawable?.mutate()?.let {
                DrawableCompat.setTintList(it, null)
                it.colorFilter = null
            }
            view.setColorFilter(fgColor, PorterDuff.Mode.SRC_IN)
            view.scaleType = ImageView.ScaleType.FIT_CENTER
            val iconTarget = 21.dpToPx(resources)
            val padV = ((stripHeight - iconTarget) / 2).coerceAtLeast(6.dpToPx(resources))
            view.setPadding(padH, padV, padH, padV)
        } else {
            view.clearColorFilter()
            colors.setColor(view, ColorType.TOOL_BAR_KEY)
            if (isPinnedInToolbar) {
                view.background = enabledToolKeyBackground
            } else {
                view.background = null
                colors.setBackground(view, ColorType.STRIP_BACKGROUND)
            }
            view.scaleType = ImageView.ScaleType.FIT_CENTER
            val iconTarget = 22.dpToPx(resources)
            val padV = ((stripHeight - iconTarget) / 2).coerceAtLeast(6.dpToPx(resources))
            view.setPadding(padH, padV, padH, padV)
        }
    }

    private fun computeSuggestionsStripWidth(hasSuggestions: Boolean): Int {
        if (!hasSuggestions || this.width <= 0) return 0
        val expandW = if (toolbarExpandKey.isVisible) toolbarExpandKey.width + 2.dpToPx(resources) else 0
        val slotW = 36.dpToPx(resources)
        var visibleCount = 0
        for (i in 0 until pinnedKeys.childCount) {
            val child = pinnedKeys.getChildAt(i)
            if (child is ImageButton && child.isVisible) visibleCount++
        }
        return (this.width - expandW - visibleCount * slotW).coerceAtLeast(1)
    }

    private fun refreshPinnedKeysLayout() {
        val currentWords: SuggestedWords? = suggestedWords
        val hasSuggestions = currentWords != null && !currentWords.isEmpty() && !isExternalSuggestionVisible
        val showVoice = Settings.getValues().mShowsVoiceInputKey
        val buttons = ArrayList<ImageButton>(pinnedKeys.childCount)
        var dividerView: View? = null
        for (i in 0 until pinnedKeys.childCount) {
            val child = pinnedKeys.getChildAt(i)
            if (child is ImageButton) buttons.add(child)
            else if (child.tag == "ai_divider") dividerView = child
        }
        val eligible = buttons.filter { it.tag != ToolbarKey.VOICE || showVoice }
        val compactKeys = if (hasSuggestions && eligible.size > 3) {
            val picked = LinkedHashSet<ImageButton>(3)
            eligible.firstOrNull { it.tag == ToolbarKey.AI_ASSIST }?.let { picked.add(it) }
            eligible.firstOrNull { it.tag == ToolbarKey.AI_TRANSLATE }?.let { picked.add(it) }
            for (b in eligible) {
                if (picked.size >= 2) break
                if (b.tag != ToolbarKey.VOICE) picked.add(b)
            }
            eligible.firstOrNull { it.tag == ToolbarKey.VOICE }?.let { picked.add(it) }
            if (picked.size < 3) {
                for (b in eligible) {
                    if (picked.size >= 3) break
                    picked.add(b)
                }
            }
            picked
        } else {
            eligible.toSet()
        }

        val spreadEvenly = !hasSuggestions && !isExternalSuggestionVisible && eligible.isNotEmpty()
        var hasVisibleAi = false
        var hasVisibleNonAi = false
        for (btn in buttons) {
            val visible = compactKeys.contains(btn)
            btn.isVisible = visible
            if (visible) {
                val k = btn.tag as? ToolbarKey
                if (k != null && isAiBadgeKey(k)) hasVisibleAi = true else hasVisibleNonAi = true
            }
            val lp = btn.layoutParams as? LinearLayout.LayoutParams
                ?: LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            if (spreadEvenly) {
                lp.width = 0
                lp.height = LinearLayout.LayoutParams.MATCH_PARENT
                lp.weight = 1f
            } else {
                lp.width = 36.dpToPx(resources)
                lp.height = LinearLayout.LayoutParams.MATCH_PARENT
                lp.weight = 0f
            }
            btn.layoutParams = lp
        }
        dividerView?.isVisible = spreadEvenly && hasVisibleAi && hasVisibleNonAi

        val stripLp = suggestionsStrip.layoutParams as? LinearLayout.LayoutParams
        val pinnedLp = pinnedKeys.layoutParams as? LinearLayout.LayoutParams
        if (stripLp != null && pinnedLp != null) {
            if (spreadEvenly && !toolbarContainer.isVisible) {
                stripLp.width = 0
                stripLp.weight = 0f
                pinnedLp.width = 0
                pinnedLp.weight = 1f
            } else {
                stripLp.width = 0
                stripLp.weight = 1f
                pinnedLp.width = LinearLayout.LayoutParams.WRAP_CONTENT
                pinnedLp.weight = 0f
            }
            suggestionsStrip.layoutParams = stripLp
            pinnedKeys.layoutParams = pinnedLp
        }
    }

    companion object {
        @JvmField
        var DEBUG_SUGGESTIONS = false
        private const val DEBUG_INFO_TEXT_SIZE_IN_DIP = 6.5f
        private val TAG = SuggestionStripView::class.java.simpleName
    }
}
