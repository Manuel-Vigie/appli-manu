package fr.kymco

import java.security.MessageDigest

/**
 * Envoi d'une « création » (une page d'écran) au tableau de bord, et retour à l'écran d'origine.
 * Les formats viennent de la lecture de l'appli d'origine (voir PROTOCOLE.md, « Envoi d'une page »).
 *
 * GARDE-FOUS (voulus, et vérifiés par les tests) :
 *  - le seul emplacement possible est l'écran « météo » (0x0300) : aucune fonction d'ici ne prend d'emplacement en paramètre ;
 *  - jamais de « remise à zéro » (attribut 5), jamais d'emplacement « firmware » (0x0800), jamais de commande d'usine ou de mise à jour ;
 *  - rien ne part tout seul : c'est l'écran « Météo » qui démarre l'envoi, après une confirmation de Manuel ;
 *  - seuls des fichiers `<MD5>.png|jpg|cfg` dont le nom est bien l'empreinte du contenu sont acceptés (voir [Creation.verifier]).
 *
 * Aucune dépendance à Android : les envois, l'horloge et le journal sont fournis de l'extérieur.
 */
object Transfert {
    const val CMD_NEGOCIATION = 0x0A
    const val CMD_CONTROLE = 0x0B
    const val CMD_DONNEES = 0x0D

    /** Seul emplacement possible : l'écran « météo ». */
    const val EMPLACEMENT_METEO = 0x0300

    private const val TYPE_FICHIER = 2

    /** Ce qu'on demande dans la « négociation ». Pas de 5 (remise à zéro) : il n'existe pas ici. */
    enum class Attribut(val code: Int) { DEBUT(1), SUITE(2), FIN(3), SUPPRIMER(4), ANNULER(6) }

    /** Ce qu'on demande dans le « contrôle » d'un fichier. */
    enum class Operation(val code: Int) { ENVOYER(1), TERMINER(2) }

    /** Taille des morceaux de données : celle de l'appli d'origine (multiple de 4, tient dans un paquet de 11 834 octets). */
    const val MORCEAU = 11_816

    /** Code « réussi » dans l'en-tête d'une réponse, et quelques erreurs connues (lues dans l'appli d'origine). */
    const val REPONSE_REUSSI = 0
    const val REPONSE_INTROUVABLE = 2
    const val REPONSE_EXISTE_DEJA = 21
    const val REPONSE_DONNEES_INCORRECTES = 8

    fun nomReponse(statut: Int): String = when (statut) {
        0 -> "réussi"
        1 -> "plus de mémoire"
        2 -> "introuvable"
        3 -> "non pris en charge"
        4 -> "état incorrect"
        6 -> "longueur incorrecte"
        8 -> "données incorrectes"
        10 -> "délai dépassé"
        13 -> "occupé"
        14 -> "erreur de l'appareil"
        15 -> "erreur de suppression"
        16 -> "annulé"
        21 -> "existe déjà"
        23 -> "numéro incorrect"
        24 -> "données abîmées"
        25 -> "le scooter roule"
        else -> "code $statut"
    }

    private fun put16(b: ByteArray, i: Int, v: Int) {
        b[i] = (v and 0xFF).toByte()
        b[i + 1] = ((v shr 8) and 0xFF).toByte()
    }

    private fun put32(b: ByteArray, i: Int, v: Int) {
        b[i] = (v and 0xFF).toByte()
        b[i + 1] = ((v shr 8) and 0xFF).toByte()
        b[i + 2] = ((v shr 16) and 0xFF).toByte()
        b[i + 3] = ((v shr 24) and 0xFF).toByte()
    }

    private fun get16(b: ByteArray, i: Int): Int = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)

    private fun get32(b: ByteArray, i: Int): Int =
        (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8) or
            ((b[i + 2].toInt() and 0xFF) shl 16) or ((b[i + 3].toInt() and 0xFF) shl 24)

    /** 32 caractères hexadécimaux -> 16 octets ; texte vide -> 16 zéros ; autre chose -> erreur. */
    fun empreinteEnOctets(hex: String): ByteArray {
        val out = ByteArray(16)
        if (hex.isEmpty()) return out
        require(hex.length == 32) { "empreinte : 32 caractères attendus" }
        for (i in 0 until 16) {
            val h = Character.digit(hex[2 * i], 16)
            val l = Character.digit(hex[2 * i + 1], 16)
            require(h >= 0 && l >= 0) { "empreinte : caractère incorrect" }
            out[i] = ((h shl 4) or l).toByte()
        }
        return out
    }

    /**
     * Message « négociation » (0x0A), 27 octets : tâche, type (fichier), emplacement (météo, toujours),
     * taille totale, attribut, empreinte du fichier de configuration (ou 16 zéros).
     */
    fun negociation(tache: Int, attribut: Attribut, tailleTotale: Int, contenuId: String): ByteArray {
        require(tache in 1..0xFFFF) { "numéro de tâche incorrect" }
        require(tailleTotale >= 0) { "taille incorrecte" }
        val out = ByteArray(27)
        put16(out, 0, tache)
        put16(out, 2, TYPE_FICHIER)
        put16(out, 4, EMPLACEMENT_METEO)
        put32(out, 6, tailleTotale)
        out[10] = attribut.code.toByte()
        val id = empreinteEnOctets(contenuId)
        System.arraycopy(id, 0, out, 11, 16)
        return out
    }

    /**
     * Message « contrôle de fichier » (0x0B) : tâche, opération, numéro de transfert, empreinte MD5, CRC32 du fichier entier,
     * taille, nom du fichier (ASCII, précédé de sa longueur sur 2 octets).
     */
    fun controle(tache: Int, operation: Operation, idFichier: Int, f: FichierCreation): ByteArray {
        require(tache in 1..0xFFFF) { "numéro de tâche incorrect" }
        require(idFichier in 0..0xFFFF) { "numéro de transfert incorrect" }
        val nom = f.nom.toByteArray(Charsets.US_ASCII)
        val out = ByteArray(32 + nom.size)
        put16(out, 0, tache)
        put16(out, 2, operation.code)
        put16(out, 4, idFichier)
        System.arraycopy(empreinteEnOctets(f.md5), 0, out, 6, 16)
        put32(out, 22, f.crc32.toInt())
        put32(out, 26, f.octets.size)
        put16(out, 30, nom.size)
        System.arraycopy(nom, 0, out, 32, nom.size)
        return out
    }

    /** Message « données » (0x0D) : tâche, numéro de transfert, 1, puis un morceau du fichier. */
    fun donnees(tache: Int, idFichier: Int, f: FichierCreation, debut: Int, fin: Int): ByteArray {
        require(debut in 0..fin && fin <= f.octets.size) { "morceau incorrect" }
        val n = fin - debut
        val out = ByteArray(6 + n)
        put16(out, 0, tache)
        put16(out, 2, idFichier)
        put16(out, 4, 1)
        System.arraycopy(f.octets, debut, out, 6, n)
        return out
    }

    /**
     * Réponse à une négociation. Les données commencent par 2 octets de code (0 = réussi), puis la tâche (2 octets),
     * puis l'attribut auquel le scooter répond (1 octet). Vérifié sur un vrai CV3 le 21/12/2026 : `0000 0200 01`
     * = code 0, tâche 2, attribut 1 (début). null si trop courte.
     */
    class ReponseNegociation(val tache: Int, val attribut: Int)

    fun lireNegociation(data: ByteArray): ReponseNegociation? =
        if (data.size < 5) null else ReponseNegociation(get16(data, 2), data[4].toInt() and 0xFF)

    /**
     * Réponse à un contrôle : 2 octets de code, puis tâche, numéro de transfert (2 octets chacun) et nombre d'octets
     * déjà reçus par le scooter (4 octets). Même habillage que la négociation (lu dans l'appli d'origine : tâche en 2,
     * numéro en 4, octets reçus en 6 ; pas encore vu sur le scooter). null si trop courte.
     */
    class ReponseControle(val tache: Int, val idFichier: Int, val recu: Int)

    fun lireControle(data: ByteArray): ReponseControle? =
        if (data.size < 10) null else ReponseControle(get16(data, 2), get16(data, 4), get32(data, 6))

    /** Code de la réponse : celui de l'en-tête s'il n'est pas nul, sinon celui qui ouvre les données. */
    fun codeReponse(c: Protocol.Command): Int =
        if (c.statut != 0) c.statut else if (c.data.size >= 2) get16(c.data, 0) else 0
}

/** Un fichier de la création : nom `<MD5>.<extension>` et contenu. */
class FichierCreation(val nom: String, val octets: ByteArray) {
    val md5: String = if (nom.length >= 32) nom.substring(0, 32) else ""

    /**
     * CRC32 tel que le scooter l'attend : sur le fichier complété par des zéros jusqu'à un multiple de 4 octets
     * (trouvé pour les flèches du guidage en V38, [Guidage.crcScooter]). Jusqu'à la V40, la page météo partait avec le
     * CRC du fichier seul : refusée à la fin du premier fichier (« plus de mémoire »).
     */
    val crc32: Long by lazy { Guidage.crcScooter(octets) }

    val estConfig: Boolean get() = nom.endsWith(".cfg")
}

/** Une création complète : les images d'abord, le fichier de configuration (.cfg) en dernier. */
class Creation private constructor(val fichiers: List<FichierCreation>, val config: FichierCreation) {
    val tailleTotale: Int = fichiers.sumOf { it.octets.size }

    companion object {
        private const val TAILLE_MAX = 1_500_000
        private const val FICHIERS_MAX = 40
        private val NOM = Regex("^[0-9a-f]{32}\\.(cfg|png|jpg)$")
        private val NOM_IMAGE = Regex("[0-9a-f]{32}\\.(?:png|jpg)")
        private val NOM_WIDGET = Regex("\"name\"\\s*:\\s*\"([A-Za-z]+)\"")
        private val WIDGETS_PERMIS = setOf(
            "BackgroundWidget", "ConditionTextWidget", "TemperatureWidget", "ForecastWidget", "WeatherConditionWidget",
        )

        private fun md5(octets: ByteArray): String {
            val d = MessageDigest.getInstance("MD5").digest(octets)
            val sb = StringBuilder()
            for (b in d) sb.append(String.format("%02x", b.toInt() and 0xFF))
            return sb.toString()
        }

        /** Texte de l'erreur si la liste n'est pas une création acceptable, sinon null. */
        fun verifier(fichiers: List<FichierCreation>): String? {
            if (fichiers.isEmpty()) return "Aucun fichier."
            if (fichiers.size > FICHIERS_MAX) return "Trop de fichiers."
            if (fichiers.sumOf { it.octets.size } > TAILLE_MAX) return "Création trop grosse."
            for (f in fichiers) {
                if (!NOM.matches(f.nom)) return "Nom de fichier refusé : " + f.nom
                if (f.octets.isEmpty()) return "Fichier vide : " + f.nom
                if (md5(f.octets) != f.md5) return "Le nom ne correspond pas au contenu : " + f.nom
            }
            if (fichiers.toSet().size != fichiers.size || fichiers.map { it.nom }.toSet().size != fichiers.size) return "Fichiers en double."
            val configs = fichiers.filter { it.estConfig }
            if (configs.size != 1) return "Il faut exactement un fichier de configuration."
            val texte = String(configs[0].octets, Charsets.UTF_8)
            val cites = NOM_IMAGE.findAll(texte).map { it.value }.toSet()
            val images = fichiers.filter { !it.estConfig }.map { it.nom }.toSet()
            if (cites != images) return "La liste d'images de la configuration ne correspond pas aux fichiers."
            for (m in NOM_WIDGET.findAll(texte)) {
                if (m.groupValues[1] !in WIDGETS_PERMIS) return "Élément de page non prévu : " + m.groupValues[1]
            }
            return null
        }

        /** Construit la création (images en premier, configuration en dernier) ou renvoie null si [verifier] refuse. */
        fun creer(fichiers: List<FichierCreation>): Creation? {
            if (verifier(fichiers) != null) return null
            val cfg = fichiers.first { it.estConfig }
            return Creation(fichiers.filter { !it.estConfig } + cfg, cfg)
        }
    }
}

/**
 * Déroulement d'un envoi (ou d'une suppression) de création, étape par étape, comme l'appli d'origine :
 *  négociation « début » -> pour chaque fichier : contrôle, données par morceaux, contrôle « terminé »
 *  -> négociation « fin ». Un message « suite » part toutes les 10 s pour garder la tâche ouverte.
 *  Retour à l'écran d'origine : négociation « supprimer ».
 *
 * Tout doit être appelé depuis un seul fil (le fil principal de l'appli). Ne fait rien tout seul : [demarrer] doit être appelé.
 */
class EnvoiCreation(
    /** (commande, canal, données, étiquette) : met un message en file d'envoi. */
    private val envoyer: (Int, Int, ByteArray, String) -> Unit,
    /** Vrai quand plus aucun paquet n'attend d'être envoyé ou acquitté. */
    private val lienLibre: () -> Boolean,
    private val journal: (String) -> Unit,
    /** Appelé une seule fois à la fin, avec le résultat et une phrase simple. */
    private val fini: (Resultat, String) -> Unit,
) {
    enum class Mode { INSTALLER, SUPPRIMER }
    enum class Resultat { REUSSI, ECHEC, ANNULE, RIEN_A_SUPPRIMER }
    enum class Etat { INACTIF, DEMARRAGE, CONTROLE, DONNEES, FIN_FICHIER, FIN, ANNULATION, TERMINE }

    companion object {
        const val DELAI_REPONSE_MS = 20_000L
        const val INTERVALLE_SUITE_MS = 10_000L
        const val DELAI_ANNULATION_MS = 5_000L
        const val BLOCAGE_MS = 40_000L
        private var compteurTache = 0
    }

    var etat: Etat = Etat.INACTIF
        private set
    var mode: Mode = Mode.INSTALLER
        private set

    /** Octets de données déjà partis, et total à envoyer (pour la barre d'avancement). */
    var envoyes: Int = 0
        private set
    var total: Int = 0
        private set

    private var creation: Creation? = null
    private var tache = 0
    private var index = 0
    private var idFichier = 0
    private var position = 0
    private var limite = 0L
    private var prochaineSuite = 0L
    private var dernierProgres = 0L
    private var envoyesAvantFichier = 0

    fun enCours(): Boolean = etat != Etat.INACTIF && etat != Etat.TERMINE

    private val contenuId: String get() = creation?.config?.md5 ?: ""

    /** Démarre. Renvoie une phrase d'erreur si la création est refusée ou si un envoi est déjà en cours, sinon null. */
    fun demarrer(m: Mode, c: Creation?, maintenant: Long): String? {
        if (enCours()) return "Un envoi est déjà en cours."
        if (m == Mode.INSTALLER && c == null) return "Création absente."
        mode = m
        creation = if (m == Mode.INSTALLER) c else null
        compteurTache += 1
        tache = (compteurTache % 0xFFFF) + 1
        index = 0
        position = 0
        envoyes = 0
        envoyesAvantFichier = 0
        total = creation?.tailleTotale ?: 0
        dernierProgres = maintenant
        etat = Etat.DEMARRAGE
        limite = maintenant + DELAI_REPONSE_MS
        if (m == Mode.INSTALLER) {
            journal("Envoi de la page : début (tâche " + tache + ", " + creation!!.fichiers.size + " fichiers, " + total + " octets).")
            envoyer(Transfert.CMD_NEGOCIATION, Protocol.SESSION_CONTROL,
                Transfert.negociation(tache, Transfert.Attribut.DEBUT, total, contenuId), "Page météo : début")
        } else {
            journal("Retour à l'écran d'origine : demande envoyée (tâche " + tache + ").")
            envoyer(Transfert.CMD_NEGOCIATION, Protocol.SESSION_CONTROL,
                Transfert.negociation(tache, Transfert.Attribut.SUPPRIMER, 0, ""), "Écran d'origine : supprimer la page")
        }
        return null
    }

    /** Demande d'arrêt par Manuel. */
    fun annuler(maintenant: Long) {
        if (!enCours() || etat == Etat.ANNULATION) return
        if (mode == Mode.SUPPRIMER) {
            // Rien à annuler côté scooter : la demande est déjà partie, on n'attend plus la réponse.
            terminer(Resultat.ANNULE, "Arrêté. Le scooter a peut-être quand même reçu la demande.")
            return
        }
        journal("Envoi de la page : arrêt demandé.")
        etat = Etat.ANNULATION
        limite = maintenant + DELAI_ANNULATION_MS
        envoyer(Transfert.CMD_NEGOCIATION, Protocol.SESSION_CONTROL,
            Transfert.negociation(tache, Transfert.Attribut.ANNULER, total, contenuId), "Page météo : annuler")
    }

    /** À appeler souvent (toutes les 500 ms au moins, et à chaque accusé de réception). */
    fun pomper(maintenant: Long) {
        if (!enCours()) return
        if (maintenant > limite && etat != Etat.DONNEES) {
            if (etat == Etat.ANNULATION) {
                terminer(Resultat.ANNULE, "Arrêté.")
            } else {
                // Au tout début aussi : le scooter a peut-être accepté l'envoi sans que nous l'ayons compris.
                echec("Le scooter ne répond plus (délai dépassé).", annulerAussiAuDebut = true)
            }
            return
        }
        if (etat == Etat.DONNEES) {
            if (maintenant - dernierProgres > BLOCAGE_MS) {
                echec("L'envoi est bloqué (aucun avancement pendant 40 s).")
                return
            }
            if (maintenant >= prochaineSuite) suite(maintenant)
            pomperDonnees(maintenant)
        } else if (etat == Etat.CONTROLE || etat == Etat.FIN_FICHIER) {
            if (maintenant >= prochaineSuite) suite(maintenant)
        }
    }

    private fun suite(maintenant: Long) {
        prochaineSuite = maintenant + INTERVALLE_SUITE_MS
        envoyer(Transfert.CMD_NEGOCIATION, Protocol.SESSION_CONTROL,
            Transfert.negociation(tache, Transfert.Attribut.SUITE, total, contenuId), "Page météo : suite")
    }

    private fun fichierCourant(): FichierCreation = creation!!.fichiers[index]

    private fun pomperDonnees(maintenant: Long) {
        // Un seul morceau à la fois : le suivant part quand le précédent est acquitté.
        if (etat != Etat.DONNEES || !lienLibre()) return
        val f = fichierCourant()
        if (position < f.octets.size) {
            val fin = minOf(position + Transfert.MORCEAU, f.octets.size)
            envoyer(Transfert.CMD_DONNEES, Protocol.SESSION_FILE,
                Transfert.donnees(tache, idFichier, f, position, fin), "Page météo : données")
            envoyes += fin - position
            position = fin
            dernierProgres = maintenant
        }
        if (position >= f.octets.size && etat == Etat.DONNEES) {
            // Tout le fichier est parti : on le dit au scooter.
            etat = Etat.FIN_FICHIER
            limite = maintenant + DELAI_REPONSE_MS
            envoyer(Transfert.CMD_CONTROLE, Protocol.SESSION_FILE,
                Transfert.controle(tache, Transfert.Operation.TERMINER, idFichier, f), "Page météo : fichier terminé")
        }
    }

    private fun commencerFichier(maintenant: Long) {
        val c = creation!!
        if (index >= c.fichiers.size) {
            etat = Etat.FIN
            limite = maintenant + DELAI_REPONSE_MS
            journal("Envoi de la page : tous les fichiers sont partis, on le dit au scooter.")
            envoyer(Transfert.CMD_NEGOCIATION, Protocol.SESSION_CONTROL,
                Transfert.negociation(tache, Transfert.Attribut.FIN, total, contenuId), "Page météo : fin")
            return
        }
        val f = c.fichiers[index]
        idFichier = index + 1
        position = 0
        envoyesAvantFichier = envoyes
        etat = Etat.CONTROLE
        limite = maintenant + DELAI_REPONSE_MS
        envoyer(Transfert.CMD_CONTROLE, Protocol.SESSION_FILE,
            Transfert.controle(tache, Transfert.Operation.ENVOYER, idFichier, f), "Page météo : fichier " + (index + 1))
    }

    /** Une réponse du scooter (commande 0x0A, 0x0B ou 0x0D). */
    fun surReponse(c: Protocol.Command, maintenant: Long) {
        if (!enCours()) return
        val statut = Transfert.codeReponse(c)
        when (c.id) {
            Transfert.CMD_NEGOCIATION -> {
                val r = Transfert.lireNegociation(c.data)
                if (r == null) {
                    journal("Réponse « négociation » trop courte : ignorée.")
                    return
                }
                if (r.tache != tache) {
                    journal("Réponse d'une autre tâche (" + r.tache + ") : ignorée.")
                    return
                }
                surNegociation(r.attribut, statut, maintenant)
            }
            Transfert.CMD_CONTROLE -> {
                val r = Transfert.lireControle(c.data)
                if (r == null) {
                    journal("Réponse « contrôle » trop courte : ignorée.")
                    return
                }
                if (r.tache != tache) {
                    journal("Réponse d'une autre tâche (" + r.tache + ") : ignorée.")
                    return
                }
                surControle(r, statut, maintenant)
            }
            Transfert.CMD_DONNEES -> {
                if (statut != Transfert.REPONSE_REUSSI) echec("Le scooter refuse des données (" + Transfert.nomReponse(statut) + ").")
            }
        }
    }

    private fun surNegociation(attribut: Int, statut: Int, maintenant: Long) {
        when (etat) {
            Etat.DEMARRAGE -> {
                if (mode == Mode.SUPPRIMER) {
                    when (statut) {
                        Transfert.REPONSE_REUSSI -> terminer(Resultat.REUSSI, "L'écran d'origine est revenu.")
                        Transfert.REPONSE_INTROUVABLE -> terminer(Resultat.RIEN_A_SUPPRIMER, "Il n'y avait pas de page à enlever : l'écran est déjà celui d'origine.")
                        else -> echec("Le scooter n'a pas accepté (" + Transfert.nomReponse(statut) + ").")
                    }
                } else if (statut == Transfert.REPONSE_REUSSI) {
                    journal("Le scooter accepte l'envoi. Premier fichier…")
                    prochaineSuite = maintenant + INTERVALLE_SUITE_MS
                    dernierProgres = maintenant
                    commencerFichier(maintenant)
                } else {
                    echec("Le scooter refuse de commencer (" + Transfert.nomReponse(statut) + ").")
                }
            }
            Etat.FIN -> {
                if (statut == Transfert.REPONSE_REUSSI) {
                    terminer(Resultat.REUSSI, "La page est envoyée. Regardez l'écran du scooter.")
                } else {
                    echec("Le scooter n'a pas validé la fin (" + Transfert.nomReponse(statut) + ").")
                }
            }
            Etat.ANNULATION -> terminer(Resultat.ANNULE, "Envoi arrêté.")
            else -> {
                // Réponse à un message « suite » : seule une erreur compte.
                if (attribut == Transfert.Attribut.SUITE.code && statut != Transfert.REPONSE_REUSSI) {
                    echec("Le scooter ne veut plus continuer (" + Transfert.nomReponse(statut) + ").")
                }
            }
        }
    }

    private fun surControle(r: Transfert.ReponseControle, statut: Int, maintenant: Long) {
        val c = creation
        if (mode != Mode.INSTALLER || c == null || index >= c.fichiers.size) {
            journal("Réponse « contrôle » inattendue à ce stade : ignorée.")
            return
        }
        val f = c.fichiers[index]
        when (etat) {
            Etat.CONTROLE -> {
                if (statut == Transfert.REPONSE_EXISTE_DEJA) {
                    echec("Un fichier de la page est déjà sur le scooter : une page identique est peut-être déjà installée. Rien n'a été supprimé.")
                } else if (statut != Transfert.REPONSE_REUSSI) {
                    echec("Le scooter refuse le fichier " + (index + 1) + " (" + Transfert.nomReponse(statut) + ").")
                } else if (r.recu < 0 || r.recu > f.octets.size) {
                    echec("Réponse incohérente du scooter (octets déjà reçus : " + r.recu + ").")
                } else {
                    if (r.idFichier > 0) idFichier = r.idFichier
                    if (r.recu == f.octets.size) {
                        // Déjà entièrement reçu : on passe au suivant.
                        envoyes = envoyesAvantFichier + f.octets.size
                        index += 1
                        commencerFichier(maintenant)
                    } else {
                        position = r.recu
                        envoyes = envoyesAvantFichier + r.recu
                        etat = Etat.DONNEES
                        dernierProgres = maintenant
                        pomperDonnees(maintenant)
                    }
                }
            }
            Etat.FIN_FICHIER -> {
                if (statut == Transfert.REPONSE_REUSSI) {
                    envoyes = envoyesAvantFichier + f.octets.size
                    index += 1
                    commencerFichier(maintenant)
                } else {
                    echec("Le scooter n'a pas validé le fichier " + (index + 1) + " (" + Transfert.nomReponse(statut) + ").")
                }
            }
            else -> {
                if (statut != Transfert.REPONSE_REUSSI) echec("Le scooter signale un problème (" + Transfert.nomReponse(statut) + ").")
            }
        }
    }

    /** La liaison est coupée : plus rien à envoyer, on termine. */
    fun perdreLiaison(message: String) {
        if (!enCours()) return
        journal("Envoi arrêté : " + message)
        terminer(Resultat.ECHEC, message)
    }

    /** Arrêt sur erreur : on prévient le scooter (annulation) puis on termine. */
    private fun echec(message: String, annulerAussiAuDebut: Boolean = false) {
        if (!enCours()) return
        journal("Envoi arrêté : " + message)
        if (mode == Mode.INSTALLER && (etat != Etat.DEMARRAGE || annulerAussiAuDebut) && etat != Etat.ANNULATION) {
            envoyer(Transfert.CMD_NEGOCIATION, Protocol.SESSION_CONTROL,
                Transfert.negociation(tache, Transfert.Attribut.ANNULER, total, contenuId), "Page météo : annuler")
        }
        terminer(Resultat.ECHEC, message)
    }

    private fun terminer(r: Resultat, message: String) {
        if (etat == Etat.TERMINE) return
        etat = Etat.TERMINE
        journal("Fin : " + message)
        fini(r, message)
    }
}
