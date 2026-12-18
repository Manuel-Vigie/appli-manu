package fr.kymco

/**
 * Couche « paquets » : numérote les paquets envoyés, attend l'accusé de réception du tableau de bord (3 s, un seul renvoi),
 * accuse réception de ce que le tableau de bord envoie, et remet les charges reçues à la couche « commandes ».
 *
 * Reproduit le comportement lu dans l'appli d'origine (voir PROTOCOLE.md) :
 *  - nos numéros vont de 0 à 127 et n'avancent qu'après l'accusé de réception ;
 *  - ceux du tableau de bord vont de 128 à 255 ;
 *  - un paquet avec charge reçu au bon numéro est acquitté soit dans notre prochain paquet, soit par un paquet « accusé » seul.
 *
 * Écart volontaire (V5) : notre accusé de réception SEUL porte le numéro du dernier paquet déjà envoyé (celui en cours s'il y en
 * a un, comme l'appli d'origine), jamais celui du prochain. C'est une précaution : on a soupçonné qu'un accusé seul portant le
 * numéro du prochain paquet faisait ignorer ce paquet, mais l'essai du 18/12/2026 a montré que la vraie cause était autre
 * (« Compatible » doit partir en premier, voir MainActivity). Cette règle a marché sur le vrai scooter.
 *
 * Aucune dépendance à Android : les écritures, les messages et l'horloge sont fournis de l'extérieur.
 */
class SequenceLink(
    private val write: (ByteArray) -> Unit,
    private val onPayload: (ByteArray) -> Unit,
    private val log: (String) -> Unit,
) {
    companion object {
        const val ACK_TIMEOUT_MS = 3000L

        /** Si rien ne répond après le renvoi : on essaie les numéros « +1 » puis « +2 » (même message sûr), une seule fois par liaison. */
        private val AUTRES_NUMEROS = intArrayOf(1, 2)
    }

    private class Pending(val payload: ByteArray, val session: Int, val tag: String) {
        var retried = false
        var essai = -1
        var wireSeq = 0
        var sentAt = 0L
    }

    private var sendIdx = 0
    private var expectedRecv = 128
    private var lastRecv = 0
    private var ackIdx = 0
    private val queue = ArrayDeque<Pending>()
    private var sending: Pending? = null
    private var buf = ByteArray(0)
    private var autresNumerosEssayes = false

    /** Met un message en file d'attente ; il part dès que le précédent est acquitté. */
    @Synchronized
    fun send(payload: ByteArray, session: Int, tag: String, nowMs: Long) {
        queue.addLast(Pending(payload, session, tag))
        if (sending == null) sendNext(nowMs)
    }

    /** À appeler régulièrement (toutes les ~500 ms) pour gérer l'attente des accusés de réception. */
    @Synchronized
    fun tick(nowMs: Long) {
        val s = sending ?: return
        if (nowMs - s.sentAt < ACK_TIMEOUT_MS) return
        if (!s.retried) {
            s.retried = true
            log("Pas de réponse à « " + s.tag + " » : nouvel envoi.")
            transmit(s, nowMs)
        } else if (!autresNumerosEssayes && s.essai + 1 < AUTRES_NUMEROS.size) {
            s.essai += 1
            log("Pas de réponse à « " + s.tag + " » : essai avec le numéro de paquet +" + AUTRES_NUMEROS[s.essai] +
                " (au cas où le tableau de bord en attendrait un autre).")
            transmit(s, nowMs)
        } else {
            log("Pas de réponse du tableau de bord à « " + s.tag + " » : abandon.")
            if (s.essai >= 0) autresNumerosEssayes = true
            sending = null
            sendNext(nowMs)
        }
    }

    /** Octets arrivés du tableau de bord (par morceaux quelconques). */
    @Synchronized
    fun feed(data: ByteArray, nowMs: Long) {
        buf += data
        while (true) {
            val start = findLead(buf)
            if (start < 0) {
                buf = if (buf.isNotEmpty() && (buf[buf.size - 1].toInt() and 0xFF) == 0x5A) byteArrayOf(0x5A) else ByteArray(0)
                return
            }
            if (start > 0) {
                log("Octets ignorés avant un paquet : " + start)
                buf = buf.copyOfRange(start, buf.size)
            }
            if (buf.size < Protocol.PACKET_HEADER_LEN) return
            val total = Protocol.u16le(buf, 2)
            if (total < Protocol.PACKET_HEADER_LEN || total > Protocol.MAX_PAYLOAD + 10) {
                log("Longueur de paquet invalide : " + total)
                buf = buf.copyOfRange(1, buf.size)
                continue
            }
            if (buf.size < total) return
            val raw = buf.copyOfRange(0, total)
            buf = buf.copyOfRange(total, buf.size)
            handle(raw, nowMs)
        }
    }

    // -----------------------------------------------------------------------------------------

    private fun findLead(b: ByteArray): Int {
        var i = 0
        while (i + 1 < b.size) {
            if ((b[i].toInt() and 0xFF) == 0x5A && (b[i + 1].toInt() and 0xFF) == 0xFF) return i
            i++
        }
        return -1
    }

    private fun handle(raw: ByteArray, nowMs: Long) {
        val p = Protocol.parsePacket(raw)
        if (p == null) {
            log("Paquet illisible : " + Protocol.hex(raw))
            return
        }
        log("← paquet n°" + p.seq + (if (p.control == Protocol.CONTROL_ACK) " (accuse " + p.ack + ")" else "") +
            (if (p.payload.isEmpty()) " sans contenu" else " : " + Protocol.hex(p.payload)) +
            " [en-tête " + Protocol.hex(raw.copyOfRange(0, Protocol.PACKET_HEADER_LEN)) + "]")
        if (!p.checksumOk) {
            log("Somme de contrôle fausse : paquet ignoré.")
            return
        }

        // Accusé de réception de notre paquet en cours. (Comme l'appli d'origine : l'accusé 0 sert aussi quand l'octet de contrôle est à 0.)
        val cur = sending
        if (cur != null && p.ack == cur.wireSeq) {
            log("Accusé de réception reçu pour « " + cur.tag + " ».")
            if (cur.essai >= 0) log("Le tableau de bord attendait le numéro " + cur.wireSeq + " : on continue à partir de là.")
            sendIdx = (cur.wireSeq + 1) % 128
            sending = null
        }

        var needAck = false
        if (p.payload.isNotEmpty()) {
            if (p.seq == lastRecv) {
                log("Même paquet reçu une deuxième fois : on le confirme de nouveau, sans le traiter.")
                needAck = true
            } else {
                if (lastRecv == 0 && p.seq != expectedRecv) {
                    // Premier paquet du tableau de bord : on s'aligne sur son numéro (l'appli d'origine l'aurait refusé).
                    log("Premier paquet du tableau de bord : numéro " + p.seq + " au lieu de " + expectedRecv + ", on s'aligne.")
                    expectedRecv = p.seq
                }
                if (p.seq == expectedRecv) {
                    lastRecv = p.seq
                    ackIdx = p.seq
                    expectedRecv += 1
                    if (expectedRecv > 255) expectedRecv = 128
                    needAck = true
                    onPayload(p.payload)
                } else {
                    log("Numéro de paquet inattendu : attendu " + expectedRecv + ", reçu " + p.seq + ".")
                }
            }
        }

        if (needAck && (queue.isEmpty() || sending != null)) sendAckOnly()
        if (sending == null) sendNext(nowMs)
    }

    private fun sendAckOnly() {
        // Numéro du dernier paquet déjà envoyé (en cours, sinon le précédent) : jamais le prochain (voir l'en-tête).
        val s = sending
        val seq = if (s != null) s.wireSeq else (sendIdx + 127) % 128
        val pkt = Protocol.buildPacket(seq, ackIdx, Protocol.SESSION_CONTROL, null)
        log("→ accusé de réception du paquet " + ackIdx + " (numéro " + seq + ") [en-tête " + Protocol.hex(pkt) + "]")
        write(pkt)
    }

    private fun sendNext(nowMs: Long) {
        if (queue.isEmpty()) return
        val next = queue.removeFirst()
        sending = next
        transmit(next, nowMs)
    }

    private fun transmit(s: Pending, nowMs: Long) {
        val seq = if (s.essai >= 0) (sendIdx + AUTRES_NUMEROS[s.essai]) % 128 else sendIdx
        s.wireSeq = seq
        val pkt = Protocol.buildPacket(seq, ackIdx, s.session, s.payload)
        s.sentAt = nowMs
        log("→ « " + s.tag + " » paquet n°" + seq + " : " + Protocol.hex(pkt))
        write(pkt)
    }
}
