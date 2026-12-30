package dev.pdf3rn.inkey.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/** Colors of the keyboard. Inkey's own palette: ink violet on cool greys. */
class InkeyTheme(
    val dark: Boolean,
    val background: Int,
    val key: Int,
    val specialKey: Int,
    val keyPressed: Int,
    val keyText: Int,
    val hintText: Int,
    val accent: Int,
    val onAccent: Int,
    val stripText: Int,
    val divider: Int,
    val popup: Int,
    val popupSelected: Int,
    val trail: Int,
) {
    companion object {
        val light = InkeyTheme(
            dark = false,
            background = Color.parseColor("#E9EBF1"),
            key = Color.parseColor("#FFFFFF"),
            specialKey = Color.parseColor("#D3D7E2"),
            keyPressed = Color.parseColor("#C2C7D6"),
            keyText = Color.parseColor("#1C1F2A"),
            hintText = Color.parseColor("#7A8094"),
            accent = Color.parseColor("#6C4DF6"),
            onAccent = Color.parseColor("#FFFFFF"),
            stripText = Color.parseColor("#2B2F3C"),
            divider = Color.parseColor("#C9CEDA"),
            popup = Color.parseColor("#FFFFFF"),
            popupSelected = Color.parseColor("#6C4DF6"),
            trail = Color.parseColor("#996C4DF6"),
        )

        val dark = InkeyTheme(
            dark = true,
            background = Color.parseColor("#14161C"),
            key = Color.parseColor("#2C2F3A"),
            specialKey = Color.parseColor("#3B3F4D"),
            keyPressed = Color.parseColor("#4B5061"),
            keyText = Color.parseColor("#ECEEF4"),
            hintText = Color.parseColor("#8C92A6"),
            accent = Color.parseColor("#9A85FF"),
            onAccent = Color.parseColor("#14161C"),
            stripText = Color.parseColor("#DADDE7"),
            divider = Color.parseColor("#353946"),
            popup = Color.parseColor("#3B3F4D"),
            popupSelected = Color.parseColor("#9A85FF"),
            trail = Color.parseColor("#AA9A85FF"),
        )

        fun resolve(context: Context, setting: String): InkeyTheme = when (setting) {
            "light" -> light
            "dark" -> dark
            else -> {
                val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                if (night == Configuration.UI_MODE_NIGHT_YES) dark else light
            }
        }
    }
}
