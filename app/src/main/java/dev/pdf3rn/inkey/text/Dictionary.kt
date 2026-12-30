package dev.pdf3rn.inkey.text

import java.io.BufferedReader
import java.io.InputStream
import java.util.Locale

/**
 * A read-only word list with frequencies (0..255), indexed for prefix lookups,
 * accent-insensitive matches and gesture candidates.
 */
class Dictionary(entries: List<Pair<String, Int>>) {
    val size: Int
    val words: Array<String>
    val freqs: IntArray

    /** Accent-free lower case form of each word. */
    val keys: Array<String>

    /** Accent-free form without apostrophes, the letters a swipe passes through. */
    val pathKeys: Array<String>

    private val sortedByKey: IntArray
    private val byLower = HashMap<String, Int>()
    private val byKey = HashMap<String, IntArray>()
    private val byLength: Array<IntArray>
    private val byFirstLast = HashMap<Int, IntArray>()

    init {
        size = entries.size
        words = Array(size) { entries[it].first }
        freqs = IntArray(size) { entries[it].second.coerceIn(0, 255) }
        keys = Array(size) { TextUtil.normalize(words[it]) }
        pathKeys = Array(size) { keys[it].filter { c -> c != '\'' } }
        sortedByKey = (0 until size).sortedWith(compareBy({ keys[it] }, { -freqs[it] })).toIntArray()

        val keyLists = HashMap<String, MutableList<Int>>()
        val lengthLists = HashMap<Int, MutableList<Int>>()
        val firstLastLists = HashMap<Int, MutableList<Int>>()
        for (i in 0 until size) {
            val lower = words[i].lowercase(Locale.ROOT)
            val prev = byLower[lower]
            if (prev == null || freqs[prev] < freqs[i]) byLower[lower] = i
            keyLists.getOrPut(keys[i]) { mutableListOf() }.add(i)
            lengthLists.getOrPut(keys[i].length) { mutableListOf() }.add(i)
            val pk = pathKeys[i]
            if (pk.length >= 2) {
                firstLastLists.getOrPut(firstLast(pk[0], pk[pk.length - 1])) { mutableListOf() }.add(i)
            }
        }
        keyLists.forEach { (k, v) -> byKey[k] = v.toIntArray() }
        val maxLen = (lengthLists.keys.maxOrNull() ?: 0) + 1
        byLength = Array(maxLen) { lengthLists[it]?.toIntArray() ?: IntArray(0) }
        firstLastLists.forEach { (k, v) -> byFirstLast[k] = v.toIntArray() }
    }

    fun indexOf(lowerWord: String): Int = byLower[lowerWord] ?: -1

    fun contains(word: String): Boolean = byLower.containsKey(word.lowercase(Locale.ROOT))

    /** Words whose accent-free form equals [key], e.g. "cancion" gives "canción". */
    fun withKey(key: String): IntArray = byKey[key] ?: EMPTY

    fun withLength(length: Int): IntArray = if (length in byLength.indices) byLength[length] else EMPTY

    fun withFirstLast(first: Char, last: Char): IntArray = byFirstLast[firstLast(first, last)] ?: EMPTY

    /** The most frequent words whose key starts with [prefixKey]. */
    fun completions(prefixKey: String, limit: Int): List<Int> {
        if (prefixKey.isEmpty()) return emptyList()
        var lo = 0
        var hi = size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (keys[sortedByKey[mid]] < prefixKey) lo = mid + 1 else hi = mid
        }
        val best = ArrayList<Int>(limit + 1)
        var i = lo
        while (i < size) {
            val idx = sortedByKey[i]
            if (!keys[idx].startsWith(prefixKey)) break
            insertTop(best, idx, limit)
            i++
        }
        return best
    }

    private fun insertTop(best: MutableList<Int>, idx: Int, limit: Int) {
        var pos = best.size
        while (pos > 0 && freqs[best[pos - 1]] < freqs[idx]) pos--
        if (pos < limit) {
            best.add(pos, idx)
            if (best.size > limit) best.removeAt(best.size - 1)
        }
    }

    companion object {
        private val EMPTY = IntArray(0)

        private fun firstLast(a: Char, b: Char): Int = (a.code shl 16) or b.code

        /** Reads "word<TAB>frequency" lines; lines starting with '#' are comments. */
        fun load(input: InputStream): Dictionary {
            val entries = ArrayList<Pair<String, Int>>(60000)
            input.bufferedReader(Charsets.UTF_8).use { reader: BufferedReader ->
                reader.forEachLine { line ->
                    if (line.isEmpty() || line[0] == '#') return@forEachLine
                    val tab = line.indexOf('\t')
                    if (tab <= 0) return@forEachLine
                    val freq = line.substring(tab + 1).trim().toIntOrNull() ?: return@forEachLine
                    entries.add(line.substring(0, tab) to freq)
                }
            }
            return Dictionary(entries)
        }
    }
}
