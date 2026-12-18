package fr.kymco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Teste la couche « paquets » : numéros, accusés de réception, renvoi, morceaux reçus en désordre. */
class SequenceLinkTest {

    private class Banc {
        val ecritures = ArrayList<String>()
        val charges = ArrayList<String>()
        val textes = ArrayList<String>()
        val lien = SequenceLink(
            { octets -> ecritures.add(Protocol.hex(octets)) },
            { charge -> charges.add(Protocol.hex(charge)) },
            { texte -> textes.add(texte) },
        )

        fun envoyer(cmd: ByteArray, t: Long) = lien.send(cmd, Protocol.SESSION_CONTROL, "essai", t)
        fun recevoir(hex: String, t: Long) = lien.feed(unhex(hex), t)
    }

    companion object {
        fun unhex(s: String): ByteArray {
            val out = ByteArray(s.length / 2)
            for (i in out.indices) out[i] = s.substring(2 * i, 2 * i + 2).toInt(16).toByte()
            return out
        }

        const val INFOS = "A55A0501000000000000"
        const val STATUT = "A55A020200000C0000001A0C1206240C050000FF4D00"
        const val REPONSE = "A55A050900000400000000010203"
        const val PAQUET_APPAREIL_128 = "5AFF18000080000000A55A050900000400000000010203E9"
        const val PAQUET_APPAREIL_130 = "5AFF18000082000000A55A050900000400000000010203E9"
    }

    @Test
    fun premierPaquetEstAcquitteMemeSansOctetDeControle() {
        val b = Banc()
        b.envoyer(unhex(INFOS), 0)
        assertEquals(listOf("5AFF14000000000000A55A0501000000000000FB"), b.ecritures)

        // Le tableau de bord répond (paquet 128, accusé 0 sans octet de contrôle) : notre paquet 0 est acquitté.
        b.recevoir(PAQUET_APPAREIL_128, 100)
        assertEquals(listOf(REPONSE), b.charges)
        // Et nous acquittons sa réponse : numéro suivant (1), accusé 128.
        assertEquals(2, b.ecritures.size)
        assertEquals("5AFF09004001800000", b.ecritures[1])
    }

    @Test
    fun deuxiemeEnvoiPuisAccuseDuTableauDeBord() {
        val b = Banc()
        b.envoyer(unhex(INFOS), 0)
        b.recevoir(PAQUET_APPAREIL_128, 100)
        b.envoyer(unhex(STATUT), 1000)
        assertEquals("5AFF20004001800000A55A020200000C0000001A0C1206240C050000FF4D0032", b.ecritures[2])

        b.recevoir("5AFF09004080010000", 1100) // accusé 1 du tableau de bord
        b.lien.tick(100000)
        assertEquals(3, b.ecritures.size) // rien n'est renvoyé
    }

    @Test
    fun memePaquetRecuDeuxFoisEstIgnore() {
        val b = Banc()
        b.envoyer(unhex(INFOS), 0)
        b.recevoir(PAQUET_APPAREIL_128, 100)
        b.recevoir(PAQUET_APPAREIL_128, 200)
        assertEquals(1, b.charges.size)
        assertEquals(2, b.ecritures.size)
    }

    @Test
    fun renvoiApresTroisSecondesPuisAbandon() {
        val b = Banc()
        b.envoyer(unhex(INFOS), 0)
        b.lien.tick(2999)
        assertEquals(1, b.ecritures.size)
        b.lien.tick(3000)
        assertEquals(2, b.ecritures.size)
        assertEquals(b.ecritures[0], b.ecritures[1])
        b.lien.tick(5999)
        assertEquals(2, b.ecritures.size)
        b.lien.tick(6000)
        assertEquals(2, b.ecritures.size)
        assertTrue(b.textes.any { it.contains("abandon") })

        // Après l'abandon, le numéro n'a pas avancé : le prochain envoi repart avec le même numéro.
        b.envoyer(unhex(INFOS), 7000)
        assertEquals(3, b.ecritures.size)
        assertEquals(b.ecritures[0], b.ecritures[2])
    }

    @Test
    fun morceauxEtOctetsParasites() {
        val b = Banc()
        val pkt = unhex(PAQUET_APPAREIL_128)
        b.lien.feed(unhex("001122"), 0)
        b.lien.feed(pkt.copyOfRange(0, 5), 1)
        b.lien.feed(pkt.copyOfRange(5, 15), 2)
        assertEquals(0, b.charges.size)
        b.lien.feed(pkt.copyOfRange(15, pkt.size), 3)
        assertEquals(listOf(REPONSE), b.charges)
    }

    @Test
    fun debutDeParquetCoupeEnDeux() {
        val b = Banc()
        val pkt = unhex(PAQUET_APPAREIL_128)
        b.lien.feed(unhex("0000") + byteArrayOf(0x5A), 0)
        b.lien.feed(pkt.copyOfRange(1, pkt.size), 1)
        assertEquals(listOf(REPONSE), b.charges)
    }

    @Test
    fun parquetParasiteAvantUnVraiParquet() {
        val b = Banc()
        b.recevoir("AABB" + PAQUET_APPAREIL_128, 0)
        assertEquals(listOf(REPONSE), b.charges)
    }

    @Test
    fun mauvaiseSommeDeControleIgnoree() {
        val b = Banc()
        b.recevoir("5AFF18000080000000A55A050900000400000000010203E8", 0)
        assertEquals(0, b.charges.size)
        assertEquals(0, b.ecritures.size)
    }

    @Test
    fun premierPaquetAvecAutreNumeroEstAccepte() {
        val b = Banc()
        b.recevoir(PAQUET_APPAREIL_130, 0)
        assertEquals(listOf(REPONSE), b.charges)
        assertEquals(listOf("5AFF09004000820000"), b.ecritures)
    }

    @Test
    fun fileDAttenteUnSeulPaquetEnVol() {
        val b = Banc()
        b.envoyer(unhex(INFOS), 0)
        b.envoyer(unhex(STATUT), 0)
        assertEquals(1, b.ecritures.size)

        b.recevoir("5AFF09000080000000", 100) // accusé 0 : le premier est acquitté, le second part
        assertEquals(2, b.ecritures.size)
        assertEquals("5AFF20000001000000A55A020200000C0000001A0C1206240C050000FF4D0032", b.ecritures[1])

        b.recevoir("5AFF09004080010000", 200) // accusé 1
        b.lien.tick(100000)
        assertEquals(2, b.ecritures.size)
    }

    @Test
    fun lesNumerosRepartentDeZeroApres127() {
        val b = Banc()
        for (i in 0..127) {
            b.envoyer(unhex(INFOS), i * 10L)
            val accuse = Protocol.buildPacket(128, i, 0, null)
            b.lien.feed(accuse, i * 10L + 5)
        }
        assertEquals(128, b.ecritures.size)
        b.envoyer(unhex(INFOS), 5000)
        assertEquals(129, b.ecritures.size)
        assertEquals(b.ecritures[0], b.ecritures[128])
    }
}
