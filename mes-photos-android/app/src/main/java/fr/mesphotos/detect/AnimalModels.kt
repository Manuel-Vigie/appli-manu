package fr.mesphotos.detect

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer

/** Les familles d'animaux proposées en boutons, dans l'ordre des notes de [AnimalScore]. */
enum class AnimalKind(val label: String) {
    DOG("Chiens"), CAT("Chats"), BIRD("Oiseaux"), HORSE("Chevaux"), FARM("Vaches et moutons"), OTHER("Autres animaux")
}

/**
 * Notes d'une photo, de 0 à 1, une par famille : [whole] = le modèle qui juge la photo entière (il connaît 118 races de
 * chiens), [spot] = le modèle qui repère chaque animal, même petit ou dans un coin.
 */
class AnimalScore(val whole: FloatArray, val spot: FloatArray) {
    fun has(kind: AnimalKind): Boolean {
        val k = kind.ordinal
        if (whole[k] >= (if (kind == AnimalKind.OTHER) 0.5f else 0.35f)) return true
        // Si le premier modèle est sûr d'un autre animal, il faut une note très haute : évite un chien pris pour un ours.
        val best = whole.indices.maxByOrNull { whole[it] } ?: k
        return spot[k] >= (if (best != k && whole[best] >= 0.35f) 0.85f else 0.6f)
    }

    val any: Boolean get() = AnimalKind.values().any { has(it) }
}

/** Les deux modèles. Aucune classe Android ici : AnimalModelsTest vérifie leur lecture à chaque construction de l'appli. */
class AnimalModels(races: ByteArray, frames: ByteArray) {
    private val env = OrtEnvironment.getEnvironment()
    private val wholeModel: OrtSession = env.createSession(races, OrtSession.SessionOptions())
    private val spotModel: OrtSession = env.createSession(frames, OrtSession.SessionOptions())

    /** [square] : photo ramenée à 260 x 260. [padded] : photo entière en haut à gauche d'un carré gris de 640 x 640. */
    fun score(square: IntArray, padded: IntArray) = AnimalScore(runWhole(square), runSpot(padded))

    /** EfficientNet-Lite2 : 1000 sortes d'objets, additionnées par famille d'animaux. */
    fun runWhole(pixels: IntArray): FloatArray {
        val plane = WHOLE * WHOLE
        require(pixels.size == plane)
        val data = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val c = pixels[i]
            data[i] = (((c shr 16) and 0xFF) - 127f) / 128f
            data[plane + i] = (((c shr 8) and 0xFF) - 127f) / 128f
            data[2 * plane + i] = ((c and 0xFF) - 127f) / 128f
        }
        val out = FloatArray(AnimalKind.values().size)
        run(wholeModel, data, WHOLE) { result ->
            // Les 398 premières sortes sont les animaux.
            for (i in 0 until 398) out[familyOf(i).ordinal] += result.get(i)
        }
        return out
    }

    /** YOLOX-S : 8400 cadres possibles, chacun avec 4 nombres de position, une note de présence et 80 sortes d'objets. */
    fun runSpot(pixels: IntArray): FloatArray {
        val plane = SPOT * SPOT
        require(pixels.size == plane)
        val data = FloatArray(3 * plane)
        // Ce modèle attend bleu, vert, rouge, de 0 à 255.
        for (i in 0 until plane) {
            val c = pixels[i]
            data[i] = (c and 0xFF).toFloat()
            data[plane + i] = ((c shr 8) and 0xFF).toFloat()
            data[2 * plane + i] = ((c shr 16) and 0xFF).toFloat()
        }
        val out = FloatArray(AnimalKind.values().size)
        run(spotModel, data, SPOT) { result ->
            val row = 85
            for (box in 0 until result.remaining() / row) {
                val base = box * row
                val present = result.get(base + 4)
                if (present < 0.05f) continue
                for (i in SPOT_KINDS.indices) {
                    val v = present * result.get(base + 5 + 14 + i)
                    val k = SPOT_KINDS[i].ordinal
                    if (v > out[k]) out[k] = v
                }
            }
        }
        return out
    }

    private fun run(session: OrtSession, data: FloatArray, side: Int, read: (FloatBuffer) -> Unit) {
        val shape = longArrayOf(1, 3, side.toLong(), side.toLong())
        OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { result -> read((result[0] as OnnxTensor).floatBuffer) }
        }
    }

    fun close() {
        runCatching { wholeModel.close() }
        runCatching { spotModel.close() }
    }

    companion object {
        const val WHOLE = 260
        const val SPOT = 640

        /** Sortes 14 à 23 du second modèle : oiseau, chat, chien, cheval, mouton, vache, éléphant, ours, zèbre, girafe. */
        private val SPOT_KINDS = arrayOf(
            AnimalKind.BIRD, AnimalKind.CAT, AnimalKind.DOG, AnimalKind.HORSE, AnimalKind.FARM, AnimalKind.FARM,
            AnimalKind.OTHER, AnimalKind.OTHER, AnimalKind.OTHER, AnimalKind.OTHER,
        )

        /** Famille d'une des 398 premières sortes du premier modèle (numérotation ImageNet). */
        fun familyOf(index: Int): AnimalKind = when (index) {
            in 151..268 -> AnimalKind.DOG
            in 281..285 -> AnimalKind.CAT
            in 7..24, in 80..100, in 127..146 -> AnimalKind.BIRD
            339 -> AnimalKind.HORSE
            345, 346, 348, 349 -> AnimalKind.FARM
            else -> AnimalKind.OTHER
        }
    }
}
