package fr.kymco

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.ContactsContract
import android.telephony.TelephonyManager

/**
 * Garde la liaison avec le tableau de bord en vie quand l'appli n'est plus à l'écran (petite notification « Liaison active »),
 * et suit les appels du téléphone pour les montrer sur le tableau de bord.
 * Il s'arrête tout seul quand la liaison se ferme.
 */
class LiaisonService : Service() {
    companion object {
        const val ACTION_STOP = "fr.kymco.ARRETER_LIAISON"
        private const val CANAL = "liaison"
        private const val NOTIF_ID = 4201
        private const val DELAI_NUMERO_MS = 1500L

        /** Au plus 4 h d'affilée : filet de sécurité si la liaison se coince. */
        private const val VERROU_MAX_MS = 4L * 60L * 60L * 1000L
    }

    private val ui = Handler(Looper.getMainLooper())
    private val suivi = SuiviAppels()
    private var verrou: PowerManager.WakeLock? = null
    private var recepteurPose = false

    private val numeroManquant = Runnable {
        val a = suivi.numeroManquant()
        if (a != null) envoyerAction(a)
    }

    private val recepteurAppels = object : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(c: Context, i: Intent) {
            if (i.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
            if (!Reglages.appels(c)) return
            val e = when (i.getStringExtra(TelephonyManager.EXTRA_STATE)) {
                TelephonyManager.EXTRA_STATE_RINGING -> SuiviAppels.Etat.SONNE
                TelephonyManager.EXTRA_STATE_OFFHOOK -> SuiviAppels.Etat.DECROCHE
                TelephonyManager.EXTRA_STATE_IDLE -> SuiviAppels.Etat.LIBRE
                else -> return
            }
            val numero = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
            val actions = suivi.etat(e, numero)
            if (e == SuiviAppels.Etat.SONNE && numero.isNullOrBlank()) {
                // Le numéro arrive parfois dans un deuxième message ; sinon on annonce quand même.
                ui.removeCallbacks(numeroManquant)
                ui.postDelayed(numeroManquant, DELAI_NUMERO_MS)
            }
            if (e != SuiviAppels.Etat.SONNE) ui.removeCallbacks(numeroManquant)
            for (a in actions) envoyerAction(a)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Liaison.init(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent != null && intent.action == ACTION_STOP) {
            Liaison.deconnecter()
            stopSelf()
            return START_NOT_STICKY
        }
        demarrer()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ui.removeCallbacks(numeroManquant)
        if (recepteurPose) {
            try {
                unregisterReceiver(recepteurAppels)
            } catch (e: IllegalArgumentException) {
                // déjà retiré
            }
            recepteurPose = false
        }
        try {
            verrou?.let { if (it.isHeld) it.release() }
        } catch (e: RuntimeException) {
            // déjà relâché
        }
        verrou = null
        super.onDestroy()
    }

    @SuppressLint("WakelockTimeout")
    private fun demarrer() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL, "Liaison avec le tableau de bord", NotificationManager.IMPORTANCE_LOW))
        val n = notification()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                // Avec le type « location », la météo peut demander votre position même écran éteint (si la position est autorisée).
                // Si Android refuse cette combinaison, on garde le type d'avant : la liaison, elle, ne doit pas en souffrir.
                val seul = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                val avecPosition = seul or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                if (ParkingStore.aPermissionPosition(this)) {
                    try {
                        startForeground(NOTIF_ID, n, avecPosition)
                    } catch (e: Exception) {
                        startForeground(NOTIF_ID, n, seul)
                    }
                } else {
                    startForeground(NOTIF_ID, n, seul)
                }
            } else {
                startForeground(NOTIF_ID, n)
            }
        } catch (e: Exception) {
            Liaison.journal("Le service de liaison n'a pas pu démarrer : " + e.javaClass.simpleName + " " + e.message)
            stopSelf()
            return
        }
        if (verrou == null) {
            // Garde le processeur éveillé écran éteint, pour que le message de garde-liaison parte à l'heure.
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val v = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fr.kymco:liaison")
            v.setReferenceCounted(false)
            v.acquire(VERROU_MAX_MS)
            verrou = v
        }
        if (!recepteurPose) {
            val filtre = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(recepteurAppels, filtre, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(recepteurAppels, filtre)
            }
            recepteurPose = true
        }
    }

    private fun notification(): Notification {
        val drapeaux = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val ouvrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), drapeaux)
        val stop = PendingIntent.getService(this, 1, Intent(this, LiaisonService::class.java).setAction(ACTION_STOP), drapeaux)
        return Notification.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Kymco CV3")
            .setContentText("Liaison avec le tableau de bord active")
            .setOngoing(true)
            .setContentIntent(ouvrir)
            .addAction(0, "Déconnecter", stop)
            .build()
    }

    private fun envoyerAction(a: SuiviAppels.Action) {
        val appelant = if (a.statut == Protocol.APPEL_FIN_SONNERIE) "" else Messages.appelant(nomContact(a.numero), a.numero)
        Liaison.envoyerEtatAppel(a.statut, appelant)
    }

    /** Nom du contact pour ce numéro, si l'autorisation « Contacts » est donnée. */
    private fun nomContact(numero: String?): String? {
        if (numero.isNullOrBlank()) return null
        if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null
        return try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(numero))
            contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Exception) {
            null
        }
    }
}
