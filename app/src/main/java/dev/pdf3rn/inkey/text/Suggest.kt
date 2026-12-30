package dev.pdf3rn.inkey.text

import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * Turns the word being typed into suggestions and, when the typed word is not a
 * known word, an automatic correction.
 */
class Suggest(
    private val dict: Dictionary,
    private val geometry: KeyGeometry,
) {
    /** Words the user taught the keyboard: lower case form to the form to type. */
    var learned: Map<String, String> = emptyMap()

    data class Result(
        /** Best first. Already in the capitalization the user typed. */
        val words: List<String>,
        /** The word that replaces the typed one when a separator is typed, if any. */
        val autoCorrection: String?,
        val typedIsWord: Boolean,
    )

    private class Candidate(val word: String, var score: Int, var correction: Boolean, var exactKey: Boolean)

    fun suggest(typed: String, max: Int = 3): Result {
        if (typed.isEmpty()) return Result(emptyList(), null, false)
        val lower = typed.lowercase(Locale.ROOT)
        val key = TextUtil.normalize(lower)
        val dictIdx = dict.indexOf(lower)
        val learnedForm = learned[lower]
        val typedIsWord = dictIdx >= 0 || learnedForm != null
        val candidates = LinkedHashMap<String, Candidate>()

        fun add(word: String, score: Int, correction: Boolean, exactKey: Boolean = false) {
            val k = word.lowercase(Locale.ROOT)
            val c = candidates[k]
            if (c == null) {
                candidates[k] = Candidate(word, score, correction, exactKey)
            } else if (score > c.score) {
                c.score = score
                c.correction = correction
                c.exactKey = c.exactKey || exactKey
            }
        }

        // The typed word itself and its accented forms ("cancion" -> "canción").
        if (learnedForm != null) add(learnedForm, 255 + EXACT_BONUS, false, true)
        for (i in dict.withKey(key)) {
            val same = dict.words[i].lowercase(Locale.ROOT) == lower
            add(dict.words[i], dict.freqs[i] + EXACT_BONUS + if (same) 20 else 0, !same, true)
        }

        // Completions of what has been typed so far.
        for (i in dict.completions(key, 24)) {
            val extra = dict.keys[i].length - key.length
            if (extra == 0) continue
            add(dict.words[i], dict.freqs[i] - 10 - 4 * min(extra, 5), false)
        }
        for ((l, w) in learned) {
            if (l.length > lower.length && TextUtil.normalize(l).startsWith(key)) add(w, 200 - 6 * min(l.length - lower.length, 5), false)
        }

        // Typos: words a couple of key presses away.
        if (key.length >= 2) {
            val limit = maxCost(key.length)
            for (len in (key.length - 2).coerceAtLeast(1)..key.length + 2) {
                for (i in dict.withLength(len)) {
                    val k = dict.keys[i]
                    if (k[0] != key[0] && !geometry.isNeighbor(k[0], key[0])) continue
                    val cost = distance(key, k, limit)
                    if (cost <= limit && cost > 0) {
                        add(dict.words[i], dict.freqs[i] - COST_WEIGHT * cost - if (typedIsWord) KNOWN_WORD_PENALTY else 0, true)
                    }
                }
            }
        }

        val ranked = candidates.values.sortedByDescending { it.score }
        val words = ranked.take(max).map { TextUtil.matchCase(typed, it.word) }
        val best = ranked.firstOrNull()
        var correction: String? = null
        if (best != null && key.isNotEmpty()) {
            if (typedIsWord) {
                // Known words stay, except for capitalization the dictionary insists on ("i" -> "I").
                val form = learnedForm ?: dict.words[dictIdx]
                if (form != lower && form.lowercase(Locale.ROOT) == lower && typed == lower) correction = form
            } else if (best.correction && key.any { it.isLetter() }) {
                correction = TextUtil.matchCase(typed, best.word)
            }
        }
        return Result(words, correction, typedIsWord)
    }

    private fun maxCost(length: Int): Int = when {
        length <= 3 -> 2
        length <= 6 -> 3
        else -> 4
    }

    /**
     * Weighted Damerau-Levenshtein distance. Neighbouring keys and swapped letters
     * cost 1, other substitutions, extra and missing letters cost 2.
     */
    fun distance(a: String, b: String, limit: Int = Int.MAX_VALUE): Int {
        if (abs(a.length - b.length) * 2 > limit) return limit + 1
        val n = a.length
        val m = b.length
        var prev2 = IntArray(m + 1)
        var prev = IntArray(m + 1) { it * 2 }
        var cur = IntArray(m + 1)
        for (i in 1..n) {
            cur[0] = i * 2
            var rowMin = cur[0]
            for (j in 1..m) {
                val ca = a[i - 1]
                val cb = b[j - 1]
                val sub = when {
                    ca == cb -> 0
                    geometry.isNeighbor(ca, cb) || isAccentPair(ca, cb) -> 1
                    else -> 2
                }
                var v = minOf(prev[j - 1] + sub, prev[j] + 2, cur[j - 1] + 2)
                if (i > 1 && j > 1 && ca == b[j - 2] && a[i - 2] == cb) v = min(v, prev2[j - 2] + 1)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > limit) return limit + 1
            val t = prev2
            prev2 = prev
            prev = cur
            cur = t
        }
        return prev[m]
    }

    private fun isAccentPair(a: Char, b: Char): Boolean = (a == 'n' && b == 'ñ') || (a == 'ñ' && b == 'n')

    companion object {
        private const val EXACT_BONUS = 60
        private const val COST_WEIGHT = 22
        private const val KNOWN_WORD_PENALTY = 30
    }
}
