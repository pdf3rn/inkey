package dev.pdf3rn.inkey.text

import java.io.File

object TestDicts {
    private fun find(name: String): File {
        val candidates = listOf("src/main/assets/dict/$name", "app/src/main/assets/dict/$name")
        return candidates.map { File(it) }.firstOrNull { it.exists() }
            ?: File(System.getProperty("inkey.dict.dir", "."), name)
    }

    val es: Dictionary by lazy { find("es.txt").inputStream().use { Dictionary.load(it) } }
    val en: Dictionary by lazy { find("en.txt").inputStream().use { Dictionary.load(it) } }

    val esGeometry = KeyGeometry.qwerty("ñ")
    val enGeometry = KeyGeometry.qwerty()

    /** A swipe through the key centers of [word], with a little wobble. */
    fun swipe(word: String, geometry: KeyGeometry, wobble: Float = 0.18f, seed: Int = 1): List<KeyGeometry.Point> {
        val rnd = java.util.Random(seed.toLong())
        val letters = TextUtil.pathKey(word)
        val pts = ArrayList<KeyGeometry.Point>()
        var prev: KeyGeometry.Point? = null
        for (c in letters) {
            val center = geometry.centers.getValue(c)
            val target = KeyGeometry.Point(
                center.x + (rnd.nextFloat() - 0.5f) * 2 * wobble * geometry.keyWidth,
                center.y + (rnd.nextFloat() - 0.5f) * 2 * wobble * geometry.keyWidth,
            )
            val p = prev
            if (p != null) {
                for (s in 1..6) {
                    val t = s / 6f
                    pts.add(KeyGeometry.Point(p.x + t * (target.x - p.x), p.y + t * (target.y - p.y)))
                }
            } else {
                pts.add(target)
            }
            prev = target
        }
        if (pts.size == 1) pts.add(pts[0])
        return pts
    }
}
