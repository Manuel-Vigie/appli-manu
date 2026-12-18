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
