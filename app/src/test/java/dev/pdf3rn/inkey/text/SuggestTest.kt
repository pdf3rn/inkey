package dev.pdf3rn.inkey.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestTest {
    private val es = Suggest(TestDicts.es, TestDicts.esGeometry)
    private val en = Suggest(TestDicts.en, TestDicts.enGeometry)

    @Test
    fun addsMissingAccents() {
        assertEquals("canción", es.suggest("cancion").autoCorrection)
        assertEquals("Mañana", es.suggest("Mañna").autoCorrection)
    }

    @Test
    fun keepsKnownWords() {
        assertNull(es.suggest("como").autoCorrection)
        assertNull(es.suggest("casa").autoCorrection)
        assertNull(en.suggest("house").autoCorrection)
    }

    @Test
    fun fixesTypos() {
        assertEquals("hola", es.suggest("hila").autoCorrection)
        assertEquals("gracias", es.suggest("grscias").autoCorrection)
        assertEquals("the", en.suggest("teh").autoCorrection)
        assertEquals("because", en.suggest("becuase").autoCorrection)
        assertEquals("niño", es.suggest("nino").autoCorrection)
    }

    @Test
    fun capitalizesI() {
        assertEquals("I", en.suggest("i").autoCorrection)
        assertEquals("I'm", en.suggest("i'm").autoCorrection)
    }

    @Test
    fun keepsCase() {
        assertEquals("Canción", es.suggest("Cancion").autoCorrection)
    }

    @Test
    fun completesWords() {
        val words = es.suggest("grac").words
        assertTrue(words.toString(), "gracias" in words)
        val en3 = en.suggest("tomo").words
        assertTrue(en3.toString(), "tomorrow" in en3)
    }

    @Test
    fun learnedWordsCount() {
        es.learned = mapOf("pdf3rn" to "pdf3rn")
        assertNull(es.suggest("pdf3rn").autoCorrection)
    }
}
