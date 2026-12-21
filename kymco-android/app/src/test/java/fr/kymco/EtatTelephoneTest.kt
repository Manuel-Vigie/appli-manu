package fr.kymco

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.GregorianCalendar

class EtatTelephoneTest {

    @Test
    fun precisionEnMetresSurUnOctet() {
        assertEquals(0xFF, EtatTelephone.precisionOctet(null))
        assertEquals(0xFF, EtatTelephone.precisionOctet(-1f))
        assertEquals(0xFF, EtatTelephone.precisionOctet(Float.NaN))
        assertEquals(1, EtatTelephone.precisionOctet(0.2f))
        assertEquals(10, EtatTelephone.precisionOctet(9.6f))
        assertEquals(254, EtatTelephone.precisionOctet(1000f))
    }

    @Test
    fun resumePourLeJournal() {
        // Comme l'appli d'origine : GPS et Internet « autorisation complète » (2), cartes disponibles (1).
        val d = Protocol.mobileStatus(GregorianCalendar(2026, 11, 21, 15, 40, 0), 2, 2, 10, 80, 1)
        assertEquals("GPS 2, Internet 2, précision 10 m, batterie 80, cartes 1", EtatTelephone.resume(d))
        val inconnu = Protocol.mobileStatus(GregorianCalendar(2026, 11, 21, 15, 40, 0), 0, 0, 0xFF, 0xFF, 0)
        assertEquals("GPS 0, Internet 0, précision inconnue, batterie 255, cartes 0", EtatTelephone.resume(inconnu))
    }
}
