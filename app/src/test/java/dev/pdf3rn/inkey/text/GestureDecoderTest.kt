package dev.pdf3rn.inkey.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureDecoderTest {
    private val esDecoder = GestureDecoder(TestDicts.es)
    private val enDecoder = GestureDecoder(TestDicts.en)

    @Test
    fun decodesCommonSpanishWords() {
        for (w in listOf("hola", "gracias", "casa", "mañana", "trabajo", "porque", "tengo", "quiero")) {
            val got = esDecoder.decode(TestDicts.swipe(w, TestDicts.esGeometry), TestDicts.esGeometry)
            assertTrue("$w -> $got", got.isNotEmpty() && TextUtil.pathKey(got[0]) == TextUtil.pathKey(w))
        }
    }

    @Test
    fun decodesCommonEnglishWords() {
        for (w in listOf("hello", "thanks", "keyboard", "people", "really", "would")) {
            val got = enDecoder.decode(TestDicts.swipe(w, TestDicts.enGeometry), TestDicts.enGeometry)
            assertEquals("$w -> $got", w, got.firstOrNull())
        }
    }

    @Test
    fun topFiveAccuracyOnFrequentWords() {
        val dict = TestDicts.es
        var hits1 = 0
        var hits5 = 0
        var total = 0
        val misses = ArrayList<String>()
        var i = 0
        while (total < 400 && i < dict.size) {
            val w = dict.words[i]
            i += 7
            if (TextUtil.pathKey(w).length < 3) continue
            total++
            val got = esDecoder.decode(TestDicts.swipe(w, TestDicts.esGeometry, seed = i), TestDicts.esGeometry)
            val keys = got.map { TextUtil.pathKey(it) }
            if (keys.firstOrNull() == TextUtil.pathKey(w)) hits1++ else if (misses.size < 25) misses.add("$w->${got.take(3)}")
            if (TextUtil.pathKey(w) in keys) hits5++
        }
        println("top1=${hits1 * 100 / total}% top5=${hits5 * 100 / total}% misses=$misses")
        assertTrue("top5 ${hits5 * 100 / total}%", hits5 * 100 / total >= 85)
    }
}
