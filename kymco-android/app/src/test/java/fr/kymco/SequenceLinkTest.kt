package fr.kymco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        // Et nous acquittons sa réponse : accusé 128, avec le numéro du dernier paquet envoyé (0), jamais le prochain (1).
        assertEquals(2, b.ecritures.size)
        assertEquals("5AFF09004000800000", b.ecritures[1])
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
        assertEquals(1, b.charges.size) // traité une seule fois
        assertEquals(3, b.ecritures.size) // mais confirmé de nouveau
        assertEquals(b.ecritures[1], b.ecritures[2])
    }

    @Test
    fun renvoiPuisAutresNumerosPuisAbandon() {
        val b = Banc()
        b.envoyer(unhex(INFOS), 0)
        b.lien.tick(2999)
        assertEquals(1, b.ecritures.size)
        b.lien.tick(3000) // renvoi à l'identique
        assertEquals(2, b.ecritures.size)
        assertEquals(b.ecritures[0], b.ecritures[1])
        b.lien.tick(5999)
        assertEquals(2, b.ecritures.size)
        b.lien.tick(6000) // même message avec le numéro +1
        assertEquals(3, b.ecritures.size)
        assertEquals(1, Protocol.parsePacket(unhex(b.ecritures[2]))!!.seq)
        b.lien.tick(9000) // puis +2
        assertEquals(4, b.ecritures.size)
        assertEquals(2, Protocol.parsePacket(unhex(b.ecritures[3]))!!.seq)
        b.lien.tick(11999)
        assertEquals(4, b.ecritures.size)
        b.lien.tick(12000)
        assertEquals(4, b.ecritures.size)
        assertEquals(1, b.textes.count { it.contains("abandon") })

        // Après l'abandon, le numéro n'a pas avancé : le prochain envoi repart avec le même numéro.
        b.envoyer(unhex(INFOS), 13000)
        assertEquals(5, b.ecritures.size)
        assertEquals(b.ecritures[0], b.ecritures[4])
        // Les autres numéros ne sont essayés qu'une fois par liaison : ensuite, un renvoi puis l'abandon.
        b.lien.tick(16000)
        assertEquals(6, b.ecritures.size)
        b.lien.tick(19000)
        assertEquals(6, b.ecritures.size)
        assertEquals(2, b.textes.count { it.contains("abandon") })
    }

    @Test
    fun autreNumeroRetenuSiLeTableauDeBordLAccepte() {
        val b = Banc()
        b.envoyer(unhex(INFOS), 0)
        b.recevoir("5AFF09000080000000", 10) // accusé 0
        b.envoyer(unhex(STATUT), 1000) // part avec le numéro 1
        b.lien.tick(4000) // renvoi du numéro 1
        b.lien.tick(7000) // essai du numéro 2
        assertEquals(2, Protocol.parsePacket(unhex(b.ecritures.last()))!!.seq)

        b.lien.feed(Protocol.buildPacket(128, 2, 0, null), 7100) // le tableau de bord accuse le numéro 2
        assertTrue(b.textes.any { it.contains("attendait le numéro 2") })
        b.envoyer(unhex(INFOS), 8000)
        assertEquals(3, Protocol.parsePacket(unhex(b.ecritures.last()))!!.seq)
    }

    @Test
    fun accuseSeulNePrendPasLeNumeroDuProchainPaquet() {
        // Précaution : un accusé seul ne prend pas le numéro du prochain paquet (le « 1 » ici), qui doit rester celui du vrai paquet suivant.
        val b = Banc()
        b.envoyer(unhex(INFOS), 0)
        b.recevoir(PAQUET_APPAREIL_128, 100)
        assertEquals(0, Protocol.parsePacket(unhex(b.ecritures[1]))!!.seq)
        b.envoyer(unhex(STATUT), 1000)
        assertEquals(1, Protocol.parsePacket(unhex(b.ecritures[2]))!!.seq)
    }

    @Test
    fun accuseSeulPendantUnEnvoiGardeLeNumeroDuPaquetEnCours() {
        // Comme l'appli d'origine (et l'essai « Démarrage complet » qui a marché) : le 2e paquet part dès l'accusé du 1er.
        val b = Banc()
        b.envoyer(unhex(INFOS), 0)
        b.envoyer(unhex(STATUT), 0)
        b.recevoir("5AFF09004080000000", 50) // accusé 0 (octet de contrôle présent)
        assertEquals(2, b.ecritures.size)
        b.recevoir(PAQUET_APPAREIL_128, 60) // réponse au 1er, pendant que le 2e est en vol
        assertEquals(3, b.ecritures.size)
        val accuse = Protocol.parsePacket(unhex(b.ecritures[2]))!!
        assertEquals(1, accuse.seq)
        assertEquals(128, accuse.ack)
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
        // Rien n'a encore été envoyé : le « dernier numéro envoyé » est celui d'avant 0, soit 127.
        assertEquals(listOf("5AFF0900407F820000"), b.ecritures)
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

    // ---------------------------------------------------------------- Journal : garde-liaison discret, SMS sans contenu

    @Test
    fun messageDiscretEtSaReponseNeSontPasEcritsAuJournal() {
        val b = Banc()
        b.lien.send(unhex(INFOS), Protocol.SESSION_CONTROL, "garde", 0, SequenceLink.Journal.DISCRET)
        b.recevoir(PAQUET_APPAREIL_128, 100)
        assertEquals(listOf(REPONSE), b.charges)
        assertEquals(2, b.ecritures.size)
        assertTrue("rien ne doit être écrit : " + b.textes, b.textes.isEmpty())
    }

    @Test
    fun reponseDiscreteEnDeuxPaquetsResteDiscrete() {
        val b = Banc()
        b.lien.send(unhex(INFOS), Protocol.SESSION_CONTROL, "garde", 0, SequenceLink.Journal.DISCRET)
        // 1) accusé seul du tableau de bord (accusé 0), 2) puis sa réponse (paquet 128)
        b.recevoir("5AFF09004080000000", 50)
        b.recevoir(PAQUET_APPAREIL_128, 100)
        assertEquals(listOf(REPONSE), b.charges)
        assertTrue("rien ne doit être écrit : " + b.textes, b.textes.isEmpty())
        // Un message normal juste après redevient visible, avec sa réponse.
        b.lien.send(unhex(INFOS), Protocol.SESSION_CONTROL, "normal", 200)
        assertTrue(b.textes.any { it.contains("normal") })
        val avant = b.textes.size
        b.recevoir("5AFF09004081010000", 300)
        assertTrue(b.textes.size > avant)
        assertTrue(b.textes.any { it.contains("Accusé de réception reçu pour « normal »") })
    }

    @Test
    fun messageDiscretSansReponseEstSignale() {
        val b = Banc()
        b.lien.send(unhex(INFOS), Protocol.SESSION_CONTROL, "garde", 0, SequenceLink.Journal.DISCRET)
        b.lien.tick(SequenceLink.ACK_TIMEOUT_MS)
        assertTrue(b.textes.any { it.contains("Pas de réponse") && it.contains("garde") })
    }

    @Test
    fun messageSansContenuNEcritPasSesOctets() {
        val b = Banc()
        val secret = Protocol.buildCommand(Protocol.CMD_SMS, Protocol.ATTR_WRITE, Protocol.sms("Marie", "Mot de passe 1234"))
        b.lien.send(secret, Protocol.SESSION_CONTROL, "SMS reçu", 0, SequenceLink.Journal.SANS_CONTENU)
        // Le paquet part bien…
        assertEquals(1, b.ecritures.size)
        assertTrue(b.ecritures[0].contains(Protocol.hex("1234".toByteArray())))
        // …mais le journal n'en montre pas le contenu.
        assertEquals(1, b.textes.size)
        assertTrue(b.textes[0].contains("contenu non écrit"))
        assertFalse(b.textes[0].contains(Protocol.hex("1234".toByteArray())))
    }
}

