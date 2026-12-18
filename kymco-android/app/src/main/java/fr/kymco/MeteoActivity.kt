package fr.kymco

import android.Manifest
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Météo sur le tableau de bord : lecture sur Open-Meteo (gratuit, sans compte), envoi au scooter
 * à la connexion puis toutes les 30 minutes. Cet écran sert à essayer et à régler.
 */
class MeteoActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var etatPosition: TextView
    private lateinit var texteMeteo: TextView
    private lateinit var etatEnvoi: TextView

    @Volatile private var occupe = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Liaison.init(applicationContext)
        val page = Ui.page(this, "MÉTÉO", "Température et ciel sur le tableau de bord", Palette.bleu)
        val contenu = page.contenu

        contenu.addView(Ui.legende(this, "Position"))
        val pos = Ui.panneau(this)
        etatPosition = Ui.texte(this, "", 13f, Palette.discret, false)
        pos.addView(etatPosition)
        pos.addView(
            Ui.rangee(this, 64f, Ui.touche(this, "Autoriser la position", Icons.PIN, Palette.vert, true) { demanderPosition() }),
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(8f) },
        )
        contenu.addView(pos, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        contenu.addView(Ui.legende(this, "Dernière météo lue"))
        val lue = Ui.panneau(this)
        texteMeteo = Ui.texte(this, "", 14f, Palette.texte, false)
        lue.addView(texteMeteo)
        etatEnvoi = Ui.texte(this, "", 13f, Palette.discret, false)
        etatEnvoi.setPadding(0, Ui.dpi(8f), 0, 0)
        lue.addView(etatEnvoi)
        contenu.addView(lue, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        contenu.addView(Ui.legende(this, "Essais"))
        contenu.addView(
            Ui.rangee(
                this, 72f,
                Ui.touche(this, "Lire la météo", Icons.REFRESH, Palette.cyan, true) { lancer(false) },
                Ui.touche(this, "Envoyer au scooter", Icons.PLAY, Palette.bleu, true) { lancer(true) },
            ),
        )

        contenu.addView(Ui.legende(this, "Envoi automatique"))
        val reglage = Ui.panneau(this)
        val s = Switch(this)
        s.text = "À la connexion, puis toutes les 30 minutes"
        s.textSize = 15f
        s.setTextColor(Palette.texte)
        s.isChecked = Reglages.meteoAuto(this)
        s.setPadding(0, Ui.dpi(8f), 0, Ui.dpi(8f))
        s.setOnCheckedChangeListener { _, c -> Reglages.regler(this, "meteo_auto", c) }
        reglage.addView(s)
        contenu.addView(reglage, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        val note = Ui.texte(
            this,
            "La météo vient d'Open-Meteo, un service gratuit et sans compte. Seule votre position, arrondie à environ 1 km, " +
                "est envoyée sur Internet pour la demander. Les températures partent en degrés Fahrenheit comme dans l'appli d'origine : " +
                "le tableau de bord les affiche selon son réglage. Les prévisions sont celles des 3 prochaines heures. " +
                "Ce format n'est pas encore vérifié sur le scooter : dites-moi ce que l'écran affiche.",
            12f, Palette.discret, false,
        )
        note.setPadding(Ui.dpi(4f), Ui.dpi(6f), 0, 0)
        contenu.addView(note)

        Ui.entree(page)
    }

    override fun onResume() {
        super.onResume()
        majPosition()
        afficher()
    }

    private fun majPosition() {
        val precise = ParkingStore.aPermissionPrecise(this)
        val quelconque = ParkingStore.aPermissionPosition(this)
        etatPosition.text = when {
            precise -> "Autorisée : la météo est celle de l'endroit où vous êtes."
            quelconque -> "Autorisée (position approximative) : c'est suffisant pour la météo."
            else -> "Pas encore autorisée : sans elle, pas de météo."
        }
        etatPosition.setTextColor(if (quelconque) Palette.vert else Palette.ambre)
    }

    private fun demanderPosition() {
        if (ParkingStore.aPermissionPosition(this)) {
            majPosition()
            return
        }
        requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 31)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        majPosition()
    }

    private fun lancer(envoyer: Boolean) {
        if (occupe) return
        occupe = true
        etatEnvoi.text = "Lecture en cours… (jusqu'à 30 secondes)"
        etatEnvoi.setTextColor(Palette.discret)
        Thread {
            val r = try {
                MeteoEnvoi.actualiser(applicationContext, envoyer, true)
            } catch (e: Exception) {
                null
            }
            ui.post {
                occupe = false
                if (isDestroyed) return@post
                if (r == null) {
                    etatEnvoi.text = "La météo n'a pas pu être lue."
                    etatEnvoi.setTextColor(Palette.ambre)
                } else {
                    etatEnvoi.text = r.message
                    val bien = r.envoyee || (!envoyer && r.donnees != null)
                    etatEnvoi.setTextColor(if (bien) Palette.vert else Palette.ambre)
                }
                afficher()
            }
        }.start()
    }

    private fun afficher() {
        val d = MeteoEnvoi.derniere
        if (d == null) {
            texteMeteo.text = "Rien de lu pour l'instant. Touchez « Lire la météo »."
            return
        }
        val heure = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(MeteoEnvoi.derniereHeure))
        val sb = StringBuilder()
        sb.append("Lue à ").append(heure)
        if (d.lieu.isNotBlank()) sb.append(" · ").append(d.lieu)
        sb.append("\nMaintenant : ").append(Meteo.resume(d.maintenant))
        for (i in d.suivantes.indices) {
            sb.append("\nDans ").append(i + 1).append(" h : ").append(Meteo.resume(d.suivantes[i]))
        }
        sb.append("\nQualité de l'air : ").append(Meteo.nomAir(d.air))
        texteMeteo.text = sb.toString()
    }
}
