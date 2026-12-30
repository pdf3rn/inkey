package dev.pdf3rn.inkey.text

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max

/**
 * Finds the words a swipe across the keyboard most likely spells. A word fits a
 * swipe when the swipe starts near its first letter, ends near its last one and
 * passes near every letter in order; the closer the swipe follows the straight
 * path between the letters, and the more common the word, the better it scores.
 */
class GestureDecoder(private val dict: Dictionary) {

    fun decode(
        points: List<KeyGeometry.Point>,
        geometry: KeyGeometry,
        max: Int = 5,
        learned: Collection<String> = emptyList(),
    ): List<String> {
        if (points.size < 2) return emptyList()
        val path = resample(points, SAMPLES)
        val kw = geometry.keyWidth
        val start = points.first()
        val end = points.last()
        val firstKeys = geometry.keysNear(start.x, start.y, 1.3f, 4)
        val lastKeys = geometry.keysNear(end.x, end.y, 1.3f, 4)
        if (firstKeys.isEmpty() || lastKeys.isEmpty()) return emptyList()
        val swipeLength = length(points) / kw

        val scored = ArrayList<Pair<String, Float>>()
        fun consider(word: String, pathKey: String, freq: Int) {
            val letters = collapse(pathKey)
            if (letters.length < 2 || letters.any { !geometry.has(it) }) return
            val ideal = letters.map { geometry.centers.getValue(it) }
            val idealLength = length(ideal) / kw
            if (swipeLength < idealLength * 0.45f - 0.5f || swipeLength > idealLength * 2.6f + 2f) return
            val tightness = passThrough(path, ideal, kw) ?: return
            val location = meanDistance(path, resample(ideal, SAMPLES)) / kw
            val lengthGap = abs(ln((swipeLength + 0.5f) / (idealLength + 0.5f)))
            val ends = (dist(start, ideal.first()) + dist(end, ideal.last())) / kw
            val score = freq / 32f - LOCATION_WEIGHT * location - TIGHTNESS_WEIGHT * tightness -
                LENGTH_WEIGHT * lengthGap - END_WEIGHT * ends
            scored.add(word to score)
        }

        for (f in firstKeys) for (l in lastKeys) {
            for (i in dict.withFirstLast(f, l)) consider(dict.words[i], dict.pathKeys[i], dict.freqs[i])
        }
        for (w in learned) {
            val pk = TextUtil.pathKey(w)
            if (pk.length >= 2 && pk[0] in firstKeys && pk[pk.length - 1] in lastKeys) consider(w, pk, 200)
        }
        return scored.sortedByDescending { it.second }
            .map { it.first }
            .distinctBy { it.lowercase() }
            .take(max)
    }

    /** Mean distance from each letter to the swipe, or null if a letter is missed or out of order. */
    private fun passThrough(path: List<KeyGeometry.Point>, letters: List<KeyGeometry.Point>, kw: Float): Float? {
        var index = 0
        var total = 0f
        for ((n, p) in letters.withIndex()) {
            val searchFrom = if (n == 0) 0 else index
            var bestIdx = -1
            var bestDist = Float.MAX_VALUE
            // The first point under the threshold, then follow it to the local minimum.
            var i = searchFrom
            while (i < path.size) {
                val d = dist(path[i], p)
                if (d < PASS_RADIUS * kw) {
                    bestIdx = i
                    bestDist = d
                    var j = i + 1
                    while (j < path.size) {
                        val dj = dist(path[j], p)
                        if (dj > bestDist) break
                        bestDist = dj
                        bestIdx = j
                        j++
                    }
                    break
                }
                i++
            }
            if (bestIdx < 0) return null
            if (n == letters.size - 1) bestDist = max(bestDist, dist(path.last(), p))
            total += bestDist / kw
            index = bestIdx
        }
        return total / letters.size
    }

    private fun collapse(key: String): String {
        val sb = StringBuilder(key.length)
        for (c in key) if (sb.isEmpty() || sb[sb.length - 1] != c) sb.append(c)
        return sb.toString()
    }

    companion object {
        private const val SAMPLES = 48
        private const val PASS_RADIUS = 0.9f
        private const val LOCATION_WEIGHT = 2.2f
        private const val TIGHTNESS_WEIGHT = 3.0f
        private const val LENGTH_WEIGHT = 3.0f
        private const val END_WEIGHT = 1.5f

        fun dist(a: KeyGeometry.Point, b: KeyGeometry.Point): Float = hypot(a.x - b.x, a.y - b.y)

        fun length(points: List<KeyGeometry.Point>): Float {
            var total = 0f
            for (i in 1 until points.size) total += dist(points[i - 1], points[i])
            return total
        }

        fun meanDistance(a: List<KeyGeometry.Point>, b: List<KeyGeometry.Point>): Float {
            var total = 0f
            for (i in a.indices) total += dist(a[i], b[i])
            return total / a.size
        }

        /** [n] points evenly spaced along the polyline. */
        fun resample(points: List<KeyGeometry.Point>, n: Int): List<KeyGeometry.Point> {
            val total = length(points)
            if (total == 0f) return List(n) { points.first() }
            val step = total / (n - 1)
            val out = ArrayList<KeyGeometry.Point>(n)
            out.add(points.first())
            var acc = 0f
            var prev = points.first()
            var i = 1
            while (i < points.size && out.size < n) {
                val cur = points[i]
                val d = dist(prev, cur)
                if (acc + d >= step && d > 0f) {
                    val t = (step - acc) / d
                    val q = KeyGeometry.Point(prev.x + t * (cur.x - prev.x), prev.y + t * (cur.y - prev.y))
                    out.add(q)
                    prev = q
                    acc = 0f
                } else {
                    acc += d
                    prev = cur
                    i++
                }
            }
            while (out.size < n) out.add(points.last())
            return out
        }
    }
}
