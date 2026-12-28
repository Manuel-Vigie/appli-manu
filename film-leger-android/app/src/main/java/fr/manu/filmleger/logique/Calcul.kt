package fr.manu.filmleger.logique

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Façon de traiter l'image du film. */
enum class Mode { ORIGINALE, MAXIMALE, EQUILIBREE, LEGERE }

data class PisteSon(
    val groupe: Int,
    val langue: String?,
    val nom: String?,
    val mime: String,
    val canaux: Int,
    val frequence: Int,
    val parDefaut: Boolean,
    val debit: Long = 0,
)

/** Ce que l'appli sait d'un film choisi. Largeur et hauteur : telles qu'on les voit (rotation comprise). */
data class Film(
    val nom: String,
    val taille: Long,
    val dureeMs: Long,
    val largeur: Int,
    val hauteur: Int,
    val imagesParSeconde: Float,
    val codecImage: String,
    val hdr: Boolean,
    val sons: List<PisteSon>,
    val sousTitres: Int,
)

/** Résultat du calcul pour un choix donné. */
data class Devis(
    val mode: Mode,
    val parties: Int,
    val largeur: Int,
    val hauteur: Int,
    val debitImage: Int,
    val debitSon: Int,
    val tailleTotale: Long,
    /** 1 (faible) à 5 (quasi identique à l'original) ; 5 pour l'image d'origine. */
    val note: Int,
)

/**
 * Calcule la meilleure qualité qui tient dans la limite de WhatsApp.
 * WhatsApp accepte 2 Go par fichier envoyé en « document » (et ne touche pas à la qualité dans ce cas).
 */
object Calcul {
    /** Au-delà, un fichier est coupé en deux sans perte. */
    const val LIMITE_WHATSAPP = 2_000_000_000L

    /** Taille visée : un peu sous la limite, car le débit réel d'une puce vidéo varie. */
    const val CIBLE_FICHIER = 1_850_000_000L

    /** Copie sans perte : les scènes lourdes sont mal réparties, on garde plus de marge. */
    const val CIBLE_COPIE = 1_700_000_000L

    const val DEBIT_SON = 160_000
    const val PARTIES_MAX = 3

    private const val BPP_MAXIMALE = 0.12
    private const val BPP_EQUILIBREE = 0.065
    private const val BPP_LEGERE = 0.075

    /** Le H.264 a besoin d'environ 1,5 fois plus de place que le H.265 pour la même image. */
    private const val SURCOUT_H264 = 1.5

    fun dejaAssezLeger(film: Film): Boolean = film.taille in 1..LIMITE_WHATSAPP

    /** Débit de l'image d'origine, estimé d'après la taille du fichier et les pistes son. */
    fun debitImageOrigine(film: Film): Long {
        if (film.dureeMs <= 0) return 0
        val total = film.taille * 8000L / film.dureeMs
        val sons = film.sons.sumOf { debitSonOrigine(it) }
        return max(total - sons, total / 2)
    }

    private fun debitSonOrigine(son: PisteSon): Long {
        if (son.debit > 0) return son.debit
        val surround = son.canaux > 2
        return when {
            son.mime.endsWith("ac3") || son.mime.contains("eac3") -> if (surround) 448_000 else 192_000
            son.mime.contains("true-hd") || son.mime.contains("dts.hd") -> 3_000_000
            son.mime.contains("dts") -> 1_509_000
            son.mime.contains("flac") || son.mime.contains("raw") -> if (surround) 2_500_000 else 900_000
            else -> if (surround) 384_000 else 160_000
        }
    }

    /** Le son part tel quel s'il est déjà en AAC stéréo (ou mono) ; sinon il est converti en AAC stéréo. */
    fun sonAConvertir(son: PisteSon?): Boolean =
        son != null && !(son.mime == "audio/mp4a-latm" && son.canaux in 1..2)

    fun debitSonFinal(son: PisteSon?): Int = when {
        son == null -> 0
        sonAConvertir(son) -> DEBIT_SON
        son.debit in 1..400_000 -> son.debit.toInt()
        else -> DEBIT_SON
    }

    /** Dimensions finales : jamais agrandies, tiennent dans 1920×1080 (ou 1280×720), toujours paires. */
    fun dimensions(film: Film, mode: Mode): Pair<Int, Int> {
        if (mode == Mode.ORIGINALE) return film.largeur to film.hauteur
        val (long, court) = if (mode == Mode.LEGERE) 1280 to 720 else 1920 to 1080
        val grand = max(film.largeur, film.hauteur)
        val petit = min(film.largeur, film.hauteur)
        if (grand <= 0 || petit <= 0) return film.largeur to film.hauteur
        // Certaines vidéos font 1088 lignes : ce n'est pas une raison pour les réduire.
        val echelle = min(1.0, min(long.toDouble() / grand, (court + 8).toDouble() / petit))
        return pair(film.largeur * echelle) to pair(film.hauteur * echelle)
    }

    private fun pair(valeur: Double): Int = max(2, (valeur / 2).roundToInt() * 2)

    /** Au-dessus de 30 images par seconde, les images se ressemblent : chaque image coûte moins. */
    private fun cadenceUtile(ips: Float): Double {
        val f = if (ips in 5f..240f) ips.toDouble() else 24.0
        return if (f <= 30) f else 30 + (f - 30) / 2
    }

    /** Débit qu'on aimerait donner à l'image s'il n'y avait pas de limite de taille. */
    private fun debitIdeal(film: Film, mode: Mode, hevc: Boolean): Double {
        val (l, h) = dimensions(film, mode)
        val bpp = when (mode) {
            Mode.LEGERE -> BPP_LEGERE
            Mode.EQUILIBREE -> BPP_EQUILIBREE
            else -> BPP_MAXIMALE
        }
        val voulu = l.toDouble() * h * cadenceUtile(film.imagesParSeconde) * bpp * (if (hevc) 1.0 else SURCOUT_H264)
        // Inutile de dépasser l'original : on ne crée pas de détails.
        val origine = debitImageOrigine(film).toDouble()
        if (origine <= 0) return voulu
        val sourceMotrice = film.codecImage.contains("avc") || film.codecImage.contains("mp4v") || film.codecImage.contains("mpeg2")
        val part = if (hevc && sourceMotrice) 0.7 else 0.9
        return min(voulu, origine * part)
    }

    /** Nombre de parties au-delà duquel couper n'apporte plus rien. */
    fun partiesUtiles(film: Film, mode: Mode, son: PisteSon?, hevc: Boolean): Int {
        if (film.dureeMs <= 0) return 1
        if (mode == Mode.ORIGINALE) {
            val total = tailleCopie(film, son)
            return if (total <= LIMITE_WHATSAPP - 50_000_000) 1 else ceil(total.toDouble() / CIBLE_COPIE).toInt()
        }
        val total = (debitIdeal(film, mode, hevc) + debitSonFinal(son)) * film.dureeMs / 8000.0
        return ceil(total / CIBLE_FICHIER).toInt().coerceIn(1, PARTIES_MAX)
    }

    private fun tailleCopie(film: Film, son: PisteSon?): Long =
        min(film.taille.toDouble(), (debitImageOrigine(film) + debitSonFinal(son)).toDouble() * film.dureeMs / 8000.0).roundToLong()

    fun devis(film: Film, mode: Mode, parties: Int, son: PisteSon?, hevc: Boolean): Devis {
        val (l, h) = dimensions(film, mode)
        val debitSon = debitSonFinal(son)
        if (mode == Mode.ORIGINALE) {
            return Devis(mode, partiesUtiles(film, mode, son, hevc), l, h, 0, debitSon, tailleCopie(film, son), 5)
        }
        val n = parties.coerceIn(1, PARTIES_MAX)
        val duree = max(film.dureeMs, 1L)
        val plafond = CIBLE_FICHIER * 8000.0 * n / duree - debitSon
        val debit = min(debitIdeal(film, mode, hevc), plafond).coerceIn(150_000.0, 40_000_000.0)
        val total = ((debit + debitSon) * duree / 8000.0).roundToLong()
        return Devis(mode, n, l, h, debit.toInt(), debitSon, total, note(film, mode, debit, hevc))
    }

    /** Appréciation indicative, d'après la place donnée à chaque point de l'image. */
    private fun note(film: Film, mode: Mode, debit: Double, hevc: Boolean): Int {
        val (l, h) = dimensions(film, mode)
        val bpp = debit / (l.toDouble() * h * cadenceUtile(film.imagesParSeconde)) / (if (hevc) 1.0 else SURCOUT_H264)
        val origine = debitImageOrigine(film)
        val note = when {
            // Presque autant de place que l'original : on ne perd presque rien, même s'il était déjà modeste.
            origine > 0 && debit >= origine * 0.69 && bpp >= 0.03 -> 5
            bpp >= 0.10 -> 5
            bpp >= 0.064 -> 4
            bpp >= 0.040 -> 3
            bpp >= 0.025 -> 2
            else -> 1
        }
        val reduite = l < film.largeur || h < film.hauteur
        return if (reduite && mode == Mode.LEGERE) min(note, 3) else note
    }

    /** Le plus petit nombre de parties qui garde une bonne image. */
    fun partiesConseillees(film: Film, mode: Mode, son: PisteSon?, hevc: Boolean): Int {
        val utiles = partiesUtiles(film, mode, son, hevc)
        if (mode == Mode.ORIGINALE) return utiles
        return (1..utiles).firstOrNull { devis(film, mode, it, son, hevc).note >= 3 } ?: utiles
    }

    /** Piste son proposée : le français d'abord (mais pas une audiodescription), sinon celle prévue par le film. */
    fun sonPropose(sons: List<PisteSon>): PisteSon? {
        fun speciale(p: PisteSon) = Regex("comment|descri|\\bAD\\b", RegexOption.IGNORE_CASE).containsMatchIn(p.nom.orEmpty())
        val normales = sons.filterNot(::speciale).ifEmpty { sons }
        return normales.firstOrNull { it.langue?.lowercase()?.let { l -> l.startsWith("fr") } == true }
            ?: normales.firstOrNull { it.parDefaut }
            ?: normales.firstOrNull()
    }

    /** Débuts et fins des parties, en microsecondes. `reperes` : images complètes proches des coupes. */
    fun decoupe(dureeUs: Long, parties: Int, ajuster: (Long) -> Long): List<LongRange> {
        if (parties <= 1) return listOf(0L..dureeUs)
        val coupes = (1 until parties).map { i ->
            val voulu = dureeUs * i / parties
            val trouve = ajuster(voulu)
            // Repère absurde (trop loin) : on garde la coupe prévue.
            if (trouve > 0 && kotlin.math.abs(trouve - voulu) < dureeUs / parties / 3) trouve else voulu
        }
        val bornes = listOf(0L) + coupes + dureeUs
        return bornes.zipWithNext { a, b -> a..b }
    }
}

/** Textes et noms de fichiers. */
object Textes {
    fun taille(octets: Long): String = when {
        octets >= 1_000_000_000 -> String.format(Locale.FRANCE, "%.1f Go", octets / 1e9)
        octets >= 1_000_000 -> String.format(Locale.FRANCE, "%d Mo", (octets / 1e6).roundToInt())
        else -> String.format(Locale.FRANCE, "%d Ko", max(1, (octets / 1e3).roundToInt()))
    }

    fun duree(ms: Long): String {
        val minutes = (ms / 60_000.0).roundToInt()
        return when {
            ms < 60_000 -> "${max(1L, ms / 1000)} s"
            minutes < 60 -> "$minutes min"
            else -> "${minutes / 60} h ${"%02d".format(minutes % 60)}"
        }
    }

    fun note(note: Int): String = when (note) {
        5 -> "Quasi identique à l'original"
        4 -> "Très bonne"
        3 -> "Bonne"
        2 -> "Moyenne : détails perdus dans les scènes sombres ou rapides"
        else -> "Faible"
    }

    fun langue(code: String?): String? {
        if (code.isNullOrBlank() || code == "und") return null
        val nom = Locale.forLanguageTag(code).getDisplayLanguage(Locale.FRENCH)
        return nom.ifBlank { code }.replaceFirstChar { it.titlecase(Locale.FRENCH) }
    }

    fun son(piste: PisteSon, numero: Int): String {
        val morceaux = mutableListOf(langue(piste.langue) ?: "Piste ${numero + 1}")
        piste.nom?.takeIf { it.isNotBlank() && !it.equals(morceaux[0], ignoreCase = true) }?.let { morceaux += it }
        when (piste.canaux) {
            1 -> morceaux += "mono"
            2 -> morceaux += "stéréo"
            6 -> morceaux += "5.1"
            8 -> morceaux += "7.1"
        }
        return morceaux.joinToString(" · ")
    }

    /** Titre du film pour nommer les fichiers : sans extension ni caractères interdits. */
    fun titre(nomFichier: String): String {
        val sansExtension = nomFichier.replace(Regex("\\.[A-Za-z0-9]{2,4}$"), "")
        val propre = sansExtension.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim(' ', '.')
        return propre.take(120).ifBlank { "Film" }
    }

    fun nomPartie(titre: String, numero: Int, total: Int): String =
        if (total <= 1) "$titre.mp4" else "$titre (partie $numero sur $total).mp4"
}
