package dev.pdf3rn.inkey.text

import java.text.Normalizer
import java.util.Locale

/** Small helpers shared by the dictionary, the suggestion engine and the gesture decoder. */
object TextUtil {
    private val combiningMarks = Regex("\\p{Mn}+")

    /**
     * Lower case without accents, so "Canción" and "cancion" share a key.
     * "ñ" stays, because it has its own key on the Spanish layout.
     */
    fun normalize(word: String): String {
        val lower = word.lowercase(Locale.ROOT)
        if (lower.all { it in 'a'..'z' || it == '\'' }) return lower
        val protected = lower.replace('ñ', '\u0001')
        return combiningMarks.replace(Normalizer.normalize(protected, Normalizer.Form.NFD), "")
            .replace('\u0001', 'ñ')
    }

    /** The letters a finger has to visit to swipe a word: normalized, apostrophes dropped. */
    fun pathKey(word: String): String = normalize(word).filter { it != '\'' }

    fun isWordChar(c: Char): Boolean = c.isLetter() || c == '\''

    /** Copies the capitalization the user typed onto a suggestion. */
    fun matchCase(typed: String, word: String): String {
        if (typed.isEmpty() || word.isEmpty()) return word
        val letters = typed.filter { it.isLetter() }
        return when {
            letters.length > 1 && letters.all { it.isUpperCase() } -> word.uppercase(Locale.ROOT)
            typed[0].isUpperCase() -> word.replaceFirstChar { it.titlecase(Locale.ROOT) }
            else -> word
        }
    }

    fun capitalize(word: String): String = word.replaceFirstChar { it.titlecase(Locale.ROOT) }
}
