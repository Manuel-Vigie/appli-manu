package fr.kymco

import android.Manifest
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Météo : un écran lisible sur le téléphone (lieu, grande icône, 12 prochaines heures, pluie et vent), et l'envoi au
 * tableau de bord du scooter à la connexion puis toutes les 20 minutes. Source : Open-Meteo (gratuit, sans compte).
 */
class MeteoActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var etatPosition: TextView
    private lateinit var etatEnvoi: TextView
    private lateinit var etatPage: TextView

    private lateinit var iconeGrande: IconeCiel
    private lateinit var titreLieu: TextView
    private lateinit var tempGrande: TextView
    private lateinit var cielTexte: TextView
    private lateinit var detail: TextView
    private lateinit var conseil: TextView
    private lateinit var grilleHeures: LinearLayout

    @Volatile private var occupe = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Liaison.init(applicationContext)
        val page = Ui.page(this, "MÉTÉO", "Le temps qu'il fait, et dans les heures qui viennent", Palette.bleu)
        val contenu = page.contenu

        // --- maintenant
        val carte = Ui.panneau(this)
        val haut = LinearLayout(this)
        haut.orientation = LinearLayout.HORIZONTAL
        haut.gravity = Gravity.CENTER_VERTICAL
        iconeGrande = IconeCiel(this)
        haut.addView(iconeGrande, LinearLayout.LayoutParams(Ui.dpi(92f), Ui.dpi(92f)))
        val colonne = LinearLayout(this)
        colonne.orientation = LinearLayout.VERTICAL
        colonne.setPadding(Ui.dpi(12f), 0, 0, 0)
        titreLieu = Ui.texte(this, "", 18f, Palette.texte, true)
        tempGrande = Ui.texte(this, "", 38f, Palette.texte, true)
        cielTexte = Ui.texte(this, "", 15f, Palette.discret, false)
        colonne.addView(titreLieu)
        colonne.addView(tempGrande)
        colonne.addView(cielTexte)
        haut.addView(colonne, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        carte.addView(haut, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        detail = Ui.texte(this, "", 13f, Palette.discret, false)
        detail.setPadding(0, Ui.dpi(8f), 0, 0)
        carte.addView(detail)
        conseil = Ui.texte(this, "", 14f, Palette.cyan, true)
        conseil.setPadding(0, Ui.dpi(6f), 0, 0)
        carte.addView(conseil)
        contenu.addView(carte, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        // --- les heures qui viennent
        contenu.addView(Ui.legende(this, "Les 12 prochaines heures"))
        grilleHeures = Ui.panneau(this)
        contenu.addView(grilleHeures, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        // --- position
        contenu.addView(Ui.legende(this, "Position"))
        val pos = Ui.panneau(this)
        etatPosition = Ui.texte(this, "", 13f, Palette.discret, false)
        pos.addView(etatPosition)
        pos.addView(
            Ui.rangee(this, 64f, Ui.touche(this, "Autoriser la position", Icons.PIN, Palette.vert, true) { demanderPosition() }),
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(8f) },
        )
        contenu.addView(pos, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        // --- essais
        contenu.addView(Ui.legende(this, "Tableau de bord du scooter"))
        etatEnvoi = Ui.texte(this, "", 13f, Palette.discret, false)
        etatEnvoi.setPadding(Ui.dpi(4f), 0, 0, Ui.dpi(8f))
        contenu.addView(etatEnvoi)
        contenu.addView(
            Ui.rangee(
                this, 72f,
                Ui.touche(this, "Lire la météo", Icons.REFRESH, Palette.cyan, true) { lancer(false) },
                Ui.touche(this, "Envoyer au scooter", Icons.PLAY, Palette.bleu, true) { lancer(true) },
            ),
        )
        contenu.addView(
            Ui.rangee(
                this, 72f,
                Ui.touche(this, "Essayer le message écrit", Icons.BELL, Palette.rose, true) { essaiMessage() },
            ),
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(8f) },
        )

        // --- page météo « maison » (essai protégé : rien ne part sans confirmation)
        contenu.addView(Ui.legende(this, "Ma page météo sur l'écran du scooter (essai)"))
        val pagePanneau = Ui.panneau(this)
        pagePanneau.addView(
            Ui.texte(
                this,
                "À essayer seulement quand vous êtes à côté du scooter, à l'arrêt, avec l'appli connectée. Rien ne part tout seul : " +
                    "il faut toucher le bouton puis confirmer. « Remettre l'écran d'origine » enlève la page et ramène l'écran de Kymco.",
                13f, Palette.discret, false,
            ),
        )
        etatPage = Ui.texte(this, "", 14f, Palette.discret, true)
        etatPage.setPadding(0, Ui.dpi(8f), 0, Ui.dpi(4f))
        pagePanneau.addView(etatPage)
        pagePanneau.addView(
            Ui.rangee(
                this, 72f,
                Ui.touche(this, "Envoyer ma page météo", Icons.PLAY, Palette.bleu, true) { confirmerEnvoiPage() },
                Ui.touche(this, "Remettre l'écran d'origine", Icons.REFRESH, Palette.ambre, true) { confirmerRetour() },
            ),
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(6f) },
        )
        pagePanneau.addView(
            Ui.rangee(
                this, 64f,
                Ui.touche(this, "Arrêter l'envoi", Icons.STOP, Palette.rouge, true) { Liaison.annulerEnvoiPage(); majPage() },
            ),
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(8f) },
        )
        contenu.addView(pagePanneau, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        // --- réglages
        contenu.addView(Ui.legende(this, "Envoi automatique"))
        val reglage = Ui.panneau(this)
        val s = Switch(this)
        s.text = "Météo à la connexion, puis toutes les 20 minutes (selon l'endroit où vous êtes)"
        s.textSize = 15f
        s.setTextColor(Palette.texte)
        s.isChecked = Reglages.meteoAuto(this)
        s.setPadding(0, Ui.dpi(8f), 0, Ui.dpi(8f))
        s.setOnCheckedChangeListener { _, c -> Reglages.regler(this, "meteo_auto", c) }
        reglage.addView(s)
        val m = Switch(this)
        m.text = "Message écrit sur le tableau de bord : à la connexion (lieu, heures suivantes), puis « Météo à jour » toutes les 20 minutes"
        m.textSize = 15f
        m.setTextColor(Palette.texte)
        m.isChecked = Reglages.meteoMessage(this)
        m.setPadding(0, Ui.dpi(8f), 0, Ui.dpi(8f))
        m.setOnCheckedChangeListener { _, c -> Reglages.regler(this, "meteo_message", c) }
        reglage.addView(m)
        val n = Switch(this)
        n.text = "Notification discrète sur le téléphone à chaque mise à jour (envoyée ou non)"
        n.textSize = 15f
        n.setTextColor(Palette.texte)
        n.isChecked = Reglages.meteoNotifTel(this)
        n.setPadding(0, Ui.dpi(8f), 0, Ui.dpi(8f))
        n.setOnCheckedChangeListener { _, c -> Reglages.regler(this, "meteo_notif_tel", c) }
        reglage.addView(n)
        contenu.addView(reglage, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        val note = Ui.texte(
            this,
            "La météo vient d'Open-Meteo, un service gratuit et sans compte. Seule votre position, arrondie à environ 1 km, " +
                "est envoyée sur Internet pour la demander. Le tableau de bord dessine lui-même ses icônes : il reçoit le type de temps, " +
                "la température et 3 prévisions (dans 2 h, 4 h et 6 h). Il n'a pas de place pour écrire le lieu : le message écrit sert à ça " +
                "(il s'affiche comme une notification). La météo suit votre position : à chaque mise à jour, le téléphone la redemande " +
                "(écran éteint aussi, tant que la liaison avec le scooter est active et la position autorisée).",
            12f, Palette.discret, false,
        )
        note.setPadding(Ui.dpi(4f), Ui.dpi(6f), 0, 0)
        contenu.addView(note)

        Ui.entree(page)
    }

    private val suivi = object : Runnable {
        override fun run() {
            majPage()
            if (!isDestroyed) ui.postDelayed(this, 500)
        }
    }

    override fun onPause() {
        ui.removeCallbacks(suivi)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        ui.removeCallbacks(suivi)
        ui.post(suivi)
        majPosition()
        afficher()
        val ancien = System.currentTimeMillis() - MeteoEnvoi.derniereHeure > 10L * 60_000L
        if (!occupe && ParkingStore.aPermissionPosition(this) && (MeteoEnvoi.derniere == null || ancien)) lancer(false)
    }

    /** Ce que l'écran dit de la page : envoi en cours, ou résultat du dernier essai. */
    private fun majPage() {
        if (Liaison.envoiEnCours()) {
            val p = Liaison.envoiAvancement()
            etatPage.text = "Envoi en cours : " + (if (p >= 0) p.toString() + " %" else "…") + ". Ne coupez pas le Bluetooth, ne roulez pas."
            etatPage.setTextColor(Palette.cyan)
            return
        }
        val r = Liaison.envoiResultat
        if (r == null) {
            etatPage.text = "Rien n'a été envoyé pour l'instant."
            etatPage.setTextColor(Palette.discret)
            return
        }
        etatPage.text = Liaison.envoiMessage
        val bien = r == EnvoiCreation.Resultat.REUSSI || r == EnvoiCreation.Resultat.RIEN_A_SUPPRIMER
        etatPage.setTextColor(if (bien) Palette.vert else Palette.ambre)
    }

    private fun confirmerEnvoiPage() {
        if (Liaison.envoiEnCours()) {
            majPage()
            return
        }
        Ui.dialogue(this)
            .setTitle("Envoyer ma page météo ?")
            .setMessage(
                "Êtes-vous à côté du scooter, à l'arrêt, avec l'appli connectée ?\n\n" +
                    "L'appli va envoyer ma page météo (une vingtaine de petits fichiers, environ 450 Ko) dans l'écran « météo » du tableau de bord. " +
                    "Cela prend environ une minute. Ne coupez pas le Bluetooth pendant l'envoi.\n\n" +
                    "Pour revenir à l'écran d'origine : « Remettre l'écran d'origine ».",
            )
            .setPositiveButton("Oui, envoyer") { _, _ ->
                val erreur = Liaison.envoyerPageMeteo()
                if (erreur != null) {
                    etatPage.text = erreur
                    etatPage.setTextColor(Palette.ambre)
                } else {
                    majPage()
                }
            }
            .setNegativeButton("Non", null)
            .show()
    }

    private fun confirmerRetour() {
        if (Liaison.envoiEnCours()) {
            majPage()
            return
        }
        Ui.dialogue(this)
            .setTitle("Remettre l'écran d'origine ?")
            .setMessage(
                "Êtes-vous à côté du scooter, à l'arrêt, avec l'appli connectée ?\n\n" +
                    "L'appli demande au scooter d'enlever ma page de l'écran « météo ». L'écran d'origine de Kymco revient.",
            )
            .setPositiveButton("Oui, remettre") { _, _ ->
                val erreur = Liaison.retablirEcranOrigine()
                if (erreur != null) {
                    etatPage.text = erreur
                    etatPage.setTextColor(Palette.ambre)
                } else {
                    majPage()
                }
            }
            .setNegativeButton("Non", null)
            .show()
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
        if (!occupe && ParkingStore.aPermissionPosition(this)) lancer(false)
    }

    private fun lancer(envoyer: Boolean) {
        if (occupe) return
        if (envoyer && Liaison.envoiEnCours()) {
            etatEnvoi.text = "Un envoi de page est en cours : patientez."
            etatEnvoi.setTextColor(Palette.ambre)
            return
        }
        occupe = true
        etatEnvoi.text = "Lecture en cours… (jusqu'à 30 secondes)"
        etatEnvoi.setTextColor(Palette.discret)
        Thread {
            val r = try {
                MeteoEnvoi.actualiser(
                    applicationContext, envoyer, true,
                    if (envoyer && Reglages.meteoMessage(applicationContext)) MeteoEnvoi.MSG_COMPLET else MeteoEnvoi.MSG_AUCUN,
                )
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

    /** Envoie tout de suite le petit message écrit, pour voir ce qu'il donne sur l'écran du scooter. */
    private fun essaiMessage() {
        if (Liaison.envoiEnCours()) {
            etatEnvoi.text = "Un envoi de page est en cours : patientez."
            etatEnvoi.setTextColor(Palette.ambre)
            return
        }
        val d = MeteoEnvoi.derniere
        if (d == null) {
            etatEnvoi.text = "Touchez d'abord « Lire la météo »."
            etatEnvoi.setTextColor(Palette.ambre)
            return
        }
        if (!Liaison.connecte()) {
            etatEnvoi.text = "Le scooter n'est pas connecté."
            etatEnvoi.setTextColor(Palette.ambre)
            return
        }
        etatEnvoi.text = Meteo.messageTableau(d)
        etatEnvoi.setTextColor(Palette.discret)
        Thread {
            val ok = try {
                MeteoEnvoi.envoyerMessage(d)
            } catch (e: Exception) {
                false
            }
            ui.post {
                if (isDestroyed) return@post
                etatEnvoi.text = (if (ok) "Message envoyé : regardez l'écran du scooter. " else "Envoi impossible. ") + Meteo.messageTableau(d)
                etatEnvoi.setTextColor(if (ok) Palette.vert else Palette.ambre)
            }
        }.start()
    }

    private fun afficher() {
        val d = MeteoEnvoi.derniere
        if (d == null) {
            iconeGrande.regler(Meteo.CIEL_INCONNU, true)
            titreLieu.text = "Pas encore de météo"
            tempGrande.text = ""
            cielTexte.text = if (ParkingStore.aPermissionPosition(this)) "Lecture en cours…" else "Autorisez la position plus bas."
            detail.text = ""
            conseil.text = ""
            grilleHeures.removeAllViews()
            grilleHeures.addView(Ui.texte(this, "Les heures s'afficheront ici.", 13f, Palette.discret, false))
            return
        }
        val m = d.maintenant
        iconeGrande.regler(m.ciel, m.jour)
        titreLieu.text = if (d.lieu.isNotBlank()) d.lieu else "Votre position"
        tempGrande.text = m.tempC.roundToInt().toString() + " °C"
        cielTexte.text = Meteo.nomCiel(m.ciel)
        val heure = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(MeteoEnvoi.derniereHeure))
        val sb = StringBuilder()
        if (m.rafales >= 0) sb.append("Rafales ").append(m.rafales).append(" km/h · ")
        sb.append("Air : ").append(Meteo.nomAir(d.air)).append(" · Lu à ").append(heure)
        detail.text = sb.toString()
        conseil.text = Meteo.conseil(d.heures)
        construireHeures(d)
    }

    private fun construireHeures(d: Meteo.Donnees) {
        grilleHeures.removeAllViews()
        if (d.heures.isEmpty()) {
            grilleHeures.addView(Ui.texte(this, "Pas de prévision reçue.", 13f, Palette.discret, false))
            return
        }
        var i = 0
        while (i < d.heures.size) {
            val ligne = LinearLayout(this)
            ligne.orientation = LinearLayout.HORIZONTAL
            for (j in 0 until 6) {
                ligne.addView(colonneHeure(d.heures.getOrNull(i + j), Meteo.HEURES_PREVISIONS.contains(i + j + 1)), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            }
            val lp = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP)
            if (i > 0) lp.topMargin = Ui.dpi(10f)
            grilleHeures.addView(ligne, lp)
            i += 6
        }
        val note = Ui.texte(this, "Sous chaque heure : température, puis risque de pluie. Les heures en gras sont celles envoyées au scooter (dans 2 h, 4 h et 6 h).", 11f, Palette.discret, false)
        note.setPadding(0, Ui.dpi(8f), 0, 0)
        grilleHeures.addView(note)
    }

    private fun colonneHeure(p: Meteo.Prevision?, envoyee: Boolean): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.gravity = Gravity.CENTER_HORIZONTAL
        if (p == null) return c
        val h = Ui.texte(this, Meteo.heureCourte(p.heure), 12f, if (envoyee) Palette.texte else Palette.discret, envoyee)
        h.gravity = Gravity.CENTER
        c.addView(h)
        val ic = IconeCiel(this)
        ic.regler(p.ciel, p.jour)
        c.addView(ic, LinearLayout.LayoutParams(Ui.dpi(34f), Ui.dpi(34f)))
        val t = Ui.texte(this, p.tempC.roundToInt().toString() + "°", 14f, Palette.texte, true)
        t.gravity = Gravity.CENTER
        c.addView(t)
        val pl = Ui.texte(this, if (p.pluie >= 10) p.pluie.toString() + " %" else " ", 11f, Palette.cyan, false)
        pl.gravity = Gravity.CENTER
        c.addView(pl)
        return c
    }
}
