package fr.kymco

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Le lien entre Google Maps et l'écran du scooter : `NotifService` passe ici chaque notification de navigation de
 * Google Maps ; on la lit ([Guidage.lire]), on ouvre la page navigation du scooter (négociation 0x0A) puis on envoie
 * le symbole et la distance (commande 0x08). Essai du 21/12/2026 (V33) : sans l'ouverture, le scooter ne montre rien.
 * Les textes de Google Maps (noms de rues) ne sont jamais écrits au journal : seulement « À droite dans 200 m ».
 */
object GuidageScooter {
    private val ui = Handler(Looper.getMainLooper())

    /** Délai entre l'ouverture de la page navigation et la première consigne. */
    private const val APRES_OUVERTURE_MS = 1500L

    /** Durée de chaque symbole pendant l'essai. */
    private const val ESSAI_PAR_ETAPE_MS = 4000L

    /** La dernière consigne lue (pour l'écran de l'appli), même si le scooter n'est pas connecté. */
    @Volatile var derniere: Guidage.Etape? = null
        private set

    @Volatile var derniereHeure = 0L
        private set

    /** Vrai pendant une navigation Google Maps (sa notification est là). */
    @Volatile var enCours = false
        private set

    @Volatile var essaiEnCours = false
        private set

    @Volatile private var dernierEnvoi = 0L
    @Volatile private var envoyee: Guidage.Etape? = null
    @Volatile private var ouverte = false
    @Volatile private var illisibleSignale = false
    private var tacheOuverte = 0
    private var compteurTache = 0

    @Synchronized
    private fun nouvelleTache(): Int {
        compteurTache = (compteurTache % 0x0FFF) + 1
        return 0x4000 + compteurTache
    }

    /** Une notification de navigation de Google Maps vient d'arriver ou de changer. */
    fun surNotification(ctx: Context, titre: String?, texte: String?, sousTexte: String?) {
        if (!Reglages.guidage(ctx) || essaiEnCours) return
        val maintenant = SystemClock.elapsedRealtime()
        if (!enCours) {
            enCours = true
            envoyee = null
            illisibleSignale = false
            Liaison.journal("Guidage : Google Maps a démarré une navigation.")
        }
        val e = Guidage.lire(titre, texte, sousTexte)
        if (e == null) {
            if (!illisibleSignale) {
                illisibleSignale = true
                Liaison.journal(
                    "Guidage : consigne de Google Maps non comprise (" +
                        (if (titre.isNullOrBlank() && texte.isNullOrBlank()) "notification sans texte" else "mots inconnus") + ").",
                )
            }
            return
        }
        derniere = e
        derniereHeure = maintenant
        if (!Liaison.connecte()) {
            ouverte = false
            envoyee = null
            return
        }
        if (!e.fleche.montrable) return
        if (!ouverte) {
            tacheOuverte = nouvelleTache()
            ouverte = Liaison.envoyerOuvertureGuidage(tacheOuverte, Guidage.Ouverture.DEBUT)
            if (ouverte) {
                // La première consigne part un peu après l'ouverture (la dernière lue à ce moment-là).
                ui.postDelayed({ envoyer(derniere, SystemClock.elapsedRealtime()) }, APRES_OUVERTURE_MS)
            }
            return
        }
        if (!Guidage.aEnvoyer(envoyee, e, maintenant - dernierEnvoi)) return
        envoyer(e, maintenant)
    }

    private fun envoyer(e: Guidage.Etape?, maintenant: Long) {
        if (e == null || !e.fleche.montrable || !enCours || !ouverte) return
        val avant = envoyee
        val changement = avant == null || avant.fleche != e.fleche || avant.consigne != e.consigne
        if (Liaison.envoyerGuidage(e, changement)) {
            envoyee = e
            dernierEnvoi = maintenant
        }
    }

    /** La notification de navigation de Google Maps a disparu : navigation finie, on ferme la page navigation. */
    fun finNavigation() {
        if (!enCours) return
        enCours = false
        envoyee = null
        Liaison.journal("Guidage : navigation finie dans Google Maps.")
        if (ouverte) {
            if (Liaison.connecte()) Liaison.envoyerOuvertureGuidage(tacheOuverte, Guidage.Ouverture.FIN)
            ouverte = false
        }
    }

    /**
     * Bouton d'essai : ouvre la page navigation du scooter, montre les principaux symboles (4 s chacun), puis la ferme.
     * `etape` est appelé (sur le fil principal) à chaque symbole, `fini` à la fin.
     */
    fun essai(etape: (Guidage.Etape) -> Unit, fini: (String) -> Unit) {
        if (essaiEnCours) {
            fini("Un essai est déjà en cours.")
            return
        }
        if (!Liaison.connecte()) {
            fini("Connectez d'abord le scooter (écran principal).")
            return
        }
        essaiEnCours = true
        Thread {
            var message = "Essai terminé."
            try {
                val etapes = Guidage.etapesEssai()
                Liaison.journal("Guidage : essai des symboles (" + etapes.size + " symboles, 4 s chacun).")
                val tache = nouvelleTache()
                Liaison.envoyerOuvertureGuidage(tache, Guidage.Ouverture.DEBUT)
                Thread.sleep(APRES_OUVERTURE_MS)
                for (e in etapes) {
                    if (!Liaison.connecte()) {
                        message = "Essai arrêté : le scooter s'est déconnecté."
                        break
                    }
                    ui.post { etape(e) }
                    Liaison.envoyerGuidage(e, true)
                    Thread.sleep(ESSAI_PAR_ETAPE_MS)
                }
                if (Liaison.connecte()) Liaison.envoyerOuvertureGuidage(tache, Guidage.Ouverture.FIN)
                Liaison.journal("Guidage : essai terminé.")
            } catch (e: InterruptedException) {
                message = "Essai interrompu."
            } finally {
                essaiEnCours = false
                val m = message
                ui.post { fini(m) }
            }
        }.start()
    }
}
