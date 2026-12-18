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

    /** Une prévision : température en °C (pour l'écran du téléphone) et type de ciel. */
    class Prevision(val tempC: Double, val ciel: Int)

    /** Ce qu'on envoie : lieu, indice de qualité de l'air (déjà arrondi, voir [categorieAir]), maintenant, puis les heures suivantes. */
    class Donnees(val lieu: String, val air: Int, val maintenant: Prevision, val suivantes: List<Prevision>)

    /** Une ligne du tableau par heure donné par Open-Meteo : heure locale « 2026-12-18T14:00 ». */
    class Horaire(val heure: String, val tempC: Double, val wmo: Int)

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
    fun charge(d: Donnees): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(lieu(d.lieu))
        out.write(court(d.air))
        out.write(court(fahrenheit(d.maintenant.tempC)))
        out.write(court(d.maintenant.ciel))
        for (i in 0 until PREVISIONS) {
            val p = d.suivantes.getOrNull(i)
            if (p == null) {
                out.write(court(INCONNU))
                out.write(court(INCONNU))
            } else {
                out.write(court(fahrenheit(p.tempC)))
                out.write(court(p.ciel))
            }
        }
        return out.toByteArray()
    }

    /**
     * Les `n` prochaines heures pleines après « maintenant » (heure locale « 2026-12-18T13:15 »).
     * Les deux textes sont au même format : l'ordre alphabétique est l'ordre du temps.
     */
    fun prochainesHeures(heures: List<Horaire>, maintenant: String, n: Int): List<Prevision> =
        heures.filter { it.heure > maintenant }.take(n).map { Prevision(it.tempC, cielDepuisWmo(it.wmo)) }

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
}
