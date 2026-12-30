package fr.mesphotos.detect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

/** Vérifie la lecture des deux modèles avec une vraie photo de chat (image libre « Chelsea » de scikit-image, CC0). */
class AnimalModelsTest {
    private val models = AnimalModels(
        File("src/main/assets/animaux/animaux_races.onnx").readBytes(),
        File("src/main/assets/animaux/animaux_cadres.onnx").readBytes(),
    )
    private val w = 320
    private val h = 212
    private val rgb = GZIPInputStream(File("src/test/resources/chat-320x212.rgb.gz").inputStream()).use { it.readBytes() }

    private fun pixel(x: Int, y: Int): Int {
        val i = (y * w + x) * 3
        return (0xFF shl 24) or ((rgb[i].toInt() and 0xFF) shl 16) or ((rgb[i + 1].toInt() and 0xFF) shl 8) or (rgb[i + 2].toInt() and 0xFF)
    }

    @Test
    fun reconnaitUnChat() {
        val square = IntArray(260 * 260) { pixel(it % 260 * w / 260, it / 260 * h / 260) }
        val gray = (0xFF shl 24) or (114 shl 16) or (114 shl 8) or 114
        val padded = IntArray(640 * 640) { if (it / 640 < h * 2) pixel(it % 640 / 2, it / 640 / 2) else gray }
        val score = models.score(square, padded)
        // Mêmes notes que les programmes d'origine.
        assertEquals(0.770f, score.whole[AnimalKind.CAT.ordinal], 0.03f)
        assertEquals(0.913f, score.spot[AnimalKind.CAT.ordinal], 0.03f)
        assertEquals(listOf(AnimalKind.CAT), AnimalKind.values().filter { score.has(it) })
    }

    @Test
    fun imageUnieSansAnimal() {
        val gray = (0xFF shl 24) or (114 shl 16) or (114 shl 8) or 114
        assertFalse(models.score(IntArray(260 * 260) { gray }, IntArray(640 * 640) { gray }).any)
    }

    @Test
    fun unChienPrisPourUnOurs() {
        fun notes(dog: Float, other: Float) = floatArrayOf(dog, 0f, 0f, 0f, 0f, other)
        val score = AnimalScore(notes(0.6f, 0f), notes(0.1f, 0.7f))
        assertTrue(score.has(AnimalKind.DOG))
        assertFalse(score.has(AnimalKind.OTHER))
        // Un petit chien au loin : seul le second modèle le voit.
        assertTrue(AnimalScore(notes(0.05f, 0f), notes(0.7f, 0f)).has(AnimalKind.DOG))
    }
}
