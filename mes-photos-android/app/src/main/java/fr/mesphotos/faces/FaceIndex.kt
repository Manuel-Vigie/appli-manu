package fr.mesphotos.faces

import android.content.Context
import java.io.File

/** Un visage mémorisé : la photo, le cadre et l'empreinte. */
class FaceRecord(val path: String, val idx: Int, val left: Float, val top: Float, val right: Float, val bottom: Float, val embedding: FloatArray) {
    val area: Float get() = (right - left) * (bottom - top)
}

/** Une personne (un groupe de visages qui se ressemblent). */
class Person(val id: Int, val faces: List<FaceRecord>) {
    /** Les photos de cette personne (une seule fois chacune). */
    val photos: List<String> get() = faces.map { it.path }.distinct()
    /** Le plus beau visage : le plus grand. */
    val cover: FaceRecord get() = faces.maxByOrNull { it.area } ?: faces.first()
}

/**
 * La mémoire des visages, dans le fichier privé `visages.tsv` de l'appli (jamais envoyé, jamais dans le dépôt public).
 * Lignes : « P » = photo déjà regardée (même sans visage), « F » = un visage.
 */
class FaceIndex(context: Context) {
    private val file = File(context.filesDir, "visages.tsv")
    private val seen = HashSet<String>()
    private val records = ArrayList<FaceRecord>()
    private val keyOfPath = HashMap<String, String>()
    /** Choix de Manuel : « photo#numéro du visage » → photo de référence de la bonne personne, ou « - » = personne. */
    private val overrides = HashMap<String, String>()
    private val countInPhoto = HashMap<String, Int>()

    init { load() }

    private fun key(f: File) = f.absolutePath + "|" + f.length() + "|" + f.lastModified()

    private fun load() {
        if (!file.exists()) return
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                if (p.size >= 2 && p[0] == "P") seen += p[1]
                else if (p.size >= 4 && p[0] == "O") overrides[p[1] + "#" + p[2]] = p[3]
                else if (p.size >= 7 && p[0] == "F") {
                    val path = p[1].substringBefore('|')
                    val emb = p[6].split(',').map { it.toFloat() }.toFloatArray()
                    if (emb.size == 128) {
                        val n = countInPhoto.getOrDefault(p[1], 0)
                        countInPhoto[p[1]] = n + 1
                        records += FaceRecord(path, n, p[2].toFloat(), p[3].toFloat(), p[4].toFloat(), p[5].toFloat(), emb)
                        keyOfPath[path] = p[1]
                    }
                }
            }
        }
    }

    fun isDone(f: File) = key(f) in seen

    /** Retient le résultat d'une photo (ajouté tout de suite au fichier : on peut reprendre plus tard). */
    fun add(f: File, faces: List<FoundFace>) {
        val k = key(f)
        seen += k
        val sb = StringBuilder()
        sb.append("P\t").append(k).append('\n')
        faces.forEachIndexed { n, face ->
            records += FaceRecord(f.absolutePath, n, face.left, face.top, face.right, face.bottom, face.embedding)
            sb.append("F\t").append(k).append('\t')
                .append("%.4f\t%.4f\t%.4f\t%.4f\t".format(java.util.Locale.US, face.left, face.top, face.right, face.bottom))
                .append(face.embedding.joinToString(",") { "%.4f".format(java.util.Locale.US, it) }).append('\n')
        }
        runCatching { file.appendText(sb.toString()) }
    }

    /** Range ces visages chez une autre personne (celle dont [targetPhoto] est une photo), ou nulle part si [targetPhoto] est nul. */
    fun reassign(list: List<FaceRecord>, targetPhoto: String?) {
        val sb = StringBuilder()
        for (r in list) {
            overrides[r.path + "#" + r.idx] = targetPhoto ?: "-"
            sb.append("O\t").append(r.path).append('\t').append(r.idx).append('\t').append(targetPhoto ?: "-").append('\n')
        }
        runCatching { file.appendText(sb.toString()) }
    }

    fun forgetAll() {
        seen.clear(); records.clear()
        runCatching { file.delete() }
    }

    /**
     * Regroupe les visages qui se ressemblent. Seules les photos encore présentes comptent.
     * Méthode simple : on prend les plus grands visages d'abord ; chacun rejoint le groupe le plus ressemblant
     * (ressemblance ≥ [threshold] avec la moyenne du groupe) ou en crée un nouveau.
     */
    fun people(threshold: Float = 0.42f): List<Person> {
        val exists = HashMap<String, Boolean>()
        val alive = records.filter { exists.getOrPut(it.path) { File(it.path).exists() } }.sortedByDescending { it.area }
        val pinned = alive.filter { overrides.containsKey(it.path + "#" + it.idx) }
        val free = alive.filter { !overrides.containsKey(it.path + "#" + it.idx) }
        val groups = ArrayList<MutableList<FaceRecord>>()
        val centers = ArrayList<FloatArray>()
        for (r in free) {
            var best = -1
            var bestScore = threshold
            for (i in centers.indices) {
                val s = dot(centers[i], r.embedding)
                if (s >= bestScore) { bestScore = s; best = i }
            }
            if (best < 0) {
                groups += mutableListOf(r)
                centers += r.embedding.copyOf()
            } else {
                groups[best] += r
                centers[best] = mean(groups[best])
            }
        }
        // Les visages déplacés à la main : rangés chez la personne choisie (ou ignorés).
        if (pinned.isNotEmpty()) {
            val groupOfPhoto = HashMap<String, Int>()
            for (i in groups.indices) for (r in groups[i]) {
                val known = groupOfPhoto[r.path]
                if (known == null || groups[known].filter { it.path == r.path }.maxOf { it.area } < r.area) groupOfPhoto[r.path] = i
            }
            for (r in pinned) {
                val target = overrides[r.path + "#" + r.idx] ?: continue
                if (target == "-") continue
                val gi = groupOfPhoto[target] ?: continue
                groups[gi] += r
            }
        }
        return groups.sortedByDescending { g -> g.map { it.path }.distinct().size }
            .mapIndexed { i, g -> Person(i, g) }
    }

    fun seenCount() = seen.size

    private fun dot(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) s += a[i] * b[i]
        return s
    }

    private fun mean(list: List<FaceRecord>): FloatArray {
        val m = FloatArray(128)
        for (r in list) for (i in 0 until 128) m[i] += r.embedding[i]
        var n = 0f
        for (v in m) n += v * v
        val len = Math.sqrt(n.toDouble()).toFloat().coerceAtLeast(1e-6f)
        for (i in 0 until 128) m[i] /= len
        return m
    }
}
