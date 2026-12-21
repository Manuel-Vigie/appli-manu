package fr.kymco

import fr.kymco.Guidage.Fleche
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidageTest {

    private fun lu(titre: String?, texte: String?, sous: String? = null): Guidage.Etape =
        Guidage.lire(titre, texte, sous) ?: throw AssertionError("rien lu pour « $titre » / « $texte »")

    // Formes vues dans Google Maps (2026) : distance en titre et consigne en texte, ou l'inverse, ou « 150 m · consigne ».

    @Test
    fun tourneADroiteOuAGauche() {
        val d = lu("Tournez à droite", "200 m")
        assertEquals(Fleche.DROITE, d.fleche)
        assertEquals(200, d.distanceM)
        val g = lu("200 m", "Tournez à gauche sur Rue de l'Exemple")
        assertEquals(Fleche.GAUCHE, g.fleche)
        assertEquals(200, g.distanceM)
        assertEquals("Tournez à gauche sur Rue de l'Exemple", g.consigne)
        val compact = lu("150 m · Tournez à gauche sur Rue de l'Exemple", null, "Arrivée à 12:53")
        assertEquals(Fleche.GAUCHE, compact.fleche)
        assertEquals(150, compact.distanceM)
        assertEquals(Fleche.DROITE, lu("Tournez a droite", "50 m").fleche)
        assertEquals(Fleche.DROITE, lu("Serrez à droite", "400 m").fleche)
    }

    @Test
    fun unNomDeRueNeTrompePas() {
        // « Arrivée » dans le nom de la rue : c'est bien un virage à gauche, pas l'arrivée.
        val e = lu("Tournez à gauche sur Rue de l'Arrivée", "200 m")
        assertEquals(Fleche.GAUCHE, e.fleche)
        assertFalse(e.arrivee)
        assertNull(Guidage.lire("Rue de la Paix", null, null))
        assertNull(Guidage.lire(null, null, null))
    }

    @Test
    fun rondPointSelonLaSortie() {
        assertEquals(Fleche.DROITE, lu("Au rond-point, prenez la 1re sortie sur D 6007", "80 m").fleche)
        assertEquals(Fleche.TOUT_DROIT, lu("Au rond-point, prenez la 2e sortie", "300 m").fleche)
        val trois = lu("Au rond-point, prenez la 3ème sortie", "1,2 km")
        assertEquals(Fleche.GAUCHE, trois.fleche)
        assertEquals(1200, trois.distanceM)
        assertEquals(Fleche.DEMI_TOUR, lu("Au rond-point, prenez la 4e sortie", "90 m").fleche)
        assertEquals(Fleche.GAUCHE, lu("Au giratoire, prenez la troisième sortie", "90 m").fleche)
        assertEquals(Fleche.DEMI_TOUR, lu("Au rond-point, faites demi-tour", "60 m").fleche)
    }

    @Test
    fun toutDroitDemiTourSortieArrivee() {
        val td = lu("Continuez tout droit", "1,2 km")
        assertEquals(Fleche.TOUT_DROIT, td.fleche)
        assertEquals(1200, td.distanceM)
        assertEquals(Fleche.DEMI_TOUR, lu("Faites demi-tour", "100 m").fleche)
        assertEquals(Fleche.DROITE, lu("Prenez la sortie 42 vers Exempleville", "700 m").fleche)
        val dir = lu("Prendre la direction de Rue Exemple", null, "Arrivée à 16:47")
        assertEquals(Fleche.TOUT_DROIT, dir.fleche)
        assertNull(dir.distanceM)
        val pieds = lu("500 pi · Continuer sur Bd Exemple", null, "Arrivée à 12:53")
        assertEquals(Fleche.TOUT_DROIT, pieds.fleche)
        assertEquals(152, pieds.distanceM)
        val arr = lu("Vous êtes arrivé à destination", null)
        assertTrue(arr.arrivee)
        assertEquals("Arrivée", arr.resume())
    }

    @Test
    fun calculsEtAnglais() {
        assertEquals(Fleche.RECALCUL, lu("Calcul du nouvel itinéraire…", null, "Arrivée à ").fleche)
        assertEquals(Fleche.DROITE, lu("Turn right onto Example Street", "300 m", "Arrive 23:59").fleche)
        val mi = lu("0.3 mi", "Turn left toward Example Hill")
        assertEquals(Fleche.GAUCHE, mi.fleche)
        assertEquals(483, mi.distanceM)
        assertEquals("Turn left toward Example Hill", mi.consigne)
        assertEquals(Fleche.DEMI_TOUR, lu("Make a U-turn", "100 m").fleche)
    }

    @Test
    fun resumeEnFrancais() {
        assertEquals("À droite dans 200 m", Guidage.Etape(Fleche.DROITE, 200, "x").resume())
        assertEquals("Tout droit dans 1,5 km", Guidage.Etape(Fleche.TOUT_DROIT, 1500, "x").resume())
        assertEquals("Demi-tour dans 2 km", Guidage.Etape(Fleche.DEMI_TOUR, 2000, "x").resume())
        assertEquals("Calcul du trajet", Guidage.Etape(Fleche.CALCUL, null, "x").resume())
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    @Test
    fun messageDuScooter() {
        val b = Guidage.charge(Guidage.Etape(Fleche.DROITE, 300, "x"))
        assertEquals(42, b.size)
        assertEquals("2c010000", hex(b.copyOfRange(0, 4)))
        assertEquals("0000", hex(b.copyOfRange(4, 6)))
        assertEquals(4, b[6].toInt())
        for (i in 7 until 41) assertEquals("octet $i", 0, b[i].toInt())
        assertEquals(0xFF, b[41].toInt() and 0xFF)
        // Distance inconnue = 0 ; jamais négative.
        assertEquals("00000000", hex(Guidage.charge(Guidage.Etape(Fleche.CALCUL, null, "x")).copyOfRange(0, 4)))
        assertEquals("00000000", hex(Guidage.charge(Guidage.Etape(Fleche.GAUCHE, -5, "x")).copyOfRange(0, 4)))
        assertEquals(1, Guidage.charge(Guidage.Etape(Fleche.GAUCHE, 5, "x"), nuit = true)[32].toInt())
    }

    @Test
    fun negociationDeLaPageNavigation() {
        val b = Guidage.negociation(7, Guidage.Ouverture.DEBUT)
        assertEquals(27, b.size)
        assertEquals("0700" + "0100" + "0001" + "00000000" + "01" + "00".repeat(16), hex(b))
        assertEquals(3, Guidage.negociation(7, Guidage.Ouverture.FIN)[10].toInt())
        // Jamais « supprimer » (4) ni « remise à zéro » (5).
        assertTrue(Guidage.Ouverture.values().none { it.code == 4 || it.code == 5 })
    }

    @Test
    fun quandRenvoyerAuScooter() {
        val a = Guidage.Etape(Fleche.DROITE, 300, "Tournez à droite")
        assertTrue(Guidage.aEnvoyer(null, a, 0))
        assertTrue(Guidage.aEnvoyer(a, a.copy(fleche = Fleche.GAUCHE), 100))
        assertFalse(Guidage.aEnvoyer(a, a.copy(distanceM = 280), 500))
        assertTrue(Guidage.aEnvoyer(a, a.copy(distanceM = 280), 1500))
        assertFalse(Guidage.aEnvoyer(a, a, 5000))
        assertTrue(Guidage.aEnvoyer(a, a, 10_000))
    }

    @Test
    fun lesEssaisMontrentToutesLesFleches() {
        val vues = Guidage.etapesEssai().map { it.fleche }.toSet()
        assertTrue(vues.containsAll(listOf(Fleche.TOUT_DROIT, Fleche.DROITE, Fleche.GAUCHE, Fleche.DEMI_TOUR)))
    }
}
