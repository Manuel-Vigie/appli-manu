package fr.kymco

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ce que le service d'enregistrement partage avec l'écran des trajets (même processus). */
object TrajetEtat {
    private val verrou = Any()
    private val points = ArrayList<Point>()

    @Volatile var actif = false
    @Volatile var debutMs = 0L
    @Volatile var distanceM = 0.0
    @Volatile var vitesseMs = 0f
    @Volatile var vitesseMaxMs = 0f
    @Volatile var dernierFixMs = 0L
    @Volatile var nombre = 0
    @Volatile var erreur: String? = null

    fun demarrer(debut: Long) {
        synchronized(verrou) { points.clear() }
        debutMs = debut
        distanceM = 0.0
        vitesseMs = 0f
        vitesseMaxMs = 0f
        dernierFixMs = 0L
        nombre = 0
        erreur = null
        actif = true
    }

    fun ajouter(p: Point, pas: Double) {
        synchronized(verrou) {
            points.add(p)
            if (points.size > 4000) {
                // on garde un point sur deux pour l'aperçu ; le fichier, lui, a tous les points
                var i = points.size - 2
                while (i >= 1) {
                    points.removeAt(i)
                    i -= 2
                }
            }
        }
        nombre += 1
        distanceM += pas
        dernierFixMs = System.currentTimeMillis()
        val v = if (p.vitesse >= 0f) p.vitesse else 0f
        vitesseMs = v
        if (v < 90f && v > vitesseMaxMs) vitesseMaxMs = v
    }

    fun copie(): List<Point> = synchronized(verrou) { ArrayList(points) }

    fun arreter() {
        actif = false
    }
}

/**
 * Enregistre un trajet avec le GPS du téléphone, même écran éteint (service au premier plan, avec sa notification).
 * Un point par seconde environ, écrit tout de suite dans un fichier : rien n'est perdu si le téléphone redémarre.
 */
class TrajetService : Service() {

    companion object {
        const val ACTION_STOP = "fr.kymco.cv3.ARRETER_TRAJET"
        private const val CANAL = "trajet"
        private const val NOTIF_ID = 42
    }

    private var lm: LocationManager? = null
    private var ecrivain: BufferedWriter? = null
    private var fichier: File? = null
    private var derniere: Point? = null
    private var reveil: PowerManager.WakeLock? = null
    private var derniereNotif = 0L

    private val ecouteur = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            recevoir(loc)
        }

        @Deprecated("Ancienne méthode, gardée pour les vieux Android")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
        }

        override fun onProviderEnabled(provider: String) {
            TrajetEtat.erreur = null
        }

        override fun onProviderDisabled(provider: String) {
            TrajetEtat.erreur = "GPS éteint : activez la localisation du téléphone."
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent != null && intent.action == ACTION_STOP) {
            arreter()
        } else if (!TrajetEtat.actif) {
            demarrer()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        arreter()
        super.onDestroy()
    }

    private fun creerCanal() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL, "Trajet GPS", NotificationManager.IMPORTANCE_LOW))
    }

    private fun notification(texte: String): Notification {
        val drapeaux = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val ouvrir = PendingIntent.getActivity(this, 0, Intent(this, TrajetsActivity::class.java), drapeaux)
        val stop = PendingIntent.getService(this, 1, Intent(this, TrajetService::class.java).setAction(ACTION_STOP), drapeaux)
        return Notification.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Trajet en cours")
            .setContentText(texte)
            .setOngoing(true)
            .setContentIntent(ouvrir)
            .addAction(0, "Arrêter", stop)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun demarrer() {
        creerCanal()
        val n = notification("En attente du GPS…")
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIF_ID, n)
        }
        TrajetEtat.demarrer(System.currentTimeMillis())
        if (!ParkingStore.aPermissionPrecise(this)) {
            TrajetEtat.erreur = "Autorisation de position précise refusée."
            arreter()
            return
        }
        try {
            val dossier = File(filesDir, "trajets")
            dossier.mkdirs()
            val f = File(dossier, SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date()) + ".csv")
            fichier = f
            ecrivain = BufferedWriter(OutputStreamWriter(FileOutputStream(f), Charsets.UTF_8))
        } catch (e: IOException) {
            TrajetEtat.erreur = "Impossible de créer le fichier du trajet."
            arreter()
            return
        }
        val pm = getSystemService(PowerManager::class.java)
        reveil = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kymco:trajet")
        reveil?.acquire(12L * 3600L * 1000L)

        val gestionnaire = getSystemService(LocationManager::class.java)
        lm = gestionnaire
        if (!gestionnaire.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            TrajetEtat.erreur = "GPS éteint : activez la localisation du téléphone."
        }
        try {
            gestionnaire.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, ecouteur, Looper.getMainLooper())
        } catch (e: SecurityException) {
            TrajetEtat.erreur = "Autorisation de position refusée."
            arreter()
        }
    }

    private fun recevoir(loc: Location) {
        if (!TrajetEtat.actif) return
        if (!loc.hasAccuracy() || loc.accuracy > 40f) return
        val t = if (loc.time > 0) loc.time else System.currentTimeMillis()
        val p = Point(
            t, loc.latitude, loc.longitude,
            if (loc.hasAltitude()) loc.altitude else 0.0,
            if (loc.hasSpeed()) loc.speed else -1f,
            loc.accuracy,
        )
        val prev = derniere
        var pas = 0.0
        if (prev != null) {
            if (p.t <= prev.t) return
            pas = Trajet.distance(prev.lat, prev.lon, p.lat, p.lon)
            // à l'arrêt, le GPS « bouge » de quelques mètres : on n'enregistre pas ce bruit
            if (pas < 3.0 && p.vitesse < 1f) return
        }
        derniere = p
        try {
            ecrivain?.write(Trajet.ligne(p))
            ecrivain?.write("\n")
            ecrivain?.flush()
        } catch (e: IOException) {
            TrajetEtat.erreur = "Écriture du trajet impossible."
        }
        TrajetEtat.ajouter(p, pas)
        TrajetEtat.erreur = null

        val now = System.currentTimeMillis()
        if (now - derniereNotif > 5000) {
            derniereNotif = now
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIF_ID, notification(Fmt.distance(TrajetEtat.distanceM) + " · " + Fmt.duree(now - TrajetEtat.debutMs)))
        }
    }

    private fun arreter() {
        val etaitActif = TrajetEtat.actif
        try {
            lm?.removeUpdates(ecouteur)
        } catch (e: Exception) {
            // rien à retirer
        }
        lm = null
        try {
            ecrivain?.close()
        } catch (e: IOException) {
            // déjà fermé
        }
        ecrivain = null
        val r = reveil
        if (r != null && r.isHeld) r.release()
        reveil = null

        val f = fichier
        val fin = derniere
        if (etaitActif && f != null) {
            if (TrajetEtat.nombre < 2) {
                f.delete()
            } else if (fin != null) {
                ParkingStore.ecrire(this, Garage(fin.lat, fin.lon, fin.t, fin.prec, "Fin du trajet"))
            }
        }
        fichier = null
        derniere = null
        TrajetEtat.arreter()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
}
