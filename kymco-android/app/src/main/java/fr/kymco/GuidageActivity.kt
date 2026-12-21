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
                    "Le scooter n'a que 4 flèches : tout droit, à droite, à gauche, demi-tour. Pour un rond-point, il montre la " +
                    "flèche la plus proche (1re sortie à droite, 2e tout droit, 3e à gauche) : la voix de Google, dans le casque, " +
                    "donne le vrai numéro de sortie. Pas de carte sur le scooter.",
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
        reglages.addView(
            interrupteur("Ouvrir d'abord la page navigation du scooter (essai)", "guidage_ouvrir", Reglages.guidageOuvrir(this)),
        )
        val noteReglage = Ui.texte(
            this,
            "Ce 2e réglage dépend du résultat des essais ci-dessous : laissez-le éteint pour l'instant.",
            12f, Palette.discret, false,
        )
        reglages.addView(noteReglage)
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
                this, 72f,
                Ui.touche(this, "Essai simple", Icons.PLAY, Palette.cyan, true) { lancerEssai(false) },
                Ui.touche(this, "Essai avec ouverture", Icons.PLAY, Palette.orange, true) { lancerEssai(true) },
            ),
        )
        resultatEssai = Ui.texte(
            this,
            "Chaque essai envoie 8 flèches, 3 secondes chacune : calcul, à droite 300 m, 120 m, 30 m, à gauche 800 m, " +
                "tout droit 1,5 km, demi-tour 200 m, nouveau calcul. Regardez l'écran du scooter et dites-moi ce qui s'affiche.",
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
            GuidageScooter.essaiEnCours -> "Essai en cours…"
            !GuidageScooter.enCours || e == null -> "Pas de navigation Google Maps en cours."
            else -> {
                val s = (SystemClock.elapsedRealtime() - GuidageScooter.derniereHeure) / 1000
                e.resume() + (if (s >= 5) "  (il y a $s s)" else "") +
                    (if (Liaison.connecte()) "" else "\nScooter non connecté : rien n'est envoyé.")
            }
        }
    }

    private fun lancerEssai(ouvrir: Boolean) {
        GuidageScooter.essai(ouvrir) { msg ->
            if (!isDestroyed) {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                majEnCeMoment()
            }
        }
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
