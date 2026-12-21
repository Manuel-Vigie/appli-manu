package fr.kymco

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.SystemClock
import java.util.GregorianCalendar
import kotlin.math.roundToInt

/**
 * Message « état du téléphone » (MOBILE_STATUS, 0x02) : l'heure, puis GPS, Internet, précision GPS, batterie, cartes.
 *
 * Jusqu'à la V35, l'appli envoyait GPS « pas d'autorisation » (0), Internet 0, précision inconnue (0xFF) et cartes
 * « indisponibles » (0). L'appli d'origine envoie l'état réel : GPS et Internet 2 (« autorisation complète »), la
 * précision du GPS en mètres (`TrackingService.onAccuracyChanged` ; 10 en mode démonstration), cartes 1 (« disponibles »).
 * Piste du 21/12/2026 : sans ça, la page navigation du scooter montre une cible qui clignote (recherche du GPS ?).
 */
object EtatTelephone {
    const val GPS_AUCUNE = 0
    const val GPS_LIMITEE = 1
    const val GPS_COMPLETE = 2
    const val CARTES_DISPONIBLES = 1
    const val INCONNU = 0xFF

    /** Précision donnée par l'appli d'origine en démonstration (mètres). */
    const val PRECISION_DEMO = 10

    /** Une position plus vieille que ça ne dit plus rien de la précision actuelle. */
    private const val AGE_MAX_MS = 2 * 60_000L

    /** Précision en mètres, ramenée entre 1 et 254 (255 = inconnu). Pur : testé. */
    fun precisionOctet(metres: Float?): Int {
        if (metres == null || metres.isNaN() || metres < 0f) return INCONNU
        return metres.roundToInt().coerceIn(1, 254)
    }

    private fun autorisationGps(ctx: Context): Int = when {
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED -> GPS_COMPLETE
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED -> GPS_LIMITEE
        else -> GPS_AUCUNE
    }

    private fun internet(ctx: Context): Int = try {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        if (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) GPS_COMPLETE else GPS_AUCUNE
    } catch (e: Exception) {
        GPS_AUCUNE
    }

    /** Charge de la batterie du téléphone en %, ou 0xFF si inconnue. */
    fun batterie(ctx: Context): Int = try {
        val v = ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (v in 0..100) v else INCONNU
    } catch (e: Exception) {
        INCONNU
    }

    /** Précision de la dernière position récente du téléphone (GPS, sinon réseau), en mètres, ou null. */
    @SuppressLint("MissingPermission")
    fun precisionRecente(ctx: Context): Float? {
        if (autorisationGps(ctx) == GPS_AUCUNE) return null
        return try {
            val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
            val maintenant = SystemClock.elapsedRealtimeNanos()
            // « fused » n'existe qu'à partir d'Android 12 : ailleurs l'appel échoue et la ligne est ignorée.
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, "fused")
                .mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (e: Exception) { null } }
                .filter { it.hasAccuracy() && (maintenant - it.elapsedRealtimeNanos) / 1_000_000L <= AGE_MAX_MS }
                .minOfOrNull { it.accuracy }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Les données du message, avec l'heure du moment. `precisionM` : précision à annoncer ; null = celle de la dernière
     * position récente du téléphone (inconnue s'il n'y en a pas).
     */
    fun donnees(ctx: Context, precisionM: Float? = null): ByteArray {
        val precision = precisionOctet(precisionM ?: precisionRecente(ctx))
        return Protocol.mobileStatus(
            GregorianCalendar(), autorisationGps(ctx), internet(ctx), precision, batterie(ctx), CARTES_DISPONIBLES,
        )
    }

    /** Résumé pour le journal : « GPS 2, Internet 2, précision 10 m, cartes 1 ». */
    fun resume(d: ByteArray): String {
        if (d.size < 5) return "?"
        val n = d.size
        val p = d[n - 3].toInt() and 0xFF
        return "GPS " + (d[n - 5].toInt() and 0xFF) + ", Internet " + (d[n - 4].toInt() and 0xFF) + ", précision " +
            (if (p == INCONNU) "inconnue" else "$p m") + ", batterie " + (d[n - 2].toInt() and 0xFF) + ", cartes " + (d[n - 1].toInt() and 0xFF)
    }
}
