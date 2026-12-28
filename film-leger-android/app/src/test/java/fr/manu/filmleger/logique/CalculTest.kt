package fr.manu.filmleger.logique

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculTest {
    private val fr = PisteSon(1, "fr", null, "audio/ac3", 6, 48000, false)
    private val en = PisteSon(2, "en", null, "audio/vnd.dts", 6, 48000, true)

    private fun film(go: Double, minutes: Int, l: Int = 1920, h: Int = 1080, ips: Float = 24f, codec: String = "video/avc") =
        Film("Film.mkv", (go * 1e9).toLong(), minutes * 60_000L, l, h, ips, codec, false, listOf(fr, en), 0)

    @Test
    fun jamaisAuDessusDeLaLimite() {
        for (go in listOf(0.5, 2.5, 4.0, 8.0, 25.0)) for (min in listOf(20, 90, 125, 200)) for (hevc in listOf(true, false))
            for (mode in Mode.entries - Mode.ORIGINALE) for (n in 1..3) {
                val d = Calcul.devis(film(go, min), mode, n, fr, hevc)
                assertTrue("$go Go $min min $mode $n → ${d.tailleTotale}", d.tailleTotale / n <= Calcul.CIBLE_FICHIER + 1000)
            }
    }

    @Test
    fun jamaisPlusGrosQueLOriginal() {
        for (go in listOf(0.7, 1.5, 3.0)) for (mode in Mode.entries) {
            val f = film(go, 110)
            assertTrue(Calcul.devis(f, mode, 3, fr, true).tailleTotale <= f.taille)
        }
    }

    @Test
    fun filmDeDeuxHeuresEnUnSeulFichier() {
        val d = Calcul.devis(film(8.0, 120), Mode.MAXIMALE, 1, fr, true)
        assertTrue("${d.debitImage}", d.debitImage in 1_700_000..2_000_000)
        assertEquals(2, d.note)
        assertEquals(1920 to 1080, d.largeur to d.hauteur)
    }

    @Test
    fun deuxPartiesAmeliorentLaNote() {
        val f = film(8.0, 120)
        assertTrue(Calcul.devis(f, Mode.MAXIMALE, 2, fr, true).note > Calcul.devis(f, Mode.MAXIMALE, 1, fr, true).note)
        assertEquals(2, Calcul.partiesConseillees(f, Mode.MAXIMALE, fr, true))
    }

    @Test
    fun filmLargeTientEnUnFichier() {
        assertEquals(1, Calcul.partiesConseillees(film(8.0, 110, h = 800), Mode.MAXIMALE, fr, true))
    }

    @Test
    fun copieSansPerte() {
        val d = Calcul.devis(film(4.5, 120), Mode.ORIGINALE, 1, fr, true)
        assertEquals(5, d.note)
        assertTrue("${d.parties}", d.parties in 2..3)
        // Un film déjà sous 2 Go reste en un seul fichier.
        for (go in listOf(1.4, 1.9, 1.99)) assertEquals(1, Calcul.devis(film(go, 100), Mode.ORIGINALE, 1, fr, true).parties)
    }

    @Test
    fun dejaLeger() {
        assertTrue(Calcul.dejaAssezLeger(film(1.9, 100)))
        assertFalse(Calcul.dejaAssezLeger(film(2.1, 100)))
    }

    @Test
    fun dimensionsPairesSansAgrandir() {
        assertEquals(1920 to 804, Calcul.dimensions(film(4.0, 90, 1920, 803), Mode.MAXIMALE))
        assertEquals(1920 to 1088, Calcul.dimensions(film(4.0, 90, 1920, 1088), Mode.MAXIMALE))
        assertEquals(1280 to 536, Calcul.dimensions(film(4.0, 90, 1920, 804), Mode.LEGERE))
        assertEquals(1920 to 1080, Calcul.dimensions(film(4.0, 90, 3840, 2160), Mode.MAXIMALE))
        assertEquals(640 to 360, Calcul.dimensions(film(4.0, 90, 640, 360), Mode.LEGERE))
        val (l, h) = Calcul.dimensions(film(1.0, 2, 1080, 1920), Mode.LEGERE)
        assertTrue("$l×$h", l < h && h == 1280)
    }

    @Test
    fun francaisPropose() {
        assertEquals(fr, Calcul.sonPropose(listOf(en, fr)))
        val ad = fr.copy(nom = "Audiodescription")
        assertEquals(fr, Calcul.sonPropose(listOf(ad, en, fr)))
        assertEquals(en, Calcul.sonPropose(listOf(en.copy(parDefaut = false, langue = "es"), en)))
        assertEquals(null, Calcul.sonPropose(emptyList()))
    }

    @Test
    fun sonCopieSeulementEnAacStereo() {
        val aac = PisteSon(0, "fr", null, "audio/mp4a-latm", 2, 48000, true)
        assertFalse(Calcul.sonAConvertir(aac))
        assertFalse(Calcul.sonAConvertir(null))
        assertTrue(Calcul.sonAConvertir(aac.copy(canaux = 6)))
        assertTrue(Calcul.sonAConvertir(fr))
    }

    @Test
    fun decoupeSansTrou() {
        val d = Calcul.decoupe(9_000_000, 3) { it + 100_000 }
        assertEquals(listOf(0L..3_100_000L, 3_100_000L..6_100_000L, 6_100_000L..9_000_000L), d)
        // Repère trop loin ou introuvable : coupe prévue.
        assertEquals(listOf(0L..4_500_000L, 4_500_000L..9_000_000L), Calcul.decoupe(9_000_000, 2) { 0L })
        assertEquals(listOf(0L..9_000_000L), Calcul.decoupe(9_000_000, 1) { it })
    }

    @Test
    fun textes() {
        assertEquals("1,9 Go", Textes.taille(1_850_000_000))
        assertEquals("2 h 05", Textes.duree(125 * 60_000L))
        assertEquals("1 h 00", Textes.duree(59 * 60_000L + 50_000))
        assertEquals("45 s", Textes.duree(45_000))
        assertEquals("Français · 5.1", Textes.son(fr, 0))
        assertEquals("Piste 2 · stéréo", Textes.son(fr.copy(langue = "und", canaux = 2), 1))
        assertEquals("Le Film 2020", Textes.titre("Le Film: 2020.mkv"))
        assertEquals("Film.2020.1080p", Textes.titre("Film.2020.1080p.mkv"))
        assertEquals("X (partie 1 sur 2).mp4", Textes.nomPartie("X", 1, 2))
        assertEquals("X.mp4", Textes.nomPartie("X", 1, 1))
    }
}
