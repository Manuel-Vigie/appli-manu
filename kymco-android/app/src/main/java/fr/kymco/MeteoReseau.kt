package fr.kymco

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Météo gratuite d'Open-Meteo (sans compte ni clé) pour remplacer les serveurs de l'appli d'origine.
 * Ce qui sort du téléphone : la position arrondie (environ 1 km) vers Open-Meteo, et vers un service de noms de lieux
 * si le téléphone n'en trouve pas lui-même. Rien du scooter ni des messages.
 */
object MeteoReseau {
    private const val PREVISION = "https://api.open-meteo.com/v1/forecast"
    private const val AIR = "https://air-quality-api.open-meteo.com/v1/air-quality"
    private const val NOM_LIEU = "https://api.bigdatacloud.net/data/reverse-geocode-client"

    private fun coord(v: Double): String = String.format(Locale.US, "%.2f", v)

    private fun lire(adresse: String): String {
        val u = URL(adresse)
        require(u.protocol == "https") { "https seulement" }
        val cx = u.openConnection() as HttpURLConnection
        try {
            cx.connectTimeout = 15_000
            cx.readTimeout = 20_000
            cx.setRequestProperty("User-Agent", "KymcoCV3-meteo")
            if (cx.responseCode != 200) throw IOException("Service météo : code " + cx.responseCode)
            return cx.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            cx.disconnect()
        }
    }

    /** Valeur entière d'une case du tableau Open-Meteo, ou -1 si le tableau ou la case manque. */
    private fun entier(a: JSONArray?, i: Int): Int =
        if (a == null || i >= a.length() || a.isNull(i)) -1 else a.getDouble(i).roundToInt()

    /** Température et ciel maintenant, puis les 12 prochaines heures (les 3 premières partent au scooter) ; qualité de l'air si disponible. */
    fun chercher(ctx: Context, lat: Double, lon: Double): Meteo.Donnees {
        val position = "?latitude=" + coord(lat) + "&longitude=" + coord(lon)
        val j = JSONObject(
            lire(
                PREVISION + position +
                    "&current=temperature_2m,weather_code,is_day,wind_gusts_10m" +
                    "&hourly=temperature_2m,weather_code,precipitation_probability,wind_gusts_10m,is_day" +
                    "&forecast_days=2&timezone=auto&wind_speed_unit=kmh",
            ),
        )
        val cur = j.getJSONObject("current")
        val maintenant = Meteo.Prevision(
            cur.getDouble("temperature_2m"), Meteo.cielDepuisWmo(cur.getInt("weather_code")),
            cur.optString("time", ""), -1,
            if (cur.isNull("wind_gusts_10m")) -1 else cur.optDouble("wind_gusts_10m", -1.0).roundToInt(),
            cur.optInt("is_day", 1) != 0,
        )
        val h = j.getJSONObject("hourly")
        val temps = h.getJSONArray("time")
        val t = h.getJSONArray("temperature_2m")
        val c = h.getJSONArray("weather_code")
        val pluie = h.optJSONArray("precipitation_probability")
        val rafales = h.optJSONArray("wind_gusts_10m")
        val jour = h.optJSONArray("is_day")
        val heures = ArrayList<Meteo.Horaire>()
        for (i in 0 until temps.length()) {
            if (t.isNull(i) || c.isNull(i)) continue
            heures.add(
                Meteo.Horaire(
                    temps.getString(i), t.getDouble(i), c.getInt(i),
                    entier(pluie, i), entier(rafales, i), entier(jour, i) != 0,
                ),
            )
        }
        val prochaines = Meteo.prochainesHeures(heures, cur.getString("time"), Meteo.HEURES_AFFICHEES)
        return Meteo.Donnees(
            nomDuLieu(ctx, lat, lon), qualiteAir(lat, lon), maintenant,
            prochaines.take(Meteo.PREVISIONS), prochaines,
        )
    }

    /** Catégorie de qualité de l'air (voir Meteo.categorieAir) ; « inconnu » si le service ne répond pas. */
    private fun qualiteAir(lat: Double, lon: Double): Int = try {
        val j = JSONObject(lire(AIR + "?latitude=" + coord(lat) + "&longitude=" + coord(lon) + "&current=us_aqi"))
        val cur = j.getJSONObject("current")
        Meteo.categorieAir(if (cur.isNull("us_aqi")) null else cur.getInt("us_aqi"))
    } catch (e: Exception) {
        Meteo.INCONNU
    }

    /** Nom de la commune : d'abord le téléphone, puis un service en ligne ; vide si rien ne marche. */
    @Suppress("DEPRECATION")
    private fun nomDuLieu(ctx: Context, lat: Double, lon: Double): String {
        try {
            if (Geocoder.isPresent()) {
                val a = Geocoder(ctx, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull()
                val nom = a?.locality ?: a?.subAdminArea
                if (!nom.isNullOrBlank()) return nom
            }
        } catch (e: Exception) {
            // le téléphone ne sait pas : on essaie en ligne
        }
        return try {
            val j = JSONObject(lire(NOM_LIEU + "?latitude=" + coord(lat) + "&longitude=" + coord(lon) + "&localityLanguage=fr"))
            val nom = j.optString("locality").ifBlank { j.optString("city") }
            nom
        } catch (e: Exception) {
            ""
        }
    }
}

/** Trouve la position utile pour la météo, sans allumer le GPS quand ce n'est pas nécessaire. */
object MeteoPosition {
    private const val AGE_MAX_MS = 3L * 60L * 60L * 1000L

    class Point(val lat: Double, val lon: Double)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("kymco", Context.MODE_PRIVATE)

    private fun retenir(ctx: Context, p: Point) {
        prefs(ctx).edit().putString("meteo_lat", p.lat.toString()).putString("meteo_lon", p.lon.toString()).apply()
    }

    /**
     * Position récente du téléphone ; sinon la dernière servie à la météo ; sinon la place où le scooter est garé.
     * (En arrière-plan, Android ne donne pas toujours la position : on garde donc la dernière connue.)
     */
    fun trouver(ctx: Context): Point? {
        val l = ParkingStore.derniereConnue(ctx, AGE_MAX_MS)
        if (l != null) return Point(l.latitude, l.longitude).also { retenir(ctx, it) }
        val lat = prefs(ctx).getString("meteo_lat", null)?.toDoubleOrNull()
        val lon = prefs(ctx).getString("meteo_lon", null)?.toDoubleOrNull()
        if (lat != null && lon != null) return Point(lat, lon)
        val g = ParkingStore.lire(ctx) ?: return null
        return Point(g.lat, g.lon)
    }

    /** Demande une position fraîche au téléphone (écran ouvert seulement) : jusqu'à `delaiMs` d'attente. */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun fraiche(ctx: Context, delaiMs: Long): Point? {
        if (!ParkingStore.aPermissionPosition(ctx)) return null
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val fournisseur = try {
            when {
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                else -> return null
            }
        } catch (e: Exception) {
            return null
        }
        val verrou = CountDownLatch(1)
        var trouve: Location? = null
        val ecoute = object : LocationListener {
            override fun onLocationChanged(l: Location) {
                trouve = l
                verrou.countDown()
            }

            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        try {
            lm.requestSingleUpdate(fournisseur, ecoute, Looper.getMainLooper())
            verrou.await(delaiMs, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            // pas de position : on laisse l'appelant se débrouiller
        } finally {
            try {
                lm.removeUpdates(ecoute)
            } catch (e: Exception) {
                // déjà retiré
            }
        }
        val l = trouve ?: return null
        return Point(l.latitude, l.longitude).also { retenir(ctx, it) }
    }
}

/** Lit la météo puis l'envoie au tableau de bord. À appeler depuis un fil d'arrière-plan. */
object MeteoEnvoi {
    class Resultat(val envoyee: Boolean, val message: String, val donnees: Meteo.Donnees?, val messageEnvoye: Boolean = false)

    @Volatile var derniere: Meteo.Donnees? = null
        private set
    @Volatile var derniereHeure: Long = 0L
        private set
    @Volatile var dernierMessage: String = ""
        private set

    /**
     * Lit la météo ; l'envoie au tableau de bord si `envoyer` ; ajoute le petit message écrit (lieu et heures suivantes)
     * si `avecMessage`. `Resultat.messageEnvoye` dit si ce message est bien parti.
     */
    fun actualiser(ctx: Context, envoyer: Boolean, positionFraiche: Boolean, avecMessage: Boolean = false): Resultat {
        val c = ctx.applicationContext
        val p = (if (positionFraiche) MeteoPosition.fraiche(c, 20_000L) else null) ?: MeteoPosition.trouver(c)
        if (p == null) {
            return fin(false, "Position introuvable : autorisez la position à l'appli, puis réessayez.", null)
        }
        val d = try {
            MeteoReseau.chercher(c, p.lat, p.lon)
        } catch (e: IOException) {
            return fin(false, "Pas d'Internet ou service météo indisponible.", null)
        } catch (e: Exception) {
            return fin(false, "Réponse météo illisible (" + e.javaClass.simpleName + ").", null)
        }
        derniere = d
        derniereHeure = System.currentTimeMillis()
        val resume = "Météo : " + Meteo.resume(d.maintenant) + " ; air " + Meteo.nomAir(d.air) + "."
        if (!envoyer) return fin(false, "Lue (non envoyée au scooter). " + resume, d)
        if (!Liaison.connecte()) return fin(false, "Lue, mais le scooter n'est pas connecté. " + resume, d)
        Liaison.journal(resume)
        val ok = Liaison.envoyer("Météo", Protocol.CMD_UPDATE_WEATHER, Protocol.ATTR_WRITE, Meteo.charge(d), SequenceLink.Journal.NORMAL, false)
        var message = false
        if (ok && avecMessage) {
            try {
                Thread.sleep(1_500L)
            } catch (e: InterruptedException) {
                // on envoie quand même
            }
            message = envoyerMessage(d)
        }
        return fin(ok, if (ok) "Envoyée au tableau de bord. " + resume else "Envoi impossible. " + resume, d, message)
    }

    /** Le petit message écrit pour l'écran du scooter (lieu, temps, heures suivantes). Le texte n'est pas écrit au journal. */
    fun envoyerMessage(d: Meteo.Donnees): Boolean =
        Liaison.envoyerNotificationAppli("fr.kymco.meteo", "Météo", Messages.couper(Meteo.messageTableau(d), Messages.MAX_TEXTE))

    private fun fin(ok: Boolean, msg: String, d: Meteo.Donnees?, messageEnvoye: Boolean = false): Resultat {
        dernierMessage = msg
        return Resultat(ok, msg, d, messageEnvoye)
    }
}
