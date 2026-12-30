package dev.pdf3rn.inkey.clip

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.PersistableBundle
import org.json.JSONArray
import org.json.JSONObject

/**
 * Remembers recent copies while Inkey is the active keyboard. Items expire after
 * an hour unless pinned; items the copying app marks as sensitive are never kept.
 */
class ClipboardHistory(context: Context, private val prefs: SharedPreferences) {
    data class Item(val text: String, val time: Long, val pinned: Boolean)

    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    var enabled = true

    /** True while an incognito field is being edited: copies are not kept. */
    var paused = false
    var onChange: (() -> Unit)? = null

    private val listener = ClipboardManager.OnPrimaryClipChangedListener { capture() }

    fun start() {
        clipboard?.addPrimaryClipChangedListener(listener)
    }

    fun stop() {
        clipboard?.removePrimaryClipChangedListener(listener)
    }

    private fun capture() {
        if (!enabled || paused) return
        val clip = try { clipboard?.primaryClip } catch (e: SecurityException) { null } ?: return
        if (isSensitive(clip.description)) return
        if (clip.itemCount == 0) return
        val text = clip.getItemAt(0).text?.toString()?.trim() ?: return
        if (text.isEmpty() || text.length > MAX_LENGTH) return
        val items = items().filter { it.text != text }.toMutableList()
        val wasPinned = items().any { it.text == text && it.pinned }
        items.add(0, Item(text, System.currentTimeMillis(), wasPinned))
        save(items)
        onChange?.invoke()
    }

    private fun isSensitive(d: ClipDescription?): Boolean {
        val extras: PersistableBundle = d?.extras ?: return false
        val key = if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE"
        return extras.getBoolean(key, false)
    }

    /** Pinned items first, then the newest, without expired ones. */
    fun items(): List<Item> {
        val now = System.currentTimeMillis()
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        val list = ArrayList<Item>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val item = Item(o.getString("t"), o.getLong("w"), o.optBoolean("p"))
                if (item.pinned || now - item.time < TTL_MS) list.add(item)
            }
        } catch (e: Exception) {
            return emptyList()
        }
        return list.sortedWith(compareByDescending<Item> { it.pinned }.thenByDescending { it.time })
    }

    fun togglePin(item: Item) {
        save(items().map { if (it.text == item.text) it.copy(pinned = !it.pinned) else it })
        onChange?.invoke()
    }

    fun remove(item: Item) {
        save(items().filter { it.text != item.text })
        onChange?.invoke()
    }

    fun clearUnpinned() {
        save(items().filter { it.pinned })
        onChange?.invoke()
    }

    private fun save(items: List<Item>) {
        val arr = JSONArray()
        val pinned = items.filter { it.pinned }
        val rest = items.filter { !it.pinned }.take(MAX_ITEMS)
        for (it in pinned + rest) arr.put(JSONObject().put("t", it.text).put("w", it.time).put("p", it.pinned))
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    companion object {
        private const val KEY = "clipboard_items"
        private const val TTL_MS = 60 * 60 * 1000L
        private const val MAX_ITEMS = 20
        private const val MAX_LENGTH = 5000
    }
}
