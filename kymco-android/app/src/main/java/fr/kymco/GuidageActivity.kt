package fr.kymco

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Guidage GPS (V33) : Google Maps calcule le trajet sur le téléphone, l'appli recopie la flèche et la distance sur
 * l'écran du scooter. Deux boutons d'essai montrent les flèches du scooter sans rouler.
 */
class GuidageActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var etatAcces: TextView
    private lateinit var toucheAcces: View
    private lateinit var enCeMoment: TextView
    private lateinit var resultatEssai: TextView
    private var essaiEtape: String? = null

    private val suivi = object : Runnable {
        override fun run() {
            majEnCeMoment()
            if (!isDestroyed) ui.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Liaison.init(applicationContext)
        val page = Ui.page(this, "GUIDAGE GPS", "Les flèches de Google Maps sur le scooter", Palette.violet)
        val c = page.contenu

        c.addView(Ui.legende(this, "Comment faire"))
        val mode = Ui.panneau(this)
        mode.addView(
            Ui.texte(
                this,
                "1. Connectez le scooter (ou laissez la connexion automatique le faire).\n" +
                    "2. Dans Google Maps, choisissez la destination et touchez « Démarrer ».\n" +
                    "3. La flèche et la distance du prochain virage s'affichent sur l'écran du scooter.\n\n" +
                    "L'appli envoie au scooter une flèche dessinée (tout droit, à droite, à gauche, légèrement, franchement, " +
                    "demi-tour, rond-point avec sa sortie, sortie d'autoroute, arrivée) et la distance. La voix de Google, " +
                    "dans le casque, complète. Pas de carte sur le scooter.",
                14f, Palette.texte, false,
            ),
        )
        mode.addView(
            Ui.rangee(
                this, 64f,
                Ui.touche(this, "Ouvrir Google Maps", Icons.MAP, Palette.vert, false) { ouvrirMaps() },
            ),
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(8f) },
        )
        c.addView(mode, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        c.addView(Ui.legende(this, "En ce moment"))
        val maintenant = Ui.panneau(this)
        enCeMoment = Ui.texte(this, "", 16f, Palette.texte, true)
        maintenant.addView(enCeMoment)
        c.addView(maintenant, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        c.addView(Ui.legende(this, "Réglages"))
        val reglages = Ui.panneau(this)
        reglages.addView(interrupteur("Recopier le guidage de Google Maps sur le scooter", "guidage", Reglages.guidage(this)))
        c.addView(reglages, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        c.addView(Ui.legende(this, "Autorisation"))
        val acces = Ui.panneau(this)
        acces.addView(Ui.texte(this, "Accès aux notifications (pour lire Google Maps)", 15f, Palette.texte, true))
        etatAcces = Ui.texte(this, "", 13f, Palette.discret, false)
        acces.addView(etatAcces)
        toucheAcces = Ui.rangee(
            this, 64f,
            Ui.touche(this, "Ouvrir les réglages", Icons.BELL, Palette.rose, false) {
                try {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                } catch (e: Exception) {
                    Toast.makeText(this, "Impossible d'ouvrir ce réglage.", Toast.LENGTH_LONG).show()
                }
            },
        )
        acces.addView(toucheAcces, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(8f) })
        c.addView(acces, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        c.addView(Ui.legende(this, "Essais (scooter connecté, à l'arrêt)"))
        c.addView(
            Ui.rangee(
                this, 64f,
                Ui.touche(this, "Essai des flèches", Icons.PLAY, Palette.cyan, false) { lancerEssai() },
            ),
        )
        resultatEssai = Ui.texte(
            this,
            "L'essai ouvre la page navigation du scooter (le scooter met jusqu'à 10 secondes à répondre), puis envoie 9 " +
                "flèches en petites images, 5 secondes chacune : tout droit, à droite (loin puis près), à gauche, légèrement à " +
                "droite, rond-point 2e et 3e sortie, demi-tour, arrivée. La flèche envoyée s'affiche ici en même temps, avec la " +
                "réponse du scooter : comparez avec son écran.",
            12f, Palette.discret, false,
        )
        resultatEssai.setPadding(Ui.dpi(4f), Ui.dpi(6f), 0, 0)
        c.addView(resultatEssai)

        Ui.entree(page)
    }

    override fun onResume() {
        super.onResume()
        majAcces()
        ui.post(suivi)
    }

    override fun onPause() {
        ui.removeCallbacks(suivi)
        super.onPause()
    }

    private fun accesDonne(): Boolean {
        val liste = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val moi = ComponentName(this, NotifService::class.java).flattenToString()
        return liste.split(':').any { it == moi }
    }

    private fun majAcces() {
        val ok = accesDonne()
        etatAcces.text = if (ok) "Donné : l'appli peut lire les consignes de Google Maps." else "Pas encore donné : sans lui, pas de guidage."
        etatAcces.setTextColor(if (ok) Palette.vert else Palette.ambre)
        toucheAcces.visibility = if (ok) View.GONE else View.VISIBLE
    }

    private fun majEnCeMoment() {
        val e = GuidageScooter.derniere
        enCeMoment.text = when {
            GuidageScooter.essaiEnCours -> "Essai en cours : " + (essaiEtape ?: "ouverture de la page navigation…") +
                (if (GuidageScooter.etatImages.isNotEmpty()) "\n" + GuidageScooter.etatImages else "")
            !GuidageScooter.enCours || e == null -> "Pas de navigation Google Maps en cours."
            else -> {
                val s = (SystemClock.elapsedRealtime() - GuidageScooter.derniereHeure) / 1000
                e.resume() + (if (s >= 5) "  (il y a $s s)" else "") +
                    (if (Liaison.connecte()) "" else "\nScooter non connecté : rien n'est envoyé.")
            }
        }
    }

    private fun lancerEssai() {
        essaiEtape = null
        GuidageScooter.essai(
            this,
            { e ->
                essaiEtape = e.resume()
                if (!isDestroyed) majEnCeMoment()
            },
            { msg ->
                essaiEtape = null
                if (!isDestroyed) {
                    val bilan = GuidageScooter.etatImages
                    Toast.makeText(this, msg + (if (bilan.isNotEmpty()) " Dernière image : $bilan." else ""), Toast.LENGTH_LONG).show()
                    majEnCeMoment()
                }
            },
        )
        majEnCeMoment()
    }

    private fun ouvrirMaps() {
        val i = packageManager.getLaunchIntentForPackage(Guidage.PAQUET_GOOGLE_MAPS)
        if (i == null) {
            Toast.makeText(this, "Google Maps n'est pas installé sur ce téléphone.", Toast.LENGTH_LONG).show()
            return
        }
        startActivity(i)
    }

    private fun interrupteur(texte: String, cle: String, actif: Boolean): Switch {
        val s = Switch(this)
        s.text = texte
        s.textSize = 15f
        s.setTextColor(Palette.texte)
        s.isChecked = actif
        s.setPadding(0, Ui.dpi(8f), 0, Ui.dpi(8f))
        s.setOnCheckedChangeListener { _, v -> Reglages.regler(this, cle, v) }
        return s
    }
}
