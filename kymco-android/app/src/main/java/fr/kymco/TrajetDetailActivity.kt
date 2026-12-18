package fr.kymco

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Un trajet enregistré : la trace colorée selon la vitesse, les chiffres, le partage en fichier GPX. */
class TrajetDetailActivity : Activity() {

    private val ui = Handler(Looper.getMainLooper())
    private var nomFichier: String = ""
    private var points: List<Point> = emptyList()
    private lateinit var trace: TraceView
    private lateinit var chiffres: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // le nom vient de notre propre liste ; on retire tout chemin par sécurité
        nomFichier = File(intent.getStringExtra("fichier") ?: "").name
        val page = Ui.page(this, "TRAJET", "Votre route, colorée selon la vitesse", Palette.vert)
        val contenu = page.contenu

        trace = TraceView(this)
        trace.message = "Chargement…"
        contenu.addView(trace, LinearLayout.LayoutParams(Ui.MATCH, Ui.dpi(320f)).also { it.topMargin = Ui.dpi(12f) })
        contenu.addView(legendeVitesse(), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(10f) })

        chiffres = LinearLayout(this)
        chiffres.orientation = LinearLayout.VERTICAL
        contenu.addView(chiffres, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        contenu.addView(Ui.legende(this, "Actions"))
        val arrivee = Ui.touche(this, "Voir l'arrivée", Icons.MAP, Palette.bleu, true) { voirArrivee() }
        val partager = Ui.touche(this, "Partager (GPX)", Icons.SHARE, Palette.cyan, true) { partager() }
        val supprimer = Ui.touche(this, "Supprimer", Icons.TRASH, Palette.rouge, true) { confirmerSuppression() }
        contenu.addView(Ui.rangee(this, 78f, arrivee, partager, supprimer))

        val note = Ui.texte(
            this,
            "Le fichier GPX s'ouvre dans Komoot, Strava, Google Earth, etc. Aucune carte n'est téléchargée par cette appli.",
            11f, Palette.discret, false,
        )
        note.gravity = android.view.Gravity.CENTER
        note.setPadding(0, Ui.dpi(14f), 0, 0)
        contenu.addView(note, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        Ui.entree(page)
        charger()
    }

    private fun legendeVitesse(): View {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        val barre = View(this)
        val g = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, EchelleVitesse.couleurs)
        g.cornerRadius = dpf(4f)
        barre.background = g
        l.addView(barre, LinearLayout.LayoutParams(Ui.MATCH, Ui.dpi(8f)))
        val mots = LinearLayout(this)
        mots.orientation = LinearLayout.HORIZONTAL
        val a = Ui.texte(this, "0", 11f, Palette.discret, false)
        val b = Ui.texte(this, "55", 11f, Palette.discret, false)
        val c = Ui.texte(this, "110 km/h", 11f, Palette.discret, false)
        b.gravity = android.view.Gravity.CENTER
        c.gravity = android.view.Gravity.END
        mots.addView(a, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        mots.addView(b, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        mots.addView(c, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        l.addView(mots, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(3f) })
        return l
    }

    private fun dossier(): File = File(filesDir, "trajets")

    private fun charger() {
        Thread {
            val f = File(dossier(), nomFichier)
            val lus = try {
                if (f.isFile) Trajet.lire(f.readText(Charsets.UTF_8)) else emptyList()
            } catch (e: IOException) {
                emptyList()
            }
            ui.post { afficher(lus) }
        }.start()
    }

    private fun afficher(lus: List<Point>) {
        points = lus
        if (lus.size < 2) {
            trace.message = "Ce trajet est introuvable ou vide."
            trace.maj(emptyList())
            return
        }
        trace.maj(lus)
        val s = Trajet.stats(lus)
        chiffres.removeAllViews()
        val titre = Ui.texte(this, SimpleDateFormat("EEEE d MMMM yyyy  ·  HH:mm", Locale.FRANCE).format(Date(lus[0].t)), 15f, Palette.texte, true)
        titre.setPadding(Ui.dpi(4f), Ui.dpi(16f), 0, Ui.dpi(8f))
        chiffres.addView(titre)

        val dist = Lecture(this, "Distance", Palette.vert)
        dist.valeur = String.format(Locale.FRANCE, "%.2f", s.distanceM / 1000.0)
        dist.unite = "km"
        val duree = Lecture(this, "Durée", Palette.ambre)
        duree.valeur = Fmt.duree(s.dureeMs)
        val moy = Lecture(this, "Vitesse moyenne", Palette.cyan)
        moy.valeur = String.format(Locale.FRANCE, "%.0f", s.moyenneKmh)
        moy.unite = "km/h"
        val max = Lecture(this, "Vitesse max", Palette.rose)
        max.valeur = String.format(Locale.FRANCE, "%.0f", s.maxKmh)
        max.unite = "km/h"
        chiffres.addView(Ui.colonnes(this, dist, duree))
        chiffres.addView(Ui.colonnes(this, moy, max), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(8f) })
        val arret = Ui.texte(
            this,
            "Temps en mouvement : " + Fmt.duree(s.mouvementMs) + "  ·  arrêts : " + Fmt.duree(maxOf(0L, s.dureeMs - s.mouvementMs)),
            12f, Palette.discret, false,
        )
        arret.setPadding(Ui.dpi(4f), Ui.dpi(8f), 0, 0)
        chiffres.addView(arret)
    }

    private fun voirArrivee() {
        if (points.isEmpty()) return
        val p = points[points.size - 1]
        val c = Trajet.coord(p.lat, p.lon)
        ouvrir(Uri.parse("geo:" + c + "?q=" + c + "(" + Uri.encode("Arrivée du trajet") + ")"))
    }

    private fun ouvrir(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Aucune appli de cartes trouvée sur ce téléphone.", Toast.LENGTH_LONG).show()
        }
    }

    private fun partager() {
        if (points.size < 2) return
        try {
            val partage = File(cacheDir, "partage")
            partage.mkdirs()
            // on repart d'un dossier propre : pas d'anciens trajets qui traînent
            partage.listFiles()?.forEach { it.delete() }
            val nom = nomFichier.removeSuffix(".csv") + ".gpx"
            val fichier = File(partage, nom)
            val titre = "Trajet " + SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date(points[0].t))
            fichier.writeText(Trajet.gpx(titre, points), Charsets.UTF_8)
            val uri = Uri.parse("content://" + FichiersProvider.AUTORITE + "/" + nom)
            val i = Intent(Intent.ACTION_SEND)
            i.type = "application/gpx+xml"
            i.putExtra(Intent.EXTRA_STREAM, uri)
            i.putExtra(Intent.EXTRA_SUBJECT, titre)
            i.clipData = ClipData.newRawUri("Trajet", uri)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(i, "Partager le trajet"))
        } catch (e: IOException) {
            Toast.makeText(this, "Impossible de préparer le fichier.", Toast.LENGTH_LONG).show()
        }
    }

    private fun confirmerSuppression() {
        Ui.dialogue(this)
            .setTitle("Supprimer ce trajet ?")
            .setMessage("Il sera effacé du téléphone, sans retour possible.")
            .setPositiveButton("Supprimer") { _, _ ->
                File(dossier(), nomFichier).delete()
                finish()
            }
            .setNegativeButton("Garder", null)
            .show()
    }
}
