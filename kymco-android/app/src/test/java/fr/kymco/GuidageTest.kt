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
        assertEquals(Fleche.SERRER_DROITE, lu("Serrez à droite", "400 m").fleche)
        assertEquals(Fleche.LEGEREMENT_GAUCHE, lu("Tournez légèrement à gauche", "90 m").fleche)
        assertEquals(Fleche.FRANCHEMENT_DROITE, lu("Tournez franchement à droite", "90 m").fleche)
        assertEquals(Fleche.SERRER_DROITE, lu("Prenez la voie de droite", "250 m").fleche)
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
    fun rondPointAvecSonNumeroDeSortie() {
        val un = lu("Au rond-point, prenez la 1re sortie sur D 6007", "80 m")
        assertEquals(Fleche.ROND_POINT, un.fleche)
        assertEquals(1, un.sortie)
        assertEquals("Rond-point, 1re sortie, dans 80 m", un.resume())
        assertEquals(2, lu("Au rond-point, prenez la 2e sortie", "300 m").sortie)
        val trois = lu("Au rond-point, prenez la 3ème sortie", "1,2 km")
        assertEquals(3, trois.sortie)
        assertEquals(1200, trois.distanceM)
        assertEquals(3, lu("Au giratoire, prenez la troisième sortie", "90 m").sortie)
        assertEquals(Fleche.ROND_POINT, lu("Au rond-point, faites demi-tour", "60 m").fleche)
        assertEquals("Rond-point", Guidage.Etape(Fleche.ROND_POINT, null, "x").resume())
    }

    @Test
    fun toutDroitDemiTourSortieArrivee() {
        val td = lu("Continuez tout droit", "1,2 km")
        assertEquals(Fleche.TOUT_DROIT, td.fleche)
        assertEquals(1200, td.distanceM)
        assertEquals(Fleche.DEMI_TOUR, lu("Faites demi-tour", "100 m").fleche)
        assertEquals(Fleche.SORTIE_DROITE, lu("Prenez la sortie 42 vers Exempleville", "700 m").fleche)
        assertEquals(Fleche.SORTIE_GAUCHE, lu("Prenez la bretelle à gauche", "700 m").fleche)
        val dir = lu("Prendre la direction de Rue Exemple", null, "Arrivée à 16:47")
        assertEquals(Fleche.TOUT_DROIT, dir.fleche)
        assertNull(dir.distanceM)
        val pieds = lu("500 pi · Continuer sur Bd Exemple", null, "Arrivée à 12:53")
        assertEquals(Fleche.TOUT_DROIT, pieds.fleche)
        assertEquals(152, pieds.distanceM)
        val arr = lu("Vous êtes arrivé à destination", null)
        assertTrue(arr.arrivee)
        assertEquals(Fleche.ARRIVEE, arr.fleche)
        assertEquals("Arrivée", arr.resume())
    }

    @Test
    fun calculsEtAnglais() {
        assertEquals(Fleche.RECALCUL, lu("Calcul du nouvel itinéraire…", null, "Arrivée à ").fleche)
        assertEquals(Fleche.DROITE, lu("Turn right onto Example Street", "300 m", "Arrive 23:59").fleche)
        assertEquals(Fleche.SERRER_GAUCHE, lu("Use the left lane to merge onto Example Road", "300 m").fleche)
        val mi = lu("0.3 mi", "Turn left toward Example Hill")
        assertEquals(Fleche.GAUCHE, mi.fleche)
        assertEquals(Fleche.CALCUL, lu("Démarrage de la navigation…", null).fleche)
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
        val b = Guidage.charge(Guidage.Etape(Fleche.DROITE, 800, "x"))
        assertEquals(42, b.size)
        assertEquals("20030000", hex(b.copyOfRange(0, 4)))
        assertEquals("0000", hex(b.copyOfRange(4, 6)))
        assertEquals(23, b[6].toInt()) // right_far
        assertEquals(24, Guidage.charge(Guidage.Etape(Fleche.DROITE, 300, "x"))[6].toInt()) // right_near (500 m et moins)
        assertEquals(34, Guidage.charge(Guidage.Etape(Fleche.TOUT_DROIT, null, "x"))[6].toInt()) // straight_far
        assertEquals(103, Guidage.charge(Guidage.Etape(Fleche.CALCUL, null, "x"))[6].toInt()) // inconnu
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
    fun symbolesDeLaListeDOrigine() {
        // Numéros de AnnotationTurnSymbol (appli d'origine) : loin / près.
        assertEquals(21, Fleche.GAUCHE.symbole(800))
        assertEquals(22, Fleche.GAUCHE.symbole(500))
        assertEquals(40, Fleche.DEMI_TOUR.symbole(501))
        assertEquals(25, Fleche.ROND_POINT.symbole(20))
        assertEquals(2, Fleche.ARRIVEE.symbole(10))
        assertFalse(Fleche.RECALCUL.montrable)
        assertTrue(Fleche.values().filter { it.montrable }.all { it.loin in 0..62 && it.pres in 0..62 })
    }

    @Test
    fun quandRenvoyerAuScooter() {
        val a = Guidage.Etape(Fleche.DROITE, 700, "Tournez à droite")
        assertTrue(Guidage.aEnvoyer(null, a, 0))
        assertTrue(Guidage.aEnvoyer(a, a.copy(fleche = Fleche.GAUCHE), 100))
        assertFalse(Guidage.aEnvoyer(a, a.copy(distanceM = 680), 500))
        assertTrue(Guidage.aEnvoyer(a, a.copy(distanceM = 450), 500)) // passe de « loin » à « près »
        assertTrue(Guidage.aEnvoyer(a, a.copy(distanceM = 680), 1500))
        assertFalse(Guidage.aEnvoyer(a, a, 5000))
        assertTrue(Guidage.aEnvoyer(a, a, 10_000))
    }

    @Test
    fun imagesDesFleches() {
        assertEquals(16, Guidage.NOMS_IMAGES.size)
        assertEquals(Guidage.NOMS_IMAGES.size, Guidage.NOMS_IMAGES.toSet().size)
        assertEquals("droite", Guidage.nomImage(Guidage.Etape(Fleche.DROITE, 10, "x")))
        assertEquals("legerement_gauche", Guidage.nomImage(Guidage.Etape(Fleche.SERRER_GAUCHE, 10, "x")))
        assertEquals("rond_point_2", Guidage.nomImage(Guidage.Etape(Fleche.ROND_POINT, 10, "x", 2)))
        assertEquals("rond_point_4", Guidage.nomImage(Guidage.Etape(Fleche.ROND_POINT, 10, "x", 6)))
        assertEquals("rond_point", Guidage.nomImage(Guidage.Etape(Fleche.ROND_POINT, 10, "x")))
        assertNull(Guidage.nomImage(Guidage.Etape(Fleche.RECALCUL, null, "x")))
        // Chaque flèche montrable a une image, et chaque image a un numéro de 1 à 72.
        for (f in Fleche.values().filter { it.montrable }) {
            val n = Guidage.nomImage(Guidage.Etape(f, 100, "x")) ?: throw AssertionError("pas d'image pour $f")
            assertTrue(n, Guidage.idImage(n) in 1..Guidage.PLACES_IMAGES)
        }
        assertEquals(2, Guidage.idImage("droite"))
        assertEquals(0, Guidage.idImage("inconnue"))
        // La consigne cite le numéro de l'image du virage (octets 7-8).
        val b = Guidage.charge(Guidage.Etape(Fleche.DROITE, 800, "x"), idImage = 2)
        assertEquals("0200", hex(b.copyOfRange(7, 9)))
        for (i in 9 until 41) assertEquals("octet $i", 0, b[i].toInt())
    }

    @Test
    fun messagesDEnvoiDUneImage() {
        val octets = "abc".toByteArray()
        val c = Guidage.controleImage(0x4001, Guidage.IMAGE_ENVOYER, 7, 2, octets)
        assertEquals(32, c.size)
        // tâche, opération 1, transfert 7, image 2 puis 14 zéros, CRC32 de « abc » complété d'un zéro (a75d6850),
        // taille réelle 3, pas de nom.
        assertEquals("0140" + "0100" + "0700" + "0200" + "00".repeat(14) + "50685da7" + "03000000" + "0000", hex(c))
        assertEquals(2, Guidage.controleImage(0x4001, Guidage.IMAGE_TERMINER, 7, 2, octets)[2].toInt())
        val d = Guidage.donneesImage(0x4001, 7, octets, 1, 3)
        assertEquals("0140" + "0700" + "0100" + "6263", hex(d))
    }

    @Test
    fun nomDeLaProchaineRue() {
        assertEquals("Rue de l'Exemple", Guidage.rueSuivante("Tournez à gauche sur Rue de l'Exemple"))
        assertEquals("Exempleville", Guidage.rueSuivante("Prenez la sortie 42 vers Exempleville"))
        assertEquals("Bd Exemple", Guidage.rueSuivante("Continuer sur Bd Exemple"))
        assertEquals("Rue Exemple", Guidage.rueSuivante("Prendre la direction de Rue Exemple"))
        assertEquals("D 6007", Guidage.rueSuivante("Au rond-point, prenez la 1re sortie sur D 6007"))
        assertEquals("Example Street", Guidage.rueSuivante("Turn right onto Example Street"))
        assertEquals("Example Hill", Guidage.rueSuivante("Turn left toward Example Hill"))
        assertEquals("Avenue Exemple", Guidage.rueSuivante("Tournez à droite · Avenue Exemple"))
        assertNull(Guidage.rueSuivante("Vous êtes arrivé"))
        assertNull(Guidage.rueSuivante("Tournez à droite"))
        // La consigne lue dans la notification garde le nom ; le sous-texte va dans « reste ».
        val e = lu("200 m", "Tournez à gauche sur Rue de l'Exemple", "8 min · 2,1 km · Arrivée à 17:16")
        assertEquals("Rue de l'Exemple", Guidage.rueSuivante(e.consigne))
        assertEquals("8 min · 2,1 km · Arrivée à 17:16", e.reste)
    }

    @Test
    fun resteDuTrajet() {
        assertEquals(Guidage.Trajet("17:16", "8 min", "2,1 km"), Guidage.trajet("8 min · 2,1 km · Arrivée à 17:16"))
        assertEquals(Guidage.Trajet("09:05", "1 h 05 min", "82 km"), Guidage.trajet("1 h 05 min (82 km) · arrivée 9:05"))
        assertEquals(Guidage.Trajet("16:47", null, null), Guidage.trajet("Arrivée à 16:47"))
        assertEquals(Guidage.Trajet(null, "3 min", "800 m"), Guidage.trajet("3 min · 800 m"))
        assertEquals(Guidage.Trajet(null, null, null), Guidage.trajet(null))
        val l = Guidage.lignesResume(Guidage.trajet("8 min · 2,1 km · Arrivée à 17:16"), "13° dégagé", 19)
        assertEquals(listOf("Arrivée", "Temps restant", "Distance", "Météo", "Batterie du tél."), l.map { it.first })
        assertEquals(listOf("17:16", "8 min", "2,1 km", "13° dégagé", "19 %"), l.map { it.second })
        assertEquals("–", Guidage.lignesResume(Guidage.trajet(null), null, null)[0].second)
    }

    private fun bloc(type: String, data: ByteArray): ByteArray {
        val t = type.toByteArray(Charsets.US_ASCII)
        val crc = java.util.zip.CRC32().also { it.update(t); it.update(data) }.value
        val n = data.size
        return byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()) + t + data +
            byteArrayOf((crc ushr 24).toByte(), (crc ushr 16).toByte(), (crc ushr 8).toByte(), crc.toByte())
    }

    @Test
    fun pngSansBlocIdatVide() {
        val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val ihdr = bloc("IHDR", ByteArray(13))
        val idat = bloc("IDAT", byteArrayOf(1, 2, 3))
        val vide = bloc("IDAT", ByteArray(0))
        val iend = bloc("IEND", ByteArray(0))
        val avec = sig + ihdr + idat + vide + iend
        val propre = sig + ihdr + idat + iend
        assertEquals(hex(propre), hex(Guidage.pngSansIdatVide(avec)))
        assertEquals(hex(propre), hex(Guidage.pngSansIdatVide(propre)))
        // Pas un PNG, ou PNG abîmé : rendu tel quel.
        val pasPng = "bonjour".toByteArray()
        assertEquals(hex(pasPng), hex(Guidage.pngSansIdatVide(pasPng)))
        val coupe = avec.copyOfRange(0, avec.size - 3)
        assertEquals(hex(coupe), hex(Guidage.pngSansIdatVide(coupe)))
    }

    @Test
    fun laConsigneCiteLesImagesDeRueEtDeResume() {
        val b = Guidage.charge(Guidage.Etape(Fleche.DROITE, 800, "x"), idImage = 2, idRueSuivante = 41, idResume = 60)
        assertEquals("0200", hex(b.copyOfRange(7, 9)))
        assertEquals("0000", hex(b.copyOfRange(9, 11)))
        assertEquals("2900", hex(b.copyOfRange(11, 13)))
        assertEquals("3c00", hex(b.copyOfRange(13, 15)))
        for (i in 15 until 41) assertEquals("octet $i", 0, b[i].toInt())
        // Les plages ne se chevauchent pas et restent dans les 72 places.
        val arrows = (1..Guidage.NOMS_IMAGES.size) + (1..Guidage.NOMS_IMAGES.size).map { it + Guidage.DECALAGE_JPEG }
        assertTrue(arrows.none { it in Guidage.PLAGE_RUES || it in Guidage.PLAGE_RESUMES })
        assertTrue(Guidage.PLAGE_RUES.none { it in Guidage.PLAGE_RESUMES })
        assertTrue(Guidage.PLAGE_RESUMES.last <= Guidage.PLACES_IMAGES)
        // V45 : les dessins de Google Maps ont leurs propres numéros, libres partout ailleurs.
        val dessins = Guidage.IDS_DESSINS
        assertEquals(dessins.size, dessins.toSet().size)
        assertTrue(dessins.all { it in 1 until Guidage.PLACES_IMAGES })
        assertTrue(dessins.none { it in arrows || it in Guidage.PLAGE_RUES || it in Guidage.PLAGE_RESUMES })
        assertTrue(dessins.size >= 16)
        // Les essais ont un nom de rue et un reste de trajet.
        assertTrue(Guidage.etapesEssai().filter { it.fleche != Fleche.ARRIVEE }.all { Guidage.rueSuivante(it.consigne) != null })
        assertTrue(Guidage.etapesEssai().all { Guidage.trajet(it.reste).arrivee != null })
    }

    @Test
    fun laConsigneEstUneNotification() {
        // Comme l'appli d'origine : UPDATE_NAVIGATION en NOTIFY (0x10), pas en écriture (0x02).
        assertEquals(0x10, Guidage.ATTRIBUT_NAVIGATION)
        assertTrue(Guidage.NOMS_IMAGES.size + Guidage.DECALAGE_JPEG <= Guidage.PLACES_IMAGES)
        assertTrue(Guidage.DECALAGE_JPEG >= Guidage.NOMS_IMAGES.size)
    }

    @Test
    fun sommeDeControleCommeLAppliDOrigine() {
        // Fichier complété par des zéros jusqu'à un multiple de 4 octets avant le CRC32.
        assertEquals(0xa75d6850L, Guidage.crcScooter("abc".toByteArray()))
        assertEquals(0xed82cd11L, Guidage.crcScooter("abcd".toByteArray()))
        assertEquals(Guidage.crcScooter("abc".toByteArray()), Guidage.crcScooter(byteArrayOf(97, 98, 99, 0)))
    }

    @Test
    fun lesEssaisMontrentToutesLesFleches() {
        val vues = Guidage.etapesEssai().map { it.fleche }.toSet()
        assertTrue(vues.containsAll(listOf(Fleche.TOUT_DROIT, Fleche.DROITE, Fleche.GAUCHE, Fleche.DEMI_TOUR, Fleche.ROND_POINT)))
        assertTrue(Guidage.etapesEssai().all { it.fleche.montrable })
    }

    @Test
    fun unNouveauDessinDeGoogleMapsPartToutDeSuite() {
        val avant = Guidage.Etape(Guidage.Fleche.TOUT_DROIT, 200, "Rue X", dessin = "a")
        org.junit.Assert.assertTrue(Guidage.aEnvoyer(avant, avant.copy(dessin = "b"), 0L))
        org.junit.Assert.assertFalse(Guidage.aEnvoyer(avant, avant, 0L))
    }
}
