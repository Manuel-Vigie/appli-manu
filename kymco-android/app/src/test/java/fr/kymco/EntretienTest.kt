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
    fun lesKmPrimentSurLesMois() {
        // intervalle en km ET en mois : seuls les km comptent (pas de date à l'écran)
        val p = Piece("Pneus", intervalleKm = 20000, intervalleMois = 24, dernierKm = 1000, dernierJour = LocalDate.of(2024, 1, 1))
        val e = carnet(2000, p).etat(p, auj)
        assertEquals(Niveau.OK, e.niveau)
        assertEquals(19000, e.resteKm)
        assertNull(e.resteJours)
    }

    @Test
    fun boutonPneuChangeRemetLaPieceAZero() {
        val c = Carnet()
        c.kmActuel = 21767
        c.pieces.add(Piece(Carnet.PNEU_ARRIERE, 12000, 0, 9991, LocalDate.of(2025, 4, 4)))
        val arriere = c.pieceNommee(Carnet.PNEU_ARRIERE, Carnet.KM_PNEU_ARRIERE)
        assertEquals(12000, arriere.intervalleKm) // l'intervalle déjà réglé n'est pas écrasé
        c.marquerFait(arriere, auj, c.kmActuel)
        assertEquals(21767, arriere.dernierKm)
        assertEquals(33767, c.kmEcheance(arriere))
        // l'avant n'existe pas : il est créé avec son intervalle, sans toucher à l'arrière
        val avant = c.pieceNommee(Carnet.PNEUS_AVANT, Carnet.KM_PNEUS_AVANT)
        assertEquals(15000, avant.intervalleKm)
        assertEquals(-1, avant.dernierKm)
        assertEquals(2, c.pieces.size)
        c.marquerFait(avant, auj, c.kmActuel)
        assertEquals(36767, c.kmEcheance(avant))
        assertEquals(21767, arriere.dernierKm)
        assertEquals(2, c.historique.size)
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

    // ------------------------------------------------------------ Prix, dépenses, prochaine révision, import (données inventées)

    @Test
    fun lesPrixSeLisentEtSEcrivent() {
        assertEquals(6650, Fmt.lireEuros("66,50"))
        assertEquals(6650, Fmt.lireEuros("66.5"))
        assertEquals(6600, Fmt.lireEuros(" 66 € "))
        assertEquals(123450, Fmt.lireEuros("1 234,5"))
        assertNull(Fmt.lireEuros(""))
        assertNull(Fmt.lireEuros("abc"))
        assertNull(Fmt.lireEuros("-3"))
        assertEquals("2\u00A0598,70\u00A0€", Fmt.euros(259870))
        assertEquals("0,05\u00A0€", Fmt.euros(5))
        assertEquals("66,00\u00A0€", Fmt.euros(6600))
    }

    @Test
    fun lePrixEtLeDetailFontLAllerRetour() {
        val c = Carnet()
        c.historique.add(Evenement(LocalDate.of(2026, 3, 12), 10000, "Huile moteur", 6600, "3 × 22,00 ; marque X"))
        c.historique.add(Evenement(LocalDate.of(2026, 3, 12), 10000, "Offert", 0))
        c.historique.add(Evenement(LocalDate.of(2026, 3, 12), 10000, "Sans prix"))
        val relu = Carnet.depuisTexte(c.enTexte())
        assertEquals(3, relu.historique.size)
        assertEquals(6600, relu.historique[0].prixCents)
        assertEquals("3 × 22,00 , marque X", relu.historique[0].note)
        assertEquals(0, relu.historique[1].prixCents)
        assertEquals(-1, relu.historique[2].prixCents)
        assertEquals("", relu.historique[2].note)
    }

    @Test
    fun uneAncienneSauvegardeSansPrixSeLitToujours() {
        val c = Carnet.depuisTexte("KM;100\r\nH;2025-01-02;50;Bougies\r\n")
        assertEquals(1, c.historique.size)
        assertEquals(-1, c.historique[0].prixCents)
        assertEquals("Bougies", c.historique[0].nom)
    }

    @Test
    fun lesDepensesSeTotalisentParAnnee() {
        val c = Carnet()
        c.historique.add(Evenement(LocalDate.of(2026, 5, 1), 3000, "A", 1000))
        c.historique.add(Evenement(LocalDate.of(2026, 5, 1), 3000, "B", 250))
        c.historique.add(Evenement(LocalDate.of(2025, 2, 1), 1000, "C", 4000))
        c.historique.add(Evenement(LocalDate.of(2025, 2, 1), 1000, "D"))
        assertEquals(5250L, c.depenseTotale())
        val parAn = c.depensesParAnnee()
        assertEquals(2, parAn.size)
        assertEquals(2026, parAn[0].first)
        assertEquals(1250L, parAn[0].second)
        assertEquals(2025, parAn[1].first)
        assertEquals(4000L, parAn[1].second)
    }

    @Test
    fun marquerFaitNoteLePrix() {
        val p = Piece("Huile moteur", intervalleKm = 5000)
        val c = carnet(900, p)
        c.marquerFait(p, auj, 1000, 6600)
        assertEquals(6600, c.historique[0].prixCents)
        assertEquals(6600L, c.depenseTotale())
    }

    @Test
    fun laProchaineRevisionEstLaVidange() {
        val c = Carnet()
        c.kmActuel = 12000
        c.pieces.add(Piece("Bougies", intervalleKm = 10000, dernierKm = 3000))
        c.pieces.add(Piece("Huile moteur", 5000, 12, 10000, LocalDate.of(2026, 9, 1)))
        val e = c.prochaineRevision(auj)!!
        assertEquals("Huile moteur", e.piece.nom)
        assertEquals(15000, e.kmLimite)
        assertNull(e.jourLimite) // des km sont connus : pas de date
        assertEquals(3000, e.etat.resteKm)
        assertEquals(Niveau.OK, e.etat.niveau)
    }

    @Test
    fun sansVidangeReglee_LaPieceLaPlusAvanceeFaitOffice() {
        val c = Carnet()
        c.kmActuel = 9000
        c.pieces.add(Piece("Huile moteur"))
        c.pieces.add(Piece("Bougies", intervalleKm = 10000, dernierKm = 0))
        c.pieces.add(Piece("Frein", intervalleKm = 10000, dernierKm = 5000))
        assertEquals("Bougies", c.prochaineRevision(auj)!!.piece.nom)
        assertNull(Carnet().prochaineRevision(auj))
    }

    private fun fichierImport(): Carnet = Carnet.depuisTexte(
        "KM;20000\n" +
            "P;Huile moteur;5000;12;20000;2026-09-01\n" +
            "P;Courroie;0;0;20000;2026-09-01\n" +
            "P;Pneus avant;0;0;11000;2025-07-01\n" +
            "S;Pneus\n" +
            "H;2026-09-01;20000;Huile moteur;6600;3 × 22,00\n" +
            "H;2026-09-01;20000;Plaquettes avant;4800\n" +
            "H;2026-09-01;20000;Plaquettes avant;4800\n" +
            "H;2025-07-01;11000;Pneus avant;19400\n",
    )

    @Test
    fun importerAjouteSansRienEffacer() {
        val c = Carnet.parDefaut()
        c.kmActuel = 25000
        val r = c.fusionner(fichierImport())
        assertEquals(25000, c.kmActuel)
        assertEquals(2, r.piecesAjoutees)
        assertEquals(1, r.piecesMisesAJour)
        assertEquals(1, r.piecesRetirees)
        assertEquals(4, r.lignesAjoutees)
        assertEquals(0, r.lignesDejaLa)
        assertTrue(c.pieces.none { it.nom == "Pneus" })
        val huile = c.pieces.first { it.nom == "Huile moteur" }
        assertEquals(5000, huile.intervalleKm)
        assertEquals(12, huile.intervalleMois)
        assertEquals(20000, huile.dernierKm)
        assertEquals(LocalDate.of(2026, 9, 1), huile.dernierJour)
        assertEquals(4, c.historique.size)
        assertEquals(6600L + 4800L + 4800L + 19400L, c.depenseTotale())
        assertEquals(LocalDate.of(2026, 9, 1), c.historique[0].jour)
        assertEquals(LocalDate.of(2025, 7, 1), c.historique[3].jour)
    }

    @Test
    fun importerDeuxFoisNeDoublePasLesLignes() {
        val c = Carnet.parDefaut()
        c.fusionner(fichierImport())
        val total = c.depenseTotale()
        val pieces = c.pieces.size
        val r = c.fusionner(fichierImport())
        assertEquals(0, r.lignesAjoutees)
        assertEquals(4, r.lignesDejaLa)
        assertEquals(0, r.piecesAjoutees)
        assertEquals(total, c.depenseTotale())
        assertEquals(pieces, c.pieces.size)
        assertEquals(4, c.historique.size)
    }

    @Test
    fun importerGardeLeKilometrageLePlusHautEtLesPiecesDejaReglees() {
        val c = Carnet()
        c.kmActuel = 18000
        c.pieces.add(Piece("Pneus", 30000, 0, 5000, LocalDate.of(2025, 1, 1)))
        c.pieces.add(Piece("Huile moteur", 6000, 12, 21000, LocalDate.of(2026, 11, 1)))
        c.fusionner(fichierImport())
        assertEquals(20000, c.kmActuel)
        assertEquals(1, c.pieces.count { it.nom == "Pneus" })
        val huile = c.pieces.first { it.nom == "Huile moteur" }
        assertEquals(21000, huile.dernierKm)
        assertEquals(LocalDate.of(2026, 11, 1), huile.dernierJour)
        assertEquals(5000, huile.intervalleKm)
    }
}
