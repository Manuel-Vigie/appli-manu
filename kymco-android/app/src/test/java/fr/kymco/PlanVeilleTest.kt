package fr.kymco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanVeilleTest {
    @Test
    fun auDebutOnEssaieToutesLes30Secondes() {
        assertEquals(30_000L, PlanVeille.delaiApresEssai(0L))
        assertEquals(30_000L, PlanVeille.delaiApresEssai(4L * 60_000L + 59_000L))
    }

    @Test
    fun apresCinqMinutesUnEssaiParMinute() {
        assertEquals(60_000L, PlanVeille.delaiApresEssai(5L * 60_000L))
        assertEquals(60_000L, PlanVeille.delaiApresEssai(3L * 60L * 60_000L))
        // V51 : pendant une navigation Google Maps, un essai toutes les 15 s, même après des heures de recherche.
        assertEquals(15_000L, PlanVeille.delaiApresEssai(3L * 60L * 60_000L, navigation = true))
        assertEquals(15_000L, PlanVeille.delaiApresEssai(0L, navigation = true))
    }

    @Test
    fun jamaisDeconnecteVoulantPasDePause() {
        assertEquals(0L, PlanVeille.pauseRestante(1_000L, -1L))
        assertEquals(0L, PlanVeille.pauseRestante(5_000_000L, -1L))
    }

    @Test
    fun apresUnDeconnecterLaVeilleSeTaitDixMinutes() {
        val voulue = 100_000L
        assertEquals(10L * 60_000L, PlanVeille.pauseRestante(voulue, voulue))
        assertEquals(5L * 60_000L, PlanVeille.pauseRestante(voulue + 5L * 60_000L, voulue))
        assertEquals(0L, PlanVeille.pauseRestante(voulue + 10L * 60_000L, voulue))
        assertEquals(0L, PlanVeille.pauseRestante(voulue + 3L * 60L * 60_000L, voulue))
    }

    @Test
    fun uneDeconnexionAuToutDebutDuTelephoneCompteQuandMemeUnePause() {
        // 2 min après le démarrage du téléphone, déconnexion voulue à 1 min : il reste 9 min de pause
        assertEquals(9L * 60_000L, PlanVeille.pauseRestante(2L * 60_000L, 60_000L))
        assertTrue(PlanVeille.DELAI_RAPIDE_MS < PlanVeille.DELAI_LENT_MS)
    }
}
