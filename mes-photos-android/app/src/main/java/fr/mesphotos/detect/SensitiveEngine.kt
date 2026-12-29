package fr.mesphotos.detect

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.util.Locale

/**
 * Repère les photos intimes pour les proposer au coffre-fort (voir SensitiveModels et NOTICE.md). Tout se passe sur le
 * téléphone : aucune photo n'est envoyée nulle part. À appeler depuis un fil d'arrière-plan.
 */
class SensitiveEngine(context: Context) {
    private val models = SensitiveModels(
        context.assets.open("intimes/nsfw_inception.onnx").use { it.readBytes() },
        context.assets.open("intimes/nsfw_yahoo.onnx").use { it.readBytes() },
    )

    fun score(bitmap: Bitmap): SensitiveScore = models.score(pixels(bitmap, SensitiveModels.BIG), pixels(bitmap, SensitiveModels.SMALL))

    /** La photo entière ramenée à un carré (comme à l'entraînement des modèles), par moitiés successives pour rester nette. */
    private fun pixels(source: Bitmap, side: Int): IntArray {
        var current = source
        while (current.width >= side * 2 && current.height >= side * 2) {
            val half = Bitmap.createScaledBitmap(current, current.width / 2, current.height / 2, true)
            if (current !== source) current.recycle()
            current = half
        }
        val square = Bitmap.createScaledBitmap(current, side, side, true)
        if (current !== source && current !== square) current.recycle()
        val out = IntArray(side * side)
        square.getPixels(out, 0, side, 0, 0, side, side)
        if (square !== source) square.recycle()
        return out
    }

    fun close() = models.close()
}

/** Mémoire des photos déjà regardées et de leurs notes (fichier privé `intimes4.tsv`, jamais envoyé). */
class SensitiveIndex(context: Context) {
    private val file = File(context.filesDir, "intimes4.tsv")
    private val scores = HashMap<String, SensitiveScore>()

    init {
        // L'ancien modèle recopié dans la mémoire de l'appli (12 Mo) ne sert plus.
        runCatching { File(context.filesDir, "nudenet-320n.onnx").delete() }
        if (file.exists()) runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                val v = p.drop(1).mapNotNull { it.toFloatOrNull() }
                if (v.size == 4) scores[p[0]] = SensitiveScore(v[0], v[1], v[2], v[3])
            }
        }
    }

    private fun key(f: File) = f.absolutePath + "|" + f.length() + "|" + f.lastModified()

    fun isDone(f: File) = key(f) in scores

    fun add(f: File, s: SensitiveScore) {
        val k = key(f)
        scores[k] = s
        runCatching { file.appendText("$k\t%.3f\t%.3f\t%.3f\t%.3f\n".format(Locale.US, s.nude, s.drawn, s.sexy, s.second)) }
    }

    /** Les photos dont la note finale atteint [threshold], les plus probables d'abord, encore à la même place. */
    fun flagged(threshold: Float): List<File> =
        scores.entries.filter { it.value.total >= threshold }.sortedByDescending { it.value.total }
            .map { File(it.key.substringBefore('|')) }.filter { it.isFile }.distinct()
}
