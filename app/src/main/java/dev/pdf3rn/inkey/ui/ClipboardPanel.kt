package dev.pdf3rn.inkey.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import dev.pdf3rn.inkey.R
import dev.pdf3rn.inkey.clip.ClipboardHistory
import dev.pdf3rn.inkey.keyboard.InkeyTheme

/** Recent copies: tap to paste, pin to keep, long press to remove. */
@SuppressLint("ViewConstructor")
class ClipboardPanel(
    context: Context,
    private val history: ClipboardHistory,
    private val onPaste: (String) -> Unit,
) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val title = TextView(context)
    private val clear = TextView(context)
    private val list = ListView(context)
    private val empty = TextView(context)
    private var items: List<ClipboardHistory.Item> = emptyList()
    private var theme = InkeyTheme.light

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = (convertView as? LinearLayout) ?: makeRow()
            val item = items[position]
            val text = row.getChildAt(0) as TextView
            val pin = row.getChildAt(1) as ImageView
            text.text = item.text
            text.setTextColor(theme.keyText)
            pin.imageTintList = ColorStateList.valueOf(if (item.pinned) theme.accent else theme.hintText)
            pin.contentDescription = context.getString(if (item.pinned) R.string.unpin else R.string.pin)
            pin.setOnClickListener { history.togglePin(item) }
            row.background = GradientDrawable().apply { cornerRadius = 10 * density; setColor(theme.key) }
            return row
        }
    }

    private fun makeRow(): LinearLayout {
        val row = LinearLayout(context)
        row.orientation = HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding((12 * density).toInt(), (8 * density).toInt(), 0, (8 * density).toInt())
        val tv = TextView(context)
        tv.maxLines = 2
        tv.ellipsize = TextUtils.TruncateAt.END
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        row.addView(tv, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val pin = ImageView(context)
        pin.setImageResource(R.drawable.ic_pin)
        pin.scaleType = ImageView.ScaleType.CENTER
        row.addView(pin, LayoutParams((44 * density).toInt(), (40 * density).toInt()))
        return row
    }

    init {
        orientation = VERTICAL
        val header = LinearLayout(context)
        header.orientation = HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding((14 * density).toInt(), 0, (8 * density).toInt(), 0)
        title.text = context.getString(R.string.clipboard)
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        header.addView(title, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        clear.text = context.getString(R.string.clipboard_clear)
        clear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        clear.setPadding((10 * density).toInt(), (8 * density).toInt(), (10 * density).toInt(), (8 * density).toInt())
        clear.setOnClickListener { history.clearUnpinned() }
        header.addView(clear)
        addView(header, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (40 * density).toInt()))

        list.adapter = adapter
        list.divider = null
        list.dividerHeight = (6 * density).toInt()
        list.setPadding((8 * density).toInt(), 0, (8 * density).toInt(), (8 * density).toInt())
        list.clipToPadding = false
        list.setOnItemClickListener { _, _, position, _ -> onPaste(items[position].text) }
        list.setOnItemLongClickListener { _, _, position, _ -> history.remove(items[position]); true }
        addView(list, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        empty.gravity = Gravity.CENTER
        empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        empty.setPadding((24 * density).toInt(), 0, (24 * density).toInt(), 0)
        addView(empty, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun refresh() {
        items = if (history.enabled) history.items() else emptyList()
        adapter.notifyDataSetChanged()
        val none = items.isEmpty()
        list.visibility = if (none) View.GONE else View.VISIBLE
        empty.visibility = if (none) View.VISIBLE else View.GONE
        empty.text = context.getString(if (history.enabled) R.string.clipboard_empty else R.string.clipboard_off)
        clear.visibility = if (items.any { !it.pinned }) View.VISIBLE else View.GONE
    }

    fun applyTheme(t: InkeyTheme) {
        theme = t
        setBackgroundColor(t.background)
        title.setTextColor(t.stripText)
        clear.setTextColor(t.accent)
        empty.setTextColor(t.hintText)
        adapter.notifyDataSetChanged()
    }
}
