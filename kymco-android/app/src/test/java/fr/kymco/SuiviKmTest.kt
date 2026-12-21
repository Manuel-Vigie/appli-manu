package fr.kymco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SuiviKmTest {

    @Test
    fun lePremierReleveSertSeulementDePointDeDepart() {
        val s = SuiviKm()
        assertEquals(0, s.relever(68, 68))
        assertEquals(68, s.a)
        assertEquals(68, s.b)
    }

    @Test
    fun lesKmSAjoutentEnEntiersEtLeResteEstGarde() {
        val s = SuiviKm()
        s.relever(77, 77)
        assertEquals(2, s.relever(102, 102))   // +2,5 km : on ajoute 2 km, il reste 0,5
        assertEquals(5, s.reste)
        assertEquals(0, s.relever(104, 104))   // +0,2 : 0,7 en tout, toujours pas 1 km
        assertEquals(1, s.relever(110, 110))   // +0,6 : 1,3 en tout
        assertEquals(3, s.reste)
    }

    @Test
    fun aEtBCompteLaMemeRouteUneSeuleFois() {
        val s = SuiviKm()
        s.relever(100, 100)
        assertEquals(50, s.relever(600, 600))   // 100 -> 600 dixièmes : 50 km
    }

    @Test
    fun unTrajetRemisAZeroNeFaitPasPerdreLAutre() {
        val s = SuiviKm()
        s.relever(500, 900)
        // A remis à zéro puis 3 km roulés : A vaut 30, B a avancé de 3 km aussi
        assertEquals(3, s.relever(30, 930))
    }

    @Test
    fun lesDeuxTrajetsRemisAZeroOnCompteCeQuiEstVisible() {
        val s = SuiviKm()
        s.relever(500, 900)
        // remis à zéro tous les deux puis 12,4 km roulés : on ajoute au moins ces 12,4 km
        assertEquals(12, s.relever(124, 124))
        assertEquals(4, s.reste)
    }

    @Test
    fun uneValeurAbsenteNeChangeRien() {
        val s = SuiviKm()
        s.relever(100, null)
        assertEquals(2, s.relever(120, null))
        assertEquals(0, s.relever(null, null))
        assertEquals(120, s.a)
    }

    @Test
    fun uneLectureIdentiqueNAjouteRien() {
        val s = SuiviKm()
        s.relever(100, 100)
        assertEquals(0, s.relever(100, 100))
        assertEquals(0, s.reste)
    }

    @Test
    fun reglageManuelEnLiaisonRepartDesTrajetsActuels() {
        val s = SuiviKm()
        s.relever(100, 100)
        s.relever(103, 103)   // 0,3 km en réserve
        s.recalerSur(150, 150)
        assertEquals(0, s.reste)
        assertEquals(1, s.relever(160, 160))
    }

    @Test
    fun reglageManuelHorsLiaisonAttendLeProchainReleve() {
        val s = SuiviKm()
        s.relever(100, 100)
        s.recalerAuProchainReleve()
        assertEquals(0, s.relever(400, 400))   // 30 km faits avant la connexion : déjà dans le compteur tapé
        assertEquals(false, s.recaler)
        assertEquals(1, s.relever(410, 410))
    }

    @Test
    fun ecartSansPointDeDepartEstNul() {
        assertEquals(0, SuiviKm.ecart(null, 50))
        assertEquals(0, SuiviKm.ecart(50, null))
        assertEquals(20, SuiviKm.ecart(30, 50))
        assertEquals(10, SuiviKm.ecart(80, 10))
        assertNull(SuiviKm().a)
    }
}
