package fr.kymco

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Guidage GPS sur l'écran du scooter (V33, corrigé en V34).
 *
 * Le trajet est calculé par Google Maps sur le téléphone. Notre appli lit sa notification de navigation
 * (titre, texte, sous-texte), en tire le symbole du virage et la distance, et les envoie au tableau de bord :
 * négociation 0x0A qui ouvre la page navigation (seule, la commande 0x08 ne fait rien : essai du 21/12/2026), puis
 * commande 0x08 UPDATE_NAVIGATION. Aucune image n'est envoyée (le scooter refuse nos transferts d'images).
 *
 * Le numéro de symbole est celui de la liste des virages de l'appli d'origine (`AnnotationTurnSymbol` : 23 = à droite
 * loin, 24 = à droite près…), pas l'énumération `NavigationIcon` (0 à 6) qui veut dire autre chose (V33 : 1 = arrivée,
 * 3 = pont… d'où un simple point sur l'écran). Format dans PROTOCOLE.md. Rien ici ne dépend d'Android : tout est testé.
 */
object Guidage {
    const val CMD_NAVIGATION = 0x08
    const val EMPLACEMENT_NAVIGATION = 0x0100
    const val PAQUET_GOOGLE_MAPS = "com.google.android.apps.maps"

    /** Taille des données de la commande 0x08 (42 octets). */
    const val TAILLE_CHARGE = 42

    /** En dessous de cette distance, on envoie le symbole « près » (plus pressant) au lieu de « loin ». */
    const val PRES_M = 100

    /** Symbole « inconnu » de la liste d'origine (envoyé faute de mieux). */
    const val SYMBOLE_INCONNU = 103

    private const val TYPE_DONNEES = 1

    /**
     * Les consignes, avec leurs numéros de symbole sur le scooter (`AnnotationTurnSymbol`) : loin et près.
     * -1 : rien à montrer (calcul du trajet).
     */
    enum class Fleche(val loin: Int, val pres: Int, val mot: String) {
        CALCUL(-1, -1, "calcul du trajet"),
        RECALCUL(-1, -1, "nouveau calcul"),
        TOUT_DROIT(34, 35, "tout droit"),
        DROITE(23, 24, "à droite"),
        GAUCHE(21, 22, "à gauche"),
        LEGEREMENT_DROITE(30, 31, "légèrement à droite"),
        LEGEREMENT_GAUCHE(28, 29, "légèrement à gauche"),
        SERRER_DROITE(19, 20, "serrez à droite"),
        SERRER_GAUCHE(17, 18, "serrez à gauche"),
        FRANCHEMENT_DROITE(15, 16, "franchement à droite"),
        FRANCHEMENT_GAUCHE(13, 14, "franchement à gauche"),
        DEMI_TOUR(40, 41, "demi-tour"),
        ROND_POINT(25, 25, "rond-point"),
        SORTIE_DROITE(12, 12, "sortie à droite"),
        SORTIE_GAUCHE(11, 11, "sortie à gauche"),
        ARRIVEE(1, 2, "arrivée"),
        ;

        val montrable: Boolean get() = loin >= 0

        /** Numéro du symbole à envoyer selon la distance. */
        fun symbole(distanceM: Int?): Int = when {
            !montrable -> SYMBOLE_INCONNU
            distanceM != null && distanceM <= PRES_M -> pres
            else -> loin
        }
    }

    /** Une consigne : la flèche, la distance jusqu'à elle (mètres, si connue), le texte de Google Maps, la sortie d'un rond-point. */
    data class Etape(val fleche: Fleche, val distanceM: Int?, val consigne: String, val sortie: Int? = null) {
        val arrivee: Boolean get() = fleche == Fleche.ARRIVEE

        /** « À droite dans 200 m », « Rond-point, 2e sortie, dans 300 m » : pour le journal et l'écran de l'appli. */
        fun resume(): String {
            var quoi = fleche.mot.replaceFirstChar { it.uppercase() }
            if (fleche == Fleche.ROND_POINT && sortie != null) quoi += ", " + sortie + (if (sortie == 1) "re" else "e") + " sortie,"
            val d = distanceM ?: return quoi.trimEnd(',')
            return "$quoi dans " + distanceLisible(d)
        }
    }

    fun distanceLisible(m: Int): String =
        if (m >= 1000) String.format(Locale.FRANCE, "%.1f km", m / 1000.0).replace(",0 km", " km") else "$m m"

    // ------------------------------------------------------------------ lecture de la notification

    // Pas de \b autour des lettres accentuées (il ne se comporte pas pareil sur Android et sur l'ordinateur des tests).
    private fun mots(vararg m: String) = Regex("(?<!\\p{L})(?:" + m.joinToString("|") + ")(?!\\p{L})", RegexOption.IGNORE_CASE)

    private val DISTANCE = Regex("""(?<![\p{L}\d.,])(\d+(?:[.,]\d+)?)\s*(km|mi|m|pi|ft|yd)(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
    private val RECALCUL = Regex("""^\s*(?:calcul du nouvel itinéraire|nouvel itinéraire|recalcul|rerouting)""", RegexOption.IGNORE_CASE)
    private val DEPART = Regex("""(?:démarrage|lancement) de la navigation|starting navigation|recherche (?:du gps|de votre position)|calcul de l'itinéraire""", RegexOption.IGNORE_CASE)
    private val ROND_POINT = mots("rond-?point", "giratoire", "roundabout")
    private val DEMI_TOUR = mots("demi-tour", "u-turn", "make a u")
    private val DROITE = mots("(?:à|a|sur la|vers la|de)\\s+droite", "right")
    private val GAUCHE = mots("(?:à|a|sur la|vers la|de)\\s+gauche", "left")
    private val FRANCHEMENT = mots("franchement", "serré", "serrée", "prononcé", "prononcée", "sharp", "hard")
    private val LEGEREMENT = mots("légèrement", "legerement", "slight", "slightly")
    private val SERRER = mots("serrez", "restez", "maintenez", "keep", "voie de droite", "voie de gauche", "lane")
    private val SORTIE = mots("sortie", "exit", "bretelle", "ramp")
    private val NUMERO_SORTIE = Regex("""(\d+)\s*(?:e|è|ème|eme|re|ère|er|st|nd|rd|th)\s+(?:sortie|exit)""", RegexOption.IGNORE_CASE)
    private val TOUT_DROIT = mots(
        "tout droit", "continuez", "continuer", "poursuivez", "dirigez-vous", "direction", "aller vers", "allez vers",
        "rejoignez", "restez sur", "head", "continue", "toward", "towards", "straight",
    )
    private val ARRIVEE = Regex("""arriv|destination""", RegexOption.IGNORE_CASE)
    private val MOTS_SORTIE = listOf(
        "première" to 1, "premiere" to 1, "first" to 1, "deuxième" to 2, "deuxieme" to 2, "second" to 2,
        "troisième" to 3, "troisieme" to 3, "third" to 3, "quatrième" to 4, "quatrieme" to 4, "fourth" to 4,
        "cinquième" to 5, "cinquieme" to 5, "fifth" to 5,
    )

    private fun propre(t: String?): String =
        (t ?: "").replace('\u00A0', ' ').replace('\u202F', ' ').replace('’', '\'').replace('\n', ' ').trim()

    /** Distance en mètres trouvée dans le texte (« 200 m », « 1,2 km », « 500 pi »), ou null. */
    fun distance(texte: String): Int? {
        val m = DISTANCE.find(texte) ?: return null
        val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val metres = when (m.groupValues[2].lowercase(Locale.ROOT)) {
            "km" -> v * 1000.0
            "mi" -> v * 1609.344
            "pi", "ft" -> v * 0.3048
            "yd" -> v * 0.9144
            else -> v
        }
        return metres.roundToInt()
    }

    /** Numéro de sortie d'un rond-point (« prenez la 2e sortie »), ou null. */
    fun numeroSortie(texte: String): Int? {
        NUMERO_SORTIE.find(texte)?.let { return it.groupValues[1].toIntOrNull() }
        val bas = texte.lowercase(Locale.ROOT)
        for ((mot, n) in MOTS_SORTIE) if (Regex("""(?<!\p{L})$mot(?!\p{L})""").containsMatchIn(bas)) return n
        return null
    }

    /** Droite ou gauche, selon ce qui vient en premier dans la phrase, ou null. */
    private fun cote(texte: String): Boolean? {
        val d = DROITE.find(texte)?.range?.first
        val g = GAUCHE.find(texte)?.range?.first
        return when {
            d != null && (g == null || d < g) -> true
            g != null -> false
            else -> null
        }
    }

    /** Le virage à droite ou à gauche, avec sa nuance (franchement, légèrement, serrez). */
    private fun virage(texte: String, droite: Boolean): Fleche = when {
        FRANCHEMENT.containsMatchIn(texte) -> if (droite) Fleche.FRANCHEMENT_DROITE else Fleche.FRANCHEMENT_GAUCHE
        LEGEREMENT.containsMatchIn(texte) -> if (droite) Fleche.LEGEREMENT_DROITE else Fleche.LEGEREMENT_GAUCHE
        SERRER.containsMatchIn(texte) -> if (droite) Fleche.SERRER_DROITE else Fleche.SERRER_GAUCHE
        else -> if (droite) Fleche.DROITE else Fleche.GAUCHE
    }

    /**
     * Lit la notification de navigation de Google Maps (titre, texte, sous-texte) et rend l'étape, ou null si ce n'est
     * pas une consigne de route. Plusieurs présentations existent : « 200 m » + « Tournez à droite »,
     * « Tournez à droite » + « 200 m », ou « 200 m · Tournez à droite sur Rue X » + « Arrivée à 12:53 ».
     * Le sous-texte (durée, distance restante, heure d'arrivée) n'est pas lu pour la distance.
     */
    fun lire(titre: String?, texte: String?, sousTexte: String? = null): Etape? {
        val t1 = propre(titre)
        val t2 = propre(texte)
        val tout = listOf(t1, t2).filter { it.isNotEmpty() }.joinToString(" · ")
        if (tout.isEmpty()) return null
        val consigne = consigneDe(t1, t2)
        if (RECALCUL.containsMatchIn(t1) || (t1.isEmpty() && RECALCUL.containsMatchIn(t2))) {
            return Etape(Fleche.RECALCUL, null, consigne)
        }
        if (DEPART.containsMatchIn(tout)) return Etape(Fleche.CALCUL, null, consigne)
        val dist = distance(tout)
        if (ROND_POINT.containsMatchIn(tout)) return Etape(Fleche.ROND_POINT, dist, consigne, numeroSortie(tout))
        if (DEMI_TOUR.containsMatchIn(tout)) return Etape(Fleche.DEMI_TOUR, dist, consigne)
        val c = cote(tout)
        if (SORTIE.containsMatchIn(tout)) return Etape(if (c == false) Fleche.SORTIE_GAUCHE else Fleche.SORTIE_DROITE, dist, consigne)
        if (c != null) return Etape(virage(tout, c), dist, consigne)
        if (TOUT_DROIT.containsMatchIn(tout)) return Etape(Fleche.TOUT_DROIT, dist, consigne)
        if (ARRIVEE.containsMatchIn(t1)) return Etape(Fleche.ARRIVEE, dist, consigne)
        if (dist != null) return Etape(Fleche.TOUT_DROIT, dist, consigne)
        return null
    }

    /** La phrase utile : la consigne sans la distance (« Tournez à droite sur Rue X »). */
    private fun consigneDe(t1: String, t2: String): String {
        val morceaux = listOf(t1, t2).filter { it.isNotEmpty() }
            .map { it.replace(Regex("""^\s*\d+(?:[.,]\d+)?\s*(?:km|mi|m|pi|ft|yd)(?!\p{L})\s*(?:·|-|,)?\s*""", RegexOption.IGNORE_CASE), "") }
            .filter { it.isNotBlank() }
        return morceaux.joinToString(" · ")
    }

    // ------------------------------------------------------------------ messages pour le scooter

    private fun put16(b: ByteArray, i: Int, v: Int) {
        b[i] = (v and 0xFF).toByte()
        b[i + 1] = ((v shr 8) and 0xFF).toByte()
    }

    private fun put32(b: ByteArray, i: Int, v: Int) {
        for (k in 0 until 4) b[i + k] = ((v shr (8 * k)) and 0xFF).toByte()
    }

    /**
     * Données de la commande 0x08 (42 octets, petit-boutiste) : distance au virage (s32), nombre de blocs (u16 = 0),
     * symbole du virage (1 octet), 12 valeurs sur 2 octets à 0 (pas d'image : numéros d'images et positions),
     * conduite à gauche (0), mode nuit, limitation de vitesse « pas de donnée » (0 sur 2 octets + unité 0),
     * radar (0 + distance 0 sur 2 octets), angle (0 sur 2 octets), symbole après le virage (0xFF = aucun).
     */
    fun charge(e: Etape, nuit: Boolean = false): ByteArray {
        val out = ByteArray(TAILLE_CHARGE)
        put32(out, 0, (e.distanceM ?: 0).coerceIn(0, 9_999_999))
        put16(out, 4, 0)
        out[6] = e.fleche.symbole(e.distanceM).toByte()
        // octets 7 à 30 : numéros d'images et positions, à 0 (aucune image)
        out[31] = 0
        out[32] = if (nuit) 1 else 0
        // 33-34 limitation, 35 unité, 36 radar, 37-38 distance radar, 39-40 angle : 0
        out[41] = 0xFF.toByte()
        return out
    }

    enum class Ouverture(val code: Int) { DEBUT(1), FIN(3), ANNULER(6) }

    /**
     * Négociation 0x0A qui ouvre (ou ferme) la tâche « navigation » du tableau de bord, comme l'appli d'origine avant
     * ses mises à jour : type « données », destination 0x0100, taille 0, région monde, pas d'affichage réseau,
     * écran de navigation ordinaire (16 octets à 0). Jamais « supprimer » ni « remise à zéro » : l'énumération ne les a pas.
     */
    fun negociation(tache: Int, o: Ouverture): ByteArray {
        require(tache in 1..0xFFFF) { "numéro de tâche incorrect" }
        val out = ByteArray(27)
        put16(out, 0, tache)
        put16(out, 2, TYPE_DONNEES)
        put16(out, 4, EMPLACEMENT_NAVIGATION)
        // 6-9 : taille 0 (données)
        out[10] = o.code.toByte()
        // 11-26 : identifiant à 0
        return out
    }

    /** Suite d'étapes du bouton d'essai : les principaux symboles, loin puis près. */
    fun etapesEssai(): List<Etape> = listOf(
        Etape(Fleche.TOUT_DROIT, 800, "Essai"),
        Etape(Fleche.DROITE, 300, "Essai"),
        Etape(Fleche.DROITE, 50, "Essai"),
        Etape(Fleche.GAUCHE, 300, "Essai"),
        Etape(Fleche.GAUCHE, 50, "Essai"),
        Etape(Fleche.LEGEREMENT_DROITE, 200, "Essai"),
        Etape(Fleche.ROND_POINT, 150, "Essai", 2),
        Etape(Fleche.DEMI_TOUR, 200, "Essai"),
        Etape(Fleche.ARRIVEE, 80, "Essai"),
    )

    /**
     * Faut-il renvoyer l'étape au scooter ? Oui si la flèche ou la consigne change, ou si la distance a changé et que
     * le dernier envoi date d'au moins `ecartMs`, et au plus tard toutes les 10 s.
     */
    fun aEnvoyer(avant: Etape?, apres: Etape, depuisDernierEnvoiMs: Long, ecartMs: Long = 1500L): Boolean {
        if (avant == null) return true
        if (avant.fleche != apres.fleche || avant.consigne != apres.consigne) return true
        if (avant.fleche.symbole(avant.distanceM) != apres.fleche.symbole(apres.distanceM)) return true
        if (avant.distanceM != apres.distanceM) return depuisDernierEnvoiMs >= ecartMs
        return depuisDernierEnvoiMs >= 10_000L
    }
}
