package fr.kymco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccueilTest {

    private class Banc {
        val ecritures = ArrayList<String>()
        val textes = ArrayList<String>()
        val accueil = Accueil({ ecritures.add(Protocol.hex(it)) }, { textes.add(it) })
    }

    private fun unhex(s: String): ByteArray = SequenceLinkTest.unhex(s.replace(" ", ""))

    companion object {
        // 36 octets d'infos : firmware 1.7, protocole 2.0, matériel 3, identifiant, chargeur 1.0, ressources 2.1, 16 langues
        const val INFOS = "0100 0700 20 03 112233445566 0100 0000 0200 0100 0102030405060708090A0B0C0D0E0F10"

        // 85 | longueur 37 (octet d'état + 36) sur 4 octets | octet d'état 00 | infos
        const val REPONSE = "85 25000000 00 $INFOS"
    }

    @Test
    fun envoieLaDemandeDesLeDebut() {
        val b = Banc()
        b.accueil.demarrer(0)
        assertEquals(listOf("0500000000"), b.ecritures)
        assertEquals(Accueil.Etat.ATTENTE, b.accueil.etat)
    }

    @Test
    fun lireLaReponseEnUnMorceau() {
        val b = Banc()
        b.accueil.demarrer(0)
        val reste = b.accueil.feed(unhex(REPONSE), 100)
        assertEquals(0, reste.size)
        assertEquals(Accueil.Etat.FINI, b.accueil.etat)
        val i = b.accueil.info
        assertNotNull(i)
        assertEquals(1, i!!.fwMajeur)
        assertEquals(7, i.fwMineur)
        assertEquals(2, i.protoMajeur)
        assertEquals(0, i.protoMineur)
        assertEquals(3, i.materiel)
        assertEquals("112233445566", Protocol.hex(i.identifiant))
        assertEquals(1, i.chargeurMajeur)
        assertEquals(0, i.chargeurMineur)
        assertEquals(2, i.ressourcesMajeur)
        assertEquals(1, i.ressourcesMineur)
        assertEquals(TypeTableau.V2_0, i.type())
        assertTrue(!i.ancien)
        assertTrue(b.textes.any { it.startsWith("Accueil réussi. Firmware 1.7") && it.contains("type 2.0") })
    }

    @Test
    fun lireLaReponseParMorceaux() {
        val b = Banc()
        b.accueil.demarrer(0)
        val tout = unhex(REPONSE)
        assertEquals(0, b.accueil.feed(tout.copyOfRange(0, 3), 10).size)
        assertEquals(0, b.accueil.feed(tout.copyOfRange(3, 20), 20).size)
        assertEquals(Accueil.Etat.ATTENTE, b.accueil.etat)
        assertEquals(0, b.accueil.feed(tout.copyOfRange(20, tout.size), 30).size)
        assertEquals(Accueil.Etat.FINI, b.accueil.etat)
    }

    @Test
    fun cequiSuitVaAuxPaquets() {
        val b = Banc()
        b.accueil.demarrer(0)
        val suite = unhex("5AFF18000080000000A55A050900000400000000010203E9")
        val reste = b.accueil.feed(unhex(REPONSE) + suite, 10)
        assertEquals(Protocol.hex(suite), Protocol.hex(reste))
        // une fois fini, tout passe tel quel
        val encore = b.accueil.feed(suite, 20)
        assertEquals(Protocol.hex(suite), Protocol.hex(encore))
    }

    @Test
    fun troisEssaisPuisOnPasseQuandMeme() {
        val b = Banc()
        b.accueil.demarrer(0)
        b.accueil.tick(4999)
        assertEquals(1, b.ecritures.size)
        b.accueil.tick(5000)
        assertEquals(2, b.ecritures.size)
        b.accueil.tick(9999)
        assertEquals(2, b.ecritures.size)
        b.accueil.tick(10000)
        assertEquals(3, b.ecritures.size)
        b.accueil.tick(15000)
        assertEquals(3, b.ecritures.size)
        assertEquals(Accueil.Etat.ECHEC, b.accueil.etat)
        val octets = unhex("5AFF0900000000000000")
        assertEquals(octets.size, b.accueil.feed(octets, 16000).size)
    }

    @Test
    fun pasDeRenvoiApresLaReponse() {
        val b = Banc()
        b.accueil.demarrer(0)
        b.accueil.feed(unhex(REPONSE), 100)
        b.accueil.tick(60000)
        assertEquals(1, b.ecritures.size)
    }

    @Test
    fun codeInattenduIgnore() {
        val b = Banc()
        b.accueil.demarrer(0)
        assertEquals(0, b.accueil.feed(unhex("86 01000000 00"), 10).size)
        assertEquals(Accueil.Etat.ATTENTE, b.accueil.etat)
        assertTrue(b.textes.any { it.contains("inattendue") })
    }

    @Test
    fun reponseTropCourteOnContinueDAttendre() {
        val b = Banc()
        b.accueil.demarrer(0)
        b.accueil.feed(unhex("85 06000000 00 0100 0700 20"), 10)
        assertEquals(Accueil.Etat.ATTENTE, b.accueil.etat)
        assertTrue(b.textes.any { it.contains("trop courte") })
    }

    @Test
    fun longueurAbsurdeAbandonnee() {
        val b = Banc()
        b.accueil.demarrer(0)
        assertEquals(0, b.accueil.feed(unhex("85 FFFFFFFF 00"), 10).size)
        assertEquals(Accueil.Etat.ATTENTE, b.accueil.etat)
        // la réponse suivante, elle, est bien lue
        b.accueil.feed(unhex(REPONSE), 20)
        assertEquals(Accueil.Etat.FINI, b.accueil.etat)
    }

    @Test
    fun ancienModeleReconnu() {
        val b = Banc()
        b.accueil.demarrer(0)
        // firmware 3.1, protocole 0.0, matériel 0
        b.accueil.feed(unhex("85 0D000000 00 0300 0100 00 00 000000000000"), 10)
        val i = b.accueil.info
        assertNotNull(i)
        assertEquals(TypeTableau.ANCIEN, i!!.type())
        assertTrue(i.ancien)
        assertNull(i.chargeurMajeur)
    }

    @Test
    fun typesSelonLeProtocole() {
        fun info(maj: Int, min: Int, hw: Int, fw: Int) =
            InfoTableau(fw, 0, maj, min, hw, ByteArray(6), null, null, null, null)
        assertEquals(TypeTableau.V1_5, info(0, 0, 1, 5).type())
        assertEquals(TypeTableau.V2_0, info(2, 1, 1, 5).type())
        assertEquals(TypeTableau.V2_0, info(3, 0, 1, 5).type())
        assertEquals(TypeTableau.INCONNU, info(1, 0, 1, 5).type())
        assertEquals(TypeTableau.ANCIEN, info(0, 0, 0, 3).type())
    }
}
