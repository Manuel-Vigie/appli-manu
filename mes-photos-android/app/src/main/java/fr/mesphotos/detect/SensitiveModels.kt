package fr.mesphotos.detect

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer

/** Notes d'une photo, de 0 à 1 : [nude] nu, [drawn] dessin érotique, [sexy] tenue légère, [second] avis du second modèle. */
class SensitiveScore(val nude: Float, val drawn: Float, val sexy: Float, val second: Float) {
    /** Note finale : la moyenne des deux avis. Un seul modèle qui se trompe ne suffit donc pas à mettre une photo en tête. */
    val total: Float get() = (minOf(1f, nude + 0.3f * drawn + 0.5f * sexy) + second) / 2f
}

/**
 * Les deux modèles qui jugent la photo ENTIÈRE (et non des morceaux de corps, comme l'ancien NudeNet) :
 * - Inception v3 de nsfwjs : dessin / dessin érotique / normal / nu / sexy ;
 * - open_nsfw de Yahoo : une seule note.
 * Aucune classe Android ici : le test SensitiveModelsTest vérifie la lecture des modèles à chaque construction.
 */
class SensitiveModels(inception: ByteArray, yahoo: ByteArray) {
    private val env = OrtEnvironment.getEnvironment()
    private val first: OrtSession = env.createSession(inception, OrtSession.SessionOptions())
    private val second: OrtSession = env.createSession(yahoo, OrtSession.SessionOptions())

    /** [big] : la photo réduite à 299 x 299 ; [small] : la photo réduite à 256 x 256 (couleurs 0xAARRGGBB, ligne par ligne). */
    fun score(big: IntArray, small: IntArray): SensitiveScore {
        val a = runFirst(big)
        return SensitiveScore(nude = a[3], drawn = a[1], sexy = a[4], second = runSecond(small))
    }

    /** Rouge, vert, bleu entre 0 et 1, un plan par couleur. Sortie : dessin, dessin érotique, normal, nu, sexy. */
    fun runFirst(pixels: IntArray): FloatArray {
        val plane = BIG * BIG
        require(pixels.size == plane)
        val data = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val c = pixels[i]
            data[i] = ((c shr 16) and 0xFF) / 255f
            data[plane + i] = ((c shr 8) and 0xFF) / 255f
            data[2 * plane + i] = (c and 0xFF) / 255f
        }
        return run(first, data, longArrayOf(1, 3, BIG.toLong(), BIG.toLong()))
    }

    /** Le centre 224 x 224, dans l'ordre bleu, vert, rouge, moins la couleur moyenne (réglage d'origine de Yahoo). */
    fun runSecond(pixels: IntArray): Float {
        require(pixels.size == SMALL * SMALL)
        val side = 224
        val margin = (SMALL - side) / 2
        val data = FloatArray(3 * side * side)
        var k = 0
        for (y in margin until margin + side) for (x in margin until margin + side) {
            val c = pixels[y * SMALL + x]
            data[k++] = (c and 0xFF) - 104f
            data[k++] = ((c shr 8) and 0xFF) - 117f
            data[k++] = ((c shr 16) and 0xFF) - 123f
        }
        return run(second, data, longArrayOf(1, side.toLong(), side.toLong(), 3))[1]
    }

    private fun run(session: OrtSession, data: FloatArray, shape: LongArray): FloatArray =
        OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                (result[0].value as Array<FloatArray>)[0]
            }
        }

    fun close() {
        runCatching { first.close() }
        runCatching { second.close() }
    }

    companion object {
        const val BIG = 299
        const val SMALL = 256
    }
}
