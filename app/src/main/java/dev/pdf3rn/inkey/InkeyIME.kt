package dev.pdf3rn.inkey

import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import dev.pdf3rn.inkey.clip.ClipboardHistory
import dev.pdf3rn.inkey.keyboard.Codes
import dev.pdf3rn.inkey.keyboard.FieldMode
import dev.pdf3rn.inkey.keyboard.InkeyTheme
import dev.pdf3rn.inkey.keyboard.Key
import dev.pdf3rn.inkey.keyboard.KeyboardView
import dev.pdf3rn.inkey.keyboard.Language
import dev.pdf3rn.inkey.keyboard.Layouts
import dev.pdf3rn.inkey.keyboard.ShiftState
import dev.pdf3rn.inkey.settings.Prefs
import dev.pdf3rn.inkey.settings.SettingsActivity
import dev.pdf3rn.inkey.text.Dictionary
import dev.pdf3rn.inkey.text.GestureDecoder
import dev.pdf3rn.inkey.text.KeyGeometry
import dev.pdf3rn.inkey.text.LearnedWords
import dev.pdf3rn.inkey.text.Suggest
import dev.pdf3rn.inkey.text.TextUtil
import dev.pdf3rn.inkey.ui.ClipboardPanel
import dev.pdf3rn.inkey.ui.EmojiPanel
import dev.pdf3rn.inkey.ui.SuggestionStrip
import dev.pdf3rn.inkey.voice.VoiceInput
import java.util.Locale
import java.util.concurrent.Executors

class InkeyIME : InputMethodService(),
    KeyboardView.Listener,
    SuggestionStrip.Listener,
    EmojiPanel.Listener,
    VoiceInput.Callback {

    private enum class Page { LETTERS, SYMBOLS, SYMBOLS_MORE, NUMBERS, PHONE_SYMBOLS }
    private enum class Panel { NONE, EMOJI, CLIPBOARD }

    private lateinit var prefs: Prefs
    private lateinit var learned: LearnedWords
    private lateinit var clipboard: ClipboardHistory
    private lateinit var voice: VoiceInput
    private val main = Handler(Looper.getMainLooper())
    private val loader = Executors.newSingleThreadExecutor()
    private val dictionaries = HashMap<Language, Dictionary>()
    private val loading = HashSet<Language>()
    private var suggest: Suggest? = null
    private var decoder: GestureDecoder? = null

    private var root: LinearLayout? = null
    private lateinit var strip: SuggestionStrip
    private lateinit var content: FrameLayout
    private lateinit var keyboardRow: LinearLayout
    private lateinit var keyboard: KeyboardView
    private lateinit var sideLeft: LinearLayout
    private lateinit var sideRight: LinearLayout
    private var emojiPanel: EmojiPanel? = null
    private var clipboardPanel: ClipboardPanel? = null
    private var theme = InkeyTheme.light

    private var language = Language.ES
    private var fieldMode = FieldMode()
    private var page = Page.LETTERS
    private var pad = Layouts.Pad.NUMBER
    /** The page the symbols pages go back to: letters, or the number pad in number fields. */
    private var basePage = Page.LETTERS

    private fun backLabel() = if (basePage == Page.NUMBERS) "123" else "ABC"
    private var panel = Panel.NONE
    private var shift = ShiftState.OFF
    private var lastShiftTap = 0L
    private var lastSpace = 0L
    private val composing = StringBuilder()
    private var composingFromSwipe = false
    private var justAddedAutoSpace = false
    /** The last automatic correction: (typed, replacement, trailing text that followed it). */
    private var lastCorrection: Triple<String, String, String>? = null
    private var wordFeatures = true
    private var multiLine = false
    private var symbolTyped = false
    /** The field asked not to learn from what is typed (incognito tabs, private chats). */
    private var incognito = false

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        learned = LearnedWords(prefs.sp.getStringSet(LEARNED, emptySet()) ?: emptySet())
        clipboard = ClipboardHistory(this, prefs.sp)
        clipboard.enabled = prefs.clipboardHistory
        clipboard.onChange = { main.post { clipboardPanel?.refresh() } }
        clipboard.start()
        voice = VoiceInput(this, this)
    }

    override fun onDestroy() {
        clipboard.stop()
        voice.stop()
        loader.shutdownNow()
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val ctx: Context = this
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.VERTICAL
        r.clipChildren = false
        r.clipToPadding = false
        strip = SuggestionStrip(ctx, this)
        r.addView(strip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        content = FrameLayout(ctx)
        content.clipChildren = false
        content.clipToPadding = false
        keyboardRow = LinearLayout(ctx)
        keyboardRow.orientation = LinearLayout.HORIZONTAL
        keyboardRow.clipChildren = false
        keyboardRow.clipToPadding = false
        sideLeft = sidePanel(left = true)
        sideRight = sidePanel(left = false)
        keyboard = KeyboardView(ctx, this)
        keyboardRow.addView(sideLeft)
        keyboardRow.addView(keyboard, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        keyboardRow.addView(sideRight)
        content.addView(keyboardRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        r.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root = r

        // Like other keyboards, the input view fills the whole window and the keys sit at the
        // bottom. The space above stays transparent and lets touches through (see onComputeInsets).
        // A window only as tall as the keys gets drawn twice in some phones' recent apps view.
        val o = LinearLayout(ctx)
        o.orientation = LinearLayout.VERTICAL
        o.gravity = Gravity.BOTTOM
        o.clipChildren = false
        o.clipToPadding = false
        o.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRect(0, visibleTop.coerceAtLeast(0), view.width, view.height)
            }
        }
        o.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        outer = o
        emojiPanel = null
        clipboardPanel = null
        applySettings()
        updateWindowLayout()
        return o
    }

    private var outer: LinearLayout? = null
    private var visibleTop = 0

    override fun updateFullscreenMode() {
        super.updateFullscreenMode()
        updateWindowLayout()
    }

    override fun setInputView(view: View?) {
        super.setInputView(view)
        // The view only gets its layout params here; without this it could sit at the top of
        // the screen until the next fullscreen check.
        updateWindowLayout()
    }

    /** Makes the keyboard window, its input area and the input view as tall as the screen. */
    private fun updateWindowLayout() {
        val w = window?.window ?: return
        val attrs = w.attributes
        if (attrs.height != ViewGroup.LayoutParams.MATCH_PARENT) {
            attrs.height = ViewGroup.LayoutParams.MATCH_PARENT
            w.attributes = attrs
        }
        val view = outer ?: return
        val height = if (isFullscreenMode) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT
        w.findViewById<View>(android.R.id.inputArea)?.let { area ->
            when (val lp = area.layoutParams) {
                is LinearLayout.LayoutParams -> { lp.height = height; lp.gravity = Gravity.BOTTOM; area.layoutParams = lp }
                is FrameLayout.LayoutParams -> { lp.height = height; lp.gravity = Gravity.BOTTOM; area.layoutParams = lp }
                null -> {}
                else -> { lp.height = height; area.layoutParams = lp }
            }
        }
        view.layoutParams?.let { lp ->
            lp.height = height
            if (lp is FrameLayout.LayoutParams) lp.gravity = Gravity.BOTTOM
            if (lp is LinearLayout.LayoutParams) lp.gravity = Gravity.BOTTOM
            view.layoutParams = lp
        }
    }

    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        super.onComputeInsets(outInsets)
        val o = outer ?: return
        val panel = root ?: return
        if (!o.isShown || o.height == 0 || panel.height == 0) return
        val top = o.height - panel.height
        outInsets.contentTopInsets = top
        outInsets.visibleTopInsets = top
        outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(0, top, o.width, o.height)
        if (top != visibleTop) {
            visibleTop = top
            o.invalidateOutline()
        }
    }

    /** The narrow column next to the keys in one-handed mode. */
    private fun sidePanel(left: Boolean): LinearLayout {
        val d = resources.displayMetrics.density
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        val expand = ImageView(this).apply {
            setImageResource(R.drawable.ic_expand)
            contentDescription = getString(R.string.full_width)
            scaleType = ImageView.ScaleType.CENTER
            setOnClickListener { setOneHanded("off") }
        }
        val move = ImageView(this).apply {
            setImageResource(if (left) R.drawable.ic_chevron_left else R.drawable.ic_chevron_right)
            contentDescription = getString(if (left) R.string.move_left else R.string.move_right)
            scaleType = ImageView.ScaleType.CENTER
            setOnClickListener { setOneHanded(if (left) "left" else "right") }
        }
        col.addView(expand, LinearLayout.LayoutParams((48 * d).toInt(), (64 * d).toInt()))
        col.addView(move, LinearLayout.LayoutParams((48 * d).toInt(), (64 * d).toInt()))
        col.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT)
        return col
    }

    private fun applySettings() {
        if (root == null) return
        theme = InkeyTheme.resolve(this, prefs.theme)
        root?.setBackgroundColor(theme.background)
        strip.applyTheme(theme)
        keyboard.theme = theme
        keyboard.rowHeightDp = prefs.rowHeightDp()
        // The window above the keys is free, so previews may rise above the suggestion bar too.
        keyboard.overflowTop = 200 * resources.displayMetrics.density
        keyboard.previewEnabled = prefs.keyPreview
        keyboard.trailEnabled = prefs.gestureTrail
        emojiPanel?.applyTheme(theme)
        clipboardPanel?.applyTheme(theme)
        for (side in listOf(sideLeft, sideRight)) {
            for (i in 0 until side.childCount) (side.getChildAt(i) as ImageView).setColorFilter(theme.keyText)
        }
        clipboard.enabled = prefs.clipboardHistory
        applyOneHanded()
        window?.window?.navigationBarColor = theme.background
    }

    private fun applyOneHanded() {
        val mode = prefs.oneHanded
        val screen = resources.displayMetrics.widthPixels
        val sideWidth = if (mode == "off") 0 else (screen * 0.16f).toInt()
        // The buttons sit on the free side: keys on the right means buttons on the left.
        (sideLeft.layoutParams as LinearLayout.LayoutParams).width = if (mode == "right") sideWidth else 0
        (sideRight.layoutParams as LinearLayout.LayoutParams).width = if (mode == "left") sideWidth else 0
        sideLeft.visibility = if (mode == "right") View.VISIBLE else View.GONE
        sideRight.visibility = if (mode == "left") View.VISIBLE else View.GONE
        keyboardRow.requestLayout()
    }

    private fun setOneHanded(mode: String) {
        prefs.oneHanded = mode
        applyOneHanded()
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        learned = LearnedWords(prefs.sp.getStringSet(LEARNED, emptySet()) ?: emptySet())
        suggest?.learned = learned.map
        applySettings()
        language = languageOf(currentSubtype())
        ensureDictionary(language)
        composing.clear()
        composingFromSwipe = false
        justAddedAutoSpace = false
        lastCorrection = null
        symbolTyped = false
        closePanel(show = false)
        voice.stop()

        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val password = cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            ) || (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        val email = variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
        val url = variation == InputType.TYPE_TEXT_VARIATION_URI
        val noSuggestions = info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
        incognito = info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        clipboard.paused = incognito
        emojiPanel?.incognito = incognito
        strip.setIncognito(incognito)
        fieldMode = FieldMode(email = email, url = url)
        wordFeatures = cls == InputType.TYPE_CLASS_TEXT && !password && !email && !url
        keyboard.swipeEnabled = prefs.gesture && wordFeatures
        multiLine = info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        suggestionsAllowed = prefs.suggestions && wordFeatures && !noSuggestions

        pad = when (cls) {
            InputType.TYPE_CLASS_PHONE -> Layouts.Pad.PHONE
            InputType.TYPE_CLASS_DATETIME -> when (variation) {
                InputType.TYPE_DATETIME_VARIATION_DATE -> Layouts.Pad.DATE
                InputType.TYPE_DATETIME_VARIATION_TIME -> Layouts.Pad.TIME
                else -> Layouts.Pad.DATETIME
            }
            else -> Layouts.Pad.NUMBER
        }
        page = when (cls) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_DATETIME, InputType.TYPE_CLASS_PHONE -> Page.NUMBERS
            else -> Page.LETTERS
        }
        basePage = page
        shift = ShiftState.OFF
        showPage()
        updateEnterKey(info)
        strip.setVoiceAvailable(voice.available && !password)
        strip.showToolbar(inPanel = false)
        updateAutoShift()
    }

    private var suggestionsAllowed = true

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        voice.stop()
        if (composing.isNotEmpty()) {
            currentInputConnection?.finishComposingText()
            composing.clear()
        }
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        language = languageOf(newSubtype)
        ensureDictionary(language)
        if (root != null) showPage()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (composing.isNotEmpty() && (newSelStart != candidatesEnd || newSelEnd != candidatesEnd)) {
            // The cursor moved away from the word being typed.
            composing.clear()
            composingFromSwipe = false
            currentInputConnection?.finishComposingText()
            refreshSuggestions()
        }
        val expected = oldSelStart != newSelStart || oldSelEnd != newSelEnd
        if (expected && newSelStart != newSelEnd) {
            justAddedAutoSpace = false
            lastCorrection = null
        }
        updateAutoShift()
    }

    private fun currentSubtype(): InputMethodSubtype? =
        getSystemService(InputMethodManager::class.java)?.currentInputMethodSubtype

    private fun languageOf(subtype: InputMethodSubtype?): Language {
        val tag = subtype?.languageTag?.takeIf { it.isNotEmpty() } ?: subtype?.locale
        return if (tag?.startsWith("en") == true) Language.EN else Language.ES
    }

    private fun ensureDictionary(lang: Language) {
        dictionaries[lang]?.let { useDictionary(lang, it); return }
        if (!loading.add(lang)) return
        loader.execute {
            val dict = try {
                assets.open("dict/${lang.tag}.txt").use { Dictionary.load(it) }
            } catch (e: Exception) {
                null
            }
            main.post {
                loading.remove(lang)
                if (dict != null) {
                    dictionaries[lang] = dict
                    if (lang == language) useDictionary(lang, dict)
                }
            }
        }
    }

    private fun useDictionary(lang: Language, dict: Dictionary) {
        if (suggest != null && decoder != null && dictionaries[lang] === dict && currentDictionary === dict) return
        currentDictionary = dict
        suggest = Suggest(dict, KeyGeometry.qwerty(if (lang == Language.ES) "ñ" else "")).also { it.learned = learned.map }
        decoder = GestureDecoder(dict)
    }

    private var currentDictionary: Dictionary? = null

    // ---------------------------------------------------------------- pages

    private fun showPage() {
        val l = when (page) {
            Page.LETTERS -> Layouts.letters(language, fieldMode, prefs.numberRow)
            Page.SYMBOLS -> Layouts.symbols(fieldMode, backLabel())
            Page.SYMBOLS_MORE -> Layouts.symbolsMore(fieldMode, backLabel())
            Page.NUMBERS -> Layouts.numbers(pad)
            Page.PHONE_SYMBOLS -> Layouts.phoneSymbols(getString(R.string.pause), getString(R.string.wait))
        }
        keyboard.layout = l
        keyboard.shift = shift
        val lang = getString(if (language == Language.ES) R.string.lang_es else R.string.lang_en)
        keyboard.spaceLabel = if (incognito) "${getString(R.string.incognito)} · $lang" else lang
    }

    private fun updateEnterKey(info: EditorInfo) {
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        val noAction = info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        val icon = when {
            noAction || multiLine -> R.drawable.ic_enter
            action == EditorInfo.IME_ACTION_SEARCH -> R.drawable.ic_search
            action == EditorInfo.IME_ACTION_SEND -> R.drawable.ic_send
            action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_NEXT -> R.drawable.ic_next
            action == EditorInfo.IME_ACTION_DONE -> R.drawable.ic_check
            else -> R.drawable.ic_enter
        }
        keyboard.enterIcon = getDrawable(icon)?.mutate()
        keyboard.enterLabel = null
    }

    private fun setShift(s: ShiftState) {
        shift = s
        if (root != null) keyboard.shift = s
    }

    private fun updateAutoShift() {
        if (root == null || page != Page.LETTERS || shift == ShiftState.LOCKED || composing.isNotEmpty()) return
        if (!prefs.autocap || !wordFeatures) return
        val ei = currentInputEditorInfo ?: return
        val caps = currentInputConnection?.getCursorCapsMode(ei.inputType) ?: 0
        setShift(if (caps != 0) ShiftState.ON else ShiftState.OFF)
    }

    // ---------------------------------------------------------------- keys

    override fun onKeyDown(key: Key) {
        if (prefs.vibrate) vibrate()
        if (prefs.sound) {
            val fx = when (key.code) {
                Codes.DELETE -> AudioManager.FX_KEYPRESS_DELETE
                Codes.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
                Codes.ENTER -> AudioManager.FX_KEYPRESS_RETURN
                else -> AudioManager.FX_KEYPRESS_STANDARD
            }
            getSystemService(AudioManager::class.java)?.playSoundEffect(fx, -1f)
        }
    }

    private fun vibrate() {
        val v = getSystemService(Vibrator::class.java) ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= 29) {
            v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        } else {
            v.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    override fun onKey(key: Key) {
        when (key.code) {
            Codes.SHIFT -> toggleShift()
            Codes.SYMBOLS -> {
                finishWord(false)
                page = if (basePage == Page.NUMBERS && pad == Layouts.Pad.PHONE) Page.PHONE_SYMBOLS else Page.SYMBOLS
                symbolTyped = false
                showPage()
            }
            Codes.SYMBOLS_MORE -> { page = Page.SYMBOLS_MORE; showPage() }
            Codes.ALPHA -> { page = basePage; showPage(); updateAutoShift() }
            Codes.ENTER -> handleEnter()
            Codes.EMOJI -> openPanel(Panel.EMOJI)
            Codes.SPACE -> handleSpace()
            Codes.DELETE -> onDelete()
            else -> if (key.code > 0) typeChar(key.code.toChar())
        }
    }

    override fun onText(text: String) {
        if (text.length == 1) typeChar(text[0]) else {
            finishWord(false)
            commit(text)
        }
    }

    private fun toggleShift() {
        val now = SystemClock.uptimeMillis()
        val next = when (shift) {
            ShiftState.OFF -> ShiftState.ON
            ShiftState.ON -> if (now - lastShiftTap < DOUBLE_TAP_MS) ShiftState.LOCKED else ShiftState.OFF
            ShiftState.LOCKED -> ShiftState.OFF
        }
        lastShiftTap = now
        setShift(next)
    }

    private fun commit(text: CharSequence) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun typeChar(raw: Char) {
        val ic = currentInputConnection ?: return
        val c = if (raw.isLetter() && shift != ShiftState.OFF) raw.uppercaseChar() else raw
        lastCorrection = null
        val wordChar = c.isLetter() || (c == '\'' && composing.isNotEmpty())
        if (wordChar && wordFeatures && page == Page.LETTERS) {
            if (composingFromSwipe) composingFromSwipe = false
            composing.append(c)
            ic.setComposingText(composing, 1)
            justAddedAutoSpace = false
            if (shift == ShiftState.ON) setShift(ShiftState.OFF)
            refreshSuggestions()
            return
        }
        val separator = c in SEPARATORS
        if (composing.isNotEmpty()) finishWord(autocorrect = separator && !c.isDigit())
        if (c in SPACE_AFTER && justAddedAutoSpace) {
            val before = ic.getTextBeforeCursor(1, 0)
            if (before == " ") ic.deleteSurroundingText(1, 0)
            commit("$c ")
            justAddedAutoSpace = true
        } else {
            commit(c.toString())
            justAddedAutoSpace = false
        }
        if (shift == ShiftState.ON) setShift(ShiftState.OFF)
        if (page == Page.SYMBOLS || page == Page.SYMBOLS_MORE) symbolTyped = true
        refreshSuggestions()
    }

    /** Commits the word being typed, corrected if [autocorrect] and a correction is due. */
    private fun finishWord(autocorrect: Boolean) {
        if (composing.isEmpty()) return
        val ic = currentInputConnection ?: return
        val typed = composing.toString()
        var out = typed
        val s = suggest
        if (autocorrect && prefs.autocorrect && suggestionsAllowed && !composingFromSwipe && s != null) {
            val r = s.suggest(typed)
            r.autoCorrection?.let { out = it }
            if (r.autoCorrection == null && !r.typedIsWord && !incognito && learned.seen(typed)) saveLearned()
        }
        ic.commitText(out, 1)
        lastCorrection = if (out != typed) Triple(typed, out, "") else null
        composing.clear()
        composingFromSwipe = false
    }

    private fun handleSpace() {
        val ic = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        if (composing.isNotEmpty()) {
            val fromSwipe = composingFromSwipe
            finishWord(autocorrect = !fromSwipe)
            commit(" ")
            lastCorrection = lastCorrection?.copy(third = " ")
            justAddedAutoSpace = false
            lastSpace = now
        } else if (prefs.doubleSpace && wordFeatures && now - lastSpace < DOUBLE_SPACE_MS) {
            val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
            if (before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()) {
                ic.deleteSurroundingText(1, 0)
                commit(". ")
                lastSpace = 0L
            } else {
                commit(" ")
                lastSpace = now
            }
            justAddedAutoSpace = false
        } else {
            if (justAddedAutoSpace) {
                // The space is already there after a picked word.
                justAddedAutoSpace = false
            } else {
                commit(" ")
            }
            lastSpace = now
        }
        if ((page == Page.SYMBOLS || page == Page.SYMBOLS_MORE) && symbolTyped && basePage == Page.LETTERS) {
            page = Page.LETTERS
            showPage()
        }
        refreshSuggestions()
    }

    private fun handleEnter() {
        val ic = currentInputConnection ?: return
        finishWord(autocorrect = true)
        lastCorrection = null
        justAddedAutoSpace = false
        val ei = currentInputEditorInfo
        val action = (ei?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val noAction = (ei?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        when {
            multiLine || noAction || action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED -> {
                if (multiLine) commit("\n") else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            }
            else -> ic.performEditorAction(action)
        }
        refreshSuggestions()
    }

    override fun onDelete() {
        val ic = currentInputConnection ?: return
        justAddedAutoSpace = false
        val corr = lastCorrection
        if (corr != null && composing.isEmpty()) {
            val (typed, out, trail) = corr
            val before = ic.getTextBeforeCursor(out.length + trail.length, 0)?.toString()
            lastCorrection = null
            if (before == out + trail) {
                ic.deleteSurroundingText(out.length + trail.length, 0)
                commit(typed + trail)
                if (!incognito && learned.add(typed)) saveLearned()
                return
            }
        }
        lastCorrection = null
        if (composing.isNotEmpty()) {
            if (composingFromSwipe) {
                composing.clear()
                composingFromSwipe = false
                ic.commitText("", 1)
            } else {
                composing.setLength(composing.length - 1)
                if (composing.isEmpty()) ic.commitText("", 1) else ic.setComposingText(composing, 1)
            }
            refreshSuggestions()
            return
        }
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    override fun onDeleteWords(count: Int) {
        val ic = currentInputConnection ?: return
        finishWord(false)
        lastCorrection = null
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }
        val before = ic.getTextBeforeCursor(1000, 0)?.toString() ?: return
        var i = before.length
        repeat(count) {
            while (i > 0 && before[i - 1].isWhitespace()) i--
            if (i > 0 && !TextUtil.isWordChar(before[i - 1])) {
                i--
            } else {
                while (i > 0 && TextUtil.isWordChar(before[i - 1])) i--
            }
        }
        val n = before.length - i
        if (n > 0) ic.deleteSurroundingText(n, 0)
        refreshSuggestions()
    }

    override fun onCursor(steps: Int) {
        val ic = currentInputConnection ?: return
        if (composing.isNotEmpty()) {
            ic.finishComposingText()
            composing.clear()
            composingFromSwipe = false
        }
        lastCorrection = null
        justAddedAutoSpace = false
        val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(kotlin.math.abs(steps)) { sendDownUpKeyEvents(code) }
        refreshSuggestions()
    }

    override fun onSpaceLongPress() {
        getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
    }

    // ---------------------------------------------------------------- swipe

    override fun onSwipeStart() {}

    override fun onSwipe(points: List<KeyGeometry.Point>) {
        val ic = currentInputConnection ?: return
        val geo = keyboard.geometry() ?: return
        val dec = decoder ?: return
        val found = dec.decode(points, geo, 5, learned.map.values)
        if (found.isEmpty()) return
        val words = found.map {
            when (shift) {
                ShiftState.LOCKED -> it.uppercase(Locale.ROOT)
                ShiftState.ON -> TextUtil.capitalize(it)
                ShiftState.OFF -> it
            }
        }
        if (composing.isNotEmpty()) finishWord(autocorrect = !composingFromSwipe)
        lastCorrection = null
        val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
        if (before.isNotEmpty() && !before[0].isWhitespace() && before[0] !in NO_SPACE_AFTER) commit(" ")
        composing.setLength(0)
        composing.append(words[0])
        composingFromSwipe = true
        justAddedAutoSpace = false
        ic.setComposingText(composing, 1)
        if (shift == ShiftState.ON) setShift(ShiftState.OFF)
        if (suggestionsAllowed) strip.showSuggestions(words, highlight = false) else strip.showToolbar(false)
    }

    // ---------------------------------------------------------------- suggestions

    private fun refreshSuggestions() {
        if (root == null || panel != Panel.NONE || voice.listening) return
        val s = suggest
        if (!suggestionsAllowed || s == null || composing.isEmpty() || composingFromSwipe) {
            if (!composingFromSwipe) strip.showToolbar(inPanel = false)
            return
        }
        s.learned = learned.map
        val typed = composing.toString()
        val r = s.suggest(typed)
        val correction = if (prefs.autocorrect) r.autoCorrection else null
        if (correction != null && correction != typed) {
            strip.showSuggestions(listOf(correction) + r.words.filter { it != correction }, highlight = true, literal = typed)
        } else {
            val list = if (r.typedIsWord) listOf(typed) + r.words.filter { !it.equals(typed, ignoreCase = true) } else r.words
            strip.showSuggestions(list, highlight = false, literal = if (!r.typedIsWord && list.none { it == typed }) typed else null)
        }
    }

    override fun onSuggestionPicked(word: String, index: Int) {
        val ic = currentInputConnection ?: return
        if (composing.isEmpty()) return
        val typed = composing.toString()
        if (!incognito && word == typed && suggest?.suggest(typed)?.typedIsWord == false) {
            if (learned.add(typed)) saveLearned()
        }
        ic.commitText(word, 1)
        commit(" ")
        composing.clear()
        composingFromSwipe = false
        justAddedAutoSpace = true
        lastCorrection = null
        refreshSuggestions()
        updateAutoShift()
    }

    private fun saveLearned() {
        prefs.sp.edit().putStringSet(LEARNED, learned.dump()).apply()
        suggest?.learned = learned.map
    }

    // ---------------------------------------------------------------- toolbar and panels

    override fun onAction(action: SuggestionStrip.Action) {
        when (action) {
            SuggestionStrip.Action.CLIPBOARD -> if (panel == Panel.CLIPBOARD) closePanel(true) else openPanel(Panel.CLIPBOARD)
            SuggestionStrip.Action.ONE_HANDED -> setOneHanded(if (prefs.oneHanded == "off") "right" else "off")
            SuggestionStrip.Action.SETTINGS -> openSettings(requestMic = false)
            SuggestionStrip.Action.VOICE -> startVoice()
            SuggestionStrip.Action.KEYBOARD -> closePanel(true)
            SuggestionStrip.Action.CLOSE_VOICE -> {
                voice.stop()
                strip.showToolbar(inPanel = panel != Panel.NONE)
            }
        }
    }

    private fun openSettings(requestMic: Boolean) {
        val i = Intent(this, SettingsActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (requestMic) i.putExtra(SettingsActivity.EXTRA_REQUEST_MIC, true)
        startActivity(i)
    }

    private fun openPanel(p: Panel) {
        finishWord(false)
        lastCorrection = null
        val height = keyboard.height.takeIf { it > 0 } ?: keyboard.measuredHeight
        val view: View = when (p) {
            Panel.EMOJI -> (emojiPanel ?: EmojiPanel(this, prefs.sp, this).also { emojiPanel = it })
                .also { it.incognito = incognito; it.applyTheme(theme); it.open() }
            Panel.CLIPBOARD -> (clipboardPanel ?: ClipboardPanel(this, clipboard) { text -> pasteClip(text) }.also { clipboardPanel = it })
                .also { it.applyTheme(theme); it.refresh() }
            Panel.NONE -> return
        }
        content.removeView(emojiPanel)
        content.removeView(clipboardPanel)
        content.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height))
        keyboardRow.visibility = View.INVISIBLE
        panel = p
        strip.showToolbar(inPanel = true)
    }

    private fun closePanel(show: Boolean) {
        if (root == null) return
        content.removeView(emojiPanel)
        content.removeView(clipboardPanel)
        keyboardRow.visibility = View.VISIBLE
        panel = Panel.NONE
        if (show) {
            strip.showToolbar(inPanel = false)
            updateAutoShift()
        }
    }

    private fun pasteClip(text: String) {
        commit(text)
        closePanel(true)
    }

    override fun onEmoji(emoji: String) {
        commit(emoji)
        justAddedAutoSpace = false
    }

    override fun onEmojiDelete() {
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    override fun onEmojiClose() = closePanel(true)

    // ---------------------------------------------------------------- voice

    private fun startVoice() {
        if (!voice.available) {
            strip.showVoice(getString(R.string.voice_unavailable))
            main.postDelayed({ if (!voice.listening) strip.showToolbar(panel != Panel.NONE) }, 2500)
            return
        }
        if (!voice.hasPermission) {
            openSettings(requestMic = true)
            return
        }
        finishWord(false)
        strip.showVoice(getString(R.string.voice_listening))
        val tag = if (language == Language.EN) "en-US" else {
            val l = Locale.getDefault()
            if (l.language == "es") l.toLanguageTag() else "es-ES"
        }
        voice.start(tag)
    }

    override fun onVoiceReady() {}

    override fun onVoicePartial(text: String) {
        strip.showVoice(text)
    }

    override fun onVoiceResult(text: String) {
        val ic = currentInputConnection
        if (ic != null && text.isNotBlank()) {
            val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
            var out = text
            if (before.isEmpty() || before.endsWith(". ") || before.endsWith("\n") || (before == " " && autoCapHere())) {
                out = TextUtil.capitalize(out)
            }
            if (before.isNotEmpty() && !before[0].isWhitespace() && before[0] !in NO_SPACE_AFTER) out = " $out"
            commit(out)
        }
        voice.stop()
        strip.showToolbar(inPanel = panel != Panel.NONE)
        updateAutoShift()
    }

    private fun autoCapHere(): Boolean {
        val ei = currentInputEditorInfo ?: return false
        return (currentInputConnection?.getCursorCapsMode(ei.inputType) ?: 0) != 0
    }

    override fun onVoiceError(noMatch: Boolean) {
        voice.stop()
        strip.showVoice(getString(R.string.voice_error))
        main.postDelayed({ if (!voice.listening) strip.showToolbar(panel != Panel.NONE) }, 2500)
    }

    companion object {
        private const val LEARNED = "learned_words"
        private const val DOUBLE_TAP_MS = 350L
        private const val DOUBLE_SPACE_MS = 600L
        private const val SEPARATORS = ".,;:!?)]}\"”»…-/ "
        private const val SPACE_AFTER = ".,;:!?"
        private const val NO_SPACE_AFTER = "([{¿¡\"“'«-/@#\n"
    }
}
