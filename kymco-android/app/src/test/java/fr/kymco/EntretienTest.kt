package fr.kymco

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntretienTest {

    private val auj = LocalDate.of(2026, 12, 18)

    private fun carnet(km: Int, p: Piece): Carnet {
        val c = Carnet()
        c.kmActuel = km
        c.pieces.add(p)
        return c
    }

    @Test
    fun sansIntervalleOuSansDernierEntretienAReglerDAbord() {
        assertEquals(Niveau.A_REGLER, carnet(1000, Piece("A")).etat(Piece("A"), auj).niveau)
        val sansDernier = Piece("B", intervalleKm = 6000)
        assertEquals(Niveau.A_REGLER, carnet(1000, sansDernier).etat(sansDernier, auj).niveau)
    }

    @Test
    fun enKmOk() {
        val p = Piece("Huile", intervalleKm = 6000, dernierKm = 10000)
        val e = carnet(11000, p).etat(p, auj)
        assertEquals(Niveau.OK, e.niveau)
        assertEquals(5000, e.resteKm)
        assertEquals(1f / 6f, e.avancement, 0.001f)
    }

    @Test
    fun enKmBientot() {
        val p = Piece("Huile", intervalleKm = 6000, dernierKm = 10000)
        val e = carnet(15600, p).etat(p, auj)
        assertEquals(Niveau.BIENTOT, e.niveau)
        assertEquals(400, e.resteKm)
    }

    @Test
    fun enKmEnRetard() {
        val p = Piece("Huile", intervalleKm = 6000, dernierKm = 10000)
        val e = carnet(16200, p).etat(p, auj)
        assertEquals(Niveau.RETARD, e.niveau)
        assertEquals(-200, e.resteKm)
        assertEquals(1f, e.avancement, 0f)
    }

    @Test
    fun enMoisBientotPuisRetard() {
        val p = Piece("Frein", intervalleMois = 12, dernierJour = LocalDate.of(2026, 1, 15))
        val c = carnet(0, p)
        val e = c.etat(p, auj)
        assertEquals(Niveau.BIENTOT, e.niveau)
        assertEquals(28L, e.resteJours)
        val tard = c.etat(p, LocalDate.of(2027, 2, 1))
        assertEquals(Niveau.RETARD, tard.niveau)
        assertEquals(-17L, tard.resteJours)
    }

    @Test
    fun leTempsEtLesKmSeCombinent() {
        val p = Piece("Pneus", intervalleKm = 20000, intervalleMois = 24, dernierKm = 1000, dernierJour = LocalDate.of(2025, 1, 1))
        val e = carnet(2000, p).etat(p, auj)
        assertEquals(Niveau.BIENTOT, e.niveau)
        assertTrue(e.resteKm != null && e.resteJours != null)
    }

    @Test
    fun marquerFaitMetToutAJour() {
        val p = Piece("Huile", intervalleKm = 6000)
        val c = carnet(900, p)
        c.marquerFait(p, auj, 1000)
        assertEquals(1000, p.dernierKm)
        assertEquals(auj, p.dernierJour)
        assertEquals(1000, c.kmActuel)
        assertEquals(1, c.historique.size)
        assertEquals("Huile", c.historique[0].nom)
    }

    @Test
    fun lesPiecesUrgentesPassentEnPremier() {
        val c = Carnet()
        c.kmActuel = 16200
        c.pieces.add(Piece("sans réglage"))
        c.pieces.add(Piece("ok", intervalleKm = 6000, dernierKm = 16000))
        c.pieces.add(Piece("retard", intervalleKm = 6000, dernierKm = 10000))
        val noms = c.triees(auj).map { it.nom }
        assertEquals(listOf("retard", "ok", "sans réglage"), noms)
    }

    @Test
    fun fichierTexteAllerRetour() {
        val c = Carnet()
        c.kmActuel = 12345
        c.pieces.add(Piece("Huile; moteur", 6000, 12, 10000, LocalDate.of(2026, 3, 12)))
        c.pieces.add(Piece("Pneus"))
        c.historique.add(Evenement(LocalDate.of(2026, 3, 12), 10000, "Huile moteur"))
        val relu = Carnet.depuisTexte(c.enTexte())
        assertEquals(12345, relu.kmActuel)
        assertEquals(2, relu.pieces.size)
        assertEquals("Huile, moteur", relu.pieces[0].nom)
        assertEquals(6000, relu.pieces[0].intervalleKm)
        assertEquals(12, relu.pieces[0].intervalleMois)
        assertEquals(10000, relu.pieces[0].dernierKm)
        assertEquals(LocalDate.of(2026, 3, 12), relu.pieces[0].dernierJour)
        assertEquals(-1, relu.pieces[1].dernierKm)
        assertNull(relu.pieces[1].dernierJour)
        assertEquals(1, relu.historique.size)
    }

    @Test
    fun fichierAbimeNeFaitPasPlanter() {
        val c = Carnet.depuisTexte("n'importe quoi\nP;x\nKM;abc\nH;pasunedate;1;z\n\n")
        assertEquals(0, c.kmActuel)
        assertEquals(0, c.pieces.size)
        assertEquals(0, c.historique.size)
    }

    @Test
    fun carnetParDefaut() {
        val c = Carnet.parDefaut()
        assertTrue(c.pieces.size >= 8)
        assertEquals(Niveau.A_REGLER, c.etat(c.pieces[0], auj).niveau)
    }
}
