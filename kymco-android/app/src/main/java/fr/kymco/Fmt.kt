package fr.kymco

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Mise en forme des nombres, durées et dates à la française (sans Android, testé). */
object Fmt {
    private val jourFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    /** 12345 -> « 12 345 » (espace insécable). */
    fun entier(n: Int): String {
        val negatif = n < 0
        val s = Math.abs(n.toLong()).toString()
        val sb = StringBuilder()
        for (i in s.indices) {
            if (i > 0 && (s.length - i) % 3 == 0) sb.append('\u00A0')
            sb.append(s[i])
        }
        return (if (negatif) "-" else "") + sb.toString()
    }

    /** 259870 centimes -> « 2 598,70 € » (espaces insécables). */
    fun euros(cents: Long): String {
        val negatif = cents < 0
        val abs = Math.abs(cents)
        val entiers = (abs / 100).toString()
        val reste = (abs % 100).toInt()
        val sb = StringBuilder()
        for (i in entiers.indices) {
            if (i > 0 && (entiers.length - i) % 3 == 0) sb.append('\u00A0')
            sb.append(entiers[i])
        }
        return (if (negatif) "-" else "") + sb.toString() + "," + (if (reste < 10) "0" else "") + reste + "\u00A0€"
    }

    /** « 66,50 », « 66.5 » ou « 66 » -> 6650 centimes ; null si ce n'est pas un prix. */
    fun lireEuros(texte: String): Int? {
        val t = texte.trim().replace("€", "").replace("\u00A0", "").replace(" ", "").replace(',', '.')
        if (t.isEmpty()) return null
        return try {
            val v = java.math.BigDecimal(t)
            if (v.signum() < 0 || v.compareTo(java.math.BigDecimal(1_000_000)) > 0) null
            else v.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toInt()
        } catch (e: NumberFormatException) {
            null
        }
    }

    /** Un chiffre après la virgule, à la française : 11,8 */
    fun un(x: Double): String = String.format(Locale.FRANCE, "%.1f", x)

    /** 850 m, puis 12,4 km. */
    fun distance(m: Double): String =
        if (m < 1000.0) m.toInt().toString() + " m" else String.format(Locale.FRANCE, "%.1f km", m / 1000.0)

    /** 1 h 05 min, ou 2 min 05 s. */
    fun duree(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.ROOT, "%d h %02d min", h, m) else String.format(Locale.ROOT, "%d min %02d s", m, s)
    }

    /** Temps écoulé : « à l'instant », « 12 min », « 2 h 14 ». */
    fun ecoule(ms: Long): String {
        val m = ms / 60000
        return when {
            m < 1 -> "à l'instant"
            m < 60 -> m.toString() + " min"
            m < 24 * 60 -> String.format(Locale.ROOT, "%d h %02d", m / 60, m % 60)
            else -> (m / (24 * 60)).toString() + " j " + ((m % (24 * 60)) / 60).toString() + " h"
        }
    }

    fun vitesse(kmh: Double): String = String.format(Locale.FRANCE, "%.0f km/h", kmh)

    fun jour(d: LocalDate): String = d.format(jourFmt)

    /** « jj/mm/aaaa » -> date, ou null. */
    fun lireJour(s: String): LocalDate? = try {
        LocalDate.parse(s.trim(), jourFmt)
    } catch (e: Exception) {
        null
    }
}
