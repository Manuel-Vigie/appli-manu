package fr.kymco

/**
 * Compare les numéros de version (« 0.7.0 ») et choisit la plus récente publication de l'appli parmi celles du dépôt
 * (qui en contient aussi d'autres : on ne garde que les étiquettes « kymco-v… »).
 * Aucune dépendance à Android : tout est testable sur un ordinateur.
 */
object Versions {
    /** « kymco-v0.7.0 » ou « 0.7.0 » ou « v0.7.0 » → [0, 7, 0] ; null si le texte n'est pas un numéro de version. */
    fun lire(texte: String): IntArray? {
        var t = texte.trim()
        if (t.startsWith("kymco-")) t = t.removePrefix("kymco-")
        if (t.startsWith("v") || t.startsWith("V")) t = t.substring(1)
        if (t.isEmpty()) return null
        val morceaux = t.split('.')
        if (morceaux.size !in 1..4) return null
        val nombres = IntArray(morceaux.size)
        for ((i, m) in morceaux.withIndex()) {
            if (m.isEmpty() || m.length > 6 || !m.all { it in '0'..'9' }) return null
            nombres[i] = m.toInt()
        }
        return nombres
    }

    /** Négatif si a < b, 0 si égaux, positif si a > b (les chiffres manquants comptent pour 0). */
    fun comparer(a: IntArray, b: IntArray): Int {
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val x = if (i < a.size) a[i] else 0
            val y = if (i < b.size) b[i] else 0
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    /** Vrai si `candidate` est strictement plus récente que `installee` (faux si l'une des deux est illisible). */
    fun plusRecente(candidate: String, installee: String): Boolean {
        val c = lire(candidate) ?: return false
        val i = lire(installee) ?: return false
        return comparer(c, i) > 0
    }

    class Publication(val etiquette: String, val urlApk: String, val taille: Long)

    /** La plus récente des publications dont l'étiquette commence par `prefixe` (« kymco-v »), sinon null. */
    fun derniere(liste: List<Publication>, prefixe: String): Publication? {
        var meilleure: Publication? = null
        var meilleureV: IntArray? = null
        for (p in liste) {
            if (!p.etiquette.startsWith(prefixe)) continue
            val v = lire(p.etiquette) ?: continue
            if (meilleureV == null || comparer(v, meilleureV) > 0) {
                meilleure = p
                meilleureV = v
            }
        }
        return meilleure
    }

    /** Version à montrer à l'écran : « kymco-v0.8.0 » → « 0.8.0 ». */
    fun affichable(etiquette: String): String = etiquette.removePrefix("kymco-").removePrefix("v").removePrefix("V")
}
