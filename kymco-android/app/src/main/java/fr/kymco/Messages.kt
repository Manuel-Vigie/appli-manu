package fr.kymco

/**
 * Ce qu'on montre sur le tableau de bord pour un SMS, une notification ou un appel : coupe les textes trop longs,
 * choisit l'identifiant d'appli (comme l'appli d'origine) et écarte les doublons.
 * Aucune dépendance à Android : tout est testable sur un ordinateur.
 */
object Messages {
    /** Longueurs prudentes : la taille acceptée par l'écran du scooter n'est pas connue. */
    const val MAX_NOM = 40
    const val MAX_TEXTE = 160

    /** Applis que le tableau de bord sait afficher avec leur propre icône (liste lue dans l'appli d'origine). */
    val APPLIS_AVEC_ICONE = setOf(
        "com.facebook.katana", "com.cnn.mobile.android.phone", "com.whatsapp", "com.bbm", "com.instagram.android",
        "com.kakao.talk", "jp.naver.line.android", "com.facebook.orca", "com.tencent.mobileqq", "com.snapchat.android",
        "com.twitter.android", "com.viber.voip", "com.tencent.mm", "com.zing.zalo",
    )

    /** Coupe à `max` caractères en ajoutant « … », sans couper un caractère en deux. */
    fun couper(texte: String, max: Int): String {
        val t = texte.trim().replace('\n', ' ').replace('\r', ' ')
        if (t.length <= max) return t
        var fin = max - 1
        if (fin > 0 && Character.isHighSurrogate(t[fin - 1])) fin -= 1
        return t.substring(0, fin).trimEnd() + "…"
    }

    /** Texte à envoyer à un proche ou à la police : la dernière place connue du scooter, avec un lien de carte. */
    fun textePartagePosition(coord: String, quand: String): String =
        "Dernière place connue de mon scooter (" + quand + ") : https://maps.google.com/?q=" + coord

    /** Séparateurs essayés pour couper une ligne sur l'écran du scooter (le simple « \n » est avalé par son affichage). */
    val SEPARATEURS_ESSAI: List<String> = listOf("\n", "\r\n", "\r", "\u2028", "\u2029")

    /** « Ligne A », « Ligne B »… collées avec un séparateur différent chacune : on regarde sur l'écran lesquelles passent à la ligne. */
    fun texteEssaiLignes(): String {
        val sb = StringBuilder("Ligne A")
        for ((i, sep) in SEPARATEURS_ESSAI.withIndex()) {
            sb.append(sep).append("Ligne ").append(('B'.code + i).toChar())
        }
        return sb.toString()
    }

    /** Comme `couper`, mais garde les retours à la ligne (une ligne par information) ; les lignes vides sont retirées. */
    fun couperLignes(texte: String, max: Int): String {
        val t = texte.replace('\r', ' ').split('\n').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        if (t.length <= max) return t
        var fin = max - 1
        if (fin > 0 && Character.isHighSurrogate(t[fin - 1])) fin -= 1
        return t.substring(0, fin).trimEnd() + "…"
    }

    /**
     * Texte d'une notification : « titre: texte », ou « titre: ligne1 ligne2 » si le texte est vide
     * (comme l'appli d'origine). Vide si rien d'affichable.
     */
    fun texteNotification(titre: String?, texte: CharSequence?, lignes: List<CharSequence>?): String {
        val t = (titre ?: "").trim()
        val corps = (texte ?: "").toString().trim()
        val resultat = if (corps.isNotEmpty()) {
            if (t.isEmpty()) corps else "$t: $corps"
        } else {
            val ls = (lignes ?: emptyList()).map { it.toString().trim() }.filter { it.isNotEmpty() }
            if (ls.isEmpty()) "" else (if (t.isEmpty()) "" else "$t: ") + ls.joinToString(" ")
        }
        return couper(resultat, MAX_TEXTE)
    }

    /**
     * Identifiant d'appli envoyé au tableau de bord : le paquet si l'écran a une icône pour lui, sinon « chat » (messagerie),
     * « email » (courrier), sinon le paquet (icône générique).
     */
    fun identifiantAppli(paquet: String, categorie: String?): String = when {
        paquet in APPLIS_AVEC_ICONE -> paquet
        categorie == "msg" || categorie == "social" -> "chat"
        categorie == "email" -> "email"
        else -> paquet
    }

    /** Un SMS tout prêt à envoyer : expéditeur et texte coupés ; texte caché si demandé. */
    class Sms(val expediteur: String, val message: String)

    fun sms(expediteur: String?, message: CharSequence?, masquer: Boolean): Sms {
        val e = couper(if (expediteur.isNullOrBlank()) "SMS" else expediteur, MAX_NOM)
        val m = if (masquer) "Nouveau message" else couper((message ?: "").toString(), MAX_TEXTE)
        return Sms(e, m)
    }

    /** Appelant à afficher : nom du contact, sinon numéro, sinon « Numéro inconnu ». */
    fun appelant(nom: String?, numero: String?): String {
        val n = nom?.trim().orEmpty()
        if (n.isNotEmpty()) return couper(n, MAX_NOM)
        val num = numero?.trim().orEmpty()
        return if (num.isNotEmpty()) couper(num, MAX_NOM) else "Numéro inconnu"
    }

    /** Mémorise le dernier envoi pour ne pas montrer deux fois la même notification (mises à jour répétées). */
    class Doublons(private val fenetreMs: Long = 8000L) {
        private var cle: String? = null
        private var quand = 0L

        /** Vrai si c'est un doublon (même clé dans la fenêtre) ; sinon le retient. */
        @Synchronized
        fun deja(nouvelleCle: String, maintenantMs: Long): Boolean {
            val dup = cle == nouvelleCle && maintenantMs - quand in 0..fenetreMs
            if (!dup) {
                cle = nouvelleCle
                quand = maintenantMs
            }
            return dup
        }
    }
}

/**
 * Suit un appel entrant à partir des états du téléphone (sonne / décroché / libre) et dit quoi envoyer au tableau de bord :
 * « appel entrant » (avec le numéro quand on l'a), « fin de sonnerie » si on décroche, « appel manqué » si ça s'arrête sans réponse.
 */
class SuiviAppels {
    enum class Etat { SONNE, DECROCHE, LIBRE }

    /** `numero` = numéro de l'appelant tel que fourni par le téléphone (peut manquer). */
    class Action(val statut: Int, val numero: String?)

    private var sonne = false
    private var decroche = false
    private var annonce = false
    private var numero: String? = null

    fun etat(e: Etat, numeroRecu: String?): List<Action> {
        val actions = ArrayList<Action>()
        when (e) {
            Etat.SONNE -> {
                if (!sonne) {
                    sonne = true
                    decroche = false
                    annonce = false
                    numero = null
                }
                if (!numeroRecu.isNullOrBlank()) numero = numeroRecu
                if (!annonce && numero != null) {
                    annonce = true
                    actions.add(Action(Protocol.APPEL_ENTRANT, numero))
                }
            }
            Etat.DECROCHE -> {
                if (sonne && !decroche) {
                    decroche = true
                    if (annonce) actions.add(Action(Protocol.APPEL_FIN_SONNERIE, numero))
                }
            }
            Etat.LIBRE -> {
                if (sonne && !decroche) actions.add(Action(Protocol.APPEL_MANQUE, numero))
                sonne = false
                decroche = false
                annonce = false
                numero = null
            }
        }
        return actions
    }

    /** À appeler un instant après « sonne » sans numéro : le téléphone ne le donnera sans doute pas, on annonce quand même. */
    fun numeroManquant(): Action? {
        if (sonne && !decroche && !annonce) {
            annonce = true
            return Action(Protocol.APPEL_ENTRANT, null)
        }
        return null
    }
}
