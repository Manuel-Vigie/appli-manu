package fr.kymco

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * V49 : l'habillage des flèches du guidage, pour un rendu plus soigné sur l'écran du scooter (demande de Manuel :
 * « c'est un peu simplissime ») : flèche en relief avec une épaisseur (dégradé cyan → bleu, reflet, tranche bleu
 * foncé, contour blanc), routes voisines couleur asphalte bordées de blanc, ombre douce.
 *
 * Kotlin pur, sans Android : le même code habille nos flèches (à partir de leurs masques,
 * `assets/guidage/masques/`, dessinés par `creations/gen_fleches_guidage.py`) et les dessins de Google Maps
 * ([GuidageDessin.manoeuvre]), et il se teste sur l'ordinateur.
 *
 * Entrée : la transparence d'un dessin (0 à 255 par pixel). La route à suivre est son niveau le plus opaque ; les routes
 * voisines, s'il y en a, un niveau plus transparent (c'est ainsi que sont faits nos dessins et ceux de Google Maps).
 * Sortie : des pixels ARGB non prémultipliés (ceux de `Bitmap.setPixels`).
 */
object Habillage {
    /** La route à suivre et les routes voisines, de 0 à 1 par pixel. */
    class Masques(val route: FloatArray, val voisines: FloatArray)

    // Couleurs (rouge, vert, bleu de 0 à 1).
    private val FLECHE_HAUT = floatArrayOf(0.36f, 0.89f, 1.00f)
    private val FLECHE_BAS = floatArrayOf(0.09f, 0.42f, 0.98f)
    private val CONTOUR = floatArrayOf(1.00f, 1.00f, 1.00f)
    private val ASPHALTE_HAUT = floatArrayOf(0.40f, 0.44f, 0.54f)
    private val ASPHALTE_BAS = floatArrayOf(0.26f, 0.29f, 0.37f)
    private val BORD_ASPHALTE = floatArrayOf(0.95f, 0.96f, 1.00f)
    private val OMBRE = floatArrayOf(0.03f, 0.05f, 0.13f)
    private val TRANCHE = floatArrayOf(0.05f, 0.22f, 0.62f)

    /** Épaisseur de la flèche vue de côté, en pixels. */
    private const val EPAISSEUR = 6

    /**
     * Sépare un dessin en route à suivre et routes voisines, d'après ses niveaux de transparence : on cherche les
     * « plateaux » (pixels entourés de voisins de même transparence, donc hors des bords adoucis), puis leur niveau le
     * plus opaque (la route) et, s'il existe, un niveau nettement plus transparent (les routes voisines).
     */
    fun separer(alpha: IntArray, l: Int, h: Int): Masques {
        val n = l * h
        val histo = IntArray(256)
        var total = 0
        for (y in 1 until h - 1) for (x in 1 until l - 1) {
            val i = y * l + x
            val a = alpha[i] and 0xFF
            if (a < 24) continue
            if (abs((alpha[i - 1] and 0xFF) - a) > 6 || abs((alpha[i + 1] and 0xFF) - a) > 6 ||
                abs((alpha[i - l] and 0xFF) - a) > 6 || abs((alpha[i + l] and 0xFF) - a) > 6
            ) continue
            histo[a]++
            total++
        }
        val route = FloatArray(n)
        val voisines = FloatArray(n)
        val (haut, bas) = niveaux(histo, total)
        if (haut < 0) {
            for (i in 0 until n) route[i] = (alpha[i] and 0xFF) / 255f
            return Masques(route, voisines)
        }
        if (bas < 0) {
            for (i in 0 until n) route[i] = min(1f, (alpha[i] and 0xFF) / haut.toFloat())
            return Masques(route, voisines)
        }
        val seuil = (haut + bas) / 2f
        for (i in 0 until n) {
            val a = (alpha[i] and 0xFF).toFloat()
            route[i] = ((a - seuil) / (haut - seuil)).coerceIn(0f, 1f)
            voisines[i] = min(1f, a / bas)
        }
        return Masques(route, voisines)
    }

    /** Le niveau le plus opaque et un niveau nettement plus transparent (-1 s'il n'y en a pas). */
    internal fun niveaux(histo: IntArray, total: Int): Pair<Int, Int> {
        if (total == 0) return -1 to -1
        val mini = max(12, total / 50)
        fun poids(a: Int): Int {
            var s = 0
            for (k in max(0, a - 4)..min(255, a + 4)) s += histo[k]
            return s
        }
        fun sommet(depuis: Int): Int {
            var meilleur = depuis
            for (k in max(0, depuis - 8)..min(255, depuis + 4)) if (histo[k] > histo[meilleur]) meilleur = k
            return meilleur
        }
        var haut = -1
        for (a in 255 downTo 24) if (poids(a) >= mini) {
            haut = sommet(a)
            break
        }
        if (haut < 0) return -1 to -1
        var bas = -1
        for (a in haut - 48 downTo 24) if (poids(a) >= mini) {
            bas = sommet(a)
            break
        }
        return haut to bas
    }

    /** Habille un dessin : ombre, routes voisines (bord blanc, asphalte), contour blanc et flèche en relief. */
    fun habiller(m: Masques, l: Int, h: Int): IntArray {
        val route = m.route
        val voisines = m.voisines
        val n = l * h
        val toile = Toile(n)

        // 1. Ombre douce, décalée vers le bas à droite (lumière venant d'en haut à gauche).
        val tout = FloatArray(n) { max(route[it], voisines[it]) }
        val ombre = decaler(flou(tout, l, h, intArrayOf(3, 4, 4)), l, h, 4, 7)
        for (i in 0 until n) toile.poser(i, OMBRE, ombre[i] * 0.50f)

        // 2. Routes voisines : bord blanc puis asphalte (plus clair au loin).
        val bordVoisines = epaissir(voisines, l, h, 2.5f)
        for (i in 0 until n) toile.poser(i, BORD_ASPHALTE, bordVoisines[i] * 0.92f)
        val c = FloatArray(3)
        for (y in 0 until h) {
            val t = y / (h - 1f)
            melange(ASPHALTE_HAUT, ASPHALTE_BAS, t, c)
            for (x in 0 until l) toile.poser(y * l + x, c, voisines[y * l + x])
        }

        // 3. Épaisseur de la flèche (elle est vue un peu de côté : sa tranche bleu foncé dépasse en bas), puis contour
        // blanc autour du tout.
        val tranche = FloatArray(n)
        for (d in 1..EPAISSEUR) {
            val decale = decaler(route, l, h, 0, d)
            for (i in 0 until n) tranche[i] = max(tranche[i], decale[i])
        }
        val contour = epaissir(FloatArray(n) { max(route[it], tranche[it]) }, l, h, 4.5f)
        for (i in 0 until n) toile.poser(i, CONTOUR, contour[i])
        for (i in 0 until n) toile.poser(i, TRANCHE, tranche[i])

        // 4. La flèche : dégradé cyan (haut) → bleu (bas), relief éclairé d'en haut à gauche.
        val relief = flou(route, l, h, intArrayOf(2, 3, 3))
        val base = FloatArray(3)
        for (y in 0 until h) {
            melange(FLECHE_HAUT, FLECHE_BAS, y / (h - 1f), base)
            for (x in 0 until l) {
                val i = y * l + x
                val a = route[i]
                if (a <= 0f) continue
                val gx = relief[min(l - 1, x + 1) + y * l] - relief[max(0, x - 1) + y * l]
                val gy = relief[x + min(h - 1, y + 1) * l] - relief[x + max(0, y - 1) * l]
                val lumiere = eclairage(gx, gy)
                if (lumiere >= 0f) melange(base, CONTOUR, min(0.9f, lumiere * 1.4f), c)
                else melange(base, NOIR, min(0.6f, -lumiere * 0.9f), c)
                toile.poser(i, c, a)
            }
        }
        return toile.pixels()
    }

    private val NOIR = floatArrayOf(0f, 0.05f, 0.25f)

    /** Lumière reçue par une pente (gx, gy) : 0 à plat, positive face à la lumière (en haut à gauche), négative à l'ombre. */
    internal fun eclairage(gx: Float, gy: Float): Float {
        val k = 4.5f
        var nx = -gx * k
        var ny = -gy * k
        var nz = 1f
        val norme = sqrt(nx * nx + ny * ny + nz * nz)
        nx /= norme; ny /= norme; nz /= norme
        // Lumière : vers le haut à gauche et vers l'observateur.
        val lx = -0.45f
        val ly = -0.62f
        val lz = 0.64f
        return nx * lx + ny * ly + nz * lz - lz
    }

    private fun melange(a: FloatArray, b: FloatArray, t: Float, sortie: FloatArray) {
        val k = t.coerceIn(0f, 1f)
        for (j in 0..2) sortie[j] = a[j] + (b[j] - a[j]) * k
    }

    /** Couches posées les unes sur les autres (couleur non prémultipliée, comme `Bitmap.setPixels`). */
    private class Toile(n: Int) {
        val r = FloatArray(n)
        val g = FloatArray(n)
        val b = FloatArray(n)
        val a = FloatArray(n)

        fun poser(i: Int, c: FloatArray, alpha: Float) {
            if (alpha <= 0f) return
            val s = min(1f, alpha)
            val reste = a[i] * (1f - s)
            val total = s + reste
            r[i] = (c[0] * s + r[i] * reste) / total
            g[i] = (c[1] * s + g[i] * reste) / total
            b[i] = (c[2] * s + b[i] * reste) / total
            a[i] = total
        }

        /**
         * Les pixels ARGB, couleurs arrondies à 8 près et transparence à 16 près : le fichier PNG est deux fois plus
         * léger (il passe plus vite au scooter), sans différence visible sur son écran.
         */
        fun pixels(): IntArray = IntArray(a.size) { i ->
            val al = arrondi(a[i], 16)
            if (al == 0) 0
            else (al shl 24) or (arrondi(r[i], 8) shl 16) or (arrondi(g[i], 8) shl 8) or arrondi(b[i], 8)
        }

        private fun arrondi(v: Float, pas: Int): Int = (((v * 255f).roundToInt() + pas / 2) / pas * pas).coerceIn(0, 255)
    }

    /** Flou (trois passages de moyenne glissante horizontale puis verticale : presque une gaussienne). */
    internal fun flou(m: FloatArray, l: Int, h: Int, rayons: IntArray): FloatArray {
        var a = m.copyOf()
        var tmp = FloatArray(a.size)
        for (k in rayons) {
            boite(a, tmp, l, h, k, horizontal = true)
            boite(tmp, a, l, h, k, horizontal = false)
        }
        return a
    }

    private fun boite(src: FloatArray, dst: FloatArray, l: Int, h: Int, k: Int, horizontal: Boolean) {
        val longueur = if (horizontal) l else h
        val lignes = if (horizontal) h else l
        val pas = if (horizontal) 1 else l
        val largeur = 2 * k + 1
        for (ligne in 0 until lignes) {
            val debut = if (horizontal) ligne * l else ligne
            var somme = 0f
            // Bords : on prolonge par des zéros (le dessin a des marges transparentes).
            for (j in -k..k) if (j in 0 until longueur) somme += src[debut + j * pas]
            for (j in 0 until longueur) {
                dst[debut + j * pas] = somme / largeur
                val sort = j - k
                val entre = j + k + 1
                if (sort >= 0) somme -= src[debut + sort * pas]
                if (entre < longueur) somme += src[debut + entre * pas]
            }
        }
    }

    private fun decaler(m: FloatArray, l: Int, h: Int, dx: Int, dy: Int): FloatArray {
        val s = FloatArray(m.size)
        for (y in 0 until h) {
            val ys = y - dy
            if (ys !in 0 until h) continue
            for (x in 0 until l) {
                val xs = x - dx
                if (xs in 0 until l) s[y * l + x] = m[ys * l + xs]
            }
        }
        return s
    }

    /**
     * Le masque élargi d'environ [r] pixels, aux bords arrondis et adoucis : flou puis seuil bas (une forme pleine
     * floutée vaut encore un peu à quelques pixels de son bord).
     */
    internal fun epaissir(m: FloatArray, l: Int, h: Int, r: Float): FloatArray {
        val k = max(1, (r * 0.42f).roundToInt())
        val f = flou(m, l, h, intArrayOf(k, k, k))
        // Écart type de trois moyennes de rayon k : racine de k(k+1).
        val sigma = sqrt((k * (k + 1)).toFloat())
        val seuil = queueGauss(r / sigma)
        val pente = densiteGauss(r / sigma) / sigma
        val bas = max(0.004f, seuil - pente * 0.6f)
        val haut = seuil + pente * 0.6f
        return FloatArray(m.size) { i ->
            val t = ((f[i] - bas) / (haut - bas)).coerceIn(0f, 1f)
            max(m[i], t * t * (3 - 2 * t))
        }
    }

    /** Probabilité qu'une loi normale centrée réduite dépasse x (Abramowitz et Stegun 26.2.17). */
    internal fun queueGauss(x: Float): Float {
        if (x < 0f) return 1f - queueGauss(-x)
        val t = 1.0 / (1.0 + 0.2316419 * x)
        val poly = t * (0.319381530 + t * (-0.356563782 + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))))
        return (densiteGauss(x) * poly).toFloat()
    }

    internal fun densiteGauss(x: Float): Float = (kotlin.math.exp(-0.5 * x * x) / sqrt(2 * Math.PI)).toFloat()
}
