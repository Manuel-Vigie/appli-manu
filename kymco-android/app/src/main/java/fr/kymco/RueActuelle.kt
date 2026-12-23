package fr.kymco

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import java.util.Locale

/**
 * V46 : pendant le guidage, le nom de la rue où l'on roule (bas de l'écran 1 du scooter, comme l'appli d'origine) et
 * le mode nuit. Google Maps ne donne pas la rue actuelle : on la demande au service d'adresses du téléphone (Geocoder)
 * à partir de sa dernière position, que Google Maps tient à jour pendant une navigation. Rien n'est écrit au journal
 * (les noms de rues restent privés) ; rien n'est demandé plus d'une fois toutes les 8 secondes.
 */
object RueActuelle {
    /** Le dernier nom trouvé (null : pas encore, ou pas de rue à cet endroit). */
    @Volatile var nom: String? = null
        private set

    @Volatile private var enCours = false
    @Volatile private var derniereDemande = 0L
    @Volatile private var dernierLieu: Location? = null

    private const val INTERVALLE_MS = 8_000L
    private const val AGE_MAX_MS = 60_000L
    private const val DEPLACEMENT_MIN_M = 25f

    /** Oublie la rue (nouvelle navigation). */
    fun oublier() {
        nom = null
        dernierLieu = null
        derniereDemande = 0L
    }

    /** La dernière position du téléphone de moins d'une minute, ou null (pas d'autorisation, pas de position). */
    @SuppressLint("MissingPermission")
    fun position(ctx: Context): Location? = try {
        val lm = ctx.getSystemService(LocationManager::class.java)
        val maintenant = SystemClock.elapsedRealtimeNanos()
        // « fused » n'existe qu'à partir d'Android 12 : ailleurs l'appel échoue et la ligne est ignorée.
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, "fused")
            .mapNotNull { p ->
                try {
                    lm?.getLastKnownLocation(p)
                } catch (e: Exception) {
                    null
                }
            }
            .filter { (maintenant - it.elapsedRealtimeNanos) / 1_000_000L <= AGE_MAX_MS }
            .maxByOrNull { it.elapsedRealtimeNanos }
    } catch (e: Exception) {
        null
    }

    /** Vrai si le soleil est couché là où est le téléphone ; faux si on ne sait pas (le scooter reste en mode jour). */
    fun nuit(ctx: Context): Boolean {
        val p = position(ctx) ?: dernierLieu ?: return false
        return Guidage.nuit(p.latitude, p.longitude, System.currentTimeMillis())
    }

    /** Demande en arrière-plan le nom de la rue si on a bougé ; le résultat arrive plus tard dans [nom]. */
    fun actualiser(ctx: Context) {
        if (enCours) return
        val maintenant = SystemClock.elapsedRealtime()
        if (maintenant - derniereDemande < INTERVALLE_MS) return
        val p = position(ctx) ?: return
        val avant = dernierLieu
        if (avant != null && nom != null && p.distanceTo(avant) < DEPLACEMENT_MIN_M) return
        if (!Geocoder.isPresent()) return
        enCours = true
        derniereDemande = maintenant
        val appli = ctx.applicationContext
        Thread {
            try {
                @Suppress("DEPRECATION")
                val adresse = Geocoder(appli, Locale.FRANCE).getFromLocation(p.latitude, p.longitude, 1)?.firstOrNull()
                val rue = adresse?.thoroughfare?.trim()
                nom = if (rue.isNullOrEmpty()) null else rue
                dernierLieu = p
            } catch (t: Throwable) {
                // pas de réseau ou service absent : on garde l'ancien nom, nouvel essai dans 8 s
            } finally {
                enCours = false
            }
        }.start()
    }
}
