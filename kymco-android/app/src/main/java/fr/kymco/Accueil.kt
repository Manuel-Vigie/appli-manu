package fr.kymco

/** Les grandes familles de tableaux de bord Kymco/Noodoe (comme les range l'appli d'origine). */
enum class TypeTableau { ANCIEN, V1_5, V2_0, INCONNU }

/** Ce que le tableau de bord dit de lui-même dans sa réponse d'accueil. */
class InfoTableau(
    val fwMajeur: Int,
    val fwMineur: Int,
    val protoMajeur: Int,
    val protoMineur: Int,
    val materiel: Int,
    val identifiant: ByteArray,
    val chargeurMajeur: Int?,
    val chargeurMineur: Int?,
    val ressourcesMajeur: Int?,
    val ressourcesMineur: Int?,
) {
    /** Très vieux modèle : l'appli d'origine lui parle autrement (mode usine) : on n'y touche pas. */
    val ancien: Boolean get() = protoMajeur == 0 && protoMineur == 0 && materiel == 0 && fwMajeur < 4

    fun type(): TypeTableau = when {
        ancien -> TypeTableau.ANCIEN
        protoMajeur == 0 && protoMineur == 0 -> TypeTableau.V1_5
        protoMajeur >= 2 -> TypeTableau.V2_0
        else -> TypeTableau.INCONNU
    }

    fun resume(): String {
        val sb = StringBuilder()
        sb.append("Firmware ").append(fwMajeur).append('.').append(fwMineur)
        sb.append("  ·  protocole ").append(protoMajeur).append('.').append(protoMineur)
        sb.append("  ·  matériel ").append(materiel)
        if (chargeurMajeur != null && chargeurMineur != null) sb.append("  ·  chargeur ").append(chargeurMajeur).append('.').append(chargeurMineur)
        if (ressourcesMajeur != null && ressourcesMineur != null) sb.append("  ·  ressources ").append(ressourcesMajeur).append('.').append(ressourcesMineur)
        sb.append("  ·  type ").append(
            when (type()) {
                TypeTableau.ANCIEN -> "ancien"
                TypeTableau.V1_5 -> "1.5"
                TypeTableau.V2_0 -> "2.0"
                TypeTableau.INCONNU -> "inconnu"
            },
        )
        return sb.toString()
    }

    companion object {
        private fun u8(b: ByteArray, i: Int): Int = b[i].toInt() and 0xFF
        private fun u16(b: ByteArray, i: Int): Int = u8(b, i) or (u8(b, i + 1) shl 8)

        /** `charge` = les octets d'infos de la réponse (après l'en-tête de 6 octets). null si trop court. */
        fun lire(charge: ByteArray): InfoTableau? {
            if (charge.size < 12) return null
            val long = charge.size >= 20
            return InfoTableau(
                fwMajeur = u16(charge, 0),
                fwMineur = u16(charge, 2),
                protoMajeur = u8(charge, 4) shr 4,
                protoMineur = u8(charge, 4) and 15,
                materiel = u8(charge, 5),
                identifiant = charge.copyOfRange(6, 12),
                chargeurMajeur = if (long) u16(charge, 12) else null,
                chargeurMineur = if (long) u16(charge, 14) else null,
                ressourcesMajeur = if (long) u16(charge, 16) else null,
                ressourcesMineur = if (long) u16(charge, 18) else null,
            )
        }
    }
}

/**
 * La « prise de contact » de l'appli d'origine : juste après la connexion Bluetooth, elle envoie une demande d'infos
 * dans un ancien format de 5 octets (code 05 + longueur 0) et attend la réponse (code 85) AVANT les paquets
 * « 5A FF… ». Tant que cette étape n'est pas faite, le tableau de bord ne répond pas aux autres messages.
 * Lecture seule : on ne reproduit pas la suite réservée aux anciens modèles (mode usine).
 * Sans Android : testé sur ordinateur.
 */
class Accueil(
    private val write: (ByteArray) -> Unit,
    private val log: (String) -> Unit,
) {
    enum class Etat { PAS_COMMENCE, ATTENTE, FINI, ECHEC }

    companion object {
        val REQUETE: ByteArray = byteArrayOf(0x05, 0, 0, 0, 0)
        const val CODE_REPONSE: Int = 0x85
        const val DELAI_MS = 5000L
        const val ESSAIS_MAX = 3
        private const val LONGUEUR_MAX = 4096
    }

    var etat: Etat = Etat.PAS_COMMENCE
        private set
    var info: InfoTableau? = null
        private set

    private var essais = 0
    private var limite = 0L
    private var tampon = ByteArray(0)

    @Synchronized
    fun demarrer(maintenant: Long) {
        etat = Etat.ATTENTE
        essais = 1
        limite = maintenant + DELAI_MS
        tampon = ByteArray(0)
        log("→ accueil (demande d'infos, ancien format) : " + Protocol.hex(REQUETE))
        write(REQUETE)
    }

    /** À appeler régulièrement : renvoie la demande après 5 s sans réponse, 3 essais en tout. */
    @Synchronized
    fun tick(maintenant: Long) {
        if (etat != Etat.ATTENTE || maintenant < limite) return
        if (essais < ESSAIS_MAX) {
            essais++
            limite = maintenant + DELAI_MS
            log("Pas de réponse à l'accueil : nouvel essai (" + essais + "/" + ESSAIS_MAX + ").")
            write(REQUETE)
        } else {
            etat = Etat.ECHEC
            log("Pas de réponse à l'accueil après " + ESSAIS_MAX + " essais : on tente la suite quand même.")
        }
    }

    /**
     * Donne les octets reçus. Pendant l'accueil, ils sont lus ici ; ce qui reste (ou tout, une fois l'accueil
     * fini ou abandonné) est renvoyé pour la couche « paquets ».
     */
    @Synchronized
    fun feed(data: ByteArray, maintenant: Long): ByteArray {
        if (etat != Etat.ATTENTE) return data
        tampon += data
        if (tampon.size < 5) return ByteArray(0)
        val longueur = (tampon[1].toInt() and 0xFF) or
            ((tampon[2].toInt() and 0xFF) shl 8) or
            ((tampon[3].toInt() and 0xFF) shl 16) or
            ((tampon[4].toInt() and 0xFF) shl 24)
        if (longueur < 0 || longueur > LONGUEUR_MAX) {
            log("← accueil illisible (longueur " + longueur + ") : abandon de " + Protocol.hex(tampon))
            tampon = ByteArray(0)
            return ByteArray(0)
        }
        val total = longueur + 5
        if (tampon.size < total) return ByteArray(0)
        val message = tampon.copyOfRange(0, total)
        val reste = tampon.copyOfRange(total, tampon.size)
        tampon = ByteArray(0)
        log("← accueil : " + Protocol.hex(message))
        if ((message[0].toInt() and 0xFF) != CODE_REPONSE) {
            log("Réponse d'accueil inattendue (code " + Protocol.hex2(message[0].toInt()) + ") : ignorée.")
            return ByteArray(0)
        }
        val lu = if (total > 6) InfoTableau.lire(message.copyOfRange(6, total)) else null
        if (lu == null) {
            log("Réponse d'accueil trop courte pour être lue : on attend.")
            return ByteArray(0)
        }
        info = lu
        etat = Etat.FINI
        log("Accueil réussi. " + lu.resume())
        if (lu.ancien) log("Ancien modèle de tableau de bord : l'appli ne lui envoie rien d'autre.")
        return reste
    }
}
