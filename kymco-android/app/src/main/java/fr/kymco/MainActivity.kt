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
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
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

    private val logBuf = StringBuilder()
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private lateinit var spinner: Spinner
    private lateinit var statusView: TextView
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView

    private var devices: List<BluetoothDevice> = emptyList()

    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var link: SequenceLink? = null
    @Volatile private var busy = false

    private val refresher = Runnable {
        logView.text = synchronized(logBuf) { logBuf.toString() }
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private val ticker = object : Runnable {
        override fun run() {
            link?.tick(SystemClock.elapsedRealtime())
            ui.postDelayed(this, 500)
        }
    }

    // ------------------------------------------------------------------------------ Écran

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(10), dp(8), dp(10), dp(8))

        val title = TextView(this)
        title.text = "Kymco CV3 – outil d'essai"
        title.textSize = 18f
        title.setTypeface(null, Typeface.BOLD)
        root.addView(title)

        val note = TextView(this)
        note.text = "N'envoie que : lecture des infos, heure, notification de test. Rien qui change les réglages du scooter."
        note.textSize = 12f
        root.addView(note)

        statusView = TextView(this)
        statusView.text = "Non connecté"
        statusView.textSize = 15f
        statusView.setPadding(0, dp(6), 0, dp(2))
        root.addView(statusView)

        spinner = Spinner(this)
        root.addView(spinner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.addView(ligne(
            bouton("Actualiser la liste") { chargerAppareils() },
            bouton("Se connecter") { connecter() },
        ))
        root.addView(ligne(
            bouton("Déconnecter") { deconnecter() },
            bouton("Lire les infos") { lireInfos() },
        ))
        root.addView(ligne(
            bouton("Envoyer l'heure") { envoyerHeure() },
            bouton("Notification test") { notificationTest() },
        ))
        root.addView(ligne(
            bouton("Démarrage complet") { demarrageComplet() },
            bouton("Dire « compatible »") { direCompatible() },
        ))
        root.addView(ligne(
            bouton("Copier le journal") { copierJournal() },
            bouton("Partager le journal") { partagerJournal() },
        ))

        logView = TextView(this)
        logView.typeface = Typeface.MONOSPACE
        logView.textSize = 11f
        logView.setTextIsSelectable(true)
        logScroll = ScrollView(this)
        logScroll.addView(logView)
        root.addView(logScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)

        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) {
            "?"
        }
        journal("Kymco CV3 " + version + " – Android " + Build.VERSION.RELEASE + " – " + Build.MODEL)
        chargerAppareils()
        ui.postDelayed(ticker, 500)
    }

    override fun onDestroy() {
        ui.removeCallbacks(ticker)
        ui.removeCallbacks(refresher)
        deconnecter()
        writer.shutdownNow()
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun bouton(texte: String, action: () -> Unit): Button {
        val b = Button(this)
        b.text = texte
        b.isAllCaps = false
        b.textSize = 13f
        b.setOnClickListener { action() }
        return b
    }

    private fun ligne(vararg boutons: Button): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for (b in boutons) {
            row.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        return row
    }

    private fun setStatus(t: String) {
        ui.post { statusView.text = t }
    }

    // ------------------------------------------------------------------------------ Journal

    private fun journal(msg: String) {
        synchronized(logBuf) {
            logBuf.append(timeFmt.format(Date())).append("  ").append(msg).append('\n')
            if (logBuf.length > 120_000) logBuf.delete(0, logBuf.length - 90_000)
        }
        ui.removeCallbacks(refresher)
        ui.postDelayed(refresher, 100)
    }

    private fun texteJournal(): String = synchronized(logBuf) {
        val s = logBuf.toString()
        if (s.length > 60_000) s.substring(s.length - 60_000) else s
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
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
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
        setStatus("Connexion…")
        Thread { lancerConnexion(dev) }.start()
    }

    @SuppressLint("MissingPermission")
    private fun lancerConnexion(dev: BluetoothDevice) {
        var s: BluetoothSocket? = null
        try {
            journal("Connexion à « " + dev.name + " »… (jusqu'à 15 secondes)")
            val sock = dev.createRfcommSocketToServiceRecord(spp)
            s = sock
            socket = sock
            sock.connect()

            val out = sock.outputStream
            val commandes = Protocol.CommandStream()
            val l = SequenceLink(
                write = { bytes ->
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
                },
                onPayload = { charge ->
                    for (c in commandes.feed(charge)) {
                        journal("← " + c.toString())
                    }
                },
                log = { msg -> journal(msg) },
            )
            link = l
            setStatus("Connecté")
            journal("Connecté. Touchez « Démarrage complet » ou un bouton d'essai.")

            val input = sock.inputStream
            val buf = ByteArray(4096)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                l.feed(buf.copyOf(n), SystemClock.elapsedRealtime())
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
            socket = null
            link = null
            busy = false
            setStatus("Non connecté")
        }
    }

    private fun deconnecter() {
        val s = socket
        if (s != null) {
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
        l.send(Protocol.buildCommand(id, attr, data), Protocol.SESSION_CONTROL, tag, SystemClock.elapsedRealtime())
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
        direCompatible()
        lireInfos()
        envoyerHeure()
    }
}
