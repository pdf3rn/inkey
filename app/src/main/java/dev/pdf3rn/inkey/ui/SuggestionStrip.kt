package dev.pdf3rn.inkey.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.pdf3rn.inkey.R
import dev.pdf3rn.inkey.keyboard.InkeyTheme

/**
 * The bar above the keys. It shows suggestions while a word is being typed and
 * a toolbar (clipboard, one-handed mode, settings, voice) otherwise.
 */
@SuppressLint("ViewConstructor")
class SuggestionStrip(context: Context, private val listener: Listener) : FrameLayout(context) {

    enum class Action { CLIPBOARD, ONE_HANDED, SETTINGS, VOICE, KEYBOARD, CLOSE_VOICE }

    interface Listener {
        fun onSuggestionPicked(word: String, index: Int)
        fun onAction(action: Action)
    }

    private val density = resources.displayMetrics.density
    private val toolbar = LinearLayout(context)
    private val suggestions = LinearLayout(context)
    private val voice = LinearLayout(context)
    private val voiceText = TextView(context)
    private val slots = List(3) { TextView(context) }
    private val dividers = List(2) { View(context) }
    private val buttons = HashMap<Action, ImageView>()
    private val privateIcon = ImageView(context)
    private var words: List<String> = emptyList()
    private var theme = InkeyTheme.light

    init {
        val h = (44 * density).toInt()
        minimumHeight = h
        toolbar.orientation = LinearLayout.HORIZONTAL
        toolbar.gravity = Gravity.CENTER_VERTICAL
        toolbar.setPadding((6 * density).toInt(), 0, (6 * density).toInt(), 0)
        privateIcon.setImageResource(R.drawable.ic_private)
        privateIcon.scaleType = ImageView.ScaleType.CENTER
        privateIcon.contentDescription = context.getString(R.string.incognito_on)
        privateIcon.visibility = View.GONE
        privateIcon.setOnClickListener {
            android.widget.Toast.makeText(context, R.string.incognito_on, android.widget.Toast.LENGTH_SHORT).show()
        }
        toolbar.addView(privateIcon, LinearLayout.LayoutParams((40 * density).toInt(), LayoutParams.MATCH_PARENT))
        addButton(Action.KEYBOARD, R.drawable.ic_keyboard, R.string.abc)
        addButton(Action.CLIPBOARD, R.drawable.ic_clipboard, R.string.clipboard)
        addButton(Action.ONE_HANDED, R.drawable.ic_one_hand, R.string.one_handed)
        addButton(Action.SETTINGS, R.drawable.ic_settings, R.string.settings)
        toolbar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        addButton(Action.VOICE, R.drawable.ic_mic, R.string.voice)
        addView(toolbar, LayoutParams(LayoutParams.MATCH_PARENT, h))

        suggestions.orientation = LinearLayout.HORIZONTAL
        suggestions.gravity = Gravity.CENTER_VERTICAL
        // Order on screen: second best, best, third best.
        val order = listOf(1, 0, 2)
        order.forEachIndexed { pos, idx ->
            val tv = slots[idx]
            tv.gravity = Gravity.CENTER
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            tv.maxLines = 1
            tv.ellipsize = TextUtils.TruncateAt.END
            tv.setPadding((6 * density).toInt(), 0, (6 * density).toInt(), 0)
            tv.setOnClickListener { pick(idx) }
            suggestions.addView(tv, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            if (pos < 2) {
                suggestions.addView(dividers[pos], LinearLayout.LayoutParams((1 * density).toInt().coerceAtLeast(1), (20 * density).toInt()))
            }
        }
        addView(suggestions, LayoutParams(LayoutParams.MATCH_PARENT, h))

        voice.orientation = LinearLayout.HORIZONTAL
        voice.gravity = Gravity.CENTER_VERTICAL
        voice.setPadding((14 * density).toInt(), 0, (6 * density).toInt(), 0)
        voiceText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        voiceText.maxLines = 1
        voiceText.ellipsize = TextUtils.TruncateAt.START
        voice.addView(voiceText, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val stop = makeButton(R.drawable.ic_close, R.string.close) { listener.onAction(Action.CLOSE_VOICE) }
        voice.addView(stop, LinearLayout.LayoutParams((44 * density).toInt(), h))
        buttons[Action.CLOSE_VOICE] = stop
        addView(voice, LayoutParams(LayoutParams.MATCH_PARENT, h))

        showToolbar(inPanel = false)
    }

    private fun makeButton(icon: Int, desc: Int, onClick: () -> Unit): ImageView = ImageView(context).apply {
        setImageResource(icon)
        contentDescription = context.getString(desc)
        scaleType = ImageView.ScaleType.CENTER
        setOnClickListener { onClick() }
    }

    private fun addButton(action: Action, icon: Int, desc: Int) {
        val b = makeButton(icon, desc) { listener.onAction(action) }
        buttons[action] = b
        toolbar.addView(b, LinearLayout.LayoutParams((46 * density).toInt(), LayoutParams.MATCH_PARENT))
    }

    private fun pick(index: Int) {
        val w = words.getOrNull(index) ?: return
        listener.onSuggestionPicked(w, index)
    }

    fun applyTheme(t: InkeyTheme) {
        theme = t
        setBackgroundColor(t.background)
        slots.forEach { it.setTextColor(t.stripText); it.background = ripple(t) }
        dividers.forEach { it.setBackgroundColor(t.divider) }
        voiceText.setTextColor(t.stripText)
        buttons.values.forEach { it.imageTintList = ColorStateList.valueOf(t.stripText); it.background = ripple(t) }
        buttons[Action.VOICE]?.imageTintList = ColorStateList.valueOf(t.accent)
        privateIcon.imageTintList = ColorStateList.valueOf(t.accent)
    }

    private fun ripple(t: InkeyTheme): RippleDrawable {
        val mask = GradientDrawable().apply { cornerRadius = 10 * density; setColor(0xFFFFFFFF.toInt()) }
        return RippleDrawable(ColorStateList.valueOf(t.keyPressed), null, mask)
    }

    /**
     * [list] is best first. [highlight] marks the best one in bold (it will replace the
     * typed word). [literal] is shown in the left slot in quotes, for keeping the typed word.
     */
    fun showSuggestions(list: List<String>, highlight: Boolean, literal: String? = null) {
        if (list.isEmpty() && literal == null) {
            showToolbar(inPanel = false)
            return
        }
        val shown = ArrayList<String>(3)
        shown.addAll(list.take(3))
        if (literal != null) {
            shown.remove(literal)
            shown.add(minOf(1, shown.size), literal)
        }
        words = shown.take(3)
        for (i in 0 until 3) {
            val w = words.getOrNull(i)
            slots[i].text = when {
                w == null -> ""
                w == literal -> "“$w”"
                else -> w
            }
            slots[i].typeface = if (i == 0 && highlight) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            slots[i].isClickable = w != null
        }
        suggestions.visibility = View.VISIBLE
        toolbar.visibility = View.GONE
        voice.visibility = View.GONE
    }

    /** In a panel (emoji, clipboard) the toolbar offers a way back to the keys. */
    fun showToolbar(inPanel: Boolean) {
        words = emptyList()
        buttons[Action.KEYBOARD]?.visibility = if (inPanel) View.VISIBLE else View.GONE
        toolbar.visibility = View.VISIBLE
        suggestions.visibility = View.GONE
        voice.visibility = View.GONE
    }

    fun showVoice(text: String) {
        voiceText.text = text
        voice.visibility = View.VISIBLE
        toolbar.visibility = View.GONE
        suggestions.visibility = View.GONE
    }

    /** Shows that the field asked for incognito typing. */
    fun setIncognito(on: Boolean) {
        privateIcon.visibility = if (on) View.VISIBLE else View.GONE
    }

    fun setVoiceAvailable(available: Boolean) {
        buttons[Action.VOICE]?.visibility = if (available) View.VISIBLE else View.GONE
    }

    val showingSuggestions: Boolean get() = suggestions.visibility == View.VISIBLE
}
