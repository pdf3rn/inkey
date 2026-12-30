package dev.pdf3rn.inkey.settings

import android.content.Context
import android.content.SharedPreferences

/** All of Inkey's settings, kept in one SharedPreferences file. */
class Prefs(context: Context) {
    val sp: SharedPreferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    val suggestions get() = sp.getBoolean(SUGGESTIONS, true)
    val autocorrect get() = sp.getBoolean(AUTOCORRECT, true)
    val gesture get() = sp.getBoolean(GESTURE, true)
    val gestureTrail get() = sp.getBoolean(GESTURE_TRAIL, true)
    val autocap get() = sp.getBoolean(AUTOCAP, true)
    val doubleSpace get() = sp.getBoolean(DOUBLE_SPACE, true)
    val numberRow get() = sp.getBoolean(NUMBER_ROW, false)
    val vibrate get() = sp.getBoolean(VIBRATE, true)
    val sound get() = sp.getBoolean(SOUND, false)
    val keyPreview get() = sp.getBoolean(KEY_PREVIEW, true)
    val clipboardHistory get() = sp.getBoolean(CLIPBOARD, true)
    val theme: String get() = sp.getString(THEME, "auto") ?: "auto"
    val height: String get() = sp.getString(HEIGHT, "normal") ?: "normal"

    /** "off", "left" or "right". */
    var oneHanded: String
        get() = sp.getString(ONE_HANDED, "off") ?: "off"
        set(v) = sp.edit().putString(ONE_HANDED, v).apply()

    fun rowHeightDp(): Int = when (height) {
        "short" -> 48
        "tall" -> 62
        else -> 55
    }

    companion object {
        const val FILE = "inkey"
        const val SUGGESTIONS = "suggestions"
        const val AUTOCORRECT = "autocorrect"
        const val GESTURE = "gesture"
        const val GESTURE_TRAIL = "gesture_trail"
        const val AUTOCAP = "autocap"
        const val DOUBLE_SPACE = "double_space"
        const val NUMBER_ROW = "number_row"
        const val VIBRATE = "vibrate"
        const val SOUND = "sound"
        const val KEY_PREVIEW = "key_preview"
        const val CLIPBOARD = "clipboard_history"
        const val THEME = "theme"
        const val HEIGHT = "height"
        const val ONE_HANDED = "one_handed"
    }
}
