package fr.kymco

import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Météo pour le tableau de bord : conversions pures (testées sans téléphone).
 *
 * Format lu dans l'appli d'origine (commande 0x09, écriture), pas encore vérifié sur le scooter :
 * lieu (1 octet de longueur + 32 octets, UTF-8, complété de zéros) · qualité de l'air (court) ·
 * maintenant : température en °F (court) et type de ciel (court) · 3 prévisions : température °F et ciel.
 * Les « courts » sont sur 2 octets, petit-boutiste. 255 = inconnu.
 */
object Meteo {
    const val PREVISIONS = 3

    /** Dans combien d'heures sont les 3 prévisions du tableau de bord (choix de Manuel, V16) : 2 h, 4 h et 6 h. */
    val HEURES_PREVISIONS = intArrayOf(2, 4, 6)
    const val HEURES_AFFICHEES = 12
    const val LIEU_MAX = 32
    const val INCONNU = 255

    // Types de ciel compris par le tableau de bord.
    const val CIEL_CLAIR = 0
    const val CIEL_PEU_NUAGEUX = 1
    const val CIEL_NUAGEUX = 2
    const val CIEL_PLUIE_LEGERE = 3
    const val CIEL_PLUIE = 4
    const val CIEL_TRES_NUAGEUX = 5
    const val CIEL_ORAGE = 6
    const val CIEL_BROUILLARD = 7
    const val CIEL_NEIGE = 8
    const val CIEL_INCONNU = 9

    /**
     * Une prévision : température en °C et type de ciel (pour le scooter), puis ce que seul l'écran du téléphone montre :
     * heure locale « 2026-12-18T15:00 », risque de pluie en % (-1 si inconnu), rafales en km/h (-1 si inconnu), jour ou nuit.
     */
    class Prevision(
        val tempC: Double,
        val ciel: Int,
        val heure: String = "",
        val pluie: Int = -1,
        val rafales: Int = -1,
        val jour: Boolean = true,
    )

    /**
     * Ce qu'on lit : lieu, indice de qualité de l'air (déjà arrondi, voir [categorieAir]), maintenant,
     * 3 prévisions, dans 2 h, 4 h et 6 h (pour le scooter) et les 12 prochaines heures (pour l'écran du téléphone).
     */
    class Donnees(
        val lieu: String,
        val air: Int,
        val maintenant: Prevision,
        val suivantes: List<Prevision>,
        val heures: List<Prevision> = emptyList(),
    )

    /** Une ligne du tableau par heure donné par Open-Meteo : heure locale « 2026-12-18T14:00 ». */
    class Horaire(
        val heure: String,
        val tempC: Double,
        val wmo: Int,
        val pluie: Int = -1,
        val rafales: Int = -1,
        val jour: Boolean = true,
    )

    /** Codes météo de l'OMM (ceux d'Open-Meteo) vers les types de ciel du tableau de bord. */
    fun cielDepuisWmo(code: Int): Int = when (code) {
        0 -> CIEL_CLAIR
        1 -> CIEL_PEU_NUAGEUX
        2 -> CIEL_NUAGEUX
        3 -> CIEL_TRES_NUAGEUX
        45, 48 -> CIEL_BROUILLARD
        51, 53, 55, 56, 57, 61, 80 -> CIEL_PLUIE_LEGERE
        63, 65, 66, 67, 81, 82 -> CIEL_PLUIE
        71, 73, 75, 77, 85, 86 -> CIEL_NEIGE
        95, 96, 99 -> CIEL_ORAGE
        else -> CIEL_INCONNU
    }

    /** En dessous de ce risque de pluie (%), une heure annoncée « pluie » est montrée « très nuageux » (V43). */
    const val RISQUE_PLUIE_MIN = 50

    /**
     * Ciel d'une heure à venir (V43, Manuel : « il m'annonce de la pluie alors qu'il ne pleut pas de la journée ») :
     * le code du service météo annonce une petite pluie dès qu'un peu d'eau est possible ; si le risque de pluie est
     * faible (moins de 50 %), on montre « très nuageux ». Risque inconnu (-1) : le code tel quel.
     */
    fun cielPrevu(wmo: Int, risquePluie: Int): Int {
        val c = cielDepuisWmo(wmo)
        val pluie = c == CIEL_PLUIE_LEGERE || c == CIEL_PLUIE
        return if (pluie && risquePluie in 0 until RISQUE_PLUIE_MIN) CIEL_TRES_NUAGEUX else c
    }

    /**
     * Ciel de maintenant (V43) : un code de pluie alors que le service ne mesure pas d'eau tombée (moins de 0,1 mm)
     * devient « très nuageux ». Quantité inconnue (négative) : le code tel quel.
     */
    fun cielActuel(wmo: Int, pluieMm: Double): Int {
        val c = cielDepuisWmo(wmo)
        val pluie = c == CIEL_PLUIE_LEGERE || c == CIEL_PLUIE
        return if (pluie && pluieMm >= 0.0 && pluieMm < 0.1) CIEL_TRES_NUAGEUX else c
    }

    fun nomCiel(ciel: Int): String = when (ciel) {
        CIEL_CLAIR -> "Dégagé"
        CIEL_PEU_NUAGEUX -> "Peu nuageux"
        CIEL_NUAGEUX -> "Nuageux"
        CIEL_PLUIE_LEGERE -> "Pluie légère"
        CIEL_PLUIE -> "Pluie"
        CIEL_TRES_NUAGEUX -> "Très nuageux"
        CIEL_ORAGE -> "Orage"
        CIEL_BROUILLARD -> "Brouillard"
        CIEL_NEIGE -> "Neige"
        else -> "Inconnu"
    }

    /** L'appli d'origine envoie la température en degrés Fahrenheit (le tableau de bord convertit selon son réglage). */
    fun fahrenheit(celsius: Double): Int = (celsius * 9.0 / 5.0 + 32.0).roundToInt()

    /** Indice de qualité de l'air (échelle américaine 0 à 500) rangé comme l'appli d'origine : 50, 100, 150, 200, 300 ou 500. */
    fun categorieAir(indice: Int?): Int = when {
        indice == null || indice < 0 -> INCONNU
        indice >= 500 -> 500
        indice >= 300 -> 300
        indice >= 200 -> 200
        indice >= 150 -> 150
        indice >= 100 -> 100
        else -> 50
    }

    /** Nombre sur 2 octets, petit-boutiste (négatif possible). */
    fun court(v: Int): ByteArray = byteArrayOf((v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte())

    /** Coupe un texte à `max` octets UTF-8 sans casser un caractère. */
    fun coupeUtf8(texte: String, max: Int): ByteArray {
        val sb = StringBuilder()
        var n = 0
        var i = 0
        while (i < texte.length) {
            val cp = texte.codePointAt(i)
            val c = String(Character.toChars(cp))
            val len = c.toByteArray(Charsets.UTF_8).size
            if (n + len > max) break
            sb.append(c)
            n += len
            i += Character.charCount(cp)
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    /** Lieu : 1 octet de longueur puis 32 octets (zéros pour compléter). Vide = 33 zéros. */
    fun lieu(nom: String): ByteArray {
        val out = ByteArray(1 + LIEU_MAX)
        val b = coupeUtf8(nom.trim(), LIEU_MAX)
        if (b.isEmpty()) return out
        out[0] = b.size.toByte()
        System.arraycopy(b, 0, out, 1, b.size)
        return out
    }

    /** Les données de la commande « météo » (51 octets). */
    /**
     * Code de ciel « maintenant » tel qu'on l'envoie au scooter (V43). Essai du 22/12/2026 : code 5 (très nuageux)
     * envoyé, le scooter a dessiné sa grande icône de **pluie**. Sa grande icône suit sans doute un autre ordre (celui des
     * pages de l'appli d'origine : dégagé, peu nuageux, plutôt nuageux, couvert, pluie faible, pluie, orage, neige,
     * brouillard). On n'envoie donc que des codes qui donnent la bonne image dans les deux ordres : très nuageux → 2
     * (un nuage), pluie faible → 4 (une pluie). Brouillard et neige restent tels quels (pas encore vérifiés).
     */
    fun codeMaintenant(ciel: Int): Int = when (ciel) {
        CIEL_TRES_NUAGEUX -> CIEL_NUAGEUX
        CIEL_PLUIE_LEGERE -> CIEL_PLUIE
        else -> ciel
    }

    /**
     * Code de ciel d'une prévision (V43) : la bande « 3H FORECAST » suit bien nos codes (5 a donné soleil et nuage,
     * 3 une averse) ; « très nuageux » part en 2 (nuageux, sans soleil), plus juste pour un ciel couvert.
     */
    fun codePrevision(ciel: Int): Int = if (ciel == CIEL_TRES_NUAGEUX) CIEL_NUAGEUX else ciel

    fun charge(d: Donnees): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(lieu(d.lieu))
        out.write(court(d.air))
        out.write(court(fahrenheit(d.maintenant.tempC)))
        out.write(court(codeMaintenant(d.maintenant.ciel)))
        for (i in 0 until PREVISIONS) {
            val p = d.suivantes.getOrNull(i)
            if (p == null) {
                out.write(court(INCONNU))
                out.write(court(INCONNU))
            } else {
                out.write(court(fahrenheit(p.tempC)))
                out.write(court(codePrevision(p.ciel)))
            }
        }
        return out.toByteArray()
    }

    /** Les 3 prévisions envoyées au scooter : celles dans 2 h, 4 h et 6 h (« n h » = n-ième heure suivante). */
    fun previsionsScooter(heures: List<Prevision>): List<Prevision> =
        HEURES_PREVISIONS.toList().mapNotNull { heures.getOrNull(it - 1) }

    /**
     * Les `n` prochaines heures pleines après « maintenant » (heure locale « 2026-12-18T13:15 »).
     * Les deux textes sont au même format : l'ordre alphabétique est l'ordre du temps.
     */
    fun prochainesHeures(heures: List<Horaire>, maintenant: String, n: Int): List<Prevision> =
        heures.filter { it.heure > maintenant }.take(n)
            .map { Prevision(it.tempC, cielPrevu(it.wmo, it.pluie), it.heure, it.pluie, it.rafales, it.jour) }

    /** Une phrase pour l'écran : « 6 °C, nuageux ». */
    fun resume(p: Prevision): String = p.tempC.roundToInt().toString() + " °C, " + nomCiel(p.ciel).lowercase()

    fun nomAir(categorie: Int): String = when (categorie) {
        50 -> "bon"
        100 -> "moyen"
        150 -> "mauvais pour les personnes sensibles"
        200 -> "mauvais"
        300 -> "très mauvais"
        500 -> "dangereux"
        else -> "inconnu"
    }

    /** « 2026-12-18T07:00 » devient « 7 h » ; vide si le texte n'a pas ce format. */
    fun heureCourte(heure: String): String {
        if (heure.length < 13 || heure[10] != 'T') return ""
        val h = heure.substring(11, 13).trimStart('0')
        return (if (h.isEmpty()) "0" else h) + " h"
    }

    /** Vrai si ce moment est mouillé : pluie, orage ou neige annoncés, ou au moins 60 % de risque de pluie. */
    fun mouille(p: Prevision): Boolean =
        p.ciel == CIEL_PLUIE_LEGERE || p.ciel == CIEL_PLUIE || p.ciel == CIEL_ORAGE || p.ciel == CIEL_NEIGE || p.pluie >= 60

    private fun typeMouille(p: Prevision): String = when (p.ciel) {
        CIEL_ORAGE -> "Orage prévu"
        CIEL_NEIGE -> "Neige prévue"
        else -> "Pluie prévue"
    }

    /** Le mot utile à un motard sur les prochaines heures : pluie, gel, vent. Vide s'il n'y a aucune prévision. */
    fun conseil(heures: List<Prevision>): String {
        if (heures.isEmpty()) return ""
        val sb = StringBuilder()
        val i = heures.indexOfFirst { mouille(it) }
        when {
            i == 0 -> sb.append(typeMouille(heures[0])).append(" dans l'heure qui vient.")
            i > 0 -> {
                sb.append(typeMouille(heures[i]))
                val h = heureCourte(heures[i].heure)
                if (h.isNotEmpty()) sb.append(" vers ").append(h)
                sb.append('.')
            }
            else -> sb.append("Pas de pluie annoncée dans les ").append(heures.size).append(" prochaines heures.")
        }
        val mini = heures.minOf { it.tempC }
        if (mini <= 2.0) sb.append(" Gel possible (").append(mini.roundToInt()).append(" °C).")
        val vent = heures.maxOf { it.rafales }
        if (vent >= 50) sb.append(" Rafales jusqu'à ").append(vent).append(" km/h.")
        return sb.toString()
    }

    /** « 13° pluie légère » : court, pour le message sur le tableau de bord. */
    fun resumeCourt(p: Prevision): String = p.tempC.roundToInt().toString() + "° " + nomCiel(p.ciel).lowercase()

    /**
     * Les notes de météo pour l'écran du scooter, dans l'ordre où on les LIT : d'abord maintenant (lieu et temps actuel), puis les
     * heures des 3 prévisions du scooter (2 h, 4 h, 6 h). Une note = une page : l'écran du scooter avale les retours à la ligne
     * (essai du 21/12/2026), mais empile les notes en « 1/4, 2/4… » qu'on feuillette.
     * Exemple : « Aix-en-Provence : 13° pluie légère », « À 16 h : 12° pluie », « À 18 h : 10° nuageux »…
     */
    fun notesScooter(d: Donnees): List<String> {
        val notes = ArrayList<String>()
        notes.add((if (d.lieu.isNotBlank()) d.lieu.trim() else "Maintenant") + " : " + resumeCourt(d.maintenant))
        for (n in HEURES_PREVISIONS) {
            val p = d.heures.getOrNull(n - 1) ?: continue
            val h = heureCourte(p.heure)
            notes.add((if (h.isEmpty()) "Dans $n h" else "À $h") + " : " + resumeCourt(p))
        }
        return notes
    }

    /**
     * Dans quel ordre envoyer les notes pour qu'on les lise dans le bon ordre en les feuilletant. D'après les photos du 21/12/2026,
     * le scooter garde affichée la PREMIÈRE note reçue et met les suivantes devant elle (la plus récente porte le n° 1) :
     * on envoie donc « maintenant » en premier, puis les heures de la plus lointaine à la plus proche. En feuilletant : maintenant,
     * puis 2 h, 4 h, 6 h. (Si le scooter affichait plutôt la dernière reçue, il faudrait envoyer « maintenant » en dernier.)
     */
    fun ordreEnvoi(notes: List<String>): List<String> =
        if (notes.size <= 2) notes else listOf(notes[0]) + notes.drop(1).asReversed()

    /**
     * Tout en une seule note (choix par défaut depuis la V41) : le scooter ne sait pas passer à la ligne, les moments sont
     * donc séparés par des points au milieu, et écrits court (« 16 h : 11° pluie ») pour tenir en peu de place.
     */
    fun messageUneNote(d: Donnees): String =
        notesScooter(d).mapIndexed { i, n -> if (i > 0) n.removePrefix("À ") else n }.joinToString(" · ")

    /** Le message court de contrôle : « Météo à jour 18:40 · Aix-en-Provence : 12° pluie légère ». */
    fun messageMiseAJour(d: Donnees, heure: String): String =
        "Météo à jour " + heure + (if (d.lieu.isNotBlank()) " · " + d.lieu.trim() else "") + " : " + resumeCourt(d.maintenant)
}
