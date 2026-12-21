package fr.kymco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Réponses inventées, sauf `laVraieReponseDuCV3` (octets lus sur un vrai CV3, sans aucun identifiant). */
class DiagnosticTest {

    private fun reponse(vararg modules: Int): ByteArray {
        val d = ByteArray(16)
        for ((i, m) in modules.withIndex()) d[2 + i] = m.toByte()
        return d
    }

    private fun alerte(g: Gravite) = Alerte("x", g, "titre", "détail", "court")

    @Test
    fun lectureDesSeptModules() {
        val r = ResultatDiagnostic.depuis(reponse(0, 0, 0, 255, 255, 0, 0))!!
        assertEquals(7, r.parties.size)
        assertEquals("Alimentation électrique", r.parties[0].nom)
        assertEquals(EtatPartie.OK, r.parties[0].etat)
        assertEquals(EtatPartie.SANS_OBJET, r.parties[3].etat)
        assertEquals(255, r.parties[4].brut)
        assertEquals("Moteur thermique", r.parties[6].nom)
        assertEquals(5, r.aVerifier.size)
        assertEquals(2, r.nonConcernees.size)
        assertTrue(r.enDefaut.isEmpty())
    }

    @Test
    fun laVraieReponseDuCV3() {
        val d = ByteArray(16)
        for (i in 9 until 16) d[i] = 0xFF.toByte()
        val r = ResultatDiagnostic.depuis(d)!!
        assertEquals(7, r.parties.size)
        assertTrue(r.parties.all { it.etat == EtatPartie.OK })
        // moteur électrique et batterie de traction : sans objet sur un scooter thermique, donc cachés
        assertEquals(listOf("Moteur électrique", "Batterie de traction (BMS)"), r.nonConcernees.map { it.nom })
        assertEquals(5, r.aVerifier.size)
        assertEquals(Verdict.BON, Bilan.verdict(r, emptyList(), true))
    }

    @Test
    fun unDefautElectriqueResteVisible() {
        val r = ResultatDiagnostic.depuis(reponse(0, 0, 0, 1, 0, 0, 0))!!
        assertEquals(listOf("Moteur électrique"), r.enDefaut.map { it.nom })
        assertEquals(6, r.aVerifier.size)
        assertEquals(Verdict.PROBLEME, Bilan.verdict(r, emptyList(), true))
    }

    @Test
    fun unModuleEnDefautEtUneValeurInconnue() {
        val r = ResultatDiagnostic.depuis(reponse(0, 1, 0, 255, 255, 7, 0))!!
        assertEquals(listOf("Calculateur moteur (ECU)"), r.enDefaut.map { it.nom })
        assertEquals(EtatPartie.INCONNU, r.parties[5].etat)
    }

    @Test
    fun reponseTropCourte() {
        assertNull(ResultatDiagnostic.depuis(ByteArray(8)))
        assertNull(ResultatDiagnostic.depuis(ByteArray(0)))
    }

    @Test
    fun bilanEnUnePhrase() {
        val bon = ResultatDiagnostic.depuis(reponse(0, 0, 0, 255, 255, 0, 0))
        val defaut = ResultatDiagnostic.depuis(reponse(0, 1, 0, 255, 255, 0, 0))
        assertEquals(Verdict.BON, Bilan.verdict(bon, emptyList(), true))
        assertEquals(Verdict.BON, Bilan.verdict(null, listOf(alerte(Gravite.INFO)), true))
        assertEquals(Verdict.A_SURVEILLER, Bilan.verdict(bon, listOf(alerte(Gravite.ATTENTION)), true))
        assertEquals(Verdict.PROBLEME, Bilan.verdict(defaut, emptyList(), true))
        assertEquals(Verdict.PROBLEME, Bilan.verdict(bon, listOf(alerte(Gravite.URGENT)), true))
        assertEquals(Verdict.INCONNU, Bilan.verdict(null, emptyList(), false))
        // pas de réponse du scooter mais des chiffres : on juge sur les chiffres
        assertEquals(Verdict.BON, Bilan.verdict(null, emptyList(), true))
    }
}
