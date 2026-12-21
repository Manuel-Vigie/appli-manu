package fr.kymco

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Guidage GPS sur l'écran du scooter (V33, essai).
 *
 * Le trajet est calculé par Google Maps sur le téléphone. Notre appli lit sa notification de navigation
 * (titre, texte, sous-texte), en tire la flèche et la distance, et les envoie au tableau de bord par la commande
 * 0x08 UPDATE_NAVIGATION. Le scooter n'a que des flèches intégrées (tout droit, droite, gauche, demi-tour) :
 * aucune image n'est envoyée (le scooter refuse nos transferts d'images).
 *
 * Format lu dans l'appli d'origine (`OutputCommandProcessor`, `BTNavApiHandler$NavigationUpdateInfo`), voir PROTOCOLE.md.
 * Rien ici ne dépend d'Android : tout est testé.
 */
object Guidage {
    const val CMD_NAVIGATION = 0x08
    const val EMPLACEMENT_NAVIGATION = 0x0100
    const val PAQUET_GOOGLE_MAPS = "com.google.android.apps.maps"

    /** Taille des données de la commande 0x08 (42 octets). */
    const val TAILLE_CHARGE = 42

    private const val TYPE_DONNEES = 1

    /** Les icônes intégrées du scooter (`NavigationIcon`, valeur = rang). */
    enum class Fleche(val code: Int, val mot: String) {
        AUCUNE(0, "pas de guidage"),
        CALCUL(1, "calcul du trajet"),
        RECALCUL(2, "nouveau calcul"),
        TOUT_DROIT(3, "tout droit"),
        DROITE(4, "à droite"),
        GAUCHE(5, "à gauche"),
        DEMI_TOUR(6, "demi-tour"),
    }

    /** Une consigne : la flèche, la distance jusqu'à elle (mètres, si connue), le texte de Google Maps. */
    data class Etape(val fleche: Fleche, val distanceM: Int?, val consigne: String, val arrivee: Boolean = false) {
        /** « À droite dans 200 m » : pour le journal et l'écran de l'appli. */
        fun resume(): String {
            val quoi = if (arrivee) "Arrivée" else fleche.mot.replaceFirstChar { it.uppercase() }
            val d = distanceM ?: return quoi
            return "$quoi dans " + distanceLisible(d)
        }
    }

    fun distanceLisible(m: Int): String =
        if (m >= 1000) String.format(Locale.FRANCE, "%.1f km", m / 1000.0).replace(",0 km", " km") else "$m m"

    // ------------------------------------------------------------------ lecture de la notification

    private val DISTANCE = Regex("""(?<![\p{L}\d.,])(\d+(?:[.,]\d+)?)\s*(km|mi|m|pi|ft|yd)(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
    private val RECALCUL = Regex("""^\s*(?:calcul du nouvel itinéraire|nouvel itinéraire|recalcul|rerouting)""", RegexOption.IGNORE_CASE)
    private val DEPART = Regex("""(?:démarrage|lancement) de la navigation|starting navigation|recherche (?:du gps|de votre position)|calcul de l'itinéraire""", RegexOption.IGNORE_CASE)
    private val ROND_POINT = Regex("""rond-?point|giratoire|roundabout""", RegexOption.IGNORE_CASE)
    private val DEMI_TOUR = Regex("""demi-tour|u-turn|make a u""", RegexOption.IGNORE_CASE)
    // Pas de \b autour des lettres accentuées (il ne se comporte pas pareil sur Android et sur l'ordinateur des tests).
    private val DROITE = Regex("""(?<!\p{L})(?:à|a|sur la|vers la)\s+droite(?!\p{L})|(?<!\p{L})right(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val GAUCHE = Regex("""(?<!\p{L})(?:à|a|sur la|vers la)\s+gauche(?!\p{L})|(?<!\p{L})left(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val SORTIE = Regex("""\bsortie\b|\bexit\b""", RegexOption.IGNORE_CASE)
    private val NUMERO_SORTIE = Regex("""(\d+)\s*(?:e|è|ème|eme|re|ère|er|st|nd|rd|th)\s+(?:sortie|exit)""", RegexOption.IGNORE_CASE)
    private val TOUT_DROIT = Regex(
        """tout droit|continuez|continuer|poursuivez|dirigez-vous|direction|aller vers|allez vers|rejoignez|restez sur|""" +
            """\bhead\b|continue|toward|straight""",
        RegexOption.IGNORE_CASE,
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

    /**
     * Flèche du scooter pour un rond-point (il n'a pas d'icône de rond-point). On roule à droite : la 1re sortie part
     * à droite, la 2e tout droit, la 3e à gauche, au-delà c'est presque un demi-tour. La voix de Google donne le vrai numéro.
     */
    fun flecheRondPoint(texte: String): Fleche {
        if (DEMI_TOUR.containsMatchIn(texte)) return Fleche.DEMI_TOUR
        val n = numeroSortie(texte)
        if (n != null) return when {
            n <= 1 -> Fleche.DROITE
            n == 2 -> Fleche.TOUT_DROIT
            n == 3 -> Fleche.GAUCHE
            else -> Fleche.DEMI_TOUR
        }
        return premiereDirection(texte) ?: Fleche.TOUT_DROIT
    }

    /** « à droite » ou « à gauche », selon ce qui vient en premier dans la phrase. */
    private fun premiereDirection(texte: String): Fleche? {
        val d = DROITE.find(texte)?.range?.first
        val g = GAUCHE.find(texte)?.range?.first
        return when {
            d != null && (g == null || d < g) -> Fleche.DROITE
            g != null -> Fleche.GAUCHE
            else -> null
        }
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
        val fleche: Fleche? = when {
            ROND_POINT.containsMatchIn(tout) -> flecheRondPoint(tout)
            DEMI_TOUR.containsMatchIn(tout) -> Fleche.DEMI_TOUR
            else -> premiereDirection(tout)
                ?: if (SORTIE.containsMatchIn(tout)) Fleche.DROITE else null
        }
        if (fleche != null) return Etape(fleche, dist, consigne)
        if (TOUT_DROIT.containsMatchIn(tout)) return Etape(Fleche.TOUT_DROIT, dist, consigne)
        if (ARRIVEE.containsMatchIn(t1)) return Etape(Fleche.TOUT_DROIT, dist, consigne, arrivee = true)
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
     * icône (1 octet), 12 valeurs sur 2 octets à 0 (pas d'image : numéros d'images et positions), conduite à gauche (0),
     * mode nuit, limitation de vitesse « pas de donnée » (0 sur 2 octets + unité 0), radar (0 + distance 0 sur 2 octets),
     * angle (0 sur 2 octets), icône après le virage (0xFF = aucune).
     */
    fun charge(e: Etape, nuit: Boolean = false): ByteArray {
        val out = ByteArray(TAILLE_CHARGE)
        put32(out, 0, (e.distanceM ?: 0).coerceIn(0, 9_999_999))
        put16(out, 4, 0)
        out[6] = e.fleche.code.toByte()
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

    /** Suite d'étapes du bouton d'essai : on voit chaque flèche du scooter, l'une après l'autre. */
    fun etapesEssai(): List<Etape> = listOf(
        Etape(Fleche.CALCUL, null, "Essai : calcul"),
        Etape(Fleche.DROITE, 300, "Essai : à droite"),
        Etape(Fleche.DROITE, 120, "Essai : à droite"),
        Etape(Fleche.DROITE, 30, "Essai : à droite"),
        Etape(Fleche.GAUCHE, 800, "Essai : à gauche"),
        Etape(Fleche.TOUT_DROIT, 1500, "Essai : tout droit"),
        Etape(Fleche.DEMI_TOUR, 200, "Essai : demi-tour"),
        Etape(Fleche.RECALCUL, null, "Essai : nouveau calcul"),
    )

    /**
     * Faut-il renvoyer l'étape au scooter ? Oui si la flèche ou la consigne change, ou si la distance a changé et que
     * le dernier envoi date d'au moins `ecartMs`.
     */
    fun aEnvoyer(avant: Etape?, apres: Etape, depuisDernierEnvoiMs: Long, ecartMs: Long = 1500L): Boolean {
        if (avant == null) return true
        if (avant.fleche != apres.fleche || avant.consigne != apres.consigne || avant.arrivee != apres.arrivee) return true
        if (avant.distanceM != apres.distanceM) return depuisDernierEnvoiMs >= ecartMs
        return depuisDernierEnvoiMs >= 10_000L
    }
}
