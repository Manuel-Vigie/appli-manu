package fr.kymco

import java.nio.charset.Charset
import java.util.Calendar

/**
 * Format des messages échangés avec le tableau de bord (voir PROTOCOLE.md).
 * Aucune dépendance à Android : tout est testable sur un ordinateur.
 *
 * Deux couches :
 *  1. le « paquet » (enveloppe : numéros, accusés de réception, somme de contrôle) ;
 *  2. la « commande » (ce qu'on demande au tableau de bord), placée dans la charge du paquet.
 */
object Protocol {
    // --- Paquet ---
    const val PACKET_HEADER_LEN = 9
    const val CONTROL_ACK = 0x40
    const val SESSION_CONTROL = 0x00
    const val SESSION_FILE = 0x01
    const val MAX_PAYLOAD = 11834

    // --- Commande ---
    const val COMMAND_HEADER_LEN = 10
    const val ATTR_READ = 0x01
    const val ATTR_WRITE = 0x02
    const val ATTR_REPLY = 0x08
    const val ATTR_NOTIFY = 0x10

    // Seules commandes que cette appli envoie (volontairement peu : rien qui touche aux réglages d'usine ni au firmware).
    const val CMD_MOBILE_STATUS = 0x02
    const val CMD_DEVICE_INFO = 0x05
    const val CMD_UPDATE_WEATHER = 0x09
    const val CMD_CALL_STATUS = 0x13
    const val CMD_SMS = 0x14
    const val CMD_APP_NOTIFICATION = 0x15
    const val CMD_IS_VERSION_MATCHED = 0x20
    const val CMD_GET_LATEST_STATUS = 0x22
    const val CMD_GET_DIAGNOSTIC_RESULT = 0x23

    /** États d'un appel pour CALL_STATUS (lus dans l'appli d'origine). */
    const val APPEL_ENTRANT = 1
    const val APPEL_FIN_SONNERIE = 2
    const val APPEL_MANQUE = 3

    /** Noms des commandes connues, pour rendre le journal lisible. */
    private val names = mapOf(
        0x02 to "MOBILE_STATUS", 0x03 to "FILE_QUERY", 0x04 to "PREFERENCE_SETTING", 0x05 to "DEVICE_INFO",
        0x06 to "UPDATE_POI", 0x07 to "UPDATE_GROUP_MEMBER", 0x08 to "UPDATE_NAVIGATION", 0x09 to "UPDATE_WEATHER",
        0x0A to "FILE_TRANSFER_NEGOTIATE", 0x0B to "FILE_TRANSFER_CONTROL", 0x0C to "RIDING_STATUS",
        0x0D to "FILE_TRANSFER", 0x0E to "BREATHING_LIGHT", 0x0F to "FACTORY_RESET", 0x10 to "BASIC_FIRMWARE_UPGRADE",
        0x11 to "OQC_DATA_ACCESS", 0x12 to "OQC_TEST", 0x13 to "CALL_STATUS", 0x14 to "SMS", 0x15 to "APP_NOTIFICATION",
        0x16 to "GET_METER_PROFILE", 0x17 to "MUSIC_CTRL_SETTING", 0x18 to "SET_SOS", 0x19 to "RIDING_STATUS_V2",
        0x1A to "SOS_SENT", 0x1B to "OQC_SET_MAINTENANCE_PERIOD", 0x1C to "UPDATE_PLAYER_STATE", 0x1D to "PREFERENCE_EXT",
        0x1E to "MAINTENANCE_PLAN", 0x1F to "OQC_DATA_EXT_ACCESS", 0x20 to "IS_VERSION_MATCHED",
        0x21 to "SUPPORT_ADVANCED_SETTINGS", 0x22 to "GET_LATEST_STATUS", 0x23 to "GET_DIAGNOSTIC_RESULT",
        0x24 to "NEAR_BY_CHARGING_SITE_INFO", 0x25 to "NOTIFY_ERROR", 0x26 to "AAC_ON_SETTING",
        0xC1 to "NOTIFY_RUNNING_CREATION", 0xC2 to "NOTIFY_RIDING", 0xC3 to "NOTIFY_KEY_ON",
        0xC4 to "NOTIFY_OQC_TEST_RESULT", 0xC5 to "REQUEST_APP_UPDATE_TIME", 0xC6 to "UPDATE_BATTERY_DATA",
        0xC7 to "SOS_OPERATION", 0xC8 to "GET_PLAYER_STATUS", 0xC9 to "CHANGE_SETTINGS",
        0xCA to "NOTIFY_RUNNING_CREATION_V20", 0xCB to "NOTIFY_BLOCKING_STATE", 0xCC to "GET_CHARGING_SITES_COUNT_NEAR_BY",
        0xCD to "REQUEST_NAVIGATE_TO_CHARGING_SITE", 0xCE to "NOTIFY_CHARGING_STATE",
    )

    fun commandName(id: Int): String = names[id] ?: "inconnue"

    fun attributeName(attr: Int): String {
        val parts = ArrayList<String>()
        if (attr and ATTR_READ != 0) parts.add("lecture")
        if (attr and ATTR_WRITE != 0) parts.add("écriture")
        if (attr and 0x04 != 0) parts.add("écriture multiple")
        if (attr and ATTR_REPLY != 0) parts.add("réponse")
        if (attr and ATTR_NOTIFY != 0) parts.add("notification")
        return if (parts.isEmpty()) "0x" + hex2(attr) else parts.joinToString("+")
    }

    // ---------------------------------------------------------------- Outils

    fun hex2(v: Int): String = String.format("%02X", v and 0xFF)

    fun hex(b: ByteArray): String {
        val sb = StringBuilder()
        for (x in b) {
            sb.append(hex2(x.toInt()))
        }
        return sb.toString()
    }

    /** Somme de contrôle : complément à 256 de la somme des octets (style iAP2). */
    fun checksum(data: ByteArray): Int {
        var sum = 0
        for (x in data) sum += x.toInt()
        return (-sum) and 0xFF
    }

    private fun u8(b: ByteArray, i: Int): Int = b[i].toInt() and 0xFF

    fun u16le(b: ByteArray, i: Int): Int = u8(b, i) or (u8(b, i + 1) shl 8)

    fun u32le(b: ByteArray, i: Int): Long =
        (u8(b, i).toLong()) or (u8(b, i + 1).toLong() shl 8) or (u8(b, i + 2).toLong() shl 16) or (u8(b, i + 3).toLong() shl 24)

    // ---------------------------------------------------------------- Paquets

    /**
     * Construit un paquet.
     * @param seq numéro du paquet (0 à 127 pour le téléphone)
     * @param ack numéro du dernier paquet reçu du tableau de bord (0 si aucun) ; > 0 => octet de contrôle « accusé »
     */
    fun buildPacket(seq: Int, ack: Int, session: Int, payload: ByteArray?): ByteArray {
        val plen = payload?.size ?: 0
        val total = if (plen > 0) plen + 10 else 9
        val out = ByteArray(total)
        out[0] = 0x5A
        out[1] = 0xFF.toByte()
        out[2] = (total and 0xFF).toByte()
        out[3] = ((total shr 8) and 0xFF).toByte()
        out[4] = (if (ack > 0) CONTROL_ACK else 0).toByte()
        out[5] = seq.toByte()
        out[6] = ack.toByte()
        out[7] = session.toByte()
        out[8] = 0
        if (payload != null && plen > 0) {
            System.arraycopy(payload, 0, out, PACKET_HEADER_LEN, plen)
            out[total - 1] = checksum(payload).toByte()
        }
        return out
    }

    class Packet(
        val control: Int,
        val seq: Int,
        /** Numéro d'accusé ; 0 si l'octet de contrôle ne porte pas « accusé » (comme l'appli d'origine). */
        val ack: Int,
        val session: Int,
        val payload: ByteArray,
        val checksumOk: Boolean,
    )

    /** Lit un paquet complet (déjà découpé à la bonne longueur). Renvoie null s'il est impossible. */
    fun parsePacket(p: ByteArray): Packet? {
        if (p.size < PACKET_HEADER_LEN) return null
        if (u8(p, 0) != 0x5A || u8(p, 1) != 0xFF) return null
        val total = u16le(p, 2)
        if (total != p.size) return null
        val control = u8(p, 4)
        val seq = u8(p, 5)
        val ack = if (control == CONTROL_ACK) u8(p, 6) else 0
        val session = u8(p, 7)
        if (total <= PACKET_HEADER_LEN + 1) {
            return Packet(control, seq, ack, session, ByteArray(0), true)
        }
        val payload = p.copyOfRange(PACKET_HEADER_LEN, total - 1)
        val ok = checksum(payload) == u8(p, total - 1)
        return Packet(control, seq, ack, session, payload, ok)
    }

    // ---------------------------------------------------------------- Commandes

    fun buildCommand(id: Int, attr: Int, data: ByteArray = ByteArray(0)): ByteArray {
        val out = ByteArray(COMMAND_HEADER_LEN + data.size)
        out[0] = 0xA5.toByte()
        out[1] = 0x5A
        out[2] = id.toByte()
        out[3] = attr.toByte()
        out[4] = 0
        out[5] = 0
        val n = data.size
        out[6] = (n and 0xFF).toByte()
        out[7] = ((n shr 8) and 0xFF).toByte()
        out[8] = ((n shr 16) and 0xFF).toByte()
        out[9] = ((n shr 24) and 0xFF).toByte()
        System.arraycopy(data, 0, out, COMMAND_HEADER_LEN, n)
        return out
    }

    /** `statut` : code de réponse lu dans l'en-tête (octets 4 et 5) ; 0 = réussi. Pour nos propres envois il vaut toujours 0. */
    class Command(val id: Int, val attr: Int, val data: ByteArray, val statut: Int = 0) {
        override fun toString(): String =
            "commande 0x" + hex2(id) + " " + commandName(id) + " (" + attributeName(attr) + ") données=" +
                (if (data.isEmpty()) "aucune" else hex(data))
    }

    /** Remet bout à bout les morceaux reçus et en sort les commandes complètes. */
    class CommandStream {
        private var buf = ByteArray(0)

        fun feed(data: ByteArray): List<Command> {
            buf += data
            val result = ArrayList<Command>()
            while (true) {
                // Cherche le début « A5 5A ».
                var start = -1
                var i = 0
                while (i + 1 < buf.size) {
                    if (u8(buf, i) == 0xA5 && u8(buf, i + 1) == 0x5A) {
                        start = i
                        break
                    }
                    i++
                }
                if (start < 0) {
                    // Garde au plus le dernier octet (peut être un début « A5 » coupé en deux).
                    buf = if (buf.isNotEmpty() && u8(buf, buf.size - 1) == 0xA5) byteArrayOf(0xA5.toByte()) else ByteArray(0)
                    break
                }
                if (start > 0) buf = buf.copyOfRange(start, buf.size)
                if (buf.size < COMMAND_HEADER_LEN) break
                val len = u32le(buf, 6)
                if (len < 0 || len > MAX_PAYLOAD) {
                    // Longueur absurde : on saute ce faux début.
                    buf = buf.copyOfRange(2, buf.size)
                    continue
                }
                val total = COMMAND_HEADER_LEN + len.toInt()
                if (buf.size < total) break
                result.add(Command(u8(buf, 2), u8(buf, 3), buf.copyOfRange(COMMAND_HEADER_LEN, total), u8(buf, 4) or (u8(buf, 5) shl 8)))
                buf = buf.copyOfRange(total, buf.size)
            }
            return result
        }
    }

    // ---------------------------------------------------------------- Contenus

    /** Texte précédé de sa longueur sur 2 octets (petit-boutiste). Vide => 00 00. */
    fun lenString(text: String?, charset: Charset): ByteArray {
        if (text == null || text.isEmpty()) return byteArrayOf(0, 0)
        val b = text.toByteArray(charset)
        val out = ByteArray(2 + b.size)
        out[0] = (b.size and 0xFF).toByte()
        out[1] = ((b.size shr 8) and 0xFF).toByte()
        System.arraycopy(b, 0, out, 2, b.size)
        return out
    }

    /** Numérotation des jours du tableau de bord : lundi = 1 … dimanche = 7. */
    fun dashboardDayOfWeek(calendarDay: Int): Int = if (calendarDay == Calendar.SUNDAY) 7 else calendarDay - 1

    /** Heure sur 7 octets : année-2000, mois, jour, heure, minute, seconde, jour de la semaine. */
    fun timeSyncData(c: Calendar): ByteArray = byteArrayOf(
        (c.get(Calendar.YEAR) - 2000).toByte(),
        (c.get(Calendar.MONTH) + 1).toByte(),
        c.get(Calendar.DAY_OF_MONTH).toByte(),
        c.get(Calendar.HOUR_OF_DAY).toByte(),
        c.get(Calendar.MINUTE).toByte(),
        c.get(Calendar.SECOND).toByte(),
        dashboardDayOfWeek(c.get(Calendar.DAY_OF_WEEK)).toByte(),
    )

    /** « État du téléphone » : l'heure + 5 octets (GPS, Internet, précision GPS, batterie du téléphone, cartes). 0xFF = inconnu. */
    fun mobileStatus(c: Calendar, gps: Int, internet: Int, gpsAccuracy: Int, battery: Int, map: Int): ByteArray {
        val t = timeSyncData(c)
        val out = ByteArray(t.size + 5)
        System.arraycopy(t, 0, out, 0, t.size)
        out[t.size] = gps.toByte()
        out[t.size + 1] = internet.toByte()
        out[t.size + 2] = gpsAccuracy.toByte()
        out[t.size + 3] = battery.toByte()
        out[t.size + 4] = map.toByte()
        return out
    }

    /** SMS : expéditeur puis texte du message (UTF-8, chacun précédé de sa longueur). */
    fun sms(expediteur: String, message: String): ByteArray {
        val a = lenString(expediteur, Charsets.UTF_8)
        val b = lenString(message, Charsets.UTF_8)
        return a + b
    }

    /** État d'un appel : 1 octet d'état (voir APPEL_*), puis le nom ou le numéro de l'appelant (UTF-8). */
    fun etatAppel(statut: Int, appelant: String): ByteArray {
        val a = lenString(appelant, Charsets.UTF_8)
        val out = ByteArray(1 + a.size)
        out[0] = statut.toByte()
        System.arraycopy(a, 0, out, 1, a.size)
        return out
    }

    /** Notification d'appli : identifiant (ASCII), nom de l'appli, texte (UTF-8). */
    fun appNotification(appId: String, appName: String, text: String): ByteArray {
        val a = lenString(appId, Charsets.US_ASCII)
        val b = lenString(appName, Charsets.UTF_8)
        val c = lenString(text, Charsets.UTF_8)
        val out = ByteArray(a.size + b.size + c.size)
        System.arraycopy(a, 0, out, 0, a.size)
        System.arraycopy(b, 0, out, a.size, b.size)
        System.arraycopy(c, 0, out, a.size + b.size, c.size)
        return out
    }
}
