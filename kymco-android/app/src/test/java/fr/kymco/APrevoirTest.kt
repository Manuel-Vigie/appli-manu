package fr.kymco

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Données inventées (pas celles de Manuel). */
class APrevoirTest {

    private val auj = LocalDate.of(2026, 12, 21)
    private val dernier = LocalDate.of(2026, 9, 11)

    private fun carnet(): Carnet {
        val c = Carnet()
        c.kmActuel = 21_767
        c.pieces.add(Piece("Huile moteur", 5000, 12, 20_211, dernier))
        c.pieces.add(Piece("Filtre de transmission", 10_000, 24, 20_211, dernier))
        c.pieces.add(Piece("Pneu arrière", 12_000, 0, 9_991, LocalDate.of(2025, 4, 4)))
        c.pieces.add(Piece("Pneus avant", 15_000, 0, 11_885, LocalDate.of(2025, 7, 7)))
        c.pieces.add(Piece("Liquide de frein", 10_000, 24))
        c.pieces.add(Piece("Pièce sans réglage"))
        return c
    }

    @Test
    fun echeancesEnKmEtEnDate() {
        val c = carnet()
        assertEquals(25_211, c.kmEcheance(c.pieces[0]))
        assertEquals(LocalDate.of(2027, 9, 11), c.jourEcheance(c.pieces[0]))
        assertEquals(30_211, c.kmEcheance(c.pieces[1]))
        assertEquals(null, c.kmEcheance(c.pieces[4]))
        assertEquals(null, c.jourEcheance(c.pieces[4]))
        assertEquals(null, c.kmEcheance(c.pieces[5]))
    }

    @Test
    fun cequilFautFaireALaProchaineRevision() {
        val r = carnet().aPrevoir(auj)
        // le pneu arrière arrive avant la vidange ; l'avant (26 885) et le filtre (30 211) viennent plus tard
        assertEquals(listOf("Pneu arrière", "Huile moteur"), r.pieces.map { it.piece.nom })
        assertEquals(21_991, r.pieces[0].kmEcheance)
        assertEquals(Niveau.BIENTOT, r.pieces[0].niveau)
        assertEquals(25_211, r.pieces[1].kmEcheance)
        assertEquals(listOf("Liquide de frein"), r.aDemander.map { it.nom })
    }

    @Test
    fun uneDateConnueSortDeLaListeDesInconnues() {
        val c = carnet()
        c.pieces[4].dernierKm = 15_000
        c.pieces[4].dernierJour = LocalDate.of(2024, 5, 1)
        val r = c.aPrevoir(auj)
        assertTrue(r.aDemander.isEmpty())
        val frein = r.pieces.first { it.piece.nom == "Liquide de frein" }
        // des km sont connus : on juge sur les km seulement (21 767 sur 25 000), la date de 2026 n'entre plus en compte
        assertEquals(Niveau.OK, frein.niveau)
        assertEquals(25_000, frein.kmEcheance)
        assertEquals(null, frein.jourEcheance)
    }

    @Test
    fun sansKmOnGardeLaDate() {
        val c = Carnet()
        c.kmActuel = 21_767
        c.pieces.add(Piece("Liquide", 0, 24, -1, LocalDate.of(2024, 5, 1)))
        val r = c.aPrevoir(auj)
        assertEquals(Niveau.RETARD, r.pieces[0].niveau)
        assertEquals(null, r.pieces[0].kmEcheance)
        assertEquals(LocalDate.of(2026, 5, 1), r.pieces[0].jourEcheance)
    }

    @Test
    fun carnetVideNeDitRien() {
        val r = Carnet().aPrevoir(auj)
        assertTrue(r.pieces.isEmpty())
        assertTrue(r.aDemander.isEmpty())
    }
}
