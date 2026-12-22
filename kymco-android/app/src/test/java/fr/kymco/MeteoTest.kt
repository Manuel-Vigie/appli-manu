package fr.kymco

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MeteoTest {
    @Test
    fun codesMeteoVersTypesDeCiel() {
        assertEquals(Meteo.CIEL_CLAIR, Meteo.cielDepuisWmo(0))
        assertEquals(Meteo.CIEL_PEU_NUAGEUX, Meteo.cielDepuisWmo(1))
        assertEquals(Meteo.CIEL_NUAGEUX, Meteo.cielDepuisWmo(2))
        assertEquals(Meteo.CIEL_TRES_NUAGEUX, Meteo.cielDepuisWmo(3))
        assertEquals(Meteo.CIEL_BROUILLARD, Meteo.cielDepuisWmo(45))
        assertEquals(Meteo.CIEL_PLUIE_LEGERE, Meteo.cielDepuisWmo(51))
        assertEquals(Meteo.CIEL_PLUIE, Meteo.cielDepuisWmo(63))
        assertEquals(Meteo.CIEL_NEIGE, Meteo.cielDepuisWmo(73))
        assertEquals(Meteo.CIEL_ORAGE, Meteo.cielDepuisWmo(95))
        assertEquals(Meteo.CIEL_INCONNU, Meteo.cielDepuisWmo(1234))
    }

    @Test
    fun codesEnvoyesAuScooter() {
        // Essai du 22/12 : 5 (très nuageux) a donné une grande icône de pluie ; on envoie 2 à la place.
        assertEquals(Meteo.CIEL_NUAGEUX, Meteo.codeMaintenant(Meteo.CIEL_TRES_NUAGEUX))
        assertEquals(Meteo.CIEL_PLUIE, Meteo.codeMaintenant(Meteo.CIEL_PLUIE_LEGERE))
        assertEquals(Meteo.CIEL_CLAIR, Meteo.codeMaintenant(Meteo.CIEL_CLAIR))
        assertEquals(Meteo.CIEL_ORAGE, Meteo.codeMaintenant(Meteo.CIEL_ORAGE))
        assertEquals(Meteo.CIEL_NUAGEUX, Meteo.codePrevision(Meteo.CIEL_TRES_NUAGEUX))
        assertEquals(Meteo.CIEL_PLUIE_LEGERE, Meteo.codePrevision(Meteo.CIEL_PLUIE_LEGERE))
        val d = Meteo.Donnees(
            "Aix-en-Provence", 50, Meteo.Prevision(7.0, Meteo.CIEL_TRES_NUAGEUX),
            listOf(Meteo.Prevision(8.0, Meteo.CIEL_TRES_NUAGEUX), Meteo.Prevision(10.0, Meteo.CIEL_PLUIE_LEGERE)),
        )
        val m = Meteo.charge(d)
        assertArrayEquals(Meteo.court(Meteo.CIEL_NUAGEUX), m.copyOfRange(37, 39))
        assertArrayEquals(Meteo.court(Meteo.CIEL_NUAGEUX), m.copyOfRange(41, 43))
        assertArrayEquals(Meteo.court(Meteo.CIEL_PLUIE_LEGERE), m.copyOfRange(45, 47))
    }

    @Test
    fun pasDePluieSansRisqueNiEau() {
        // Heure à venir : pluie seulement si le risque atteint 50 %.
        assertEquals(Meteo.CIEL_TRES_NUAGEUX, Meteo.cielPrevu(51, 23))
        assertEquals(Meteo.CIEL_TRES_NUAGEUX, Meteo.cielPrevu(61, 49))
        assertEquals(Meteo.CIEL_PLUIE_LEGERE, Meteo.cielPrevu(61, 50))
        assertEquals(Meteo.CIEL_PLUIE, Meteo.cielPrevu(63, 80))
        assertEquals(Meteo.CIEL_PLUIE_LEGERE, Meteo.cielPrevu(51, -1))
        assertEquals(Meteo.CIEL_NUAGEUX, Meteo.cielPrevu(2, 90))
        assertEquals(Meteo.CIEL_ORAGE, Meteo.cielPrevu(95, 10))
        // Maintenant : pluie seulement si de l'eau tombe.
        assertEquals(Meteo.CIEL_TRES_NUAGEUX, Meteo.cielActuel(51, 0.0))
        assertEquals(Meteo.CIEL_PLUIE_LEGERE, Meteo.cielActuel(51, 0.2))
        assertEquals(Meteo.CIEL_PLUIE_LEGERE, Meteo.cielActuel(51, -1.0))
        assertEquals(Meteo.CIEL_TRES_NUAGEUX, Meteo.cielActuel(3, 0.0))
        // Dans la liste des heures.
        val h = listOf(
            Meteo.Horaire("2026-12-18T11:00", 10.0, 61, 23),
            Meteo.Horaire("2026-12-18T15:00", 12.0, 61, 65),
        )
        assertEquals(listOf(Meteo.CIEL_TRES_NUAGEUX, Meteo.CIEL_PLUIE_LEGERE), Meteo.prochainesHeures(h, "2026-12-18T10:00", 2).map { it.ciel })
    }

    @Test
    fun fahrenheit() {
        assertEquals(32, Meteo.fahrenheit(0.0))
        assertEquals(212, Meteo.fahrenheit(100.0))
        assertEquals(-4, Meteo.fahrenheit(-20.0))
        assertEquals(68, Meteo.fahrenheit(20.0))
        assertEquals(43, Meteo.fahrenheit(6.0))
    }

    @Test
    fun qualiteDeLAirRangeeCommeLAppliDOrigine() {
        assertEquals(Meteo.INCONNU, Meteo.categorieAir(null))
        assertEquals(Meteo.INCONNU, Meteo.categorieAir(-1))
        assertEquals(50, Meteo.categorieAir(0))
        assertEquals(50, Meteo.categorieAir(99))
        assertEquals(100, Meteo.categorieAir(100))
        assertEquals(100, Meteo.categorieAir(149))
        assertEquals(150, Meteo.categorieAir(150))
        assertEquals(200, Meteo.categorieAir(250))
        assertEquals(300, Meteo.categorieAir(300))
        assertEquals(500, Meteo.categorieAir(750))
    }

    @Test
    fun entiersCourtsPetitBoutistes() {
        assertArrayEquals(byteArrayOf(0x2B, 0x00), Meteo.court(43))
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0x00), Meteo.court(255))
        assertArrayEquals(byteArrayOf(0xFC.toByte(), 0xFF.toByte()), Meteo.court(-4))
        assertArrayEquals(byteArrayOf(0xF4.toByte(), 0x01), Meteo.court(500))
    }

    @Test
    fun lieuSurTrenteTroisOctets() {
        val v = Meteo.lieu("")
        assertEquals(33, v.size)
        assertEquals(0, v.count { it.toInt() != 0 })

        val a = Meteo.lieu("Nîmes")
        assertEquals(33, a.size)
        assertEquals(6, a[0].toInt()) // î = 2 octets
        assertEquals('N'.code.toByte(), a[1])
        assertEquals(0, a[32].toInt())
    }

    @Test
    fun lieuTropLongCoupeSansCasserUnCaractere() {
        val nom = "é".repeat(20) // 40 octets
        val v = Meteo.lieu(nom)
        assertEquals(33, v.size)
        assertEquals(32, v[0].toInt())
        val texte = String(v, 1, 32, Charsets.UTF_8)
        assertEquals("é".repeat(16), texte)
        // 31 octets utiles possibles : un caractère de 3 octets ne doit pas être coupé
        val w = Meteo.lieu("a".repeat(31) + "€")
        assertEquals(31, w[0].toInt())
        assertEquals(0, w[32].toInt())
    }

    @Test
    fun messageCompletCinquanteEtUnOctets() {
        val d = Meteo.Donnees(
            "Lyon", 50,
            Meteo.Prevision(6.0, Meteo.CIEL_NUAGEUX),
            listOf(
                Meteo.Prevision(7.0, Meteo.CIEL_PLUIE),
                Meteo.Prevision(8.0, Meteo.CIEL_CLAIR),
            ),
        )
        val m = Meteo.charge(d)
        assertEquals(33 + 2 + 2 + 2 + 3 * 4, m.size)
        assertEquals(4, m[0].toInt())
        assertArrayEquals(Meteo.court(50), m.copyOfRange(33, 35)) // air
        assertArrayEquals(Meteo.court(43), m.copyOfRange(35, 37)) // 6 °C
        assertArrayEquals(Meteo.court(Meteo.CIEL_NUAGEUX), m.copyOfRange(37, 39))
        assertArrayEquals(Meteo.court(45), m.copyOfRange(39, 41)) // 7 °C = 44,6 °F
        assertArrayEquals(Meteo.court(Meteo.CIEL_PLUIE), m.copyOfRange(41, 43))
        assertArrayEquals(Meteo.court(46), m.copyOfRange(43, 45)) // 8 °C = 46,4 °F
        assertArrayEquals(Meteo.court(Meteo.CIEL_CLAIR), m.copyOfRange(45, 47))
        // 3e prévision absente : « inconnu » partout
        assertArrayEquals(Meteo.court(255), m.copyOfRange(47, 49))
        assertArrayEquals(Meteo.court(255), m.copyOfRange(49, 51))
    }

    @Test
    fun heuresSuivantes() {
        val h = listOf(
            Meteo.Horaire("2026-12-18T12:00", 5.0, 3),
            Meteo.Horaire("2026-12-18T13:00", 6.0, 3),
            Meteo.Horaire("2026-12-18T14:00", 7.0, 61),
            Meteo.Horaire("2026-12-18T15:00", 8.0, 63),
            Meteo.Horaire("2026-12-18T16:00", 9.0, 0),
            Meteo.Horaire("2026-12-18T17:00", 9.0, 0),
        )
        val p = Meteo.prochainesHeures(h, "2026-12-18T13:15", 3)
        assertEquals(3, p.size)
        assertEquals(7.0, p[0].tempC, 0.0)
        assertEquals(Meteo.CIEL_PLUIE_LEGERE, p[0].ciel)
        assertEquals(Meteo.CIEL_PLUIE, p[1].ciel)
        assertEquals(Meteo.CIEL_CLAIR, p[2].ciel)
        // à pile 13:00, l'heure 13:00 elle-même n'est pas une prévision
        assertEquals(7.0, Meteo.prochainesHeures(h, "2026-12-18T13:00", 3)[0].tempC, 0.0)
        // fin du tableau : moins de 3 prévisions
        assertEquals(1, Meteo.prochainesHeures(h, "2026-12-18T16:30", 3).size)
    }

    @Test
    fun resumeLisible() {
        assertEquals("6 °C, nuageux", Meteo.resume(Meteo.Prevision(6.2, Meteo.CIEL_NUAGEUX)))
        assertEquals("bon", Meteo.nomAir(50))
        assertEquals("inconnu", Meteo.nomAir(255))
    }

    private fun h(heure: String, t: Double, ciel: Int, pluie: Int = -1, rafales: Int = -1) =
        Meteo.Prevision(t, ciel, "2026-12-18T$heure:00", pluie, rafales, true)

    @Test
    fun heuresSuivantesGardentPluieVentEtJour() {
        val liste = listOf(
            Meteo.Horaire("2026-12-18T14:00", 7.0, 61, 80, 35, false),
            Meteo.Horaire("2026-12-18T15:00", 8.0, 0),
        )
        val p = Meteo.prochainesHeures(liste, "2026-12-18T13:15", 12)
        assertEquals(2, p.size)
        assertEquals("2026-12-18T14:00", p[0].heure)
        assertEquals(80, p[0].pluie)
        assertEquals(35, p[0].rafales)
        assertEquals(false, p[0].jour)
        assertEquals(-1, p[1].pluie)
        assertEquals(true, p[1].jour)
    }

    @Test
    fun heureCourteSansZeroInutile() {
        assertEquals("7 h", Meteo.heureCourte("2026-12-18T07:00"))
        assertEquals("15 h", Meteo.heureCourte("2026-12-18T15:00"))
        assertEquals("0 h", Meteo.heureCourte("2026-12-18T00:00"))
        assertEquals("", Meteo.heureCourte(""))
        assertEquals("", Meteo.heureCourte("pas une heure"))
    }

    @Test
    fun conseilPluieDansLesHeures() {
        val l = listOf(
            h("15", 12.0, Meteo.CIEL_NUAGEUX, 10),
            h("16", 12.0, Meteo.CIEL_NUAGEUX, 30),
            h("17", 11.0, Meteo.CIEL_PLUIE, 90),
        )
        assertEquals("Pluie prévue vers 17 h.", Meteo.conseil(l))
        assertEquals("Pluie prévue dans l'heure qui vient.", Meteo.conseil(listOf(h("15", 12.0, Meteo.CIEL_PLUIE_LEGERE, 70))))
        assertEquals("Orage prévu vers 16 h.", Meteo.conseil(listOf(h("15", 12.0, Meteo.CIEL_CLAIR), h("16", 12.0, Meteo.CIEL_ORAGE))))
        assertEquals("Neige prévue dans l'heure qui vient.", Meteo.conseil(listOf(h("15", 5.0, Meteo.CIEL_NEIGE))))
        // un fort risque de pluie compte même si le ciel est « nuageux »
        assertEquals("Pluie prévue vers 16 h.", Meteo.conseil(listOf(h("15", 12.0, Meteo.CIEL_NUAGEUX, 20), h("16", 12.0, Meteo.CIEL_NUAGEUX, 60))))
    }

    @Test
    fun conseilSansPluieAvecGelEtVent() {
        val sec = listOf(h("15", 9.0, Meteo.CIEL_CLAIR, 0), h("16", 8.0, Meteo.CIEL_CLAIR, 0))
        assertEquals("Pas de pluie annoncée dans les 2 prochaines heures.", Meteo.conseil(sec))
        val froid = listOf(h("22", 2.0, Meteo.CIEL_CLAIR, 0, 20), h("23", 0.6, Meteo.CIEL_CLAIR, 0, 55))
        assertEquals(
            "Pas de pluie annoncée dans les 2 prochaines heures. Gel possible (1 °C). Rafales jusqu'à 55 km/h.",
            Meteo.conseil(froid),
        )
        assertEquals("", Meteo.conseil(emptyList()))
    }

    @Test
    fun notesPourLEcranDuScooterUneParMoment() {
        val suivantes = (1..12).map { n -> Meteo.Prevision(12.0 - n / 2.0, if (n < 4) Meteo.CIEL_PLUIE else Meteo.CIEL_NUAGEUX, "2026-12-18T%02d:00".format(14 + n % 10)) }
        val d = Meteo.Donnees("Aix-en-Provence", 50, Meteo.Prevision(13.0, Meteo.CIEL_PLUIE_LEGERE), suivantes.take(3), suivantes)
        assertEquals(
            listOf(
                "Aix-en-Provence : 13° pluie légère",
                "À 16 h : 11° pluie",
                "À 18 h : 10° nuageux",
                "À 20 h : 9° nuageux",
            ),
            Meteo.notesScooter(d),
        )
        // sans lieu ni prévisions : juste le temps actuel, avec « Maintenant » pour que la note se comprenne seule
        val seul = Meteo.notesScooter(Meteo.Donnees("", 255, Meteo.Prevision(6.4, Meteo.CIEL_CLAIR), emptyList()))
        assertEquals(listOf("Maintenant : 6° dégagé"), seul)
        // heure inconnue : « Dans 2 h »
        val sansHeure = Meteo.Donnees("", 255, Meteo.Prevision(6.4, Meteo.CIEL_CLAIR), emptyList(), listOf(Meteo.Prevision(5.0, Meteo.CIEL_NUAGEUX), Meteo.Prevision(4.0, Meteo.CIEL_NUAGEUX)))
        assertEquals(listOf("Maintenant : 6° dégagé", "Dans 2 h : 4° nuageux"), Meteo.notesScooter(sansHeure))
    }

    @Test
    fun ordreDEnvoiDesNotes() {
        // La 1re envoyée reste affichée, les suivantes s'empilent devant : maintenant d'abord, puis 6 h, 4 h, 2 h.
        assertEquals(listOf("maintenant", "6 h", "4 h", "2 h"), Meteo.ordreEnvoi(listOf("maintenant", "2 h", "4 h", "6 h")))
        assertEquals(listOf("maintenant", "4 h", "2 h"), Meteo.ordreEnvoi(listOf("maintenant", "2 h", "4 h")))
        assertEquals(listOf("maintenant", "2 h"), Meteo.ordreEnvoi(listOf("maintenant", "2 h")))
        assertEquals(listOf("maintenant"), Meteo.ordreEnvoi(listOf("maintenant")))
        assertEquals(emptyList<String>(), Meteo.ordreEnvoi(emptyList()))
    }

    @Test
    fun messageEnUneSeuleNote() {
        val suivantes = (1..12).map { n -> Meteo.Prevision(12.0 - n / 2.0, if (n < 4) Meteo.CIEL_PLUIE else Meteo.CIEL_NUAGEUX, "2026-12-18T%02d:00".format(14 + n % 10)) }
        val d = Meteo.Donnees("Aix-en-Provence", 50, Meteo.Prevision(13.0, Meteo.CIEL_PLUIE_LEGERE), suivantes.take(3), suivantes)
        val m = Meteo.messageUneNote(d)
        assertEquals(
            "Aix-en-Provence : 13° pluie légère · 16 h : 11° pluie · 18 h : 10° nuageux · 20 h : 9° nuageux",
            m,
        )
        assertEquals(false, m.contains('\n'))
        assertEquals(true, m.length <= Messages.MAX_TEXTE)
    }

    @Test
    fun previsionsDuScooterDans2h4h6h() {
        val suivantes = (1..12).map { n -> Meteo.Prevision(12.0 - n / 2.0, Meteo.CIEL_NUAGEUX, "2026-12-18T%02d:00".format(14 + n % 10)) }
        val p = Meteo.previsionsScooter(suivantes)
        assertEquals(3, p.size)
        assertEquals(11.0, p[0].tempC, 0.0)
        assertEquals(10.0, p[1].tempC, 0.0)
        assertEquals(9.0, p[2].tempC, 0.0)
        // liste trop courte : seules les heures disponibles sont envoyées, les autres restent « inconnu »
        assertEquals(1, Meteo.previsionsScooter(suivantes.take(3)).size)
        assertEquals(0, Meteo.previsionsScooter(emptyList()).size)
    }

    @Test
    fun messageCourtDeMiseAJour() {
        val d = Meteo.Donnees("Aix-en-Provence", 50, Meteo.Prevision(12.4, Meteo.CIEL_PLUIE_LEGERE), emptyList())
        assertEquals("Météo à jour 18:40 · Aix-en-Provence : 12° pluie légère", Meteo.messageMiseAJour(d, "18:40"))
        val sansLieu = Meteo.Donnees("", 50, Meteo.Prevision(7.6, Meteo.CIEL_CLAIR), emptyList())
        assertEquals("Météo à jour 09:05 : 8° dégagé", Meteo.messageMiseAJour(sansLieu, "09:05"))
        assertEquals(true, Meteo.messageMiseAJour(d, "18:40").length <= Messages.MAX_TEXTE)
    }
}
