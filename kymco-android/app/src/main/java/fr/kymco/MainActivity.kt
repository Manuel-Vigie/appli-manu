package fr.kymco

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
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
import android.os.Looper
import android.os.SystemClock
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
import android.widget.TextView
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Outil d'essai : parle en Bluetooth au tableau de bord du Kymco CV3 et garde un journal détaillé de tout ce qui passe.
 * Il n'envoie que des commandes sûres (lecture des infos, heure, notification de test) : rien qui change les réglages.
 */
class MainActivity : Activity() {

    private val spp: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val ui = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor()

    private val logLignes = ArrayList<String>()
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private lateinit var cockpit: Cockpit
    private lateinit var spinner: Spinner
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView

    private lateinit var toucheConnecter: Button3D
    private lateinit var toucheDeconnecter: Button3D
    private val touchesCommande = ArrayList<Button3D>()

    private var devices: List<BluetoothDevice> = emptyList()

    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var link: SequenceLink? = null
    @Volatile private var accueil: Accueil? = null
    @Volatile private var busy = false
    @Volatile private var voulu = false
    /** Vrai une fois « Compatible » envoyé sur cette liaison : le tableau de bord n'écoute la suite que s'il le reçoit en premier. */
    @Volatile private var compatible = false

    @Volatile private var tx = 0
    @Volatile private var rx = 0

    private val refresher = Runnable {
        val dernieres = synchronized(logLignes) { ArrayList(logLignes.takeLast(250)) }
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

    private val ticker = object : Runnable {
        override fun run() {
            val maintenant = SystemClock.elapsedRealtime()
            accueil?.tick(maintenant)
            link?.tick(maintenant)
            ui.postDelayed(this, 500)
        }
    }

    // ------------------------------------------------------------------------------ Écran

    private fun dpi(v: Float): Int = dpf(v).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        contenu.addView(titre, LinearLayout.LayoutParams(MATCH, WRAP))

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

        // --- choix de l'appareil
        contenu.addView(legende("Tableau de bord"))
        contenu.addView(creerChoixAppareil(), LinearLayout.LayoutParams(MATCH, dpi(54f)))

        // --- touches
        contenu.addView(legende("Connexion"))
        toucheConnecter = touche("Se connecter", Icons.BLUETOOTH, Palette.cyan, false) { connecter() }
        toucheDeconnecter = touche("Déconnecter", Icons.POWER, Palette.rouge, false) { deconnecter() }
        contenu.addView(rangee(64f, toucheConnecter, toucheDeconnecter))

        contenu.addView(legende("Essais"))
        val toucheDemarrage = touche("Démarrage complet", Icons.PLAY, Palette.ambre, false) { demarrageComplet() }
        touchesCommande.add(toucheDemarrage)
        contenu.addView(rangee(64f, toucheDemarrage))
        val toucheInfos = touche("Lire infos", Icons.INFO, Palette.bleu, true) { lireInfos() }
        val toucheHeure = touche("Heure", Icons.CLOCK, Palette.violet, true) { envoyerHeure() }
        val toucheNotif = touche("Notification", Icons.BELL, Palette.rose, true) { notificationTest() }
        val toucheCompat = touche("Compatible", Icons.CHECK, Palette.vert, true) { direCompatible() }
        touchesCommande.addAll(listOf(toucheInfos, toucheHeure, toucheNotif, toucheCompat))
        contenu.addView(rangee(78f, toucheInfos, toucheHeure, toucheNotif, toucheCompat))

        contenu.addView(legende("Outils"))
        contenu.addView(
            rangee(
                74f,
                touche("Actualiser la liste", Icons.REFRESH, Palette.ardoise, true) { chargerAppareils() },
                touche("Copier le journal", Icons.COPY, Palette.ardoise, true) { copierJournal() },
                touche("Partager le journal", Icons.SHARE, Palette.ardoise, true) { partagerJournal() },
            ),
        )

        // --- journal
        contenu.addView(creerJournal(), LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = dpi(18f) })

        val note = TextView(this)
        note.text = "Bluetooth seulement : rien ne quitte le téléphone. Aucune commande de réglage du scooter."
        note.textSize = 11f
        note.setTextColor(Palette.discret)
        note.gravity = Gravity.CENTER
        note.setPadding(0, dpi(14f), 0, 0)
        contenu.addView(note, LinearLayout.LayoutParams(MATCH, WRAP))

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

        appliquerEtat(EtatCockpit.HORS_LIGNE)

        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) {
            "?"
        }
        journal("Kymco CV3 " + version + " – Android " + Build.VERSION.RELEASE + " – " + Build.MODEL)
        chargerAppareils()
        ui.postDelayed(ticker, 500)
    }

    override fun onResume() {
        super.onResume()
        // le journal s'ouvre sur ses dernières lignes
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    override fun onDestroy() {
        ui.removeCallbacks(ticker)
        ui.removeCallbacks(refresher)
        deconnecter()
        writer.shutdownNow()
        super.onDestroy()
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

    private fun majCompteurs() {
        val a = tx
        val b = rx
        ui.post { cockpit.setCompteurs(a, b) }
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

    private fun journal(msg: String) {
        synchronized(logLignes) {
            logLignes.add(timeFmt.format(Date()) + "  " + msg)
            if (logLignes.size > 3000) logLignes.subList(0, 1000).clear()
        }
        ui.removeCallbacks(refresher)
        ui.postDelayed(refresher, 100)
    }

    private fun texteJournal(): String = synchronized(logLignes) {
        val sb = StringBuilder()
        var i = logLignes.size - 1
        while (i >= 0 && sb.length < 60_000) {
            sb.insert(0, logLignes[i] + "\n")
            i--
        }
        sb.toString()
    }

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
        if (busy) {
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
        busy = true
        voulu = false
        compatible = false
        tx = 0
        rx = 0
        majCompteurs()
        appliquerEtat(EtatCockpit.CONNEXION)
        Thread { lancerConnexion(dev) }.start()
    }

    @SuppressLint("MissingPermission")
    private fun lancerConnexion(dev: BluetoothDevice) {
        var s: BluetoothSocket? = null
        var connecte = false
        var debutLiaison = 0L
        try {
            journal("Connexion à « " + dev.name + " »… (jusqu'à 15 secondes)")
            val sock = dev.createRfcommSocketToServiceRecord(spp)
            s = sock
            socket = sock
            sock.connect()
            connecte = true
            debutLiaison = SystemClock.elapsedRealtime()

            val out = sock.outputStream
            val commandes = Protocol.CommandStream()
            val ecrire: (ByteArray) -> Unit = { bytes ->
                try {
                    writer.execute {
                        try {
                            out.write(bytes)
                            out.flush()
                        } catch (e: IOException) {
                            journal("Erreur d'envoi : " + e.message)
                            try {
                                socket?.close()
                            } catch (e2: IOException) {
                                // déjà fermé : rien à faire
                            }
                        }
                    }
                } catch (e: RejectedExecutionException) {
                    // l'appli se ferme
                }
            }
            val l = SequenceLink(
                write = ecrire,
                onPayload = { charge ->
                    for (c in commandes.feed(charge)) {
                        journal("← " + c.toString())
                        if (c.id == Protocol.CMD_IS_VERSION_MATCHED) {
                            journal("Le tableau de bord a accepté l'appli : les autres boutons peuvent servir.")
                        }
                        rx++
                        majCompteurs()
                        ui.post { cockpit.pulse(true) }
                    }
                },
                log = { msg -> journal(msg) },
            )
            link = l
            val a = Accueil(
                write = { bytes ->
                    tx++
                    majCompteurs()
                    ecrire(bytes)
                },
                log = { msg -> journal(msg) },
            )
            accueil = a
            appliquerEtat(EtatCockpit.EN_LIGNE)
            ui.post { cockpit.balayage() }
            journal("Connecté. Prise de contact avec le tableau de bord (comme l'appli d'origine)…")
            a.demarrer(SystemClock.elapsedRealtime())

            val input = sock.inputStream
            val buf = ByteArray(4096)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                ui.post { cockpit.pulse(false) }
                val maintenant = SystemClock.elapsedRealtime()
                val avant = a.etat
                val reste = a.feed(buf.copyOf(n), maintenant)
                if (avant == Accueil.Etat.ATTENTE && a.etat == Accueil.Etat.FINI) {
                    rx++
                    majCompteurs()
                    ui.post { cockpit.pulse(true) }
                    journal("Le tableau de bord a répondu. Envoi de « Compatible » (il l'attend en premier, comme avec l'appli d'origine)…")
                    ui.post { if (!compatible) direCompatible() }
                }
                if (reste.isNotEmpty()) l.feed(reste, maintenant)
            }
            journal("Le tableau de bord a fermé la connexion.")
        } catch (e: IOException) {
            journal("Connexion impossible ou coupée : " + e.message)
        } catch (e: SecurityException) {
            journal("Autorisation Bluetooth refusée : " + e.message)
        } finally {
            try {
                s?.close()
            } catch (e: IOException) {
                // déjà fermé : rien à faire
            }
            if (connecte) {
                val duree = (SystemClock.elapsedRealtime() - debutLiaison) / 1000L
                journal("Liaison restée ouverte " + duree + " s.")
            }
            socket = null
            link = null
            accueil = null
            busy = false
            appliquerEtat(EtatCockpit.HORS_LIGNE)
            // Coupure qu'on n'a pas demandée (scooter éteint, éloignement) : on note où le scooter est garé.
            if (connecte && !voulu) {
                if (ParkingStore.garerIci(this, "Bluetooth coupé", 5L * 60L * 1000L)) {
                    journal("Place du scooter notée (voir « Où est-il ? »).")
                }
            }
        }
    }

    private fun deconnecter() {
        val s = socket
        if (s != null) {
            voulu = true
            journal("Déconnexion.")
            try {
                s.close()
            } catch (e: IOException) {
                // déjà fermé : rien à faire
            }
        }
    }

    // ------------------------------------------------------------------------------ Commandes sûres

    private fun envoyer(tag: String, id: Int, attr: Int, data: ByteArray) {
        val l = link
        if (l == null) {
            journal("Pas connecté : touchez d'abord « Se connecter ».")
            return
        }
        if (accueil?.etat == Accueil.Etat.ATTENTE) {
            journal("Patientez : le tableau de bord n'a pas encore répondu à la prise de contact.")
            return
        }
        if (id == Protocol.CMD_IS_VERSION_MATCHED) {
            compatible = true
        } else if (!compatible) {
            // Constaté sur un vrai CV3 : sans « Compatible » en premier, le tableau de bord n'écoute plus après le 1er message.
            compatible = true
            journal("« Compatible » n'était pas encore parti : on l'envoie d'abord.")
            l.send(
                Protocol.buildCommand(Protocol.CMD_IS_VERSION_MATCHED, Protocol.ATTR_WRITE, byteArrayOf(1)),
                Protocol.SESSION_CONTROL, "Dire « compatible »", SystemClock.elapsedRealtime(),
            )
            tx++
        }
        l.send(Protocol.buildCommand(id, attr, data), Protocol.SESSION_CONTROL, tag, SystemClock.elapsedRealtime())
        tx++
        majCompteurs()
        cockpit.pulse(false)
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
        val data = Protocol.mobileStatus(GregorianCalendar(), 0, 0, 0xFF, batterie(), 0)
        envoyer("Envoyer l'heure", Protocol.CMD_MOBILE_STATUS, Protocol.ATTR_WRITE, data)
    }

    private fun notificationTest() {
        val data = Protocol.appNotification("fr.kymco.test", "Essai", "Bonjour, ceci est un essai de Kymco CV3")
        envoyer("Notification test", Protocol.CMD_APP_NOTIFICATION, Protocol.ATTR_WRITE, data)
    }

    private fun direCompatible() {
        envoyer("Dire « compatible »", Protocol.CMD_IS_VERSION_MATCHED, Protocol.ATTR_WRITE, byteArrayOf(1))
    }

    /** Même ordre que l'appli d'origine au démarrage : « compatible », infos, heure. */
    private fun demarrageComplet() {
        if (!compatible) direCompatible()
        lireInfos()
        envoyerHeure()
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
