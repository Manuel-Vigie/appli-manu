package fr.kymco

import java.util.Locale
import java.util.zip.CRC32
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
 *
 * V35 : la page navigation du scooter ne dessine pas les symboles toute seule (essai V34 : une cible qui clignote) ;
 * l'appli d'origine lui envoyait l'image du virage (265 x 265) dans la tâche navigation, avec un numéro (1 à 72), puis
 * citait ce numéro dans 0x08 (« image du prochain virage »). On fait pareil avec nos flèches (assets/guidage/<nom>.jpg).
 */
object Guidage {
    const val CMD_NAVIGATION = 0x08

    /**
     * Attribut du message 0x08 : NOTIFY (0x10), comme l'appli d'origine (`COMMAND_CODE_1_5.UPDATE_NAVIGATION`).
     * Jusqu'à la V38 on l'envoyait en « écriture » (0x02) : le scooter accusait réception mais ignorait la consigne,
     * d'où l'écran de guidage vide avec seulement sa cible (photo de Manuel, 21/12/2026 17:16).
     */
    const val ATTRIBUT_NAVIGATION = 0x10
    const val EMPLACEMENT_NAVIGATION = 0x0100
    const val PAQUET_GOOGLE_MAPS = "com.google.android.apps.maps"

    /** Taille des données de la commande 0x08 (42 octets). */
    const val TAILLE_CHARGE = 42

    /** En dessous de cette distance, on envoie le symbole « près » au lieu de « loin » (NEAR_SYMBOL_METER d'origine). */
    const val PRES_M = 500

    /**
     * V47 : la manœuvre n'apparaît sur le scooter qu'à cette distance ou moins ; plus loin, il montre « tout droit » (avec
     * la distance jusqu'à elle). L'appli d'origine le faisait au-delà de 1 000 m (le plus grand de ses seuils
     * `SHOW_DISTANCES_ORDER` : 60, 150, 500, 1 000 m ; `AbstractGenerator.planDisplayImage` envoie alors le symbole 34
     * « tout droit »). V48 : 500 m, au choix de Manuel.
     */
    const val VIRAGE_VISIBLE_M = 500

    /** Nombre de places d'images sur le scooter pendant une navigation (DEVICE_CACHE_SIZE d'origine). */
    const val PLACES_IMAGES = 72

    /** Les copies JPEG (si le scooter refusait le PNG) prennent d'autres numéros : 21 à 36. */
    const val DECALAGE_JPEG = 20

    /**
     * Numéros des images du nom de la prochaine rue (V40 : 40 à 55), utilisés à tour de rôle. V46 : 40 à 47 ; une place
     * est effacée sur le scooter avant d'être réutilisée, il en faut donc moins.
     */
    val PLAGE_RUES = 40..47

    /** V46 : numéros des images du nom de la rue où l'on roule (bas de l'écran 1), utilisés à tour de rôle. */
    val PLAGE_RUES_ACTUELLES = 48..55

    /**
     * Numéros des dessins de manœuvre repris de Google Maps (V44 : 56 à 59). V45 : 19 places, toutes celles que les flèches,
     * les rues et l'écran Destination laissent libres, pour ne presque jamais réutiliser un numéro pendant un trajet
     * (le moins récemment montré est repris en dernier, comme l'appli d'origine).
     */
    val IDS_DESSINS: List<Int> = (17..20) + (37..39) + (56..59) + (64..71)

    /** Numéros des images de l'écran « Destination » (V40), utilisés à tour de rôle. */
    val PLAGE_RESUMES = 60..63

    /**
     * Nos images de flèches, dans l'ordre de leur numéro sur le scooter (1, 2, 3…). V49 : habillées sur le téléphone à
     * partir de assets/guidage/masques/<nom>.png ([GuidageDessin.fleche]) ; en PNG sur fond transparent, ou en JPEG
     * sous le numéro + [DECALAGE_JPEG] si le scooter refuse les PNG. Les anciennes flèches plates (V39),
     * assets/guidage/<nom>.png et .jpg, restent en secours.
     */
    val NOMS_IMAGES = listOf(
        "tout_droit", "droite", "gauche", "legerement_droite", "legerement_gauche", "franchement_droite",
        "franchement_gauche", "demi_tour", "rond_point", "rond_point_1", "rond_point_2", "rond_point_3", "rond_point_4",
        "sortie_droite", "sortie_gauche", "arrivee",
    )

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

    /**
     * Une consigne : la flèche, la distance jusqu'à elle (mètres, si connue), le texte de Google Maps, la sortie d'un
     * rond-point, et le sous-texte de Google Maps (heure d'arrivée, temps et distance restants), s'il y en a un.
     */
    data class Etape(
        val fleche: Fleche,
        val distanceM: Int?,
        val consigne: String,
        val sortie: Int? = null,
        val reste: String? = null,
        /** V44 : empreinte du dessin de manœuvre de Google Maps, s'il y en a un (il remplace alors notre flèche). */
        val dessin: String? = null,
        /** V46 : nom du dessin de Google Maps reconnu (« maneuver_turn_normal_left »…), s'il l'a été. */
        val manoeuvre: String? = null,
    ) {
        val arrivee: Boolean get() = fleche == Fleche.ARRIVEE

        /** « À droite dans 200 m », « Rond-point, 2e sortie, dans 300 m » : pour le journal et l'écran de l'appli. */
        fun resume(): String {
            var quoi = when {
                manoeuvre != null -> motManoeuvre(manoeuvre, fleche).replaceFirstChar { it.uppercase() }
                dessin != null -> "Flèche de Google Maps"
                else -> fleche.mot.replaceFirstChar { it.uppercase() }
            }
            if (manoeuvre == null && dessin == null && fleche == Fleche.ROND_POINT && sortie != null) {
                quoi += ", " + sortie + (if (sortie == 1) "re" else "e") + " sortie,"
            }
            val d = distanceM ?: return quoi.trimEnd(',')
            return "$quoi dans " + distanceLisible(d)
        }
    }

    /**
     * V47 : ce que montre le scooter pour la consigne `e` : la manœuvre elle-même à [VIRAGE_VISIBLE_M] ou moins (ou si la
     * distance est inconnue) ; plus loin, « tout droit » vers elle, sans le dessin du virage (même distance, même rue).
     */
    fun etapeAffichee(e: Etape): Etape {
        val d = e.distanceM ?: return e
        if (d <= VIRAGE_VISIBLE_M || !e.fleche.montrable || e.fleche == Fleche.TOUT_DROIT) return e
        return e.copy(fleche = Fleche.TOUT_DROIT, sortie = null, dessin = null, manoeuvre = null)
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
        val e = lireSansReste(titre, texte) ?: return null
        val r = propre(sousTexte)
        return if (r.isEmpty()) e else e.copy(reste = r)
    }

    private fun lireSansReste(titre: String?, texte: String?): Etape? {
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

    // ------------------------------------------------------------------ noms de rues et écran « Destination » (V40)

    private val RUE_APRES = Regex(
        """(?<!\p{L})(?:sur|vers|en direction de|direction de|direction|onto|toward|towards|on|to)\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val MOTS_CONSIGNE = Regex(
        """tournez|tourner|prenez|prendre|continuez|continuer|serrez|restez|faites|demi-tour|rond-point|giratoire|sortie|""" +
            """dirigez|rejoignez|turn|take|continue|keep|head|make|exit|arriv|destination""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Le nom de la prochaine rue d'après la consigne : « Tournez à droite sur Avenue X » → « Avenue X »,
     * « Prenez la sortie 42 vers Ville » → « Ville ». Si la consigne a deux morceaux (« Tournez à droite · Avenue X »),
     * le morceau sans verbe de consigne. Null si rien de sûr.
     */
    fun rueSuivante(consigne: String): String? {
        val morceaux = consigne.split(" · ").map { it.trim() }.filter { it.isNotEmpty() }
        for (m in morceaux) {
            val r = RUE_APRES.findAll(m).lastOrNull()?.groupValues?.get(1)?.trim()?.trimEnd('.', ',')
            if (!r.isNullOrBlank() && r.length >= 2 && !MOTS_CONSIGNE.containsMatchIn(r)) return r
        }
        if (morceaux.size >= 2) {
            val sansVerbe = morceaux.lastOrNull { !MOTS_CONSIGNE.containsMatchIn(it) && distance(it) == null }
            if (sansVerbe != null && sansVerbe.length >= 2) return sansVerbe
        }
        return null
    }

    /** Ce que Google Maps dit du reste du trajet : heure d'arrivée, temps restant, distance restante. */
    data class Trajet(val arrivee: String?, val duree: String?, val distance: String?)

    // Heure d'arrivée avec deux-points (« 17:16 ») ; « 1 h 05 » est une durée.
    private val HEURE = Regex("""(?<!\d)(\d{1,2}):(\d{2})(?!\d)""")
    private val DUREE = Regex("""(?<![\d:])(\d+\s*h(?:\s*\d+\s*(?:min)?)?|\d+\s*min)(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val DISTANCE_RESTE = Regex("""(?<![\p{L}\d.,])(\d+(?:[.,]\d+)?)\s*(km|m)(?![\p{L}\d])""", RegexOption.IGNORE_CASE)

    /** Lit le sous-texte de Google Maps (« 8 min · 2,1 km · Arrivée à 17:16 », dans un ordre quelconque). */
    fun trajet(reste: String?): Trajet {
        val t = propre(reste)
        if (t.isEmpty()) return Trajet(null, null, null)
        val h = HEURE.find(t)
        val arrivee = h?.let { it.groupValues[1].padStart(2, '0') + ":" + it.groupValues[2] }
        val sansHeure = if (h != null) t.removeRange(h.range) else t
        val duree = DUREE.find(sansHeure)?.value?.replace(Regex("\\s+"), " ")?.trim()
        val dist = DISTANCE_RESTE.find(sansHeure)?.value?.replace('.', ',')?.replace(Regex("\\s+"), " ")?.trim()
        return Trajet(arrivee, duree, dist)
    }

    /**
     * V49 : le contenu de l'écran « Destination » : heure d'arrivée, temps et distance restants (textes de Google Maps),
     * température (« 14° ») et ciel (code de [Meteo]), batterie du téléphone (%), avancement du trajet (%, par pas de 5),
     * et nuit (version sombre). Deux contenus égaux donnent la même image : elle n'est pas renvoyée.
     */
    data class Resume(
        val arrivee: String?,
        val duree: String?,
        val distance: String?,
        val temperature: String?,
        val ciel: Int?,
        val batterie: Int?,
        val avancement: Int?,
        val nuit: Boolean,
    )

    /** L'écran « Destination » à partir du sous-texte de Google Maps et du reste ; une batterie hors de 0 à 100 % est ignorée. */
    fun resume(t: Trajet, temperature: String?, ciel: Int?, batterie: Int?, avancement: Int?, nuit: Boolean): Resume =
        Resume(t.arrivee, t.duree, t.distance, temperature, ciel, batterie?.takeIf { it in 0..100 }, avancement, nuit)

    /**
     * V49 : l'avancement du trajet en %, par pas de 5 (l'anneau de l'écran Destination) : la part faite de la plus grande
     * distance restante vue depuis le départ. Null si l'une des deux est inconnue.
     */
    fun avancement(resteM: Int?, departM: Int?): Int? {
        if (resteM == null || departM == null || departM <= 0) return null
        val fait = (1.0 - resteM.toDouble() / departM).coerceIn(0.0, 1.0)
        return (Math.round(fait * 20) * 5).toInt()
    }

    /**
     * V49 : une valeur de l'écran Destination coupée en morceaux, chiffres (vrai : en gras) et le reste (unités, en
     * petit) : « 1 h 05 min » → « 1 », « h », « 05 », « min » (les espaces restent avec les unités). Le signe moins
     * d'une température et le « ° » vont avec les chiffres.
     */
    fun morceauxValeur(texte: String): List<Pair<String, Boolean>> {
        val morceaux = ArrayList<Pair<String, Boolean>>()
        val courant = StringBuilder()
        var chiffres = false
        for ((i, ch) in texte.withIndex()) {
            val signe = (ch == '-' || ch == '−') && texte.getOrNull(i + 1)?.isDigit() == true && !chiffres
            val estChiffre = ch.isDigit() || signe || ((ch == ',' || ch == '.' || ch == '°') && chiffres && courant.isNotEmpty())
            if (courant.isNotEmpty() && estChiffre != chiffres) {
                morceaux.add(courant.toString() to chiffres)
                courant.clear()
            }
            chiffres = estChiffre
            courant.append(ch)
        }
        if (courant.isNotEmpty()) morceaux.add(courant.toString() to chiffres)
        return morceaux
    }

    /**
     * Retire d'un fichier PNG les blocs IDAT vides (longueur 0), comme l'appli d'origine
     * (`ImageUtils.pngRemoveEmptyIdatChunk`) : l'encodeur d'Android peut en écrire un, et le scooter les refuse.
     * Rend le fichier tel quel s'il n'est pas un PNG lisible.
     */
    fun pngSansIdatVide(png: ByteArray): ByteArray {
        val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        if (png.size < 8 || !png.copyOfRange(0, 8).contentEquals(signature)) return png
        val sortie = java.io.ByteArrayOutputStream(png.size)
        sortie.write(png, 0, 8)
        var i = 8
        while (i + 12 <= png.size) {
            val longueur = ((png[i].toInt() and 0xFF) shl 24) or ((png[i + 1].toInt() and 0xFF) shl 16) or
                ((png[i + 2].toInt() and 0xFF) shl 8) or (png[i + 3].toInt() and 0xFF)
            if (longueur < 0 || i + 12 + longueur > png.size) return png
            val type = String(png, i + 4, 4, Charsets.US_ASCII)
            val fin = i + 12 + longueur
            if (!(type == "IDAT" && longueur == 0)) sortie.write(png, i, fin - i)
            i = fin
        }
        if (i != png.size) return png
        return sortie.toByteArray()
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
     * symbole du virage (1 octet), numéro de l'image du virage (2 octets, 0 = aucune), 11 valeurs sur 2 octets à 0
     * (autres images et positions),
     * conduite à gauche (0), mode nuit, limitation de vitesse « pas de donnée » (0 sur 2 octets + unité 0),
     * radar (0 + distance 0 sur 2 octets), angle (0 sur 2 octets), symbole après le virage (0xFF = aucun).
     */
    fun charge(
        e: Etape,
        nuit: Boolean = false,
        idImage: Int = 0,
        idRueSuivante: Int = 0,
        idResume: Int = 0,
        idRueActuelle: Int = 0,
    ): ByteArray {
        val out = ByteArray(TAILLE_CHARGE)
        put32(out, 0, (e.distanceM ?: 0).coerceIn(0, 9_999_999))
        put16(out, 4, 0)
        out[6] = e.fleche.symbole(e.distanceM).toByte()
        // octets 7-8 : image du prochain virage (0 = aucune) ; 9-10 rue actuelle (V46) ; 11-12 prochaine rue ;
        // 13-14 écran « Destination » ; 15 à 30 : cartes et positions, à 0
        put16(out, 7, idImage.coerceIn(0, PLACES_IMAGES))
        put16(out, 9, idRueActuelle.coerceIn(0, PLACES_IMAGES))
        put16(out, 11, idRueSuivante.coerceIn(0, PLACES_IMAGES))
        put16(out, 13, idResume.coerceIn(0, PLACES_IMAGES))
        out[31] = 0
        out[32] = if (nuit) 1 else 0
        // 33-34 limitation, 35 unité, 36 radar, 37-38 distance radar, 39-40 angle : 0
        out[41] = 0xFF.toByte()
        return out
    }

    /**
     * Attribut de la négociation de la tâche navigation. V50 : SUITE (2), envoyé toutes les 10 s tant que la page est
     * ouverte, comme l'appli d'origine (`SEND_CONTINUE_TASK` de `SunrayTransferFileTaskHandler`) : sans lui, le scooter
     * ferme la tâche dès que sa page n'est plus affichée (on change d'écran → la page GPS disparaît).
     */
    enum class Ouverture(val code: Int) { DEBUT(1), SUITE(2), FIN(3), ANNULER(6) }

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

    /** Suite d'étapes du bouton d'essai : les principales flèches. */
    fun etapesEssai(): List<Etape> = listOf(
        Etape(Fleche.TOUT_DROIT, 1200, "Continuez sur Avenue de l'Essai", reste = "9 min · 3,4 km · Arrivée à 18:05"),
        Etape(Fleche.DROITE, 800, "Tournez à droite sur Rue des Exemples", reste = "8 min · 2,6 km · Arrivée à 18:05"),
        Etape(Fleche.DROITE, 50, "Tournez à droite sur Rue des Exemples", reste = "7 min · 1,9 km · Arrivée à 18:05"),
        Etape(Fleche.GAUCHE, 300, "Tournez à gauche sur Boulevard du Test", reste = "6 min · 1,8 km · Arrivée à 18:06"),
        Etape(Fleche.LEGEREMENT_DROITE, 200, "Serrez légèrement à droite vers Centre-ville", reste = "5 min · 1,4 km · Arrivée à 18:06"),
        Etape(Fleche.ROND_POINT, 150, "Au rond-point, prenez la 2e sortie sur Avenue du Rond", 2, "4 min · 1,1 km · Arrivée à 18:06"),
        Etape(Fleche.ROND_POINT, 150, "Au rond-point, prenez la 3e sortie sur Chemin d'Essai", 3, "3 min · 800 m · Arrivée à 18:06"),
        Etape(Fleche.DEMI_TOUR, 200, "Faites demi-tour sur Chemin d'Essai", reste = "2 min · 500 m · Arrivée à 18:07"),
        Etape(Fleche.ARRIVEE, 80, "Vous êtes arrivé", reste = "1 min · 80 m · Arrivée à 18:07"),
    )

    // ------------------------------------------------------------------ images des flèches

    /** Nom de l'image de la flèche (sans « .jpg »), ou null s'il n'y a rien à montrer (calcul du trajet). */
    fun nomImage(e: Etape): String? = when (e.fleche) {
        Fleche.CALCUL, Fleche.RECALCUL -> null
        Fleche.TOUT_DROIT -> "tout_droit"
        Fleche.DROITE -> "droite"
        Fleche.GAUCHE -> "gauche"
        Fleche.LEGEREMENT_DROITE, Fleche.SERRER_DROITE -> "legerement_droite"
        Fleche.LEGEREMENT_GAUCHE, Fleche.SERRER_GAUCHE -> "legerement_gauche"
        Fleche.FRANCHEMENT_DROITE -> "franchement_droite"
        Fleche.FRANCHEMENT_GAUCHE -> "franchement_gauche"
        Fleche.DEMI_TOUR -> "demi_tour"
        Fleche.ROND_POINT -> when (val n = e.sortie) {
            null -> "rond_point"
            in 1..3 -> "rond_point_$n"
            else -> if (n >= 4) "rond_point_4" else "rond_point"
        }
        Fleche.SORTIE_DROITE -> "sortie_droite"
        Fleche.SORTIE_GAUCHE -> "sortie_gauche"
        Fleche.ARRIVEE -> "arrivee"
    }

    /** Numéro de l'image sur le scooter (1 à [PLACES_IMAGES]) ; 0 si le nom est inconnu. */
    fun idImage(nom: String): Int = NOMS_IMAGES.indexOf(nom) + 1

    /** Opérations du message 0x0B : envoyer un fichier, le terminer, le supprimer. */
    const val IMAGE_ENVOYER = 1
    const val IMAGE_TERMINER = 2

    /** V46 : opération « supprimer » du contrôle 0B (`FILE_NEGOTIATE_OPERATION_CODE.DELETE` de l'appli d'origine). */
    const val IMAGE_EFFACER = 3

    /**
     * V46 : contrôle 0B qui efface l'image `idImage` du scooter, comme l'appli d'origine avant de réutiliser un numéro
     * (`DeleteImageThread` → `deleteNavigationFile`) : sinon le scooter répond « existe déjà » et garde l'ancienne image.
     * Même forme que [controleImage], sans somme de contrôle ni taille.
     */
    fun controleEffacer(tache: Int, transfert: Int, idImage: Int): ByteArray {
        require(tache in 1..0xFFFF) { "numéro de tâche incorrect" }
        require(transfert in 1..0xFFFF) { "numéro de transfert incorrect" }
        require(idImage in 1..PLACES_IMAGES) { "numéro d'image incorrect" }
        val out = ByteArray(32)
        put16(out, 0, tache)
        put16(out, 2, IMAGE_EFFACER)
        put16(out, 4, transfert)
        put16(out, 6, idImage)
        // 8-21 : zéros ; 22-25 : pas de somme ; 26-29 : taille 0 ; 30-31 : pas de nom
        return out
    }

    /**
     * Message 0x0B pour une image de navigation (32 octets) : tâche, opération, numéro de transfert, numéro de l'image
     * (2 octets) suivi de 14 zéros à la place de la somme MD5 (comme l'appli d'origine, `mFileId` sans `mMd5`),
     * CRC32 du fichier complété à un multiple de 4 ([crcScooter]), taille réelle, pas de nom (longueur 0).
     */
    fun controleImage(tache: Int, operation: Int, transfert: Int, idImage: Int, octets: ByteArray): ByteArray {
        require(tache in 1..0xFFFF) { "numéro de tâche incorrect" }
        require(transfert in 1..0xFFFF) { "numéro de transfert incorrect" }
        require(idImage in 1..PLACES_IMAGES) { "numéro d'image incorrect" }
        require(operation == IMAGE_ENVOYER || operation == IMAGE_TERMINER) { "opération non prévue" }
        val out = ByteArray(32)
        put16(out, 0, tache)
        put16(out, 2, operation)
        put16(out, 4, transfert)
        put16(out, 6, idImage)
        // 8-21 : zéros
        put32(out, 22, crcScooter(octets).toInt())
        put32(out, 26, octets.size)
        // 30-31 : pas de nom de fichier
        return out
    }

    /**
     * Somme de contrôle CRC32 telle que l'appli d'origine la calcule (`SunrayTransferFileTaskHandler$1`) : le fichier est
     * complété par des zéros jusqu'à un multiple de 4 octets avant le calcul (le scooter compte par mots de 4 octets).
     * Sans ce complément, le scooter refuse l'image à la fin avec le code 8 « données incorrectes » (essai V37, 15:46).
     */
    // ------------------------------------------------------------------ dessins de Google Maps reconnus (V46)

    /**
     * Noms des dessins de manœuvre de Google Maps (ses ressources « maneuver_… », d'après le projet libre PebbleNTN),
     * comparés au dessin de la notification pour savoir quelle manœuvre il montre.
     */
    val NOMS_MANOEUVRES: List<String> = run {
        val cotes = listOf("left", "right")
        val tournants = listOf("normal", "slight", "sharp", "keep", "u_turn")
        val n = mutableListOf("maneuver_depart", "maneuver_straight", "maneuver_merge", "maneuver_name_change",
            "maneuver_destination", "maneuver_destination_left", "maneuver_destination_right", "maneuver_destination_straight")
        for (c in cotes) {
            n += listOf("maneuver_turn_normal_$c", "maneuver_turn_slight_$c", "maneuver_turn_sharp_$c", "maneuver_u_turn_$c",
                "maneuver_fork_$c", "maneuver_keep_$c", "maneuver_merge_$c")
            for (t in tournants) {
                n += "maneuver_off_ramp_${t}_$c"
                n += "maneuver_on_ramp_${t}_$c"
            }
        }
        for (sens in listOf("ccw", "cw")) {
            n += listOf("maneuver_roundabout_enter_$sens", "maneuver_roundabout_exit_$sens", "maneuver_roundabout_enter_and_exit_$sens",
                "maneuver_roundabout_enter_and_exit_${sens}_straight", "maneuver_roundabout_enter_and_exit_${sens}_u_turn")
            for (t in listOf("normal", "slight", "sharp")) for (c in cotes) n += "maneuver_roundabout_enter_and_exit_${sens}_${t}_$c"
        }
        n
    }

    /** La flèche (et donc le symbole du scooter) d'un dessin de Google Maps ; null si le nom est inconnu. */
    fun flecheManoeuvre(nom: String): Fleche? {
        val n = nom.removePrefix("maneuver_")
        val gauche = n.endsWith("_left")
        val droite = n.endsWith("_right")
        fun cote(g: Fleche, d: Fleche): Fleche? = if (gauche) g else if (droite) d else null
        return when {
            n.startsWith("destination") -> Fleche.ARRIVEE
            n.startsWith("roundabout") -> Fleche.ROND_POINT
            n.startsWith("off_ramp") -> cote(Fleche.SORTIE_GAUCHE, Fleche.SORTIE_DROITE)
            n.contains("u_turn") -> Fleche.DEMI_TOUR
            n.startsWith("fork_") || n.startsWith("keep_") || n.startsWith("merge_") || n.contains("_keep_") ->
                cote(Fleche.SERRER_GAUCHE, Fleche.SERRER_DROITE)
            n.contains("sharp") -> cote(Fleche.FRANCHEMENT_GAUCHE, Fleche.FRANCHEMENT_DROITE)
            n.contains("slight") -> cote(Fleche.LEGEREMENT_GAUCHE, Fleche.LEGEREMENT_DROITE)
            n.contains("normal") -> cote(Fleche.GAUCHE, Fleche.DROITE)
            n == "straight" || n == "depart" || n == "merge" || n == "name_change" -> Fleche.TOUT_DROIT
            else -> null
        }
    }

    /** En mots, pour le journal et l'écran de l'appli : « rond-point, sortie à droite », « serrez à gauche »… */
    fun motManoeuvre(nom: String, fleche: Fleche): String {
        val n = nom.removePrefix("maneuver_")
        if (!n.startsWith("roundabout")) return fleche.mot
        return when {
            n.startsWith("roundabout_enter_") && !n.contains("and_exit") -> "entrée du rond-point"
            n.startsWith("roundabout_exit_") -> "sortie du rond-point"
            n.endsWith("_u_turn") -> "rond-point, demi-tour"
            n.endsWith("_straight") -> "rond-point, tout droit"
            n.endsWith("_left") || n.endsWith("_right") -> {
                val cote = if (n.endsWith("_left")) "à gauche" else "à droite"
                val combien = when {
                    n.contains("_slight_") -> "légèrement "
                    n.contains("_sharp_") -> "franchement "
                    else -> ""
                }
                "rond-point, sortie $combien$cote"
            }
            else -> "rond-point"
        }
    }

    /** Côté des formes comparées. */
    const val COTE_FORME = 32

    /**
     * Forme d'un dessin pour la comparaison : la transparence (0 à 255, `largeur` par ligne) recadrée sur ce qui est
     * dessiné, ramenée sur [COTE_FORME] x [COTE_FORME] sans la déformer. Null si le dessin est vide.
     */
    fun formeNormalisee(alpha: IntArray, largeur: Int): ByteArray? {
        if (largeur <= 0 || alpha.isEmpty() || alpha.size % largeur != 0) return null
        val hauteur = alpha.size / largeur
        var x0 = largeur
        var y0 = hauteur
        var x1 = -1
        var y1 = -1
        for (y in 0 until hauteur) for (x in 0 until largeur) {
            if (alpha[y * largeur + x] >= 64) {
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                if (y > y1) y1 = y
            }
        }
        if (x1 < 0) return null
        val w = x1 - x0 + 1
        val h = y1 - y0 + 1
        val cote = maxOf(w, h).toDouble()
        val dx = (cote - w) / 2.0
        val dy = (cote - h) / 2.0
        val somme = DoubleArray(COTE_FORME * COTE_FORME)
        val poids = DoubleArray(COTE_FORME * COTE_FORME)
        for (y in y0..y1) for (x in x0..x1) {
            val fx = ((x - x0 + dx + 0.5) / cote * COTE_FORME).toInt().coerceIn(0, COTE_FORME - 1)
            val fy = ((y - y0 + dy + 0.5) / cote * COTE_FORME).toInt().coerceIn(0, COTE_FORME - 1)
            somme[fy * COTE_FORME + fx] += alpha[y * largeur + x].coerceIn(0, 255).toDouble()
            poids[fy * COTE_FORME + fx] += 1.0
        }
        // Les cases sans pixel (dessin plus petit que 32 px) prennent la moyenne de la case correspondante.
        return ByteArray(COTE_FORME * COTE_FORME) { i ->
            (if (poids[i] > 0) somme[i] / poids[i] else 0.0).toInt().coerceIn(0, 255).toByte()
        }
    }

    /** Écart entre deux formes : 0 identiques, 1 rien en commun. */
    fun ecartFormes(a: ByteArray, b: ByteArray): Double {
        var diff = 0.0
        var total = 0.0
        for (i in a.indices) {
            val x = a[i].toInt() and 0xFF
            val y = b[i].toInt() and 0xFF
            diff += kotlin.math.abs(x - y)
            total += maxOf(x, y)
        }
        return if (total <= 0.0) 1.0 else diff / total
    }

    /** Au-delà de cet écart, la forme n'est pas reconnue. */
    const val ECART_MAX = 0.30

    /**
     * Le nom du dessin de Google Maps le plus proche de `forme`, s'il est assez proche ; null sinon, ou si deux dessins
     * de manœuvres différentes sont presque aussi proches l'un que l'autre.
     */
    fun reconnaitre(forme: ByteArray, references: List<Pair<String, ByteArray>>): String? {
        val tries = references.map { it.first to ecartFormes(forme, it.second) }.sortedBy { it.second }
        val premier = tries.firstOrNull() ?: return null
        if (premier.second > ECART_MAX) return null
        val f = flecheManoeuvre(premier.first) ?: return null
        val autre = tries.drop(1).firstOrNull { flecheManoeuvre(it.first) != f }
        if (autre != null && autre.second - premier.second < 0.03) return null
        return premier.first
    }

    // ------------------------------------------------------------------ nuit (V46)

    /**
     * Vrai si le soleil est couché (centre du soleil sous -0,833°, comme l'heure officielle du coucher) à cet endroit et à
     * cet instant. Calcul astronomique simple (précision de l'ordre de la minute), sans Internet.
     */
    fun nuit(latitude: Double, longitude: Double, instantMs: Long): Boolean = hauteurSoleil(latitude, longitude, instantMs) < -0.833

    /** Hauteur du soleil au-dessus de l'horizon, en degrés. */
    fun hauteurSoleil(latitude: Double, longitude: Double, instantMs: Long): Double {
        val d = instantMs / 86_400_000.0 + 2_440_587.5 - 2_451_545.0
        val g = Math.toRadians((357.529 + 0.98560028 * d) % 360.0)
        val q = (280.459 + 0.98564736 * d) % 360.0
        val l = Math.toRadians(q + 1.915 * kotlin.math.sin(g) + 0.020 * kotlin.math.sin(2 * g))
        val e = Math.toRadians(23.439 - 0.00000036 * d)
        val ra = kotlin.math.atan2(kotlin.math.cos(e) * kotlin.math.sin(l), kotlin.math.cos(l))
        val dec = kotlin.math.asin(kotlin.math.sin(e) * kotlin.math.sin(l))
        val tsl = Math.toRadians(((280.46061837 + 360.98564736629 * d) % 360.0) + longitude)
        val angle = tsl - ra
        val lat = Math.toRadians(latitude)
        val s = kotlin.math.sin(lat) * kotlin.math.sin(dec) + kotlin.math.cos(lat) * kotlin.math.cos(dec) * kotlin.math.cos(angle)
        return Math.toDegrees(kotlin.math.asin(s.coerceIn(-1.0, 1.0)))
    }

    fun crcScooter(octets: ByteArray): Long {
        val crc = CRC32()
        crc.update(octets)
        val reste = octets.size % 4
        if (reste != 0) crc.update(ByteArray(4 - reste))
        return crc.value
    }

    /** Message 0x0D : tâche, numéro de transfert, 1, puis un morceau de l'image. */
    fun donneesImage(tache: Int, transfert: Int, octets: ByteArray, debut: Int, fin: Int): ByteArray {
        require(debut in 0..fin && fin <= octets.size) { "morceau incorrect" }
        val out = ByteArray(6 + fin - debut)
        put16(out, 0, tache)
        put16(out, 2, transfert)
        put16(out, 4, 1)
        System.arraycopy(octets, debut, out, 6, fin - debut)
        return out
    }

    /**
     * Faut-il renvoyer l'étape au scooter ? Oui si la flèche ou la consigne change, ou si la distance a changé et que
     * le dernier envoi date d'au moins `ecartMs`, et au plus tard toutes les 10 s.
     */
    fun aEnvoyer(avant: Etape?, apres: Etape, depuisDernierEnvoiMs: Long, ecartMs: Long = 1500L): Boolean {
        if (avant == null) return true
        if (avant.fleche != apres.fleche || avant.consigne != apres.consigne || avant.dessin != apres.dessin) return true
        if (avant.fleche.symbole(avant.distanceM) != apres.fleche.symbole(apres.distanceM)) return true
        if (avant.distanceM != apres.distanceM) return depuisDernierEnvoiMs >= ecartMs
        return depuisDernierEnvoiMs >= 10_000L
    }
}
