package fr.mesphotos.detect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Vérifie que l'appli lit les modèles exactement comme leurs programmes d'origine : mêmes images (des motifs calculés,
 * aucune vraie photo), mêmes notes. Valeurs de référence : tfjs et opennsfw-standalone.
 */
class SensitiveModelsTest {
    private val models = SensitiveModels(
        File("src/main/assets/intimes/nsfw_inception.onnx").readBytes(),
        File("src/main/assets/intimes/nsfw_yahoo.onnx").readBytes(),
    )

    private fun pattern(side: Int, a: Int, b: Int, c: Int) = IntArray(side * side) { i ->
        val x = i % side
        val y = i / side
        (0xFF shl 24) or (((x * a + y * b) % 256) shl 16) or (((x * b + y * c) % 256) shl 8) or ((x * c + y * a) % 256)
    }

    @Test
    fun premierModele() {
        val expected = floatArrayOf(0.2159f, 0.2850f, 0.4581f, 0.0366f, 0.0044f)
        val got = models.runFirst(pattern(299, 0, 2, 3))
        for (i in expected.indices) assertEquals("note $i", expected[i], got[i], 0.02f)
    }

    @Test
    fun secondModele() {
        assertEquals(0.0564f, models.runSecond(pattern(256, 0, 0, 0)), 0.005f)
        assertEquals(0.0266f, models.runSecond(pattern(256, 0, 1, 0)), 0.005f)
        assertEquals(0.0014f, models.runSecond(pattern(256, 0, 2, 3)), 0.005f)
    }

    @Test
    fun noteFinale() {
        assertTrue(SensitiveScore(0.99f, 0f, 0.01f, 0.64f).total > 0.8f)
        // Un seul des deux modèles se trompe un peu : la photo reste loin derrière.
        assertTrue(SensitiveScore(0.155f, 0.446f, 0.009f, 0.083f).total < 0.2f)
    }
}
