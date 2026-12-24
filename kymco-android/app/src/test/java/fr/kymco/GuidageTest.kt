package fr.kymco

import fr.kymco.Guidage.Fleche
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
        // V50 : la « suite » toutes les 10 s : même message que l'ouverture, seul l'attribut change (2).
        val suite = Guidage.negociation(7, Guidage.Ouverture.SUITE)
        assertEquals(2, suite[10].toInt())
        for (i in suite.indices) if (i != 10) assertEquals(b[i], suite[i])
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
        val r = Guidage.resume(Guidage.trajet("8 min · 2,1 km · Arrivée à 17:16"), "13°", Meteo.CIEL_CLAIR, 19, 40, false)
        assertEquals(Guidage.Resume("17:16", "8 min", "2,1 km", "13°", Meteo.CIEL_CLAIR, 19, 40, false), r)
        val vide = Guidage.resume(Guidage.trajet(null), null, null, 140, null, true)
        assertNull(vide.arrivee)
        assertNull(vide.batterie)
        assertTrue(vide.nuit)
        // Même contenu, même image : rien à renvoyer.
        assertEquals(r, Guidage.resume(Guidage.trajet("8 min · 2,1 km · Arrivée à 17:16"), "13°", Meteo.CIEL_CLAIR, 19, 40, false))
        assertNotEquals(r, r.copy(nuit = true))
    }

    @Test
    fun avancementDuTrajet() {
        assertNull(Guidage.avancement(null, 5000))
        assertNull(Guidage.avancement(2000, null))
        assertNull(Guidage.avancement(2000, 0))
        assertEquals(0, Guidage.avancement(6400, 6400))
        assertEquals(60, Guidage.avancement(2500, 6400)) // 61 % fait : arrondi à 5 près
        assertEquals(100, Guidage.avancement(0, 6400))
        assertEquals(0, Guidage.avancement(7000, 6400)) // plus loin qu'au départ (nouveau calcul) : rien de fait
        // Les distances de Google Maps se lisent comme celles des consignes.
        assertEquals(6400, Guidage.distance("6,4 km"))
        assertEquals(800, Guidage.distance("800 m"))
    }

    @Test
    fun morceauxDesValeurs() {
        assertEquals(listOf("12" to true, " min" to false), Guidage.morceauxValeur("12 min"))
        assertEquals(listOf("1" to true, " h " to false, "05" to true, " min" to false), Guidage.morceauxValeur("1 h 05 min"))
        assertEquals(listOf("6,4" to true, " km" to false), Guidage.morceauxValeur("6,4 km"))
        assertEquals(listOf("14°" to true), Guidage.morceauxValeur("14°"))
        assertEquals(listOf("64" to true, " %" to false), Guidage.morceauxValeur("64 %"))
        assertEquals(listOf("–" to false), Guidage.morceauxValeur("–"))
        assertEquals(listOf("-3°" to true), Guidage.morceauxValeur("-3°"))
        assertEquals(listOf("2,1" to true, " km" to false), Guidage.morceauxValeur("2,1 km"))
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
        // V46 : le nom de la rue actuelle a aussi ses numéros.
        val actuelles = Guidage.PLAGE_RUES_ACTUELLES
        assertTrue(actuelles.none { it in arrows || it in dessins || it in Guidage.PLAGE_RUES || it in Guidage.PLAGE_RESUMES })
        assertTrue(actuelles.last < Guidage.PLACES_IMAGES)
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

    // ------------------------------------------------------------------ V46

    @Test
    fun effacerUneImage() {
        val m = Guidage.controleEffacer(0x4001, 7, 41)
        assertEquals(32, m.size)
        assertEquals("01400300070029", hex(m.copyOfRange(0, 7)))
        for (i in 7 until 32) assertEquals("octet $i", 0, m[i].toInt())
    }

    @Test
    fun rueActuelleEtNuitDansLaConsigne() {
        val e = Guidage.Etape(Fleche.DROITE, 300, "Rue X")
        val jour = Guidage.charge(e, idImage = 2, idRueSuivante = 41, idResume = 60, idRueActuelle = 49)
        assertEquals("3100", hex(jour.copyOfRange(9, 11)))
        assertEquals("2900", hex(jour.copyOfRange(11, 13)))
        assertEquals(0, jour[32].toInt())
        val nuit = Guidage.charge(e, nuit = true, idImage = 2)
        assertEquals(1, nuit[32].toInt())
        assertEquals("0000", hex(nuit.copyOfRange(9, 11)))
    }

    @Test
    fun manoeuvresDeGoogleMaps() {
        assertEquals(Fleche.GAUCHE, Guidage.flecheManoeuvre("maneuver_turn_normal_left"))
        assertEquals(Fleche.DROITE, Guidage.flecheManoeuvre("maneuver_turn_normal_right"))
        assertEquals(Fleche.LEGEREMENT_DROITE, Guidage.flecheManoeuvre("maneuver_turn_slight_right"))
        assertEquals(Fleche.FRANCHEMENT_GAUCHE, Guidage.flecheManoeuvre("maneuver_turn_sharp_left"))
        assertEquals(Fleche.SERRER_DROITE, Guidage.flecheManoeuvre("maneuver_keep_right"))
        assertEquals(Fleche.SERRER_GAUCHE, Guidage.flecheManoeuvre("maneuver_fork_left"))
        assertEquals(Fleche.SERRER_DROITE, Guidage.flecheManoeuvre("maneuver_on_ramp_keep_right"))
        assertEquals(Fleche.GAUCHE, Guidage.flecheManoeuvre("maneuver_on_ramp_normal_left"))
        assertEquals(Fleche.SORTIE_DROITE, Guidage.flecheManoeuvre("maneuver_off_ramp_slight_right"))
        assertEquals(Fleche.SORTIE_GAUCHE, Guidage.flecheManoeuvre("maneuver_off_ramp_normal_left"))
        assertEquals(Fleche.DEMI_TOUR, Guidage.flecheManoeuvre("maneuver_u_turn_left"))
        assertEquals(Fleche.DEMI_TOUR, Guidage.flecheManoeuvre("maneuver_on_ramp_u_turn_right"))
        assertEquals(Fleche.ROND_POINT, Guidage.flecheManoeuvre("maneuver_roundabout_enter_and_exit_ccw_normal_right"))
        assertEquals(Fleche.TOUT_DROIT, Guidage.flecheManoeuvre("maneuver_straight"))
        assertEquals(Fleche.TOUT_DROIT, Guidage.flecheManoeuvre("maneuver_name_change"))
        assertEquals(Fleche.ARRIVEE, Guidage.flecheManoeuvre("maneuver_destination_left"))
        assertNull(Guidage.flecheManoeuvre("maneuver_inconnu"))
        // Tous les noms cherchés ont une flèche, sans doublon.
        assertTrue(Guidage.NOMS_MANOEUVRES.all { Guidage.flecheManoeuvre(it) != null })
        assertEquals(Guidage.NOMS_MANOEUVRES.size, Guidage.NOMS_MANOEUVRES.toSet().size)
        // En mots.
        assertEquals("rond-point, sortie à droite", Guidage.motManoeuvre("maneuver_roundabout_enter_and_exit_ccw_normal_right", Fleche.ROND_POINT))
        assertEquals("rond-point, sortie légèrement à gauche", Guidage.motManoeuvre("maneuver_roundabout_enter_and_exit_ccw_slight_left", Fleche.ROND_POINT))
        assertEquals("rond-point, tout droit", Guidage.motManoeuvre("maneuver_roundabout_enter_and_exit_ccw_straight", Fleche.ROND_POINT))
        assertEquals("sortie du rond-point", Guidage.motManoeuvre("maneuver_roundabout_exit_ccw", Fleche.ROND_POINT))
        assertEquals("à gauche", Guidage.motManoeuvre("maneuver_turn_normal_left", Fleche.GAUCHE))
        val e = Guidage.Etape(Fleche.ROND_POINT, 200, "Rue X", dessin = "a", manoeuvre = "maneuver_roundabout_enter_and_exit_ccw_normal_right")
        assertEquals("Rond-point, sortie à droite dans 200 m", e.resume())
    }

    /** Un dessin : des rectangles (x, y, largeur, hauteur sur une grille de 16), agrandis `k` fois et décalés. */
    private fun dessin(rects: List<IntArray>, k: Int, decalage: Int, cote: Int): IntArray {
        val a = IntArray(cote * cote)
        for (r in rects) for (y in r[1] * k until (r[1] + r[3]) * k) for (x in r[0] * k until (r[0] + r[2]) * k) {
            val xx = x + decalage
            val yy = y + decalage
            if (xx in 0 until cote && yy in 0 until cote) a[yy * cote + xx] = 255
        }
        return a
    }

    @Test
    fun reconnaitreUnDessin() {
        val gauche = listOf(intArrayOf(7, 6, 2, 10), intArrayOf(2, 4, 7, 2))      // monte puis part à gauche
        val droite = listOf(intArrayOf(7, 6, 2, 10), intArrayOf(7, 4, 7, 2))      // monte puis part à droite
        val toutDroit = listOf(intArrayOf(7, 1, 2, 15))
        val rondPoint = listOf(intArrayOf(4, 4, 8, 2), intArrayOf(4, 10, 8, 2), intArrayOf(4, 4, 2, 8), intArrayOf(10, 4, 2, 8),
            intArrayOf(7, 12, 2, 4), intArrayOf(12, 6, 4, 2))
        val refs = listOf(
            "maneuver_turn_normal_left" to gauche,
            "maneuver_turn_normal_right" to droite,
            "maneuver_straight" to toutDroit,
            "maneuver_roundabout_enter_and_exit_ccw_normal_right" to rondPoint,
        ).map { (n, r) -> n to Guidage.formeNormalisee(dessin(r, 4, 0, 64), 64)!! }
        // Le dessin de la notification : même forme, plus grande et décalée.
        for ((nom, r) in listOf("maneuver_turn_normal_left" to gauche, "maneuver_turn_normal_right" to droite,
            "maneuver_straight" to toutDroit, "maneuver_roundabout_enter_and_exit_ccw_normal_right" to rondPoint)) {
            val f = Guidage.formeNormalisee(dessin(r, 7, 9, 128), 128)!!
            assertEquals(nom, Guidage.reconnaitre(f, refs))
        }
        // Un carré plein ne ressemble à rien de connu.
        val carre = Guidage.formeNormalisee(dessin(listOf(intArrayOf(2, 2, 12, 12)), 4, 0, 64), 64)!!
        assertNull(Guidage.reconnaitre(carre, refs))
        // Dessin vide : pas de forme.
        assertNull(Guidage.formeNormalisee(IntArray(64 * 64), 64))
        assertNull(Guidage.reconnaitre(refs[0].second, emptyList()))
    }

    private fun ms(t: String) = java.time.Instant.parse(t).toEpochMilli()

    @Test
    fun nuitOuJour() {
        val lat = 48.8566
        val lon = 2.3522
        assertFalse(Guidage.nuit(lat, lon, ms("2026-06-21T12:00:00Z")))
        assertTrue(Guidage.nuit(lat, lon, ms("2026-12-21T22:00:00Z")))
        assertTrue(Guidage.nuit(lat, lon, ms("2026-12-22T07:00:00Z")))   // 8 h à Paris, soleil levé vers 8 h 40
        assertFalse(Guidage.nuit(lat, lon, ms("2026-12-22T09:00:00Z")))
        assertTrue(Guidage.nuit(lat, lon, ms("2026-12-22T16:30:00Z")))   // 17 h 30 à Paris, couché vers 17 h
        val midi = Guidage.hauteurSoleil(lat, lon, ms("2026-12-21T11:52:00Z"))
        assertTrue("hauteur $midi", midi in 16.5..19.0)                   // 90 - 48,9 - 23,4 ≈ 17,7°
    }

    @Test
    fun toutDroitTantQueLeVirageEstLoin() {
        val virage = Guidage.Etape(Fleche.DROITE, 10_000, "Rue des Exemples", reste = "20 min", dessin = "d", manoeuvre = "maneuver_turn_normal_right")
        val loin = Guidage.etapeAffichee(virage)
        assertEquals(Fleche.TOUT_DROIT, loin.fleche)
        assertNull(loin.dessin)
        assertNull(loin.manoeuvre)
        assertEquals(10_000, loin.distanceM)
        assertEquals("Rue des Exemples", loin.consigne)
        assertEquals("20 min", loin.reste)
        assertEquals(34, Guidage.charge(loin)[6].toInt())                 // symbole « tout droit » (loin), comme l'original
        assertEquals("Tout droit dans 10 km", loin.resume())
        // À 500 m ou moins (V48), la manœuvre elle-même ; à 800 m, encore « tout droit ».
        assertEquals(500, Guidage.VIRAGE_VISIBLE_M)
        val pres = virage.copy(distanceM = 500)
        assertEquals(pres, Guidage.etapeAffichee(pres))
        assertEquals(virage.copy(distanceM = 300), Guidage.etapeAffichee(virage.copy(distanceM = 300)))
        assertEquals(Fleche.TOUT_DROIT, Guidage.etapeAffichee(virage.copy(distanceM = 800)).fleche)
        // Distance inconnue, nouveau calcul, rond-point loin.
        assertEquals(virage.copy(distanceM = null), Guidage.etapeAffichee(virage.copy(distanceM = null)))
        val recalcul = Guidage.Etape(Fleche.RECALCUL, 5000, "x")
        assertEquals(recalcul, Guidage.etapeAffichee(recalcul))
        val rond = Guidage.Etape(Fleche.ROND_POINT, 1500, "x", sortie = 2)
        assertEquals(Fleche.TOUT_DROIT, Guidage.etapeAffichee(rond).fleche)
        assertNull(Guidage.etapeAffichee(rond).sortie)
    }
}
