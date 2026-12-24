package fr.kymco

/**
 * Le rythme de la veille (connexion automatique au scooter). Sans Android, pour pouvoir être testé.
 * Un essai de connexion à un scooter éteint dure une dizaine de secondes : on ne le répète donc pas sans arrêt.
 */
object PlanVeille {
    /** Premières minutes de recherche (après l'ouverture de l'appli ou une coupure) : un essai toutes les 30 s. */
    const val DELAI_RAPIDE_MS = 30_000L
    const val RAPIDE_PENDANT_MS = 5L * 60L * 1000L

    /** Ensuite : un essai par minute, pour ménager la batterie. */
    const val DELAI_LENT_MS = 60_000L

    /**
     * V51 : pendant une navigation Google Maps (lancée avant de monter sur le scooter), un essai toutes les 15 s : la
     * page GPS du scooter s'allume vite après le contact. Seulement le temps de la navigation (batterie).
     */
    const val DELAI_NAVIGATION_MS = 15_000L

    /** Liaison déjà ouverte : on regarde seulement de temps en temps si elle tient encore. */
    const val DELAI_LIAISON_MS = 15_000L

    /** Bluetooth éteint, scooter pas associé, autorisation manquante : on revérifie dans une minute. */
    const val DELAI_CONDITIONS_MS = 60_000L

    /** Après un « Déconnecter » demandé par la personne, la veille se tait un moment. */
    const val PAUSE_APRES_DECONNEXION_MS = 10L * 60L * 1000L

    /** Temps à attendre avant le prochain essai, selon le temps déjà passé à chercher (et V51 : navigation en cours). */
    fun delaiApresEssai(depuisDebutRechercheMs: Long, navigation: Boolean = false): Long = when {
        navigation -> DELAI_NAVIGATION_MS
        depuisDebutRechercheMs < RAPIDE_PENDANT_MS -> DELAI_RAPIDE_MS
        else -> DELAI_LENT_MS
    }

    /** Temps de pause qui reste après une déconnexion voulue (0 = pas de pause). `derniereVoulue` négatif : jamais. */
    fun pauseRestante(maintenantMs: Long, derniereVoulueMs: Long): Long {
        if (derniereVoulueMs < 0) return 0L
        val reste = derniereVoulueMs + PAUSE_APRES_DECONNEXION_MS - maintenantMs
        return if (reste > 0) reste else 0L
    }
}
