package fr.kymco

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Trajets GPS : enregistrer un trajet avec le GPS du téléphone, et retrouver les anciens. */
class TrajetsActivity : Activity() {

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var vitesse: Lecture
    private lateinit var distance: Lecture
    private lateinit var duree: Lecture
    private lateinit var maxi: Lecture
    private lateinit var trace: TraceView
    private lateinit var toucheDemarrer: Button3D
    private lateinit var toucheArreter: Button3D
    private lateinit var etat: TextView
    private lateinit var liste: LinearLayout

    private var etaitActif = false
    private var visible = false

    private val boucle = object : Runnable {
        override fun run() {
            majDirect()
            if (visible) ui.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this, "TRAJETS GPS", "Enregistrés par le GPS du téléphone", Palette.vert)
        val contenu = page.contenu

        contenu.addView(Ui.legende(this, "En direct"))
        vitesse = Lecture(this, "Vitesse", Palette.cyan)
        vitesse.unite = "km/h"
        distance = Lecture(this, "Distance", Palette.vert)
        distance.unite = "km"
        duree = Lecture(this, "Durée", Palette.ambre)
        maxi = Lecture(this, "Vitesse max", Palette.rose)
        maxi.unite = "km/h"
        contenu.addView(Ui.colonnes(this, vitesse, distance))
        val deux = Ui.colonnes(this, duree, maxi)
        contenu.addView(deux, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(8f) })

        trace = TraceView(this)
        trace.message = "Touchez « Démarrer » pour tracer votre route"
        contenu.addView(trace, LinearLayout.LayoutParams(Ui.MATCH, Ui.dpi(230f)).also { it.topMargin = Ui.dpi(10f) })

        etat = Ui.texte(this, "", 12.5f, Palette.discret, false)
        etat.gravity = Gravity.CENTER
        etat.setPadding(0, Ui.dpi(10f), 0, 0)
        contenu.addView(etat, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        toucheDemarrer = Ui.touche(this, "Démarrer", Icons.REC, Palette.vert, false) { demarrer() }
        toucheArreter = Ui.touche(this, "Arrêter", Icons.STOP, Palette.rouge, false) { arreter() }
        contenu.addView(Ui.rangee(this, 64f, toucheDemarrer, toucheArreter), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(10f) })

        contenu.addView(Ui.legende(this, "Mes trajets"))
        liste = LinearLayout(this)
        liste.orientation = LinearLayout.VERTICAL
        contenu.addView(liste, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        val note = Ui.texte(
            this,
            "Le trajet continue écran éteint (une notification reste affichée). Rien ne quitte le téléphone, sauf si vous partagez un trajet.",
            11f, Palette.discret, false,
        )
        note.gravity = Gravity.CENTER
        note.setPadding(0, Ui.dpi(14f), 0, 0)
        contenu.addView(note, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        Ui.entree(page)
        majDirect()
        chargerListe()
    }

    override fun onResume() {
        super.onResume()
        visible = true
        ui.removeCallbacks(boucle)
        ui.post(boucle)
        chargerListe()
    }

    override fun onPause() {
        visible = false
        ui.removeCallbacks(boucle)
        super.onPause()
    }

    // ------------------------------------------------------------ Démarrer / arrêter

    private fun demarrer() {
        if (TrajetEtat.actif) return
        if (!ParkingStore.aPermissionPrecise(this)) {
            val autorisations = ArrayList<String>()
            autorisations.add(Manifest.permission.ACCESS_FINE_LOCATION)
            autorisations.add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) autorisations.add(Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(autorisations.toTypedArray(), 7)
            return
        }
        lancer()
    }

    private fun lancer() {
        try {
            startForegroundService(Intent(this, TrajetService::class.java))
            etat.setTextColor(Palette.discret)
            etat.text = "Démarrage… en attente du GPS (sortez à l'air libre si besoin)."
        } catch (e: Exception) {
            etat.setTextColor(Palette.rouge)
            etat.text = "Impossible de démarrer : " + (e.message ?: "erreur inconnue")
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 7) return
        if (ParkingStore.aPermissionPrecise(this)) {
            lancer()
        } else {
            etat.setTextColor(Palette.rouge)
            etat.text = "Sans l'autorisation « Position » (précise), le trajet ne peut pas être enregistré."
        }
    }

    private fun arreter() {
        if (!TrajetEtat.actif) return
        startService(Intent(this, TrajetService::class.java).setAction(TrajetService.ACTION_STOP))
    }

    // ------------------------------------------------------------ Affichage en direct

    private fun majDirect() {
        val actif = TrajetEtat.actif
        toucheDemarrer.estompe = actif
        toucheArreter.estompe = !actif
        if (actif) {
            vitesse.valeur = String.format(Locale.FRANCE, "%.0f", TrajetEtat.vitesseMs * 3.6f)
            distance.valeur = String.format(Locale.FRANCE, "%.2f", TrajetEtat.distanceM / 1000.0)
            duree.valeur = Fmt.duree(System.currentTimeMillis() - TrajetEtat.debutMs)
            maxi.valeur = String.format(Locale.FRANCE, "%.0f", TrajetEtat.vitesseMaxMs * 3.6f)
            trace.maj(TrajetEtat.copie())
            val err = TrajetEtat.erreur
            if (err != null) {
                etat.setTextColor(Palette.rouge)
                etat.text = err
            } else if (TrajetEtat.nombre == 0) {
                etat.setTextColor(Palette.ambre)
                etat.text = "En attente du signal GPS…"
            } else {
                etat.setTextColor(Palette.vert)
                etat.text = "Enregistrement en cours  ·  " + TrajetEtat.nombre + " points"
            }
        } else {
            if (etaitActif) {
                vitesse.valeur = "--"
                chargerListe()
                etat.setTextColor(Palette.discret)
                etat.text = "Trajet terminé et enregistré. La place du scooter a été notée."
            }
            val err = TrajetEtat.erreur
            if (err != null) {
                etat.setTextColor(Palette.rouge)
                etat.text = err
            }
        }
        etaitActif = actif
    }

    // ------------------------------------------------------------ Liste des trajets

    private class Resume(val nom: String, val debut: Long, val stats: Stats)

    private fun chargerListe() {
        Thread {
            val dossier = File(filesDir, "trajets")
            val fichiers = dossier.listFiles { f -> f.isFile && f.name.endsWith(".csv") }
            val noms = (fichiers ?: emptyArray<File>()).sortedByDescending { it.name }.take(60)
            val resumes = ArrayList<Resume>()
            for (f in noms) {
                try {
                    val pts = Trajet.lire(f.readText(Charsets.UTF_8))
                    if (pts.size >= 2) resumes.add(Resume(f.name, pts[0].t, Trajet.stats(pts)))
                } catch (e: Exception) {
                    // fichier illisible : on l'ignore
                }
            }
            ui.post { afficherListe(resumes) }
        }.start()
    }

    private fun afficherListe(resumes: List<Resume>) {
        liste.removeAllViews()
        if (resumes.isEmpty()) {
            val v = Ui.panneau(this)
            v.addView(Ui.texte(this, "Aucun trajet pour l'instant. Touchez « Démarrer » avant de rouler.", 13f, Palette.discret, false))
            liste.addView(v, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            return
        }
        val fmt = SimpleDateFormat("dd/MM/yyyy  ·  HH:mm", Locale.FRANCE)
        for (r in resumes) {
            val carte = Ui.panneau(this)
            carte.addView(Ui.texte(this, fmt.format(Date(r.debut)), 15f, Palette.texte, true))
            val ligne = Fmt.distance(r.stats.distanceM) + "  ·  " + Fmt.duree(r.stats.dureeMs) + "  ·  moy. " + Fmt.vitesse(r.stats.moyenneKmh)
            val l = Ui.texte(this, ligne, 12.5f, Palette.discret, false)
            l.setPadding(0, Ui.dpi(5f), 0, 0)
            carte.addView(l)
            carte.isClickable = true
            carte.setOnClickListener {
                startActivity(Intent(this, TrajetDetailActivity::class.java).putExtra("fichier", r.nom))
            }
            liste.addView(carte, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.bottomMargin = Ui.dpi(8f) })
        }
    }
}
