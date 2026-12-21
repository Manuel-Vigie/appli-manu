package fr.kymco

import android.content.Context

/** Réglages des messages envoyés au tableau de bord (gardés sur le téléphone). */
object Reglages {
    /** Applis cochées au départ : les messageries courantes. */
    val APPLIS_PAR_DEFAUT = setOf("com.whatsapp", "com.facebook.orca", "org.telegram.messenger", "org.thoughtcrime.securesms")

    private fun p(ctx: Context) = ctx.getSharedPreferences("reglages", Context.MODE_PRIVATE)

    fun notifications(ctx: Context): Boolean = p(ctx).getBoolean("notifications", true)
    fun appels(ctx: Context): Boolean = p(ctx).getBoolean("appels", true)
    fun sms(ctx: Context): Boolean = p(ctx).getBoolean("sms", true)

    /** Vrai : le tableau de bord ne montre que « qui écrit », pas le texte (l'écran se voit de l'extérieur). */
    fun masquerTexte(ctx: Context): Boolean = p(ctx).getBoolean("masquer", false)

    /** Vrai : la météo part toute seule vers le tableau de bord à la connexion, puis toutes les 20 minutes. */
    fun meteoAuto(ctx: Context): Boolean = p(ctx).getBoolean("meteo_auto", true)

    /**
     * Vrai : un message écrit s'affiche aussi sur le tableau de bord : à la connexion (lieu et temps des heures suivantes),
     * puis « Météo à jour » à chaque mise à jour, pour voir que ça marche.
     */
    fun meteoMessage(ctx: Context): Boolean = p(ctx).getBoolean("meteo_message", true)

    /**
     * Vrai : le message météo part en plusieurs notes (une pour maintenant, une par heure suivante) que le scooter empile en
     * « 1/4, 2/4… » ; faux : une seule note, avec des points au milieu. Le scooter ne sait pas couper une ligne (essai du 21/12/2026).
     */
    fun meteoNotes(ctx: Context): Boolean = p(ctx).getBoolean("meteo_notes", true)

    /** Vrai : une notification discrète (sans son) du téléphone dit à chaque mise à jour si la météo est bien partie. */
    fun meteoNotifTel(ctx: Context): Boolean = p(ctx).getBoolean("meteo_notif_tel", true)

    /** Vrai : une notification du téléphone prévient quand quelque chose est à savoir (batterie, pneus, entretien). */
    fun alertesTel(ctx: Context): Boolean = p(ctx).getBoolean("alertes_tel", true)

    /** Vrai : la même alerte s'affiche aussi sur le tableau de bord du scooter (messages « Alerte scooter »). */
    fun alertesScooter(ctx: Context): Boolean = p(ctx).getBoolean("alertes_scooter", true)

    /** Vrai : l'appli guette le scooter en arrière-plan et se connecte toute seule quand il est en route. */
    fun connexionAuto(ctx: Context): Boolean = p(ctx).getBoolean("connexion_auto", true)

    /** Vrai : les consignes de Google Maps (flèche et distance) sont recopiées sur l'écran du scooter (V33). */
    fun guidage(ctx: Context): Boolean = p(ctx).getBoolean("guidage", true)

    /** Vrai : on ouvre d'abord la page navigation du scooter (négociation 0x0A), comme l'appli d'origine. Essai, éteint au départ. */
    fun guidageOuvrir(ctx: Context): Boolean = p(ctx).getBoolean("guidage_ouvrir", false)

    fun regler(ctx: Context, cle: String, valeur: Boolean) {
        p(ctx).edit().putBoolean(cle, valeur).apply()
    }

    fun applis(ctx: Context): Set<String> = HashSet(p(ctx).getStringSet("applis", APPLIS_PAR_DEFAUT) ?: APPLIS_PAR_DEFAUT)

    fun appliActive(ctx: Context, paquet: String): Boolean = paquet in applis(ctx)

    fun reglerAppli(ctx: Context, paquet: String, actif: Boolean) {
        val s = applis(ctx).toMutableSet()
        if (actif) s.add(paquet) else s.remove(paquet)
        p(ctx).edit().putStringSet("applis", s).apply()
    }
}
