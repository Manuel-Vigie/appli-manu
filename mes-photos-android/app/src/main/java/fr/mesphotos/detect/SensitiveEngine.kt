package fr.mesphotos.detect

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import java.io.File
import java.nio.FloatBuffer

/**
 * Repère les photos intimes (nudité) pour les proposer au coffre-fort. Modèle NudeNet 320n (voir NOTICE.md), exécuté sur
 * le téléphone : aucune photo n'est envoyée nulle part. À appeler depuis un fil d'arrière-plan.
 */
class SensitiveEngine(private val context: Context) {
    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private val session: OrtSession by lazy {
        val model = File(context.filesDir, "nudenet-320n.onnx")
        if (!model.exists() || model.length() < 1_000_000) {
            val tmp = File(context.filesDir, "nudenet-320n.onnx.tmp")
            context.assets.open("nudenet/320n.onnx").use { input -> tmp.outputStream().use { input.copyTo(it) } }
            tmp.renameTo(model)
        }
        env.createSession(model.absolutePath, OrtSession.SessionOptions())
    }

    /** Trois notes de 0 à 1 (voir plus bas) : plus elles sont hautes, plus il est probable qu'une personne soit dénudée. */
    fun score(bitmap: Bitmap): FloatArray {
        val size = 320
        // Image carrée (bords noirs en bas et à droite), puis réduite à 320 x 320.
        val side = maxOf(bitmap.width, bitmap.height)
        val square = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        Canvas(square).drawBitmap(bitmap, 0f, 0f, null)
        val small = Bitmap.createScaledBitmap(square, size, size, true)
        if (square !== bitmap) square.recycle()
        val pixels = IntArray(size * size)
        small.getPixels(pixels, 0, size, 0, 0, size, size)
        small.recycle()
        val plane = size * size
        val data = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val c = pixels[i]
            data[i] = ((c shr 16) and 0xFF) / 255f
            data[plane + i] = ((c shr 8) and 0xFF) / 255f
            data[2 * plane + i] = (c and 0xFF) / 255f
        }
        val tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(data), longArrayOf(1, 3, size.toLong(), size.toLong()))
        try {
            session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val out = (result[0].value as Array<Array<FloatArray>>)[0]
                // Sortie YOLO : 4 nombres de cadre puis un score par type ; selon la version, rangée par colonnes ou par lignes.
                val channelsFirst = out.size < out[0].size
                val count = if (channelsFirst) out[0].size else out.size
                fun top(cls: Int): Float {
                    var m = 0f
                    for (a in 0 until count) {
                        val v = if (channelsFirst) out[4 + cls][a] else out[a][4 + cls]
                        if (v > m) m = v
                    }
                    return m
                }
                // Trois notes gardées séparément (pour pouvoir régler sans tout ré-analyser) :
                // [0] seins, sexe, anus à découvert ; [1] fesses à découvert (souvent confondues avec des formes rondes) ;
                // [2] parties couvertes (non utilisé pour l'instant).
                return floatArrayOf(maxOf(top(3), top(4), top(14), top(6)), top(2), maxOf(top(0), top(16), top(17)))
            }
        } finally {
            tensor.close()
        }
    }

    fun close() {
        runCatching { session.close() }
    }

}

/** Mémoire des photos déjà regardées et de leurs notes (fichier privé `intimes3.tsv`, jamais envoyé). */
class SensitiveIndex(context: Context) {
    private val file = File(context.filesDir, "intimes3.tsv")
    private val scores = HashMap<String, FloatArray>()

    init {
        if (file.exists()) runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                if (p.size == 4) {
                    val v = floatArrayOf(p[1].toFloat(), p[2].toFloat(), p[3].toFloat())
                    scores[p[0]] = v
                }
            }
        }
    }

    private fun key(f: File) = f.absolutePath + "|" + f.length() + "|" + f.lastModified()

    fun isDone(f: File) = key(f) in scores

    fun add(f: File, v: FloatArray) {
        val k = key(f)
        scores[k] = v
        runCatching { file.appendText("$k\t%.3f\t%.3f\t%.3f\n".format(java.util.Locale.US, v[0], v[1], v[2])) }
    }

    /** Note de classement : les parties intimes à découvert comptent plein ; les fesses seules, moins (et il en faut beaucoup). */
    private fun rank(v: FloatArray) = maxOf(v[0], v[1] * 0.6f)

    /** Les photos probablement dénudées, les plus probables d'abord, qui existent encore à la même place. */
    fun flagged(): List<File> =
        scores.entries.filter { it.value[0] >= 0.45f || it.value[1] >= 0.75f }.sortedByDescending { rank(it.value) }
            .map { File(it.key.substringBefore('|')) }.filter { it.isFile }.distinct()

    fun forgetAll() {
        scores.clear()
        runCatching { file.delete() }
    }
}
