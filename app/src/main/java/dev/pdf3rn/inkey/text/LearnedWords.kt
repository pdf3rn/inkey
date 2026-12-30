package dev.pdf3rn.inkey.text

import java.util.Locale

/**
 * Words the user taught Inkey, kept as "lower case -> form to type". Storage is
 * handled by the caller through [load] and [dump] so this stays plain Kotlin.
 */
class LearnedWords(stored: Collection<String> = emptyList()) {
    private val words = LinkedHashMap<String, String>()
    private val pending = HashMap<String, Int>()

    init {
        stored.forEach { add(it) }
    }

    val map: Map<String, String> get() = words

    fun contains(word: String) = words.containsKey(word.lowercase(Locale.ROOT))

    /** Returns true when the list changed. */
    fun add(word: String): Boolean {
        val w = word.trim('\'')
        if (w.length < 2 || w.length > 40 || w.none { it.isLetter() }) return false
        val key = w.lowercase(Locale.ROOT)
        if (words[key] == w) return false
        words.remove(key)
        words[key] = w
        while (words.size > MAX) words.remove(words.keys.first())
        return true
    }

    /** An unknown word typed and kept twice becomes a learned word. */
    fun seen(word: String): Boolean {
        val key = word.lowercase(Locale.ROOT)
        val n = (pending[key] ?: 0) + 1
        pending[key] = n
        return n >= 2 && add(word)
    }

    fun clear() {
        words.clear()
        pending.clear()
    }

    fun dump(): Set<String> = words.values.toSet()

    companion object {
        const val MAX = 3000
    }
}
