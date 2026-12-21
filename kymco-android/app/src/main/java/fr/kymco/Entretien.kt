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

/** Une ligne de l'historique. `prixCents` : prix payé en centimes d'euro (-1 = non noté). `note` : détail libre. */
class Evenement(val jour: LocalDate, val km: Int, val nom: String, val prixCents: Int = -1, val note: String = "")

/** Ce qui est dû et quand : kilométrage et/ou date limite (le premier atteint compte). */
class Echeance(val piece: Piece, val kmLimite: Int?, val jourLimite: LocalDate?, val etat: EtatPiece)

/** Une pièce à prévoir à la prochaine révision : son échéance (km et/ou date) et son niveau. */
class APrevoir(val piece: Piece, val kmEcheance: Int?, val jourEcheance: LocalDate?, val niveau: Niveau)

/** `pieces` : à faire à la prochaine révision (ou déjà en retard). `aDemander` : pièces dont on ne connaît pas le dernier changement. */
class ResumeAPrevoir(val pieces: List<APrevoir>, val aDemander: List<Piece>)

/** Ce qu'a fait une importation. */
class ResumeImport(val piecesAjoutees: Int, val piecesMisesAJour: Int, val piecesRetirees: Int, val lignesAjoutees: Int, val lignesDejaLa: Int)

enum class Niveau { A_REGLER, OK, BIENTOT, RETARD }

class EtatPiece(val niveau: Niveau, val resteKm: Int?, val resteJours: Long?, val avancement: Float)

class Carnet {
    var kmActuel: Int = 0
    val pieces = ArrayList<Piece>()
    val historique = ArrayList<Evenement>()

    /** Lu dans un fichier d'import seulement (lignes « S; »), jamais écrit : pièces à retirer si elles sont encore vides. */
    val aRetirerSiVide = ArrayList<String>()

    fun etat(p: Piece, aujourdhui: LocalDate): EtatPiece {
        val dernierJour = p.dernierJour
        val aKm = p.intervalleKm > 0 && p.dernierKm >= 0
        // Les kilomètres priment : une pièce qui a un intervalle en km n'est jugée que sur les km (pas de date à l'écran).
        val aTemps = !aKm && p.intervalleMois > 0 && dernierJour != null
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

    /** La pièce de ce nom ; si elle n'existe pas (ou plus), elle est créée avec l'intervalle donné. */
    fun pieceNommee(nom: String, intervalleKm: Int): Piece {
        val p = pieces.firstOrNull { it.nom.equals(nom, ignoreCase = true) }
        if (p != null) {
            if (p.intervalleKm <= 0) p.intervalleKm = intervalleKm
            return p
        }
        val n = Piece(nom, intervalleKm)
        pieces.add(n)
        return n
    }

    /** Note qu'un entretien vient d'être fait. */
    fun marquerFait(p: Piece, jour: LocalDate, km: Int, prixCents: Int = -1) {
        p.dernierJour = jour
        p.dernierKm = km
        if (km > kmActuel) kmActuel = km
        historique.add(0, Evenement(jour, km, p.nom, prixCents))
        while (historique.size > HISTORIQUE_MAX) historique.removeAt(historique.size - 1)
    }

    /** Total des prix notés, en centimes. */
    fun depenseTotale(): Long {
        var t = 0L
        for (e in historique) if (e.prixCents >= 0) t += e.prixCents
        return t
    }

    /** Prix notés par année, de la plus récente à la plus ancienne (année, centimes). */
    fun depensesParAnnee(): List<Pair<Int, Long>> {
        val m = java.util.TreeMap<Int, Long>()
        for (e in historique) {
            if (e.prixCents >= 0) m[e.jour.year] = (m[e.jour.year] ?: 0L) + e.prixCents
        }
        return m.entries.map { Pair(it.key, it.value) }.reversed()
    }

    /**
     * La prochaine révision : la vidange (« Huile moteur ») si elle est réglée, sinon la pièce la plus avancée.
     * Null si aucune pièce n'a d'intervalle et de dernier entretien.
     */
    /** Kilométrage auquel la pièce est à refaire (dernier entretien + intervalle), null si inconnu. */
    fun kmEcheance(p: Piece): Int? = if (p.intervalleKm > 0 && p.dernierKm >= 0) p.dernierKm + p.intervalleKm else null

    /** Date limite de la pièce (dernier entretien + mois), null si inconnue. */
    fun jourEcheance(p: Piece): LocalDate? {
        val d = p.dernierJour
        return if (d != null && p.intervalleMois > 0) d.plusMonths(p.intervalleMois.toLong()) else null
    }

    /**
     * Ce qu'il faut faire à la prochaine révision : les pièces déjà en retard ou bientôt à refaire, et celles dont l'échéance
     * tombe avant celle de la prochaine révision (la vidange). À part : les pièces avec une fréquence mais sans date de dernier
     * changement (à demander au garage).
     */
    fun aPrevoir(aujourdhui: LocalDate): ResumeAPrevoir {
        val rev = prochaineRevision(aujourdhui)
        val kmLimite = rev?.kmLimite
        val jourLimite = rev?.jourLimite
        val liste = ArrayList<APrevoir>()
        val inconnues = ArrayList<Piece>()
        for (p in pieces) {
            val e = etat(p, aujourdhui)
            if (e.niveau == Niveau.A_REGLER) {
                if ((p.intervalleKm > 0 || p.intervalleMois > 0) && p.dernierKm < 0 && p.dernierJour == null) inconnues.add(p)
                continue
            }
            val km = kmEcheance(p)
            val jour = if (km == null) jourEcheance(p) else null
            val ceTour = e.niveau == Niveau.RETARD || e.niveau == Niveau.BIENTOT ||
                (kmLimite != null && km != null && km <= kmLimite) ||
                (jourLimite != null && jour != null && !jour.isAfter(jourLimite))
            if (ceTour) liste.add(APrevoir(p, km, jour, e.niveau))
        }
        liste.sortBy { it.kmEcheance ?: Int.MAX_VALUE }
        return ResumeAPrevoir(liste, inconnues)
    }

    fun prochaineRevision(aujourdhui: LocalDate): Echeance? {
        val candidats = pieces.filter { etat(it, aujourdhui).niveau != Niveau.A_REGLER }
        if (candidats.isEmpty()) return null
        val p = candidats.firstOrNull { it.nom.equals(PIECE_REVISION, ignoreCase = true) }
            ?: candidats.maxByOrNull { etat(it, aujourdhui).avancement }
            ?: return null
        val kmLimite = if (p.intervalleKm > 0 && p.dernierKm >= 0) p.dernierKm + p.intervalleKm else null
        val dernier = p.dernierJour
        val jourLimite = if (kmLimite == null && dernier != null && p.intervalleMois > 0) dernier.plusMonths(p.intervalleMois.toLong()) else null
        return Echeance(p, kmLimite, jourLimite, etat(p, aujourdhui))
    }

    /**
     * Ajoute à ce carnet le contenu d'un autre (un fichier importé), sans rien effacer :
     *  - une pièce qui existe déjà (même nom) reçoit les intervalles de l'import, et son dernier entretien s'il est plus récent ;
     *  - une pièce nouvelle est ajoutée ;
     *  - les lignes d'historique déjà présentes (même date, km, nom, prix) ne sont pas doublées ;
     *  - le kilométrage ne baisse jamais.
     */
    fun fusionner(autre: Carnet): ResumeImport {
        var ajoutees = 0
        var misesAJour = 0
        var retirees = 0
        var lignes = 0
        var dejaLa = 0
        for (q in autre.pieces) {
            val p = pieces.firstOrNull { it.nom.equals(q.nom, ignoreCase = true) }
            if (p == null) {
                pieces.add(Piece(q.nom, q.intervalleKm, q.intervalleMois, q.dernierKm, q.dernierJour))
                ajoutees += 1
            } else {
                var change = false
                if (q.intervalleKm > 0 && q.intervalleKm != p.intervalleKm) {
                    p.intervalleKm = q.intervalleKm
                    change = true
                }
                if (q.intervalleMois > 0 && q.intervalleMois != p.intervalleMois) {
                    p.intervalleMois = q.intervalleMois
                    change = true
                }
                val qj = q.dernierJour
                val pj = p.dernierJour
                if (qj != null && (pj == null || qj.isAfter(pj) || (qj == pj && q.dernierKm > p.dernierKm))) {
                    p.dernierJour = qj
                    p.dernierKm = q.dernierKm
                    change = true
                }
                if (change) misesAJour += 1
            }
        }
        for (nom in autre.aRetirerSiVide) {
            val p = pieces.firstOrNull { it.nom.equals(nom, ignoreCase = true) }
            if (p != null && p.intervalleKm == 0 && p.intervalleMois == 0 && p.dernierKm < 0 && p.dernierJour == null) {
                pieces.remove(p)
                retirees += 1
            }
        }
        // Chaque ligne déjà présente ne « couvre » qu'une seule ligne importée : deux lignes identiques
        // dans le fichier (deux jeux de plaquettes au même prix) restent donc deux lignes.
        val dispo = ArrayList(historique)
        for (e in autre.historique) {
            val i = dispo.indexOfFirst { it.jour == e.jour && it.km == e.km && it.nom.equals(e.nom, ignoreCase = true) && it.prixCents == e.prixCents }
            if (i >= 0) {
                dispo.removeAt(i)
                dejaLa += 1
            } else {
                historique.add(e)
                lignes += 1
            }
        }
        historique.sortWith(compareByDescending<Evenement> { it.jour }.thenByDescending { it.km })
        while (historique.size > HISTORIQUE_MAX) historique.removeAt(historique.size - 1)
        if (autre.kmActuel > kmActuel) kmActuel = autre.kmActuel
        return ResumeImport(ajoutees, misesAJour, retirees, lignes, dejaLa)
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
            sb.append("H;").append(e.jour.toString()).append(';').append(e.km).append(';').append(propre(e.nom))
                .append(';').append(if (e.prixCents >= 0) e.prixCents.toString() else "").append(';').append(propre(e.note)).append('\n')
        }
        return sb.toString()
    }

    companion object {
        const val HISTORIQUE_MAX = 500

        /** La pièce dont l'échéance donne « la prochaine révision » (la vidange, faite à chaque révision). */
        const val PIECE_REVISION = "Huile moteur"

        /** Les deux boutons « pneu changé » : un par train, car on ne les change pas en même temps. */
        const val PNEU_ARRIERE = "Pneu arrière"
        const val PNEUS_AVANT = "Pneus avant"
        const val KM_PNEU_ARRIERE = 10_000
        const val KM_PNEUS_AVANT = 15_000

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
            for (ligne in texte.removePrefix("\uFEFF").split('\n')) {
                val t = ligne.trimEnd('\r').split(';')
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
                        if (j != null) {
                            val prix = (t.getOrNull(4) ?: "").trim().toIntOrNull() ?: -1
                            c.historique.add(Evenement(j, t[2].toIntOrNull() ?: 0, t[3], if (prix >= 0) prix else -1, (t.getOrNull(5) ?: "").trim()))
                        }
                    }
                    "S" -> if (t.size >= 2 && t[1].trim().isNotEmpty()) c.aRetirerSiVide.add(t[1].trim())
                }
            }
            return c
        }
    }
}
