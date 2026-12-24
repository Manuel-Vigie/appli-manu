package fr.kymco

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock

/**
 * La veille : un petit service au premier plan (notification discrète) qui reste en route en permanence et connecte
 * l'appli au scooter dès qu'il est allumé, sans rien toucher. Il ne fait que lancer `Liaison.connecter` : tout le reste
 * (garde-liaison, météo, alertes…) est fait comme avant. Il se coupe avec l'interrupteur « Connexion automatique ».
 */
class VeilleService : Service() {
    companion object {
        const val ACTION_ARRETER = "fr.kymco.ARRETER_VEILLE"
        private const val CANAL = "veille"
        private const val NOTIF_ID = 4203

        fun adresseScooter(ctx: Context): String? =
            ctx.getSharedPreferences("kymco", Context.MODE_PRIVATE).getString("appareil", null)

        private fun aPermissionBluetooth(ctx: Context): Boolean =
            Build.VERSION.SDK_INT < 31 || ctx.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        /** Vrai si la veille a de quoi travailler : interrupteur allumé, scooter déjà choisi, autorisation Bluetooth donnée. */
        fun possible(ctx: Context): Boolean =
            Reglages.connexionAuto(ctx) && adresseScooter(ctx) != null && aPermissionBluetooth(ctx)

        /** Lance la veille si elle est voulue. Renvoie faux si Android a refusé (appli en arrière-plan sans dérogation). */
        fun demarrerSiVoulu(ctx: Context): Boolean {
            if (!possible(ctx)) return false
            return try {
                ctx.startForegroundService(Intent(ctx, VeilleService::class.java))
                true
            } catch (e: Exception) {
                Liaison.init(ctx)
                Liaison.journal("Veille : Android a refusé de la démarrer (" + e.javaClass.simpleName + "). Ouvrez l'appli une fois pour la relancer.")
                false
            }
        }

        fun arreter(ctx: Context) {
            try {
                ctx.stopService(Intent(ctx, VeilleService::class.java))
            } catch (e: Exception) {
                // rien à arrêter
            }
        }

        @Volatile private var actif: VeilleService? = null

        /**
         * V51 : une navigation Google Maps commence alors que le scooter n'est pas connecté : on le cherche tout de suite,
         * puis toutes les 15 s, pour que sa page GPS s'allume dès le contact.
         */
        fun accelerer() {
            val s = actif ?: return
            s.ui.post { s.relancer(1000L) }
        }

        /** Adresse de l'appareil annoncé par un message Bluetooth du système. */
        @Suppress("DEPRECATION")
        fun adresseDe(i: Intent): String? {
            val d: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) {
                i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
            }
            return d?.address
        }
    }

    private val ui = Handler(Looper.getMainLooper())
    private var debutRecherche = 0L
    private var essais = 0
    private var recepteurPose = false
    private var texteAffiche = ""
    private var navigationSignalee = false

    private val boucle = Runnable { cycle() }

    private val recepteur = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                // Le tableau de bord vient de se lier au téléphone : on essaie tout de suite.
                BluetoothDevice.ACTION_ACL_CONNECTED -> if (adresseDe(i) == adresseScooter(c)) relancer()
                // Bluetooth rallumé sur le téléphone.
                BluetoothAdapter.ACTION_STATE_CHANGED ->
                    if (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON) relancer(3000L)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        actif = this
        Liaison.init(applicationContext)
        NotifService.rebrancher(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent != null && intent.action == ACTION_ARRETER) {
            Reglages.regler(this, "connexion_auto", false)
            Liaison.journal("Veille arrêtée (interrupteur « Connexion automatique » éteint).")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!demarrerPremierPlan()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!recepteurPose) {
            val filtre = IntentFilter()
            filtre.addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            filtre.addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(recepteur, filtre, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(recepteur, filtre)
            }
            recepteurPose = true
            Liaison.journal("Veille démarrée : l'appli guette le scooter.")
        }
        // Chaque ouverture de l'appli (ou démarrage du service) relance aussitôt la recherche.
        debutRecherche = 0L
        relancer()
        return START_STICKY
    }

    override fun onDestroy() {
        if (actif === this) actif = null
        ui.removeCallbacks(boucle)
        if (recepteurPose) {
            try {
                unregisterReceiver(recepteur)
            } catch (e: IllegalArgumentException) {
                // déjà retiré
            }
            recepteurPose = false
        }
        super.onDestroy()
    }

    private fun relancer(delaiMs: Long = 0L) {
        ui.removeCallbacks(boucle)
        ui.postDelayed(boucle, delaiMs)
    }

    private fun demarrerPremierPlan(): Boolean {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL, "Veille du scooter", NotificationManager.IMPORTANCE_MIN))
        val n = notification("Je guette le scooter : connexion automatique.")
        texteAffiche = "guette"
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } else {
                startForeground(NOTIF_ID, n)
            }
            true
        } catch (e: Exception) {
            Liaison.journal("La veille n'a pas pu démarrer : " + e.javaClass.simpleName + " " + e.message)
            false
        }
    }

    private fun notification(texte: String): Notification {
        val drapeaux = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val ouvrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), drapeaux)
        val arret = PendingIntent.getService(this, 2, Intent(this, VeilleService::class.java).setAction(ACTION_ARRETER), drapeaux)
        return Notification.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Kymco CV3")
            .setContentText(texte)
            .setContentIntent(ouvrir)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(0, "Arrêter la veille", arret)
            .build()
    }

    private fun afficher(cle: String, texte: String) {
        if (cle == texteAffiche) return
        texteAffiche = cle
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(texte))
        } catch (e: Exception) {
            // la notification n'est qu'un témoin
        }
    }

    @SuppressLint("MissingPermission")
    private fun scooter(): BluetoothDevice? {
        val adresse = adresseScooter(this) ?: return null
        if (!aPermissionBluetooth(this)) return null
        return try {
            val adaptateur = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
            if (adaptateur == null || !adaptateur.isEnabled) null else adaptateur.bondedDevices.firstOrNull { it.address == adresse }
        } catch (e: SecurityException) {
            null
        }
    }

    /** Un tour de veille : si la liaison est déjà là on ne fait rien, sinon un essai discret, puis on se reprogramme. */
    private fun cycle() {
        if (!Reglages.connexionAuto(this)) {
            stopSelf()
            return
        }
        val maintenant = SystemClock.elapsedRealtime()
        if (Liaison.enCours()) {
            if (Liaison.connecte()) {
                debutRecherche = 0L
                essais = 0
                afficher("liee", "Scooter connecté.")
            }
            ui.postDelayed(boucle, PlanVeille.DELAI_LIAISON_MS)
            return
        }
        val pause = PlanVeille.pauseRestante(maintenant, Liaison.derniereDeconnexionVoulue)
        if (pause > 0) {
            afficher("pause", "En pause : vous avez coupé la liaison.")
            ui.postDelayed(boucle, minOf(pause, PlanVeille.DELAI_CONDITIONS_MS))
            return
        }
        val appareil = scooter()
        if (appareil == null) {
            afficher("conditions", "Bluetooth éteint ou scooter non associé.")
            ui.postDelayed(boucle, PlanVeille.DELAI_CONDITIONS_MS)
            return
        }
        afficher("guette", "Je guette le scooter : connexion automatique.")
        if (debutRecherche == 0L) debutRecherche = maintenant
        essais += 1
        if (essais == 1) {
            Liaison.journal("Veille : je cherche le scooter…")
        } else if (essais % 20 == 0) {
            Liaison.journal("Veille : le scooter n'est pas là (" + essais + " essais).")
        }
        val navigation = GuidageScooter.enCours
        if (navigation && !navigationSignalee) {
            Liaison.journal("Veille : navigation Google Maps en cours, je cherche le scooter toutes les 15 s.")
        }
        navigationSignalee = navigation
        Liaison.connecter(appareil, true)
        ui.postDelayed(boucle, PlanVeille.delaiApresEssai(maintenant - debutRecherche, navigation))
    }
}
