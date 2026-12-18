package fr.kymco

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max

/**
 * Carnet d'entretien (sur le téléphone seulement). Logique pure, sans Android, testée sur ordinateur.
 * Une pièce = un nom, un intervalle en km et/ou en mois, et la date/le km du dernier entretien.
 */
class Piece(
    var nom: String,
    var intervalleKm: Int = 0,
    var intervalleMois: Int = 0,
    var dernierKm: Int = -1,
    var dernierJour: LocalDate? = null,
)

class Evenement(val jour: LocalDate, val km: Int, val nom: String)

enum class Niveau { A_REGLER, OK, BIENTOT, RETARD }

class EtatPiece(val niveau: Niveau, val resteKm: Int?, val resteJours: Long?, val avancement: Float)

class Carnet {
    var kmActuel: Int = 0
    val pieces = ArrayList<Piece>()
    val historique = ArrayList<Evenement>()

    fun etat(p: Piece, aujourdhui: LocalDate): EtatPiece {
        val dernierJour = p.dernierJour
        val aKm = p.intervalleKm > 0 && p.dernierKm >= 0
        val aTemps = p.intervalleMois > 0 && dernierJour != null
        if (!aKm && !aTemps) return EtatPiece(Niveau.A_REGLER, null, null, 0f)

        var resteKm: Int? = null
        var ratioKm = 0f
        if (aKm) {
            resteKm = p.dernierKm + p.intervalleKm - kmActuel
            ratioKm = (kmActuel - p.dernierKm).toFloat() / p.intervalleKm
        }
        var resteJours: Long? = null
        var ratioTemps = 0f
        if (aTemps && dernierJour != null) {
            val echeance = dernierJour.plusMonths(p.intervalleMois.toLong())
            val reste = ChronoUnit.DAYS.between(aujourdhui, echeance)
            val total = max(1L, ChronoUnit.DAYS.between(dernierJour, echeance))
            resteJours = reste
            ratioTemps = (total - reste).toFloat() / total
        }
        val retard = (resteKm != null && resteKm < 0) || (resteJours != null && resteJours < 0)
        val bientot = (resteKm != null && resteKm <= max(500, p.intervalleKm / 10)) || (resteJours != null && resteJours <= 30)
        val niveau = when {
            retard -> Niveau.RETARD
            bientot -> Niveau.BIENTOT
            else -> Niveau.OK
        }
        return EtatPiece(niveau, resteKm, resteJours, max(ratioKm, ratioTemps).coerceIn(0f, 1f))
    }

    /** Note qu'un entretien vient d'être fait. */
    fun marquerFait(p: Piece, jour: LocalDate, km: Int) {
        p.dernierJour = jour
        p.dernierKm = km
        if (km > kmActuel) kmActuel = km
        historique.add(0, Evenement(jour, km, p.nom))
        while (historique.size > 200) historique.removeAt(historique.size - 1)
    }

    /** Du plus urgent au moins urgent. */
    fun triees(aujourdhui: LocalDate): List<Piece> =
        pieces.sortedBy {
            when (etat(it, aujourdhui).niveau) {
                Niveau.RETARD -> 0
                Niveau.BIENTOT -> 1
                Niveau.OK -> 2
                Niveau.A_REGLER -> 3
            }
        }

    // ------------------------------------------------------------ Fichier texte

    private fun propre(s: String): String = s.replace(';', ',').replace('\n', ' ').replace('\r', ' ').trim()

    fun enTexte(): String {
        val sb = StringBuilder()
        sb.append("KM;").append(kmActuel).append('\n')
        for (p in pieces) {
            sb.append("P;").append(propre(p.nom)).append(';').append(p.intervalleKm).append(';').append(p.intervalleMois)
                .append(';').append(p.dernierKm).append(';').append(p.dernierJour?.toString() ?: "-").append('\n')
        }
        for (e in historique) {
            sb.append("H;").append(e.jour.toString()).append(';').append(e.km).append(';').append(propre(e.nom)).append('\n')
        }
        return sb.toString()
    }

    companion object {
        val piecesParDefaut = listOf(
            "Huile moteur", "Filtre à huile", "Huile de boîte", "Filtre à air", "Courroie de transmission",
            "Liquide de refroidissement", "Liquide de frein", "Plaquettes de frein", "Bougies", "Pneus",
        )

        /** Carnet neuf : les pièces usuelles, sans intervalle (à régler d'après le carnet d'entretien du scooter). */
        fun parDefaut(): Carnet {
            val c = Carnet()
            for (n in piecesParDefaut) c.pieces.add(Piece(n))
            return c
        }

        private fun jourOuNull(s: String): LocalDate? = if (s == "-") null else try {
            LocalDate.parse(s)
        } catch (e: Exception) {
            null
        }

        fun depuisTexte(texte: String): Carnet {
            val c = Carnet()
            for (ligne in texte.split('\n')) {
                val t = ligne.split(';')
                when (t[0]) {
                    "KM" -> if (t.size >= 2) c.kmActuel = t[1].trim().toIntOrNull() ?: 0
                    "P" -> if (t.size >= 6) {
                        c.pieces.add(
                            Piece(
                                t[1], t[2].toIntOrNull() ?: 0, t[3].toIntOrNull() ?: 0,
                                t[4].toIntOrNull() ?: -1, jourOuNull(t[5].trim()),
                            ),
                        )
                    }
                    "H" -> if (t.size >= 4) {
                        val j = jourOuNull(t[1])
                        if (j != null) c.historique.add(Evenement(j, t[2].toIntOrNull() ?: 0, t[3]))
                    }
                }
            }
            return c
        }
    }
}
