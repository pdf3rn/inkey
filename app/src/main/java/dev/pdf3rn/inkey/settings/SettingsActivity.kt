package dev.pdf3rn.inkey.settings

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import dev.pdf3rn.inkey.BuildConfig
import dev.pdf3rn.inkey.R

/** Setup steps and settings, built in code to keep the app small. */
class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var step1: Button
    private lateinit var step2: Button
    private lateinit var mic: Button
    private val density get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val scroll = ScrollView(this)
        scroll.fitsSystemWindows = true
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val pad = (16 * density).toInt()
        col.setPadding(pad, pad, pad, pad * 2)
        scroll.addView(col)

        col.addView(title(getString(R.string.setup_title), 26f))
        val setup = card(col)
        step1 = button(setup) { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        step2 = button(setup) { getSystemService(InputMethodManager::class.java)?.showInputMethodPicker() }
        val test = EditText(this)
        test.hint = getString(R.string.setup_try)
        setup.addView(test, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        section(col, R.string.section_typing)
        val typing = card(col)
        switch(typing, R.string.pref_suggestions, Prefs.SUGGESTIONS, true)
        switch(typing, R.string.pref_autocorrect, Prefs.AUTOCORRECT, true)
        switch(typing, R.string.pref_gesture, Prefs.GESTURE, true)
        switch(typing, R.string.pref_gesture_trail, Prefs.GESTURE_TRAIL, true)
        switch(typing, R.string.pref_autocap, Prefs.AUTOCAP, true)
        switch(typing, R.string.pref_double_space, Prefs.DOUBLE_SPACE, true)
        button(typing, getString(R.string.pref_learned)) {
            prefs.sp.edit().remove("learned_words").apply()
            Toast.makeText(this, R.string.learned_cleared, Toast.LENGTH_SHORT).show()
        }

        section(col, R.string.section_look)
        val look = card(col)
        choice(look, R.string.pref_theme, Prefs.THEME, "auto",
            listOf("auto" to R.string.theme_auto, "light" to R.string.theme_light, "dark" to R.string.theme_dark))
        choice(look, R.string.pref_height, Prefs.HEIGHT, "normal",
            listOf("short" to R.string.height_small, "normal" to R.string.height_normal, "tall" to R.string.height_tall))
        switch(look, R.string.pref_number_row, Prefs.NUMBER_ROW, false)
        switch(look, R.string.pref_popup, Prefs.KEY_PREVIEW, true)
        switch(look, R.string.pref_vibrate, Prefs.VIBRATE, true)
        switch(look, R.string.pref_sound, Prefs.SOUND, false)

        section(col, R.string.section_extras)
        val extras = card(col)
        switch(extras, R.string.pref_clipboard, Prefs.CLIPBOARD, true)
        extras.addView(small(getString(R.string.pref_clipboard_summary)))
        mic = button(extras) { requestMic() }

        section(col, R.string.section_about)
        val about = card(col)
        about.addView(small(getString(R.string.about_text, BuildConfig.VERSION_NAME)))

        setContentView(scroll)
        if (intent?.getBooleanExtra(EXTRA_REQUEST_MIC, false) == true) requestMic()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) refresh()
    }

    private fun refresh() {
        val enabled = isEnabled()
        val selected = isSelected()
        step1.text = getString(if (enabled) R.string.setup_step1_done else R.string.setup_step1)
        step1.isEnabled = !enabled
        step2.text = getString(if (selected) R.string.setup_step2_done else R.string.setup_step2)
        step2.isEnabled = enabled && !selected
        val micOk = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        mic.text = getString(if (micOk) R.string.pref_mic_done else R.string.pref_mic)
        mic.isEnabled = !micOk
    }

    private fun isEnabled(): Boolean =
        getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.any { it.packageName == packageName } == true

    private fun isSelected(): Boolean =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true

    private fun requestMic() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    // ---------------------------------------------------------------- small builders

    private fun title(text: String, sp: Float) = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(getColor(R.color.inkey_text))
        setPadding(0, (8 * density).toInt(), 0, (12 * density).toInt())
    }

    private fun small(text: String) = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTextColor(getColor(R.color.inkey_text_secondary))
        setPadding(0, (4 * density).toInt(), 0, (8 * density).toInt())
    }

    private fun section(parent: LinearLayout, title: Int) {
        val tv = TextView(this)
        tv.text = getString(title)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        tv.setTextColor(getColor(R.color.inkey_accent))
        tv.setPadding((4 * density).toInt(), (20 * density).toInt(), 0, (8 * density).toInt())
        parent.addView(tv)
    }

    private fun card(parent: LinearLayout): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        val p = (14 * density).toInt()
        c.setPadding(p, (6 * density).toInt(), p, (6 * density).toInt())
        c.background = GradientDrawable().apply {
            cornerRadius = 18 * density
            setColor(getColor(R.color.inkey_settings_card))
        }
        parent.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return c
    }

    private fun button(parent: LinearLayout, text: String = "", onClick: () -> Unit): Button {
        val b = Button(this, null, android.R.attr.borderlessButtonStyle)
        b.text = text
        b.isAllCaps = false
        b.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        b.setTextColor(getColorStateList(R.color.inkey_text))
        b.setPadding(0, 0, 0, 0)
        b.setOnClickListener { onClick() }
        parent.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (52 * density).toInt()))
        return b
    }

    @Suppress("DEPRECATION")
    private fun switch(parent: LinearLayout, label: Int, key: String, default: Boolean) {
        val s = Switch(this)
        s.text = getString(label)
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        s.setTextColor(getColor(R.color.inkey_text))
        s.isChecked = prefs.sp.getBoolean(key, default)
        s.setOnCheckedChangeListener { _, checked -> prefs.sp.edit().putBoolean(key, checked).apply() }
        parent.addView(s, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (52 * density).toInt()))
    }

    private fun choice(parent: LinearLayout, label: Int, key: String, default: String, options: List<Pair<String, Int>>) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt())
        val name = TextView(this)
        name.text = getString(label)
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        name.setTextColor(getColor(R.color.inkey_text))
        val value = TextView(this)
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        value.setTextColor(getColor(R.color.inkey_text_secondary))
        fun show() {
            val v = prefs.sp.getString(key, default)
            value.text = getString(options.firstOrNull { it.first == v }?.second ?: options[0].second)
        }
        show()
        row.addView(name)
        row.addView(value)
        row.isClickable = true
        row.setOnClickListener {
            val current = options.indexOfFirst { it.first == prefs.sp.getString(key, default) }.coerceAtLeast(0)
            AlertDialog.Builder(this)
                .setTitle(label)
                .setSingleChoiceItems(options.map { getString(it.second) }.toTypedArray(), current) { d, which ->
                    prefs.sp.edit().putString(key, options[which].first).apply()
                    show()
                    d.dismiss()
                }
                .show()
        }
        parent.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (parent.childCount > 0) row.visibility = View.VISIBLE
    }

    companion object {
        const val EXTRA_REQUEST_MIC = "request_mic"
    }
}
