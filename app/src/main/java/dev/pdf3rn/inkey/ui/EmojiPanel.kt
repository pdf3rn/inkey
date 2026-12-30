package dev.pdf3rn.inkey.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.pdf3rn.inkey.R
import dev.pdf3rn.inkey.keyboard.InkeyTheme

/** A grid of emoji with category tabs, recently used ones first. */
@SuppressLint("ViewConstructor")
class EmojiPanel(
    context: Context,
    private val prefs: SharedPreferences,
    private val listener: Listener,
) : LinearLayout(context) {

    interface Listener {
        fun onEmoji(emoji: String)
        fun onEmojiDelete()
        fun onEmojiClose()
    }

    private val density = resources.displayMetrics.density
    private val grid = GridView(context)
    private val tabs = LinearLayout(context)
    private val tabViews = ArrayList<TextView>()
    private val abc = TextView(context)
    private val delete = ImageView(context)
    private val handler = Handler(Looper.getMainLooper())
    private var current: List<String> = emptyList()
    private var theme = InkeyTheme.light
    private var selected = 0

    /** In incognito fields recent emoji are not saved. */
    var incognito = false

    private val recentIcon = "🕘"

    private val adapter = object : BaseAdapter() {
        override fun getCount() = current.size
        override fun getItem(position: Int) = current[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: TextView(context).apply {
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * density).toInt())
            }
            tv.text = current[position]
            return tv
        }
    }

    init {
        orientation = VERTICAL
        grid.numColumns = GridView.AUTO_FIT
        grid.columnWidth = (46 * density).toInt()
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.adapter = adapter
        grid.isVerticalScrollBarEnabled = false
        grid.setOnItemClickListener { _, _, position, _ ->
            val e = current[position]
            remember(e)
            listener.onEmoji(e)
        }
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(context)
        bar.orientation = HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        val barH = (46 * density).toInt()

        abc.text = context.getString(R.string.abc)
        abc.gravity = Gravity.CENTER
        abc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        abc.setOnClickListener { listener.onEmojiClose() }
        bar.addView(abc, LayoutParams((60 * density).toInt(), barH))

        val scroll = HorizontalScrollView(context)
        scroll.isHorizontalScrollBarEnabled = false
        tabs.orientation = HORIZONTAL
        val icons = listOf(recentIcon) + EmojiData.categories.map { it.icon }
        icons.forEachIndexed { i, icon ->
            val tv = TextView(context)
            tv.text = icon
            tv.gravity = Gravity.CENTER
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            tv.setOnClickListener { select(i) }
            tabs.addView(tv, LayoutParams((42 * density).toInt(), barH))
            tabViews.add(tv)
        }
        scroll.addView(tabs)
        bar.addView(scroll, LayoutParams(0, barH, 1f))

        delete.setImageResource(R.drawable.ic_backspace)
        delete.scaleType = ImageView.ScaleType.CENTER
        delete.contentDescription = context.getString(R.string.delete)
        delete.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { listener.onEmojiDelete(); handler.postDelayed(repeat, 400) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(repeat)
            }
            true
        }
        bar.addView(delete, LayoutParams((60 * density).toInt(), barH))
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, barH))
    }

    private val repeat = object : Runnable {
        override fun run() {
            listener.onEmojiDelete()
            handler.postDelayed(this, 60)
        }
    }

    private fun recents(): List<String> =
        prefs.getString(RECENTS, "")!!.split('\n').filter { it.isNotEmpty() }

    private fun remember(e: String) {
        if (incognito) return
        val list = (listOf(e) + recents().filter { it != e }).take(MAX_RECENTS)
        prefs.edit().putString(RECENTS, list.joinToString("\n")).apply()
    }

    fun open() {
        select(if (recents().isEmpty()) 1 else 0)
    }

    private fun select(i: Int) {
        selected = i
        current = if (i == 0) recents() else EmojiData.categories[i - 1].emoji
        adapter.notifyDataSetChanged()
        grid.setSelection(0)
        tabViews.forEachIndexed { idx, tv -> tv.alpha = if (idx == i) 1f else 0.45f }
    }

    fun applyTheme(t: InkeyTheme) {
        theme = t
        setBackgroundColor(t.background)
        abc.setTextColor(t.keyText)
        delete.imageTintList = ColorStateList.valueOf(t.keyText)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacksAndMessages(null)
    }

    companion object {
        private const val RECENTS = "emoji_recents"
        private const val MAX_RECENTS = 40
    }
}
