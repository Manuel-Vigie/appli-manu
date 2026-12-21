package fr.kymco

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Le lien entre Google Maps et l'écran du scooter (V33) : `NotifService` passe ici chaque notification de navigation de
 * Google Maps ; on la lit ([Guidage.lire]) et on envoie la flèche et la distance au scooter (commande 0x08).
 * Les textes de Google Maps (noms de rues) ne sont jamais écrits au journal : seulement « À droite dans 200 m ».
 */
object GuidageScooter {
    private val ui = Handler(Looper.getMainLooper())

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
        if (!Guidage.aEnvoyer(envoyee, e, maintenant - dernierEnvoi)) return
        if (Reglages.guidageOuvrir(ctx) && !ouverte) {
            tacheOuverte = nouvelleTache()
            ouverte = Liaison.envoyerOuvertureGuidage(tacheOuverte, Guidage.Ouverture.DEBUT)
        }
        val avant = envoyee
        val changement = avant == null || avant.fleche != e.fleche || avant.consigne != e.consigne
        if (Liaison.envoyerGuidage(e, changement)) {
            envoyee = e
            dernierEnvoi = maintenant
        }
    }

    /** La notification de navigation de Google Maps a disparu : navigation finie. */
    fun finNavigation() {
        if (!enCours) return
        enCours = false
        envoyee = null
        Liaison.journal("Guidage : navigation finie dans Google Maps.")
        if (ouverte) {
            Liaison.envoyerOuvertureGuidage(tacheOuverte, Guidage.Ouverture.FIN)
            ouverte = false
        }
    }

    /**
     * Bouton d'essai : 8 flèches, 3 s chacune, sans Google Maps. Avec `ouvrir`, on ouvre d'abord la tâche « navigation »
     * du tableau de bord (négociation 0x0A, début) et on la ferme à la fin.
     */
    fun essai(ouvrir: Boolean, fini: (String) -> Unit) {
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
                Liaison.journal(
                    "Guidage : essai " + (if (ouvrir) "avec ouverture de la page navigation" else "simple") +
                        " (8 flèches, 3 s chacune).",
                )
                var tache = 0
                if (ouvrir) {
                    tache = nouvelleTache()
                    Liaison.envoyerOuvertureGuidage(tache, Guidage.Ouverture.DEBUT)
                    Thread.sleep(1500)
                }
                for (e in Guidage.etapesEssai()) {
                    if (!Liaison.connecte()) {
                        message = "Essai arrêté : le scooter s'est déconnecté."
                        break
                    }
                    Liaison.envoyerGuidage(e, true)
                    Thread.sleep(3000)
                }
                if (ouvrir && Liaison.connecte()) Liaison.envoyerOuvertureGuidage(tache, Guidage.Ouverture.FIN)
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
