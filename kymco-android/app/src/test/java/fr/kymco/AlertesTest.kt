package fr.kymco

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertesTest {

    private fun octets(hex: String): ByteArray = ByteArray(hex.length / 2) { hex.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

    // Deux réponses d'état lues sur un vrai CV3 (journal de l'appli) : contact mis moteur arrêté, puis moteur en marche.
    // Le tableau de bord affichait : 2,0 / 2,0 / 2,3 kgf/cm², 11,8 V, 10 °C — puis 2,0 / 1,9 / 2,3, 13,8 V, 54 °C.
    private val moteurArrete = octets("0000000000C300C000DD00FFFF44004400750AD8D8D8D8FFFF0000")
    private val moteurTourne = octets("0000000000C000BE00DD00FFFF4D004D008A30D8D8D8D8FFFF0000")

    /** Une réponse inventée : batterie en dixièmes de volt, température, et les 3 mots bruts des pneus. */
    private fun donnees(batterie: Int, moteur: Int, avG: Int, avD: Int, ar: Int): ByteArray {
        val d = ByteArray(27)
        fun mot(i: Int, v: Int) {
            d[i] = (v and 0xFF).toByte()
            d[i + 1] = ((v shr 8) and 0xFF).toByte()
        }
        mot(5, avG)
        mot(7, avD)
        mot(9, ar)
        d[17] = batterie.toByte()
        d[18] = moteur.toByte()
        return d
    }

    private fun cles(a: List<Alerte>): Set<String> = a.map { it.cle }.toSet()

    @Test
    fun lectureMoteurArrete() {
        val e = EtatScooter.depuis(moteurArrete)!!
        assertEquals(11.7, e.batterieV!!, 0.001)
        assertEquals(10, e.moteurC)
        assertEquals(68, e.tripA)   // 6,8 km sur l'écran du scooter
        assertEquals(68, e.tripB)
        assertEquals(listOf("2,0", "2,0", "2,3"), e.pneus.map { Fmt.un(it.kgf) })
        assertTrue(e.pneus.all { it.mesure })
        assertEquals("Arrière", e.pneus[2].nom)
    }

    @Test
    fun lectureMoteurEnMarche() {
        val e = EtatScooter.depuis(moteurTourne)!!
        assertEquals(13.8, e.batterieV!!, 0.001)
        assertEquals(48, e.moteurC)
        assertEquals(77, e.tripA)
        assertEquals(listOf("2,0", "1,9", "2,3"), e.pneus.map { Fmt.un(it.kgf) })
    }

    @Test
    fun donneesTropCourtesOuAbsentes() {
        assertNull(EtatScooter.depuis(ByteArray(10)))
        val e = EtatScooter.depuis(donnees(255, 255, 0xFFFF, 0, 265))!!
        assertNull(e.batterieV)
        assertNull(e.moteurC)
        assertFalse(e.pneus[0].mesure)
        assertFalse(e.pneus[1].mesure)
        assertTrue(e.pneus[2].mesure)
        assertTrue(Alertes.evaluer(e).isEmpty())
    }

    @Test
    fun alertesMoteurArreteBatterieEtPneuArriere() {
        val a = Alertes.evaluer(EtatScooter.depuis(moteurArrete)!!)
        assertEquals(setOf("batterie", "pneu2"), cles(a))
        assertTrue(a.all { it.gravite == Gravite.ATTENTION })
        val pneu = a.first { it.cle == "pneu2" }
        assertTrue(pneu.detail.contains("2,7"))
        assertTrue(pneu.tableau.length < Messages.MAX_TEXTE)
    }

    @Test
    fun alertesMoteurEnMarcheSeulementLePneuArriere() {
        assertEquals(setOf("pneu2"), cles(Alertes.evaluer(EtatScooter.depuis(moteurTourne)!!)))
    }

    @Test
    fun seuilsDeLaBatterie() {
        val bonne = Alertes.evaluer(EtatScooter.depuis(donnees(138, 80, 200, 200, 265))!!)
        assertTrue(bonne.isEmpty())
        assertEquals(setOf("batterie"), cles(Alertes.evaluer(EtatScooter.depuis(donnees(118, 80, 200, 200, 265))!!)))
        assertTrue(Alertes.evaluer(EtatScooter.depuis(donnees(119, 80, 200, 200, 265))!!).isEmpty())
        assertEquals(setOf("batterie"), cles(Alertes.evaluer(EtatScooter.depuis(donnees(150, 80, 200, 200, 265))!!)))
    }

    @Test
    fun pneuTropBasTropHautOuQuiFuit() {
        // avant gauche à 1,53 kgf/cm² : sous la limite du scooter
        val bas = Alertes.evaluer(EtatScooter.depuis(donnees(138, 80, 150, 200, 265))!!)
        assertEquals(setOf("pneu0"), cles(bas))
        assertEquals(Gravite.URGENT, bas[0].gravite)
        // avant droit à 3,4 : trop haut
        val haut = Alertes.evaluer(EtatScooter.depuis(donnees(138, 80, 200, 333, 265))!!)
        assertEquals(setOf("pneu1"), cles(haut))
        assertEquals(Gravite.ATTENTION, haut[0].gravite)
        // arrière : 1,63 est sous la limite de 1,65
        val arBas = Alertes.evaluer(EtatScooter.depuis(donnees(138, 80, 200, 200, 160))!!)
        assertEquals(Gravite.URGENT, arBas[0].gravite)
        // le scooter dit « se dégonfle vite » : urgent même si la pression est encore bonne
        val fuite = Alertes.evaluer(EtatScooter.depuis(donnees(138, 80, 200 or (4 shl 10), 200, 265))!!)
        assertEquals(Gravite.URGENT, fuite[0].gravite)
        val lente = Alertes.evaluer(EtatScooter.depuis(donnees(138, 80, 200, 200 or (5 shl 10), 265))!!)
        assertEquals(Gravite.ATTENTION, lente[0].gravite)
        // pile faible du capteur : simple info
        val pile = Alertes.evaluer(EtatScooter.depuis(donnees(138, 80, 200, 200, 265 or (3 shl 10)))!!)
        assertEquals(Gravite.INFO, pile[0].gravite)
    }

    @Test
    fun capteurSansMesureNeFaitPasPeur() {
        val e = EtatScooter.depuis(donnees(138, 80, 0xFFFF, 200 or (6 shl 10), 265))!!
        assertTrue(Alertes.evaluer(e).isEmpty())
    }

    // ------------------------------------------------------------ Entretien

    @Test
    fun entretienBientotEtEnRetard() {
        val auj = LocalDate.of(2026, 12, 21)
        val c = Carnet()
        c.kmActuel = 24800
        c.pieces.add(Piece("Huile moteur", intervalleKm = 5000, dernierKm = 20000))
        c.pieces.add(Piece("Courroie", intervalleKm = 6000, dernierKm = 10000))
        c.pieces.add(Piece("Pneus avant"))
        c.pieces.add(Piece("Filtre", intervalleKm = 5000, dernierKm = 24000))
        val a = Alertes.entretien(c, auj)
        assertEquals(setOf("entretien:Huile moteur", "entretien:Courroie"), cles(a))
        assertEquals(Gravite.INFO, a.first { it.cle == "entretien:Huile moteur" }.gravite)
        val retard = a.first { it.cle == "entretien:Courroie" }
        assertEquals(Gravite.ATTENTION, retard.gravite)
        assertTrue(retard.detail.contains("en retard de"))
        assertEquals(24L * 3_600_000L, retard.rappelMs)
    }

    @Test
    fun lesRappelsDEntretienVontAussiSurLeScooter() {
        val auj = LocalDate.of(2026, 12, 21)
        val c = Carnet()
        c.kmActuel = 24800
        c.pieces.add(Piece("Huile moteur", intervalleKm = 5000, dernierKm = 20000))
        c.pieces.add(Piece("Courroie", intervalleKm = 6000, dernierKm = 10000))
        val a = Alertes.entretien(c, auj)
        val huile = a.first { it.cle == "entretien:Huile moteur" }
        val courroie = a.first { it.cle == "entretien:Courroie" }
        assertTrue(huile.surScooter)
        assertTrue(courroie.surScooter)
        assertTrue(huile.tableau, huile.tableau.startsWith("\uD83D\uDD27 Huile moteur : dans "))
        assertTrue(huile.tableau, huile.tableau.contains("200 km"))
        assertTrue(courroie.tableau, courroie.tableau.startsWith("\uD83D\uDD27 Courroie : en retard de "))
        for (x in a) {
            assertFalse(x.tableau, x.tableau.contains('\u00A0'))
            assertTrue(x.tableau.length < Messages.MAX_TEXTE)
            assertEquals("fr.kymco.entretien" to "Entretien", Alertes.appliPourTableau(x))
        }
    }

    @Test
    fun lesSimplesInfosRestentSurLeTelephone() {
        assertFalse(Alerte("pneu:avant", Gravite.INFO, "t", "d", "c").surScooter)
        assertTrue(Alerte("batterie", Gravite.ATTENTION, "t", "d", "c").surScooter)
        assertEquals("fr.kymco.alerte" to "Alerte scooter", Alertes.appliPourTableau(Alerte("batterie", Gravite.URGENT, "t", "d", "c")))
    }

    @Test
    fun phraseEtatEnFrancais() {
        assertEquals("dans 1\u00A0200 km · dans 25 jours", Alertes.phraseEtat(EtatPiece(Niveau.OK, 1200, 25L, 0.2f)))
        assertEquals("en retard de 200 km", Alertes.phraseEtat(EtatPiece(Niveau.RETARD, -200, null, 1f)))
        assertEquals("dans 1 jour", Alertes.phraseEtat(EtatPiece(Niveau.BIENTOT, null, 1L, 0.9f)))
    }

    // ------------------------------------------------------------ Anti-répétition

    private val heure = 3_600_000L

    private fun al(cle: String, g: Gravite = Gravite.ATTENTION) = Alerte(cle, g, "titre", "détail", "court")

    @Test
    fun uneAlerteEstDiteUneFoisApresDeuxLectures() {
        val s = SuiviAlertes()
        assertTrue(s.mettreAJour(listOf(al("a")), 0).isEmpty())
        assertEquals(1, s.mettreAJour(listOf(al("a")), 10_000).size)
        assertTrue(s.mettreAJour(listOf(al("a")), 20_000).isEmpty())
        assertTrue(s.mettreAJour(listOf(al("a")), 30_000).isEmpty())
    }

    @Test
    fun unCreuxIsoleNeCompteJamais() {
        val s = SuiviAlertes()
        assertTrue(s.mettreAJour(listOf(al("a")), 0).isEmpty())
        assertTrue(s.mettreAJour(emptyList(), 10_000).isEmpty())
        assertTrue(s.mettreAJour(listOf(al("a")), 20_000).isEmpty())
    }

    @Test
    fun rappelSeulementQuandElleDure() {
        val s = SuiviAlertes()
        s.mettreAJour(listOf(al("a")), 0)
        assertEquals(1, s.mettreAJour(listOf(al("a")), 10_000).size)
        assertTrue(s.mettreAJour(listOf(al("a")), 10_000 + 6 * heure - 1).isEmpty())
        assertEquals(1, s.mettreAJour(listOf(al("a")), 10_000 + 6 * heure).size)
    }

    @Test
    fun uneAlerteQuiSAggraveEstRedite() {
        val s = SuiviAlertes()
        s.mettreAJour(listOf(al("p")), 0)
        assertEquals(1, s.mettreAJour(listOf(al("p")), 10_000).size)
        val grave = s.mettreAJour(listOf(al("p", Gravite.URGENT)), 20_000)
        assertEquals(1, grave.size)
        assertEquals(Gravite.URGENT, grave[0].gravite)
        // et si elle redevient simple « attention », on ne la redit pas
        assertTrue(s.mettreAJour(listOf(al("p")), 30_000).isEmpty())
    }

    @Test
    fun uneAlerteDisparueEstOublieeEtPeutRevenir() {
        val s = SuiviAlertes()
        s.mettreAJour(listOf(al("a")), 0)
        assertEquals(1, s.mettreAJour(listOf(al("a")), 10_000).size)
        s.mettreAJour(emptyList(), 20_000)
        s.mettreAJour(emptyList(), 30_000)
        assertTrue(s.mettreAJour(listOf(al("a")), 40_000).isEmpty())
        assertEquals(1, s.mettreAJour(listOf(al("a")), 50_000).size)
    }

    @Test
    fun lesSujetsSontIndependants() {
        val s = SuiviAlertes()
        s.mettreAJour(listOf(al("a"), al("b")), 0)
        val dites = s.mettreAJour(listOf(al("a"), al("b")), 10_000)
        assertEquals(setOf("a", "b"), cles(dites))
        assertTrue(s.mettreAJour(listOf(al("a")), 20_000).isEmpty())
    }
}
