package fr.kymco

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager

/** Où le scooter est garé. */
class Garage(val lat: Double, val lon: Double, val t: Long, val prec: Float, val source: String) {
    fun commeLocation(): Location {
        val l = Location("garage")
        l.latitude = lat
        l.longitude = lon
        return l
    }
}

/** Mémoire de la dernière place de parking (sur le téléphone seulement). */
object ParkingStore {
    private const val PREFS = "kymco"

    fun lire(ctx: Context): Garage? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lat = p.getString("gar_lat", null)?.toDoubleOrNull() ?: return null
        val lon = p.getString("gar_lon", null)?.toDoubleOrNull() ?: return null
        return Garage(lat, lon, p.getLong("gar_t", 0L), p.getFloat("gar_prec", 0f), p.getString("gar_src", "") ?: "")
    }

    fun ecrire(ctx: Context, g: Garage) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("gar_lat", g.lat.toString())
            .putString("gar_lon", g.lon.toString())
            .putLong("gar_t", g.t)
            .putFloat("gar_prec", g.prec)
            .putString("gar_src", g.source)
            .apply()
    }

    fun effacer(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("gar_lat").remove("gar_lon").remove("gar_t").remove("gar_prec").remove("gar_src")
            .apply()
    }

    fun aPermissionPosition(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun aPermissionPrecise(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Meilleure position connue récemment, sans allumer le GPS. */
    @SuppressLint("MissingPermission")
    fun derniereConnue(ctx: Context, ageMaxMs: Long): Location? {
        if (!aPermissionPosition(ctx)) return null
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var meilleure: Location? = null
        for (nom in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
            val l: Location = (try {
                lm.getLastKnownLocation(nom)
            } catch (e: Exception) {
                null
            }) ?: continue
            if (System.currentTimeMillis() - l.time > ageMaxMs) continue
            val m = meilleure
            if (m == null || l.time > m.time) meilleure = l
        }
        return meilleure
    }

    /** Enregistre la position récente comme place de parking ; renvoie false s'il n'y en a pas. */
    fun garerIci(ctx: Context, source: String, ageMaxMs: Long): Boolean {
        val l = derniereConnue(ctx, ageMaxMs) ?: return false
        ecrire(ctx, Garage(l.latitude, l.longitude, System.currentTimeMillis(), if (l.hasAccuracy()) l.accuracy else 0f, source))
        return true
    }
}
