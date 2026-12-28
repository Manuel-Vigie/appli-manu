package fr.manu.filmleger

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import fr.manu.filmleger.logique.Textes
import fr.manu.filmleger.moteur.Compresseur
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Compresse même écran éteint ou appli fermée, avec une notification d'avancement. */
class CompressionService : Service() {
    private val portee = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tache: Job? = null
    private var veille: PowerManager.WakeLock? = null
    private var dernierPourcent = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ANNULER) {
            val enCours = tache
            if (enCours == null) stopSelf() else enCours.cancel()
            return START_NOT_STICKY
        }
        val demande = Travail.demande
        val titre = demande?.let { Textes.titre(it.choisi.film.nom) } ?: "Film"
        creerCanaux()
        ServiceCompat.startForeground(
            this, NOTIF_AVANCEMENT, avancement(titre, 0, null),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        if (demande == null || tache?.isActive == true) {
            if (demande == null) arreter()
            return START_NOT_STICKY
        }
        veille = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FilmLeger:compression")
            .apply { acquire(24 * 3600_000L) }
        val debut = System.currentTimeMillis()
        Travail.etat.value = Etat.EnCours(titre, 0f, null, debut)
        tache = portee.launch {
            val final = try {
                val r = Compresseur(applicationContext).executer(demande) { fraction, etape ->
                    Travail.etat.value = Etat.EnCours(titre, fraction, etape, debut)
                    val pourcent = (fraction * 100).toInt()
                    if (pourcent != dernierPourcent) {
                        dernierPourcent = pourcent
                        notifier(NOTIF_AVANCEMENT, avancement(titre, pourcent, etape))
                    }
                }
                Etat.Fini(titre, r)
            } catch (_: CancellationException) {
                Etat.Repos
            } catch (e: Throwable) {
                android.util.Log.e("FilmLeger", "Échec", e)
                Etat.Echec(Compresseur.expliquer(e), Compresseur.detail(e))
            }
            Travail.etat.value = final
            arreter()
            when (final) {
                is Etat.Fini -> notifier(NOTIF_FIN, fin("Film prêt à envoyer", titre))
                is Etat.Echec -> notifier(NOTIF_FIN, fin("La compression a échoué", final.message))
                else -> Unit
            }
        }
        return START_NOT_STICKY
    }

    private fun arreter() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        veille?.takeIf { it.isHeld }?.release()
        veille = null
        stopSelf()
    }

    override fun onDestroy() {
        portee.cancel()
        veille?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private fun creerCanaux() {
        val gestion = getSystemService(NotificationManager::class.java)
        gestion.createNotificationChannel(NotificationChannel(CANAL_AVANCEMENT, "Compression en cours", NotificationManager.IMPORTANCE_LOW))
        gestion.createNotificationChannel(NotificationChannel(CANAL_FIN, "Film prêt", NotificationManager.IMPORTANCE_DEFAULT))
        gestion.cancel(NOTIF_FIN)
    }

    private fun ouvrir(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun avancement(titre: String, pourcent: Int, etape: String?): Notification =
        NotificationCompat.Builder(this, CANAL_AVANCEMENT)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(titre)
            .setContentText(listOfNotNull("$pourcent %", etape).joinToString(" · "))
            .setProgress(100, pourcent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(ouvrir())
            .addAction(
                0, "Arrêter",
                PendingIntent.getService(
                    this, 1, Intent(this, CompressionService::class.java).setAction(ANNULER),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    private fun fin(titre: String, texte: String): Notification =
        NotificationCompat.Builder(this, CANAL_FIN)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(titre)
            .setContentText(texte)
            .setContentIntent(ouvrir())
            .setAutoCancel(true)
            .build()

    private fun notifier(id: Int, notification: Notification) {
        // Sans l'autorisation de notifier, Android ignore l'appel ; la compression continue.
        getSystemService(NotificationManager::class.java).notify(id, notification)
    }

    companion object {
        const val ANNULER = "fr.manu.filmleger.ANNULER"
        private const val CANAL_AVANCEMENT = "avancement"
        private const val CANAL_FIN = "fin"
        private const val NOTIF_AVANCEMENT = 1
        private const val NOTIF_FIN = 2
    }
}
