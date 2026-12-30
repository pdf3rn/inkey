package dev.pdf3rn.inkey.text

import kotlin.math.hypot

/** Key centers of the letter layout, in pixels, used for corrections and swipe decoding. */
class KeyGeometry(val centers: Map<Char, Point>, val keyWidth: Float, val keyHeight: Float) {
    data class Point(val x: Float, val y: Float)

    private val neighbors: Map<Char, Set<Char>> = centers.mapValues { (c, p) ->
        centers.filter { (o, q) -> o != c && hypot((p.x - q.x) / keyWidth, (p.y - q.y) / keyHeight) < 1.6f }
            .keys
    }

    fun isNeighbor(a: Char, b: Char): Boolean = neighbors[a]?.contains(b) == true

    fun has(c: Char): Boolean = centers.containsKey(c)

    /** Keys whose center is within [radius] key widths of the point, nearest first. */
    fun keysNear(x: Float, y: Float, radius: Float, max: Int): List<Char> =
        centers.entries
            .map { it.key to hypot((it.value.x - x) / keyWidth, (it.value.y - y) / keyWidth) }
            .filter { it.second <= radius }
            .sortedBy { it.second }
            .take(max)
            .map { it.first }

    companion object {
        /** A plain QWERTY geometry with unit keys, for tests and as a fallback. */
        fun qwerty(extraRow2: String = ""): KeyGeometry {
            val rows = listOf("qwertyuiop", "asdfghjkl$extraRow2", "zxcvbnm")
            val offsets = listOf(0f, if (extraRow2.isEmpty()) 0.5f else 0f, 1.5f)
            val map = HashMap<Char, Point>()
            rows.forEachIndexed { r, row ->
                row.forEachIndexed { i, c -> map[c] = Point((offsets[r] + i + 0.5f) * 100f, (r + 0.5f) * 140f) }
            }
            return KeyGeometry(map, 100f, 140f)
        }
    }
}
