package fr.mesphotos.detect

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import java.io.File
import java.util.Locale

/** Cherche les animaux d'une photo (voir AnimalModels et NOTICE.md), sur le téléphone. À appeler en arrière-plan. */
class AnimalEngine(context: Context) {
    private val models = AnimalModels(
        context.assets.open("animaux/animaux_races.onnx").use { it.readBytes() },
        context.assets.open("animaux/animaux_cadres.onnx").use { it.readBytes() },
    )

    fun score(bitmap: Bitmap): AnimalScore {
        val whole = draw(bitmap, AnimalModels.WHOLE, AnimalModels.WHOLE, AnimalModels.WHOLE)
        val k = AnimalModels.SPOT.toFloat() / maxOf(bitmap.width, bitmap.height)
        val w = (bitmap.width * k).toInt().coerceIn(1, AnimalModels.SPOT)
        val h = (bitmap.height * k).toInt().coerceIn(1, AnimalModels.SPOT)
        return models.score(whole, draw(bitmap, w, h, AnimalModels.SPOT))
    }

    /** La photo réduite à [w] x [h] (par moitiés, pour rester nette), en haut à gauche d'un carré gris de côté [side]. */
    private fun draw(source: Bitmap, w: Int, h: Int, side: Int): IntArray {
        var current = source
        while (current.width >= w * 2 && current.height >= h * 2) {
            val half = Bitmap.createScaledBitmap(current, current.width / 2, current.height / 2, true)
            if (current !== source) current.recycle()
            current = half
        }
        val square = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(square)
        canvas.drawColor(Color.rgb(114, 114, 114))
        canvas.drawBitmap(current, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        if (current !== source) current.recycle()
        val out = IntArray(side * side)
        square.getPixels(out, 0, side, 0, 0, side, side)
        square.recycle()
        return out
    }

    fun close() = models.close()
}

/**
 * Mémoire des photos déjà regardées (fichier privé `animaux.tsv`, jamais envoyé). Une ligne = la photo puis ses 12 notes ;
 * une ligne « X » = Manuel a dit « ce n'est pas ça » (famille, ou « * » pour toutes).
 */
class AnimalIndex(context: Context) {
    private val file = File(context.filesDir, "animaux.tsv")
    private val scores = HashMap<String, AnimalScore>()
    private val refused = HashSet<String>()

    init {
        if (file.exists()) runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                if (p.size == 3 && p[0] == "X") refused += p[1] + "\t" + p[2]
                else if (p.size == 13) {
                    val v = p.drop(1).mapNotNull { it.toFloatOrNull() }
                    if (v.size == 12) scores[p[0]] = AnimalScore(v.take(6).toFloatArray(), v.drop(6).toFloatArray())
                }
            }
        }
    }

    private fun key(f: File) = f.absolutePath + "|" + f.length() + "|" + f.lastModified()

    fun isDone(f: File) = key(f) in scores

    fun add(f: File, s: AnimalScore) {
        val k = key(f)
        scores[k] = s
        val numbers = (s.whole + s.spot).joinToString("\t") { "%.3f".format(Locale.US, it) }
        runCatching { file.appendText("$k\t$numbers\n") }
    }

    /** « Ce n'est pas ça » : la photo ne sera plus proposée dans cette famille ([kind] nul = dans aucune). */
    fun refuse(files: List<File>, kind: AnimalKind?) {
        val lines = files.map { key(it) + "\t" + (kind?.name ?: "*") }
        refused += lines
        runCatching { file.appendText(lines.joinToString("") { "X\t$it\n" }) }
    }

    private fun shows(k: String, s: AnimalScore, kind: AnimalKind) = s.has(kind) && "$k\t*" !in refused && "$k\t${kind.name}" !in refused

    /** Pour chaque famille, les photos trouvées qui existent encore à la même place. */
    fun found(): Map<AnimalKind, List<File>> {
        val alive = scores.entries.filter { it.value.any }.map { Triple(it.key, it.value, File(it.key.substringBefore('|'))) }
            .filter { it.third.isFile }
        return AnimalKind.values().associateWith { kind ->
            alive.filter { shows(it.first, it.second, kind) }.map { it.third }.distinct()
        }
    }
}
