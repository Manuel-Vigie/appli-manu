package fr.kymco

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.net.Uri
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.GregorianCalendar
import java.util.Locale

/**
 * Écran principal : choisir le tableau de bord, se connecter, faire des essais et lire le journal.
 * La liaison Bluetooth elle-même vit dans [Liaison] (elle continue quand l'écran se ferme) ; cet écran ne fait que l'afficher.
 * Il n'envoie que des commandes sûres (lecture des infos, heure, notifications) : rien qui change les réglages.
 */
class MainActivity : Activity(), Liaison.Ecoute, MiseAJour.Ecoute {

    private val ui = Handler(Looper.getMainLooper())

    private lateinit var cockpit: Cockpit
    private lateinit var spinner: Spinner
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView

    private lateinit var toucheConnecter: Button3D
    private lateinit var toucheDeconnecter: Button3D
    private val touchesCommande = ArrayList<Button3D>()
    private lateinit var statutMaj: TextView
    private lateinit var interrupteurAuto: Switch
    private lateinit var texteAuto: TextView
    private var rafraichissementAuto = false
    private lateinit var toucheMaj: Button3D
    private lateinit var pastilleVersion: TextView
    /** V52 : la mise à jour n'apparaît que lorsqu'il se passe quelque chose (recherche, téléchargement, installation). */
    private lateinit var blocMaj: LinearLayout
    private var verificationDemandee = false
    /** V52 : tout ce qui ne sert pas chaque jour, replié sous « Plus d'options ». */
    private lateinit var plusOptions: LinearLayout
    private lateinit var touchePlus: Button3D
    /** V52 : un réglage de la connexion automatique manque : on le dit hors du menu replié. */
    private lateinit var alerteReglages: TextView

    private var devices: List<BluetoothDevice> = emptyList()

    private val refresher = Runnable {
        val dernieres = Liaison.dernieresLignes(250)
        val sb = SpannableStringBuilder()
        for (l in dernieres) {
            val debut = sb.length
            sb.append(l).append('\n')
            sb.setSpan(ForegroundColorSpan(couleurLigne(l)), debut, sb.length - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val auBas = logScroll.scrollY + logScroll.height >= logView.height - dpi(40f)
        logView.text = sb
        if (auBas) logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    // ------------------------------------------------------------------------------ Ce que la liaison nous dit

    override fun etatChange(e: EtatCockpit) = appliquerEtat(e)

    override fun compteursChanges(envoyes: Int, recus: Int) {
        cockpit.setCompteurs(envoyes, recus)
    }

    override fun impulsion(fort: Boolean) {
        cockpit.pulse(fort)
    }

    override fun journalChange() {
        refresher.run()
    }

    // ------------------------------------------------------------------------------ Mise à jour de l'appli

    override fun miseAJourChangee() {
        majAffichageMiseAJour()
        installerSiPret()
    }

    /** V42 : la fenêtre « Installer ? » d'Android est ouverte par cet écran (une appli en arrière-plan peut en être empêchée). */
    override fun ouvrirConfirmation(i: Intent) {
        try {
            startActivity(i)
        } catch (e: Exception) {
            MiseAJour.echec("Android n'a pas pu ouvrir sa fenêtre d'installation (" + e.javaClass.simpleName + ") : touchez « Installer » (autre méthode).", true)
        }
    }

    /**
     * Version téléchargée : l'installation démarre toute seule (une seule fois par version), sauf si le scooter est connecté
     * ou si Android n'a pas encore l'autorisation « Installer des applis inconnues » (alors c'est le bouton qui la demande).
     * Android montre ensuite sa propre fenêtre de confirmation.
     */
    private fun installerSiPret() {
        if (MiseAJour.etat != MiseAJour.Etat.PRET) return
        if (MiseAJour.autoTentee == MiseAJour.versionDispo) return
        if (Liaison.enCours()) return
        if (!MiseAJour.autorisationInstaller(this)) return
        MiseAJour.autoTentee = MiseAJour.versionDispo
        MiseAJour.installer(this)
    }

    private fun majAffichageMiseAJour() {
        val etiquette = MiseAJour.etiquetteInstallee(this)
        val m = MiseAJour.message
        val e = MiseAJour.etat
        val texte = when (e) {
            MiseAJour.Etat.INCONNU -> "Version installée : $etiquette. Touchez « Mettre à jour » pour chercher."
            MiseAJour.Etat.VERIFICATION -> "Version installée : $etiquette. Recherche d'une nouvelle version…"
            MiseAJour.Etat.A_JOUR -> "Version installée : $etiquette. C'est la dernière." + (if (m.isEmpty()) "" else " $m")
            MiseAJour.Etat.TELECHARGEMENT -> "Version installée : $etiquette. Téléchargement de la " + MiseAJour.versionDispo + "… " + MiseAJour.pourcent + " %"
            MiseAJour.Etat.PRET -> "Version installée : $etiquette. La " + MiseAJour.versionDispo + " est prête : touchez « Installer » si l'installation ne démarre pas." +
                (if (m.isEmpty()) "" else " $m")
            MiseAJour.Etat.INSTALLATION ->
                if (MiseAJour.confirmation != null) "Android attend votre accord : touchez « Confirmer l'installation », puis « Installer » dans sa fenêtre."
                else "Installation en cours : Android prépare sa fenêtre (15 secondes au plus)."
            MiseAJour.Etat.ERREUR -> "Version installée : $etiquette. $m"
        }
        statutMaj.text = texte
        blocMaj.visibility = if (e == MiseAJour.Etat.INCONNU || e == MiseAJour.Etat.A_JOUR) View.GONE else View.VISIBLE
        if (verificationDemandee && e != MiseAJour.Etat.VERIFICATION) {
            verificationDemandee = false
            if (e == MiseAJour.Etat.A_JOUR) Toast.makeText(this, "Vous avez la dernière version ($etiquette).", Toast.LENGTH_SHORT).show()
        }
        statutMaj.setTextColor(
            when (e) {
                MiseAJour.Etat.PRET -> Palette.vert
                MiseAJour.Etat.ERREUR -> Palette.ambre
                else -> Palette.discret
            },
        )
        // Le bouton : un seul, dont le texte suit l'étape.
        toucheMaj.libelle = when (e) {
            MiseAJour.Etat.VERIFICATION -> "Recherche…"
            MiseAJour.Etat.TELECHARGEMENT -> "Téléchargement " + MiseAJour.pourcent + " %"
            MiseAJour.Etat.PRET -> "Installer la " + MiseAJour.versionDispo
            MiseAJour.Etat.INSTALLATION -> if (MiseAJour.confirmation != null) "Confirmer l'installation" else "Installation…"
            else -> "Mettre à jour"
        }
        toucheMaj.estompe = e == MiseAJour.Etat.VERIFICATION || e == MiseAJour.Etat.TELECHARGEMENT ||
            (e == MiseAJour.Etat.INSTALLATION && MiseAJour.confirmation == null)
        // La pastille en haut à droite.
        val pret = e == MiseAJour.Etat.PRET
        pastilleVersion.text = if (pret) "↻ " + MiseAJour.versionDispo + " prête" else "↻ $etiquette"
        pastilleVersion.setTextColor(if (pret) Palette.fondBas else Palette.cyan)
        pastilleVersion.background = Ui.fond(if (pret) Palette.vert else Palette.panneau, 14f, if (pret) Palette.vert else Palette.trait)
    }

    /** Le bouton et la pastille font la même chose : chercher une mise à jour, ou installer celle qui est prête. */
    private fun actionMiseAJour() {
        when (MiseAJour.etat) {
            MiseAJour.Etat.PRET -> installerMiseAJour()
            MiseAJour.Etat.INSTALLATION -> {
                // V42 : jamais de bouton mort : on rouvre la fenêtre d'Android si on l'a, sinon on dit d'attendre.
                val i = MiseAJour.confirmation
                if (i != null) {
                    ouvrirConfirmation(i)
                } else {
                    Toast.makeText(this, "Android prépare l'installation : patientez quelques secondes.", Toast.LENGTH_SHORT).show()
                }
            }
            MiseAJour.Etat.VERIFICATION, MiseAJour.Etat.TELECHARGEMENT -> {}
            else -> {
                verificationDemandee = true
                MiseAJour.verifier(this, true)
            }
        }
    }

    private fun installerMiseAJour(essai: Int = 0) {
        if (MiseAJour.etat != MiseAJour.Etat.PRET) return
        // La veille ne tente plus de joindre le scooter pendant 10 minutes (avant : un essai de connexion en cours,
        // scooter éteint, bloquait l'installation sans rien dire).
        if (essai == 0) Liaison.pauseVeille()
        if (Liaison.enCours() && essai < 12) {
            // V37 : plus besoin de déconnecter à la main (ni de forcer l'arrêt) : l'appli le fait, puis installe.
            if (essai == 0) Toast.makeText(this, "Je déconnecte le scooter le temps de la mise à jour.", Toast.LENGTH_LONG).show()
            if (essai % 4 == 0) Liaison.deconnecter()
            ui.postDelayed({ installerMiseAJour(essai + 1) }, 500)
            return
        }
        // V42 : au bout de 6 s on installe quand même (Android fermera la liaison en remplaçant l'appli).
        if (!MiseAJour.autorisationInstaller(this)) {
            Toast.makeText(
                this,
                "Android demande d'abord l'autorisation « Installer des applis inconnues » pour Kymco CV3. Cochez-la, revenez ici et touchez de nouveau « Installer ».",
                Toast.LENGTH_LONG,
            ).show()
            MiseAJour.ouvrirReglageInstaller(this)
            return
        }
        MiseAJour.installer(this)
    }

    // ------------------------------------------------------------------------------ Écran

    private fun dpi(v: Float): Int = dpf(v).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Liaison.init(applicationContext)
        window.statusBarColor = Palette.fondHaut
        window.navigationBarColor = Palette.fondBas

        val contenu = LinearLayout(this)
        contenu.orientation = LinearLayout.VERTICAL
        contenu.clipChildren = false
        contenu.setPadding(dpi(14f), dpi(10f), dpi(14f), dpi(28f))

        // --- titre
        val titre = TextView(this)
        titre.text = "KYMCO  CV3"
        titre.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        titre.textSize = 32f
        titre.letterSpacing = 0.12f
        val largeurTitre = titre.paint.measureText(titre.text.toString())
        titre.paint.shader = LinearGradient(0f, 0f, largeurTitre, 0f, Palette.cyan, Palette.violet, Shader.TileMode.CLAMP)
        val enteteTitre = LinearLayout(this)
        enteteTitre.orientation = LinearLayout.HORIZONTAL
        enteteTitre.gravity = Gravity.CENTER_VERTICAL
        enteteTitre.addView(titre, LinearLayout.LayoutParams(0, WRAP, 1f))
        // Pastille de version, en haut à droite : le numéro installé ; verte quand une nouvelle version est prête. Un appui = mise à jour.
        pastilleVersion = TextView(this)
        pastilleVersion.textSize = 11f
        pastilleVersion.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        pastilleVersion.setPadding(dpi(10f), dpi(6f), dpi(10f), dpi(6f))
        pastilleVersion.setOnClickListener { actionMiseAJour() }
        enteteTitre.addView(pastilleVersion, LinearLayout.LayoutParams(WRAP, WRAP))
        contenu.addView(enteteTitre, LinearLayout.LayoutParams(MATCH, WRAP))

        val sousTitre = TextView(this)
        sousTitre.text = "Tableau de bord  ·  outil d'essai non officiel"
        sousTitre.textSize = 12f
        sousTitre.letterSpacing = 0.05f
        sousTitre.setTextColor(Palette.discret)
        contenu.addView(sousTitre, LinearLayout.LayoutParams(MATCH, WRAP))

        // --- compteur
        cockpit = Cockpit(this)
        val lpCockpit = LinearLayout.LayoutParams(MATCH, dpi(222f))
        lpCockpit.topMargin = dpi(6f)
        contenu.addView(cockpit, lpCockpit)

        // V52 (demande de Manuel) : à l'écran, seulement ce qui sert chaque jour ; le reste est replié sous « Plus d'options ».
        // --- fonctions du téléphone (GPS, carnet) : ne demandent pas d'être connecté au scooter
        contenu.addView(legende("Mon scooter"))
        contenu.addView(
            rangee(
                78f,
                touche("Entretien", Icons.WRENCH, Palette.orange, true) { startActivity(Intent(this, EntretienActivity::class.java)) },
                touche("Trajets GPS", Icons.ROUTE, Palette.vert, true) { startActivity(Intent(this, TrajetsActivity::class.java)) },
                touche("Où est-il ?", Icons.PIN, Palette.rose, true) { startActivity(Intent(this, ScooterActivity::class.java)) },
            ),
        )

        // --- ce que le téléphone envoie au tableau de bord
        contenu.addView(legende("Sur le tableau de bord"))
        contenu.addView(
            rangee(64f, touche("Notifications, SMS et appels", Icons.BELL, Palette.rose, false) {
                startActivity(Intent(this, NotificationsActivity::class.java))
            }),
        )
        contenu.addView(
            rangee(
                72f,
                touche("Météo", Icons.SUN, Palette.bleu, true) { startActivity(Intent(this, MeteoActivity::class.java)) },
                touche("Guidage GPS", Icons.MAP, Palette.violet, true) { startActivity(Intent(this, GuidageActivity::class.java)) },
            ),
        )

        // --- mise à jour de l'appli : visible seulement pendant une recherche, un téléchargement ou une installation
        // (sinon la pastille en haut à droite suffit : un appui cherche une nouvelle version).
        blocMaj = LinearLayout(this)
        blocMaj.orientation = LinearLayout.VERTICAL
        blocMaj.addView(legende("Mise à jour de l'appli"))
        statutMaj = TextView(this)
        statutMaj.textSize = 13f
        statutMaj.setTextColor(Palette.discret)
        statutMaj.setPadding(dpi(4f), 0, dpi(4f), dpi(8f))
        blocMaj.addView(statutMaj, LinearLayout.LayoutParams(MATCH, WRAP))
        toucheMaj = touche("Mettre à jour", Icons.REFRESH, Palette.bleu, false) { actionMiseAJour() }
        blocMaj.addView(rangee(64f, toucheMaj))
        blocMaj.visibility = View.GONE
        contenu.addView(blocMaj, LinearLayout.LayoutParams(MATCH, WRAP))

        // --- le reste, replié
        alerteReglages = Ui.texte(this, "", 12.5f, Palette.ambre, false)
        alerteReglages.setPadding(dpi(4f), dpi(14f), dpi(4f), 0)
        alerteReglages.visibility = View.GONE
        contenu.addView(alerteReglages, LinearLayout.LayoutParams(MATCH, WRAP))
        touchePlus = touche("Plus d'options", Icons.CHEVRON, Palette.ardoise, false) { basculerPlus() }
        contenu.addView(rangee(56f, touchePlus), LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = dpi(18f) })
        plusOptions = LinearLayout(this)
        plusOptions.orientation = LinearLayout.VERTICAL
        plusOptions.clipChildren = false
        plusOptions.visibility = View.GONE
        contenu.addView(plusOptions, LinearLayout.LayoutParams(MATCH, WRAP))

        plusOptions.addView(legende("Informations"))
        plusOptions.addView(
            rangee(64f, touche("Infos et diagnostic", Icons.INFO, Palette.cyan, false) {
                startActivity(Intent(this, InfosActivity::class.java))
            }),
        )

        // --- touches
        plusOptions.addView(legende("Connexion"))
        toucheConnecter = touche("Se connecter", Icons.BLUETOOTH, Palette.cyan, false) { connecter() }
        toucheDeconnecter = touche("Déconnecter", Icons.POWER, Palette.rouge, false) { deconnecter() }
        plusOptions.addView(rangee(64f, toucheConnecter, toucheDeconnecter))

        // --- connexion automatique (la veille)
        plusOptions.addView(legende("Connexion automatique"))
        val panneauAuto = Ui.panneau(this)
        interrupteurAuto = Switch(this)
        interrupteurAuto.text = "Se connecter tout seul au scooter"
        interrupteurAuto.textSize = 15f
        interrupteurAuto.setTextColor(Palette.texte)
        interrupteurAuto.setPadding(0, dpi(8f), 0, dpi(8f))
        interrupteurAuto.isChecked = Reglages.connexionAuto(this)
        interrupteurAuto.setOnCheckedChangeListener { _, actif -> if (!rafraichissementAuto) changerConnexionAuto(actif) }
        panneauAuto.addView(interrupteurAuto)
        panneauAuto.addView(
            Ui.texte(
                this,
                "L'appli guette le scooter en arrière-plan (petite notification discrète) et se connecte dès qu'il est en route. " +
                    "Si vous touchez « Déconnecter », elle attend 10 minutes avant de se reconnecter.",
                12.5f, Palette.discret, false,
            ),
        )
        texteAuto = Ui.texte(this, "", 12.5f, Palette.ambre, false)
        texteAuto.setPadding(0, dpi(6f), 0, 0)
        panneauAuto.addView(texteAuto)
        plusOptions.addView(panneauAuto, LinearLayout.LayoutParams(MATCH, WRAP))
        plusOptions.addView(
            rangee(64f, touche("Autoriser en arrière-plan", Icons.CHECK, Palette.vert, false) { autoriserArrierePlan() }),
            LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = dpi(8f) },
        )

        // --- choix de l'appareil
        plusOptions.addView(legende("Tableau de bord"))
        plusOptions.addView(creerChoixAppareil(), LinearLayout.LayoutParams(MATCH, dpi(54f)))

        plusOptions.addView(legende("Essais"))
        val toucheDemarrage = touche("Démarrage complet", Icons.PLAY, Palette.ambre, false) { demarrageComplet() }
        touchesCommande.add(toucheDemarrage)
        plusOptions.addView(rangee(64f, toucheDemarrage))
        val toucheInfos = touche("Lire infos", Icons.INFO, Palette.bleu, true) { lireInfos() }
        val toucheHeure = touche("Heure", Icons.CLOCK, Palette.violet, true) { envoyerHeure() }
        val toucheNotif = touche("Notification", Icons.BELL, Palette.rose, true) { notificationTest() }
        val toucheCompat = touche("Compatible", Icons.CHECK, Palette.vert, true) { direCompatible() }
        touchesCommande.addAll(listOf(toucheInfos, toucheHeure, toucheNotif, toucheCompat))
        plusOptions.addView(rangee(78f, toucheInfos, toucheHeure, toucheNotif, toucheCompat))

        plusOptions.addView(legende("Outils"))
        plusOptions.addView(
            rangee(
                74f,
                touche("Actualiser la liste", Icons.REFRESH, Palette.ardoise, true) { chargerAppareils() },
                touche("Copier le journal", Icons.COPY, Palette.ardoise, true) { copierJournal() },
                touche("Partager le journal", Icons.SHARE, Palette.ardoise, true) { partagerJournal() },
            ),
        )

        // --- journal
        plusOptions.addView(creerJournal(), LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = dpi(18f) })

        val note = TextView(this)
        note.text = "Ce qui touche le scooter et vos messages reste en Bluetooth sur le téléphone. Internet sert seulement à chercher les mises à jour de l'appli."
        note.textSize = 11f
        note.setTextColor(Palette.discret)
        note.gravity = Gravity.CENTER
        note.setPadding(0, dpi(14f), 0, 0)
        plusOptions.addView(note, LinearLayout.LayoutParams(MATCH, WRAP))

        val defilement = ScrollView(this)
        defilement.isVerticalScrollBarEnabled = false
        defilement.addView(contenu, ViewGroup.LayoutParams(MATCH, WRAP))
        val racine = FrameLayout(this)
        racine.background = CockpitBackground()
        racine.addView(defilement, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(racine)

        // Entrée en scène : les blocs montent l'un après l'autre, et le compteur balaie le cadran.
        for (i in 0 until contenu.childCount) {
            val v = contenu.getChildAt(i)
            v.alpha = 0f
            v.translationY = dpf(30f)
        }
        racine.post {
            for (i in 0 until contenu.childCount) {
                contenu.getChildAt(i).animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(45L * minOf(i, 12))
                    .setDuration(420L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
            cockpit.balayage()
        }

        appliquerEtat(Liaison.etat)

        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) {
            "?"
        }
        if (Liaison.journalVide()) {
            journal("Kymco CV3 " + version + " – Android " + Build.VERSION.RELEASE + " – " + Build.MODEL)
        }
        chargerAppareils()
    }

    override fun onStart() {
        super.onStart()
        // La liaison a pu continuer sans l'écran : on se remet à jour.
        Liaison.ecoute = this
        MiseAJour.ecoute = this
        NotifService.rebrancher(this)
        majAffichageMiseAJour()
        installerSiPret()
        MiseAJour.verifierSiBesoin(this)
        appliquerEtat(Liaison.etat)
        cockpit.setCompteurs(Liaison.tx, Liaison.rx)
        refresher.run()
        VeilleService.demarrerSiVoulu(this)
        majTexteAuto()
    }

    override fun onStop() {
        if (Liaison.ecoute === this) Liaison.ecoute = null
        if (MiseAJour.ecoute === this) MiseAJour.ecoute = null
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // le journal s'ouvre sur ses dernières lignes
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
        majTexteAuto()
    }

    override fun onDestroy() {
        // On ne coupe PAS la liaison ici : elle doit continuer écran fermé (bouton « Déconnecter » ou notification pour l'arrêter).
        ui.removeCallbacks(refresher)
        super.onDestroy()
    }

    /** V52 : ouvre ou replie « Plus d'options ». */
    private fun basculerPlus() {
        val ouvrir = plusOptions.visibility != View.VISIBLE
        plusOptions.visibility = if (ouvrir) View.VISIBLE else View.GONE
        touchePlus.libelle = if (ouvrir) "Moins d'options" else "Plus d'options"
        touchePlus.invalidate()
        if (ouvrir) {
            plusOptions.alpha = 1f
            plusOptions.translationY = 0f
            logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun legende(texte: String): TextView = Ui.legende(this, texte)

    private fun touche(libelle: String, icone: Int, couleur: Int, compacte: Boolean, action: () -> Unit): Button3D =
        Ui.touche(this, libelle, icone, couleur, compacte, action)

    private fun rangee(hauteur: Float, vararg touches: Button3D): LinearLayout = Ui.rangee(this, hauteur, *touches)

    /** Liste déroulante des appareils, dans une « pilule » sombre. */
    private fun creerChoixAppareil(): View {
        val pilule = LinearLayout(this)
        pilule.orientation = LinearLayout.HORIZONTAL
        pilule.gravity = Gravity.CENTER_VERTICAL
        pilule.setPadding(dpi(14f), 0, dpi(10f), 0)
        val fond = GradientDrawable()
        fond.setColor(Palette.panneau)
        fond.cornerRadius = dpf(16f)
        fond.setStroke(dpi(1.5f), Palette.trait)
        pilule.background = fond

        pilule.addView(IconView(this, Icons.BLUETOOTH, Palette.cyan), LinearLayout.LayoutParams(dpi(24f), dpi(24f)))

        spinner = Spinner(this, Spinner.MODE_DROPDOWN)
        spinner.background = null
        val fondListe = GradientDrawable()
        fondListe.setColor(Palette.panneau)
        fondListe.cornerRadius = dpf(12f)
        fondListe.setStroke(dpi(1.5f), Palette.trait)
        spinner.setPopupBackgroundDrawable(fondListe)
        val lpSpinner = LinearLayout.LayoutParams(0, MATCH, 1f)
        lpSpinner.leftMargin = dpi(6f)
        pilule.addView(spinner, lpSpinner)

        pilule.addView(IconView(this, Icons.CHEVRON, Palette.discret), LinearLayout.LayoutParams(dpi(22f), dpi(22f)))
        pilule.setOnClickListener { spinner.performClick() }
        return pilule
    }

    /** Fenêtre du journal : écran sombre avec trois petits voyants et un texte en couleurs. */
    private fun creerJournal(): View {
        val panneau = LinearLayout(this)
        panneau.orientation = LinearLayout.VERTICAL
        val fond = GradientDrawable()
        fond.setColor(Palette.ecran)
        fond.cornerRadius = dpf(18f)
        fond.setStroke(dpi(1.5f), Palette.trait)
        panneau.background = fond

        val entete = LinearLayout(this)
        entete.orientation = LinearLayout.HORIZONTAL
        entete.gravity = Gravity.CENTER_VERTICAL
        entete.setPadding(dpi(14f), dpi(10f), dpi(14f), dpi(4f))
        for (couleur in intArrayOf(Palette.rouge, Palette.ambre, Palette.vert)) {
            val voyant = View(this)
            val rond = GradientDrawable()
            rond.shape = GradientDrawable.OVAL
            rond.setColor(couleur)
            voyant.background = rond
            val lp = LinearLayout.LayoutParams(dpi(9f), dpi(9f))
            lp.rightMargin = dpi(6f)
            entete.addView(voyant, lp)
        }
        val etiquette = TextView(this)
        etiquette.text = "JOURNAL"
        etiquette.textSize = 11f
        etiquette.letterSpacing = 0.2f
        etiquette.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        etiquette.setTextColor(Palette.discret)
        etiquette.setPadding(dpi(6f), 0, 0, 0)
        entete.addView(etiquette)
        panneau.addView(entete, LinearLayout.LayoutParams(MATCH, WRAP))

        logView = TextView(this)
        logView.typeface = Typeface.MONOSPACE
        logView.textSize = 10.5f
        logView.setTextIsSelectable(true)
        logView.setPadding(dpi(14f), dpi(4f), dpi(14f), dpi(12f))
        logScroll = ScrollView(this)
        logScroll.addView(logView)
        // Le journal défile seul quand il a du texte à montrer ; sinon la page entière défile.
        logScroll.setOnTouchListener { v, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_MOVE) {
                v.parent.requestDisallowInterceptTouchEvent(v.canScrollVertically(1) || v.canScrollVertically(-1))
            }
            false
        }
        panneau.addView(logScroll, LinearLayout.LayoutParams(MATCH, dpi(280f)))
        return panneau
    }

    private fun appliquerEtat(e: EtatCockpit) {
        ui.post {
            cockpit.setEtat(e)
            toucheConnecter.estompe = e != EtatCockpit.HORS_LIGNE
            toucheDeconnecter.estompe = e == EtatCockpit.HORS_LIGNE
            for (t in touchesCommande) t.estompe = e != EtatCockpit.EN_LIGNE
        }
    }

    // ------------------------------------------------------------------------------ Journal

    private fun couleurLigne(l: String): Int = when {
        l.contains("Erreur") || l.contains("impossible") || l.contains("refusée") || l.contains("abandon") ||
            l.contains("Pas de réponse") || l.contains("fausse") || l.contains("illisible") || l.contains("invalide") -> Palette.rouge
        l.contains("→") -> Palette.cyan
        l.contains("←") -> Palette.vert
        l.contains("Connecté") || l.contains("Accusé de réception reçu") || l.contains("Accueil réussi") || l.contains("a répondu") || l.contains("a accepté") -> Palette.ambre
        else -> Palette.discret
    }

    private fun journal(msg: String) = Liaison.journal(msg)

    private fun texteJournal(): String = Liaison.texteJournal()

    private fun copierJournal() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Journal Kymco CV3", texteJournal()))
        journal("Journal copié : vous pouvez le coller dans un message.")
    }

    private fun partagerJournal() {
        val i = Intent(Intent.ACTION_SEND)
        i.type = "text/plain"
        i.putExtra(Intent.EXTRA_SUBJECT, "Journal Kymco CV3")
        i.putExtra(Intent.EXTRA_TEXT, texteJournal())
        startActivity(Intent.createChooser(i, "Partager le journal"))
    }

    // ------------------------------------------------------------------------------ Appareils

    private fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < 31 || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun demanderPermission() {
        requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            chargerAppareils()
        } else {
            journal("Sans l'autorisation « Appareils à proximité », l'appli ne peut pas parler au tableau de bord.")
        }
    }

    @SuppressLint("MissingPermission")
    private fun probable(d: BluetoothDevice): Boolean {
        val n = (d.name ?: "").lowercase(Locale.ROOT)
        return n.contains("noodoe") || n.contains("kymco") || n.contains("cv3")
    }

    /** Liste déroulante aux couleurs de l'appli. */
    private inner class Adaptateur(items: List<String>) :
        ArrayAdapter<String>(this@MainActivity, android.R.layout.simple_spinner_item, items) {
        init {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = super.getView(position, convertView, parent) as TextView
            v.setTextColor(Palette.texte)
            v.textSize = 15f
            v.setSingleLine()
            v.setPadding(dpi(4f), 0, 0, 0)
            return v
        }

        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = super.getDropDownView(position, convertView, parent) as TextView
            v.setTextColor(Palette.texte)
            v.setBackgroundColor(Palette.panneau)
            v.textSize = 15f
            return v
        }
    }

    @SuppressLint("MissingPermission")
    private fun chargerAppareils() {
        if (!hasPermission()) {
            demanderPermission()
            return
        }
        val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (adapter == null) {
            journal("Ce téléphone n'a pas de Bluetooth.")
            return
        }
        if (!adapter.isEnabled) journal("Le Bluetooth est éteint : allumez-le puis touchez « Actualiser la liste ».")
        val liste = adapter.bondedDevices.toList().sortedWith(compareBy<BluetoothDevice>({ !probable(it) }, { it.name ?: "" }))
        devices = liste
        val labels = liste.map { (if (probable(it)) "★ " else "") + (it.name ?: "(sans nom)") }
        spinner.adapter = Adaptateur(if (labels.isEmpty()) listOf("Aucun appareil associé") else labels)
        val dernier = getSharedPreferences("kymco", MODE_PRIVATE).getString("appareil", null)
        val pos = liste.indexOfFirst { it.address == dernier }
        if (pos >= 0) spinner.setSelection(pos)
        if (liste.isEmpty()) {
            journal("Aucun appareil associé. Associez d'abord le tableau de bord dans les réglages Bluetooth du téléphone.")
        } else {
            journal(liste.size.toString() + " appareil(s) associé(s). ★ = ressemble au tableau de bord.")
        }
    }

    // ------------------------------------------------------------------------------ Connexion

    private fun connecter() {
        if (Liaison.enCours()) {
            journal("Déjà connecté ou connexion en cours.")
            return
        }
        if (!hasPermission()) {
            demanderPermission()
            return
        }
        val index = spinner.selectedItemPosition
        if (index < 0 || index >= devices.size) {
            journal("Choisissez d'abord un appareil dans la liste.")
            return
        }
        val dev = devices[index]
        getSharedPreferences("kymco", MODE_PRIVATE).edit().putString("appareil", dev.address).apply()
        Liaison.connecter(dev)
        VeilleService.demarrerSiVoulu(this)
        majTexteAuto()
    }

    private fun deconnecter() = Liaison.deconnecter()

    // ------------------------------------------------------------------------------ Connexion automatique

    private fun changerConnexionAuto(actif: Boolean) {
        Reglages.regler(this, "connexion_auto", actif)
        if (actif) {
            // Si aucun scooter n'a encore été retenu, on retient celui qui est affiché dans la liste.
            val prefs = getSharedPreferences("kymco", MODE_PRIVATE)
            val index = spinner.selectedItemPosition
            if (prefs.getString("appareil", null) == null && index >= 0 && index < devices.size) {
                prefs.edit().putString("appareil", devices[index].address).apply()
            }
            if (!hasPermission()) demanderPermission()
            if (VeilleService.demarrerSiVoulu(this)) {
                journal("Connexion automatique allumée : l'appli guette le scooter.")
            } else {
                journal("Connexion automatique : pas encore possible (choisissez le tableau de bord et autorisez le Bluetooth).")
            }
        } else {
            VeilleService.arreter(this)
            journal("Connexion automatique éteinte.")
        }
        majTexteAuto()
    }

    private fun batterieLibre(): Boolean =
        try {
            getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        } catch (e: Exception) {
            false
        }

    private fun majTexteAuto() {
        if (!::interrupteurAuto.isInitialized) return
        rafraichissementAuto = true
        interrupteurAuto.isChecked = Reglages.connexionAuto(this)
        rafraichissementAuto = false
        val t: String
        val c: Int
        if (!Reglages.connexionAuto(this)) {
            t = "Éteinte : il faut toucher « Se connecter » à chaque fois."
            c = Palette.discret
        } else if (VeilleService.adresseScooter(this) == null) {
            t = "Choisissez le tableau de bord dans la liste, puis touchez « Se connecter » une fois."
            c = Palette.ambre
        } else if (!batterieLibre()) {
            t = "Touchez « Autoriser en arrière-plan », sinon le téléphone peut endormir l'appli et la connexion ne se fera plus toute seule."
            c = Palette.ambre
        } else {
            t = "Prête. Autorisée en arrière-plan."
            c = Palette.vert
        }
        texteAuto.text = t
        texteAuto.setTextColor(c)
        // V52 : visible sans ouvrir « Plus d'options » quand il manque quelque chose.
        if (::alerteReglages.isInitialized) {
            alerteReglages.text = "Connexion automatique à régler : ouvrez « Plus d'options ». $t"
            alerteReglages.visibility = if (c == Palette.ambre) View.VISIBLE else View.GONE
        }
    }

    /** Demande à Android de ne pas endormir l'appli (sinon la veille peut être coupée par l'économie de batterie). */
    private fun autoriserArrierePlan() {
        if (batterieLibre()) {
            Toast.makeText(this, "C'est déjà autorisé.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + packageName)))
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (e2: Exception) {
                Toast.makeText(this, "Ouvrez les réglages du téléphone > Batterie > cette appli, et autorisez l'activité en arrière-plan.", Toast.LENGTH_LONG).show()
            }
        }
    }

    // ------------------------------------------------------------------------------ Commandes sûres

    private fun envoyer(tag: String, id: Int, attr: Int, data: ByteArray) {
        Liaison.envoyer(tag, id, attr, data)
    }

    private fun lireInfos() {
        envoyer("Lire les infos", Protocol.CMD_DEVICE_INFO, Protocol.ATTR_READ, ByteArray(0))
    }

    private fun batterie(): Int {
        return try {
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val v = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (v in 0..100) v else 0xFF
        } catch (e: Exception) {
            0xFF
        }
    }

    private fun envoyerHeure() {
        val data = EtatTelephone.donnees(this)
        envoyer("Envoyer l'heure", Protocol.CMD_MOBILE_STATUS, Protocol.ATTR_WRITE, data)
    }

    private fun notificationTest() {
        val data = Protocol.appNotification("fr.kymco.test", "Essai", "Bonjour, ceci est un essai de Kymco CV3")
        envoyer("Notification test", Protocol.CMD_APP_NOTIFICATION, Protocol.ATTR_WRITE, data)
    }

    private fun direCompatible() {
        envoyer("Dire « compatible »", Protocol.CMD_IS_VERSION_MATCHED, Protocol.ATTR_WRITE, byteArrayOf(1))
    }

    /** Même ordre que l'appli d'origine au démarrage : « compatible » (parti tout seul en premier si besoin), infos, heure. */
    private fun demarrageComplet() {
        lireInfos()
        envoyerHeure()
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
