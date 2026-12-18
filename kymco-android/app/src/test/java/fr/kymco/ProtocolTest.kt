package fr.kymco

import java.util.Calendar
import java.util.GregorianCalendar
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Les valeurs attendues (en hexadécimal) ont été calculées à part, par un second programme indépendant (Python),
 * à partir de ce qui a été lu dans l'appli d'origine. Voir PROTOCOLE.md.
 */
class ProtocolTest {

    private fun unhex(s: String): ByteArray {
        val out = ByteArray(s.length / 2)
        for (i in out.indices) out[i] = s.substring(2 * i, 2 * i + 2).toInt(16).toByte()
        return out
    }

    private fun hex(b: ByteArray): String = Protocol.hex(b)

    private fun heureEssai(): Calendar = GregorianCalendar(2026, Calendar.DECEMBER, 18, 6, 36, 12)

    @Test
    fun sommeDeControle() {
        assertEquals(0xFA, Protocol.checksum(byteArrayOf(1, 2, 3)))
        assertEquals(0, Protocol.checksum(ByteArray(0)))
    }

    @Test
    fun paquetVide() {
        assertEquals("5AFF09000000000000", hex(Protocol.buildPacket(0, 0, 0, null)))
    }

    @Test
    fun paquetAccuseSeul() {
        assertEquals("5AFF09004003800000", hex(Protocol.buildPacket(3, 128, 0, null)))
    }

    @Test
    fun commandeLireInfos() {
        val cmd = Protocol.buildCommand(Protocol.CMD_DEVICE_INFO, Protocol.ATTR_READ)
        assertEquals("A55A0501000000000000", hex(cmd))
        assertEquals("5AFF14000000000000A55A0501000000000000FB", hex(Protocol.buildPacket(0, 0, 0, cmd)))
    }

    @Test
    fun commandeHeure() {
        val data = Protocol.mobileStatus(heureEssai(), 0, 0, 0xFF, 77, 0)
        val cmd = Protocol.buildCommand(Protocol.CMD_MOBILE_STATUS, Protocol.ATTR_WRITE, data)
        assertEquals("A55A020200000C0000001A0C1206240C050000FF4D00", hex(cmd))
        assertEquals(
            "5AFF20004001820000A55A020200000C0000001A0C1206240C050000FF4D0032",
            hex(Protocol.buildPacket(1, 130, 0, cmd)),
        )
    }

    @Test
    fun jourDeLaSemaine() {
        assertEquals(1, Protocol.dashboardDayOfWeek(Calendar.MONDAY))
        assertEquals(6, Protocol.dashboardDayOfWeek(Calendar.SATURDAY))
        assertEquals(7, Protocol.dashboardDayOfWeek(Calendar.SUNDAY))
    }

    @Test
    fun texteAvecLongueur() {
        assertEquals("030048C3A9", hex(Protocol.lenString("Hé", Charsets.UTF_8)))
        assertEquals("0000", hex(Protocol.lenString("", Charsets.UTF_8)))
        assertEquals("0000", hex(Protocol.lenString(null, Charsets.US_ASCII)))
    }

    @Test
    fun notificationDAppli() {
        val data = Protocol.appNotification("fr.test", "Essai", "Bonjour é")
        val cmd = Protocol.buildCommand(Protocol.CMD_APP_NOTIFICATION, Protocol.ATTR_WRITE, data)
        assertEquals(
            "A55A150200001C000000070066722E74657374050045737361690A00426F6E6A6F757220C3A9",
            hex(cmd),
        )
    }

    @Test
    fun direCompatible() {
        val cmd = Protocol.buildCommand(Protocol.CMD_IS_VERSION_MATCHED, Protocol.ATTR_WRITE, byteArrayOf(1))
        assertEquals("A55A200200000100000001", hex(cmd))
    }

    @Test
    fun lirePaquetDuTableauDeBord() {
        val p = Protocol.parsePacket(unhex("5AFF18000080000000A55A050900000400000000010203E9"))
        assertNotNull(p)
        p!!
        assertEquals(128, p.seq)
        assertEquals(0, p.ack)
        assertTrue(p.checksumOk)
        assertEquals("A55A050900000400000000010203", hex(p.payload))
    }

    @Test
    fun lirePaquetAvecAccuse() {
        val p = Protocol.parsePacket(unhex("5AFF18004080010000A55A050900000400000000010203E9"))
        assertNotNull(p)
        p!!
        assertEquals(128, p.seq)
        assertEquals(1, p.ack)
    }

    @Test
    fun lirePaquetSansContenu() {
        val p = Protocol.parsePacket(unhex("5AFF09004080010000"))
        assertNotNull(p)
        p!!
        assertEquals(128, p.seq)
        assertEquals(1, p.ack)
        assertEquals(0, p.payload.size)
    }

    @Test
    fun mauvaiseSommeDeControle() {
        val p = Protocol.parsePacket(unhex("5AFF18000080000000A55A050900000400000000010203E8"))
        assertNotNull(p)
        assertFalse(p!!.checksumOk)
    }

    @Test
    fun paquetIncoherentRefuse() {
        assertNull(Protocol.parsePacket(unhex("5AFF1900")))
        assertNull(Protocol.parsePacket(unhex("1122090000000000")))
        // longueur annoncée différente de la taille réelle
        assertNull(Protocol.parsePacket(unhex("5AFF0A000000000000")))
    }

    @Test
    fun commandesRecuesParMorceaux() {
        val s = Protocol.CommandStream()
        val cmd = unhex("A55A050900000400000000010203")
        // du bruit, puis la commande coupée en trois morceaux
        assertEquals(0, s.feed(unhex("0102")).size)
        assertEquals(0, s.feed(unhex("A55A0509")).size)
        assertEquals(0, s.feed(unhex("00000400")).size)
        val r = s.feed(unhex("000000" + "00010203"))
        assertEquals(1, r.size)
        assertEquals(0x05, r[0].id)
        assertEquals(0x09, r[0].attr)
        assertArrayEquals(unhex("00010203"), r[0].data)
        assertEquals(14, cmd.size)
    }

    @Test
    fun deuxCommandesDansUnMemeMessage() {
        val s = Protocol.CommandStream()
        val deux = unhex("A55A0509000004000000" + "00010203" + "A55AC5100000000000" + "00")
        val r = s.feed(deux)
        assertEquals(2, r.size)
        assertEquals(0x05, r[0].id)
        assertEquals(0xC5, r[1].id)
        assertEquals(0, r[1].data.size)
    }

    @Test
    fun nomsDeCommandes() {
        assertEquals("DEVICE_INFO", Protocol.commandName(0x05))
        assertEquals("REQUEST_APP_UPDATE_TIME", Protocol.commandName(0xC5))
        assertEquals("inconnue", Protocol.commandName(0x77))
    }
}
