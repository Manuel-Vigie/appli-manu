package fr.kymco

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import android.widget.Switch
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/**
 * « Infos du scooter » : tout ce que le tableau de bord dit en même temps (batterie, température du moteur, pression des 3 pneus),
 * ce qu'il y a à savoir (alertes) et la prochaine révision. Les chiffres viennent du message d'état que le scooter envoie
 * toutes les 10 secondes tant que la liaison est ouverte. Rien ne sort du téléphone.
 */
class InfosActivity : Activity() {

    private companion object {
        const val DELAI_DIAGNOSTIC_MS = 15_000L
    }

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var zone: LinearLayout
    private var signature = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this, "INFOS", "Ce que dit votre scooter", Palette.cyan)
        val contenu = page.contenu

        zone = LinearLayout(this)
        zone.orientation = LinearLayout.VERTICAL
        zone.clipChildren = false
        contenu.addView(zone, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        contenu.addView(Ui.legende(this, "Me prévenir"))
        val reglage = Ui.panneau(this)
        reglage.addView(interrupteur("Notification sur le téléphone quand il y a quelque chose à savoir", Reglages.alertesTel(this)) {
            Reglages.regler(this, "alertes_tel", it)
        })
        reglage.addView(interrupteur("Message aussi sur l'écran du scooter (rappels d'entretien compris, avec \uD83D\uDD27 devant)", Reglages.alertesScooter(this)) {
            Reglages.regler(this, "alertes_scooter", it)
        })
        contenu.addView(reglage, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        val note = Ui.texte(
            this,
            "Une alerte n'est dite qu'une fois, puis rappelée seulement si elle dure (toutes les 6 heures) ou si elle s'aggrave. " +
                "Il faut que la liaison avec le scooter soit ouverte : les chiffres arrivent par Bluetooth, rien ne passe par Internet. " +
                "Pressions conseillées : celles du manuel du CV3 550 (avant 2,0 et arrière 2,7 kgf/cm², à froid).",
            12f, Palette.discret, false,
        )
        note.setPadding(Ui.dpi(4f), Ui.dpi(6f), 0, 0)
        contenu.addView(note)

        Ui.entree(page)

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 21)
        }
    }

    private fun interrupteur(texte: String, actif: Boolean, quandChange: (Boolean) -> Unit): Switch {
        val s = Switch(this)
        s.text = texte
        s.textSize = 15f
        s.setTextColor(Palette.texte)
        s.isChecked = actif
        s.setPadding(0, Ui.dpi(8f), 0, Ui.dpi(8f))
        s.setOnCheckedChangeListener { _, c -> quandChange(c) }
        return s
    }

    private val suivi = object : Runnable {
        override fun run() {
            rafraichir()
            ui.postDelayed(this, 2000)
        }
    }

    override fun onResume() {
        super.onResume()
        signature = ""
        ui.removeCallbacks(suivi)
        ui.post(suivi)
    }

    override fun onPause() {
        ui.removeCallbacks(suivi)
        super.onPause()
    }

    // ------------------------------------------------------------ Affichage

    private fun couleurGravite(g: Gravite): Int = when (g) {
        Gravite.URGENT -> Palette.rouge
        Gravite.ATTENTION -> Palette.ambre
        Gravite.INFO -> Palette.cyan
    }

    /** Une ligne « nom ........ valeur », avec un petit texte discret sous le nom. */
    private fun ligne(parent: LinearLayout, nom: String, sous: String, valeur: String, couleur: Int) {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER_VERTICAL
        l.setPadding(0, Ui.dpi(7f), 0, Ui.dpi(7f))
        val gauche = LinearLayout(this)
        gauche.orientation = LinearLayout.VERTICAL
        gauche.addView(Ui.texte(this, nom, 15f, Palette.texte, true))
        if (sous.isNotEmpty()) gauche.addView(Ui.texte(this, sous, 11.5f, Palette.discret, false))
        l.addView(gauche, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        val v = Ui.texte(this, valeur, 22f, couleur, true)
        v.setPadding(Ui.dpi(10f), 0, 0, 0)
        l.addView(v, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
        parent.addView(l, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
    }

    private fun filet(parent: LinearLayout) {
        val v = View(this)
        v.setBackgroundColor(Palette.trait)
        parent.addView(v, LinearLayout.LayoutParams(Ui.MATCH, Ui.dpi(1f)))
    }

    private fun rafraichir() {
        val e = Liaison.etatScooter
        val heure = Liaison.etatScooterHeure
        val connecte = Liaison.connecte()
        val demande = Liaison.diagnosticDemande
        val reponduHeure = Liaison.diagnosticHeure
        val enAttente = demande > 0L && reponduHeure < demande && System.currentTimeMillis() - demande < DELAI_DIAGNOSTIC_MS
        val sig = "" + heure + "|" + connecte + "|" + (System.currentTimeMillis() / 30_000L) + "|" + demande + "|" + reponduHeure +
            "|" + (if (enAttente) System.currentTimeMillis() / 2000L else 0L)
        if (sig == signature) return
        signature = sig

        val auj = LocalDate.now()
        val carnet = CarnetStore.charger(this)
        val alertes = ArrayList<Alerte>()
        if (e != null) alertes.addAll(Alertes.evaluer(e))
        alertes.addAll(Alertes.entretien(carnet, auj))
        val parCle = HashMap<String, Alerte>()
        for (a in alertes) parCle[a.cle] = a

        zone.removeAllViews()
        val lp = { LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP) }

        // --- liaison
        zone.addView(Ui.legende(this, "Liaison avec le scooter"))
        val liaison = Ui.panneau(this)
        val phrase: String
        val couleurLiaison: Int
        if (e == null) {
            phrase = "Pas encore de chiffres. Connectez le scooter depuis l'écran principal (« Se connecter »)."
            couleurLiaison = Palette.discret
        } else if (connecte) {
            phrase = "Connecté. Chiffres reçus à " + SimpleDateFormat("HH:mm:ss", Locale.FRANCE).format(Date(heure)) + ", remis à jour toutes les 10 secondes."
            couleurLiaison = Palette.vert
        } else {
            phrase = "Pas connecté. Derniers chiffres reçus le " + SimpleDateFormat("dd/MM/yyyy à HH:mm", Locale.FRANCE).format(Date(heure)) + "."
            couleurLiaison = Palette.ambre
        }
        liaison.addView(Ui.texte(this, phrase, 14f, couleurLiaison, true))
        zone.addView(liaison, lp())

        // --- diagnostic
        zone.addView(Ui.legende(this, "Diagnostic"))
        val dg = Ui.panneau(this)
        val diag = Liaison.diagnostic
        val verdict = Bilan.verdict(diag, alertes, e != null)
        val couleurVerdict = when (verdict) {
            Verdict.BON -> Palette.vert
            Verdict.A_SURVEILLER -> Palette.ambre
            Verdict.PROBLEME -> Palette.rouge
            Verdict.INCONNU -> Palette.discret
        }
        dg.addView(Ui.texte(this, verdict.phrase, 20f, couleurVerdict, true))
        val raisons = ArrayList<String>()
        if (diag != null) for (p in diag.enDefaut) raisons.add(p.nom + " : en défaut")
        for (a in alertes) if (a.gravite != Gravite.INFO) raisons.add(a.titre)
        if (raisons.isNotEmpty()) {
            dg.addView(Ui.texte(this, raisons.take(4).joinToString("  ·  "), 13f, Palette.texte, false).also { it.setPadding(0, Ui.dpi(4f), 0, 0) })
        }
        if (diag != null) {
            for (p in diag.aVerifier) {
                filet(dg)
                val ok = p.etat == EtatPartie.OK
                ligne(
                    dg, p.nom, "", if (ok) "OK" else if (p.etat == EtatPartie.EN_DEFAUT) "DÉFAUT" else "?",
                    if (ok) Palette.vert else if (p.etat == EtatPartie.EN_DEFAUT) Palette.rouge else Palette.ambre,
                )
            }
            if (diag.nonConcernees.isNotEmpty()) {
                dg.addView(
                    Ui.texte(
                        this, "Non concerné : " + diag.nonConcernees.joinToString(", ") { it.nom } + ".", 11.5f, Palette.discret, false,
                    ).also { it.setPadding(0, Ui.dpi(4f), 0, 0) },
                )
            }
            dg.addView(
                Ui.texte(
                    this, "Auto-vérification du scooter reçue à " + SimpleDateFormat("HH:mm:ss", Locale.FRANCE).format(Date(reponduHeure)) +
                        ". Elle ne remplace pas la valise de diagnostic du garage.",
                    11.5f, Palette.discret, false,
                ).also { it.setPadding(0, Ui.dpi(6f), 0, 0) },
            )
        } else {
            val note = when {
                enAttente -> "En attente de la réponse du scooter…"
                demande > 0L -> "Le scooter n'a pas répondu à l'auto-vérification (il ne la connaît peut-être pas). Le bilan ci-dessus utilise seulement la batterie, les pneus et l'entretien."
                else -> "Touchez le bouton pour demander au scooter de se vérifier. Le bilan utilise aussi la batterie, les pneus et l'entretien."
            }
            dg.addView(Ui.texte(this, note, 12f, Palette.discret, false).also { it.setPadding(0, Ui.dpi(6f), 0, 0) })
        }
        zone.addView(dg, lp())
        val lancer = Ui.touche(this, "Lancer le diagnostic", Icons.INFO, Palette.cyan, true) {
            if (!Liaison.connecte()) {
                Toast.makeText(this, "Connectez d'abord le scooter (écran principal, « Se connecter »).", Toast.LENGTH_LONG).show()
            } else if (!Liaison.demanderDiagnostic()) {
                Toast.makeText(this, "Impossible pour l'instant (envoi de page en cours ?).", Toast.LENGTH_LONG).show()
            }
            signature = ""
            rafraichir()
        }
        zone.addView(Ui.rangee(this, 64f, lancer), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(8f) })

        // --- à savoir
        zone.addView(Ui.legende(this, "À savoir"))
        val savoir = Ui.panneau(this)
        if (alertes.isEmpty()) {
            savoir.addView(Ui.texte(this, if (e == null) "Rien pour l'instant." else "Rien à signaler : tout va bien.", 14f, Palette.vert, true))
        } else {
            for ((i, a) in alertes.withIndex()) {
                if (i > 0) filet(savoir)
                val bloc = LinearLayout(this)
                bloc.orientation = LinearLayout.VERTICAL
                bloc.setPadding(0, Ui.dpi(7f), 0, Ui.dpi(7f))
                bloc.addView(Ui.texte(this, a.titre, 15f, couleurGravite(a.gravite), true))
                bloc.addView(Ui.texte(this, a.detail, 12.5f, Palette.discret, false))
                savoir.addView(bloc, lp())
            }
        }
        zone.addView(savoir, lp())

        // --- batterie et moteur
        zone.addView(Ui.legende(this, "Batterie et moteur"))
        val bm = Ui.panneau(this)
        val v = e?.batterieV
        val couleurBatterie = if (parCle.containsKey("batterie")) couleurGravite(parCle.getValue("batterie").gravite) else Palette.vert
        ligne(
            bm, "Batterie", "Normal : environ 12,5 V moteur arrêté, 13,5 à 14,5 V moteur en marche",
            if (v != null) Fmt.un(v) + " V" else "—", if (v != null) couleurBatterie else Palette.discret,
        )
        filet(bm)
        val m = e?.moteurC
        ligne(bm, "Température du moteur", "", if (m != null) m.toString() + " °C" else "—", if (m != null) Palette.texte else Palette.discret)
        zone.addView(bm, lp())

        // --- pneus
        zone.addView(Ui.legende(this, "Pneus (kgf/cm², presque des bars)"))
        val pn = Ui.panneau(this)
        val pneus = e?.pneus ?: emptyList()
        if (pneus.isEmpty()) {
            pn.addView(Ui.texte(this, "Pas encore de chiffres.", 13f, Palette.discret, false))
        } else {
            for ((i, p) in pneus.withIndex()) {
                if (i > 0) filet(pn)
                val a = parCle["pneu" + i]
                val couleur = when {
                    !p.mesure -> Palette.discret
                    a != null -> couleurGravite(a.gravite)
                    else -> Palette.vert
                }
                ligne(
                    pn, p.nom, "Conseillé " + Fmt.un(p.conseille) + " (à froid) · alerte sous " + Fmt.un(p.limiteBasse),
                    if (p.mesure) Fmt.un(p.kgf) else "—", couleur,
                )
            }
            pn.addView(Ui.texte(this, "Un pneu chaud (après un trajet) affiche un peu plus qu'à froid.", 11.5f, Palette.discret, false))
        }
        zone.addView(pn, lp())

        // --- prochaine révision
        zone.addView(Ui.legende(this, "Prochaine révision"))
        val rev = Ui.panneau(this)
        val ech = carnet.prochaineRevision(auj)
        if (ech == null) {
            rev.addView(Ui.texte(this, "Pas encore réglée : voir l'écran Entretien.", 14f, Palette.discret, false))
        } else {
            val phraseRev = Alertes.phraseEtat(ech.etat)
            rev.addView(Ui.texte(this, ech.piece.nom + " : " + phraseRev, 15f, Palette.texte, true))
            val limites = ArrayList<String>()
            ech.kmLimite?.let { limites.add(Fmt.entier(it) + " km") }
            ech.jourLimite?.let { limites.add("le " + Fmt.jour(it)) }
            if (limites.isNotEmpty()) {
                rev.addView(Ui.texte(this, "À faire avant " + limites.joinToString(" ou ") + " (le premier des deux).", 12.5f, Palette.discret, false))
            }
            rev.addView(
                Ui.texte(
                    this, "Compteur noté dans l'appli : " + Fmt.entier(carnet.kmActuel) + " km. Mettez-le à jour dans l'écran Entretien.",
                    11.5f, Palette.discret, false,
                ),
            )
        }
        zone.addView(rev, lp())
        val ouvrir = Ui.touche(this, "Ouvrir l'entretien", Icons.WRENCH, Palette.orange, false) {
            startActivity(Intent(this, EntretienActivity::class.java))
        }
        zone.addView(Ui.rangee(this, 60f, ouvrir), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(8f) })
    }
}
