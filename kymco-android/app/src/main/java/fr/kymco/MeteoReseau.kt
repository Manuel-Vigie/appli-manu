package fr.kymco

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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
import java.text.SimpleDateFormat
import java.util.Date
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
                    "&current=temperature_2m,weather_code,precipitation,is_day,wind_gusts_10m" +
                    "&hourly=temperature_2m,weather_code,precipitation_probability,wind_gusts_10m,is_day" +
                    "&forecast_days=2&timezone=auto&wind_speed_unit=kmh",
            ),
        )
        val cur = j.getJSONObject("current")
        val maintenant = Meteo.Prevision(
            cur.getDouble("temperature_2m"),
            Meteo.cielActuel(cur.getInt("weather_code"), if (cur.isNull("precipitation")) -1.0 else cur.optDouble("precipitation", -1.0)),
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
            Meteo.previsionsScooter(prochaines), prochaines,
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
    private const val AGE_MAX_MS = 30L * 60L * 1000L

    /** `origine` : d'où vient la position (pour le journal, sans la position elle-même). */
    class Point(val lat: Double, val lon: Double, val origine: String = "")

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("kymco", Context.MODE_PRIVATE)

    private fun retenir(ctx: Context, p: Point) {
        prefs(ctx).edit().putString("meteo_lat", p.lat.toString()).putString("meteo_lon", p.lon.toString()).apply()
    }

    /**
     * Position du téléphone de moins de 30 minutes ; sinon la dernière servie à la météo ; sinon la place où le scooter est garé.
     * (En arrière-plan, Android ne donne pas toujours la position : on garde donc la dernière connue.)
     */
    fun trouver(ctx: Context): Point? {
        val l = ParkingStore.derniereConnue(ctx, AGE_MAX_MS)
        if (l != null) return Point(l.latitude, l.longitude, "dernière position du téléphone").also { retenir(ctx, it) }
        val lat = prefs(ctx).getString("meteo_lat", null)?.toDoubleOrNull()
        val lon = prefs(ctx).getString("meteo_lon", null)?.toDoubleOrNull()
        if (lat != null && lon != null) return Point(lat, lon, "ancienne position gardée")
        val g = ParkingStore.lire(ctx) ?: return null
        return Point(g.lat, g.lon, "place du scooter")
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
        return Point(l.latitude, l.longitude, "position fraîche").also { retenir(ctx, it) }
    }
}

/** Lit la météo puis l'envoie au tableau de bord. À appeler depuis un fil d'arrière-plan. */
object MeteoEnvoi {
    class Resultat(val envoyee: Boolean, val message: String, val donnees: Meteo.Donnees?, val messageEnvoye: Boolean = false)

    /** Quel message écrit accompagne l'envoi : aucun, le complet (lieu et heures suivantes) ou le court « Météo à jour ». */
    const val MSG_AUCUN = 0
    const val MSG_COMPLET = 1
    const val MSG_MISE_A_JOUR = 2

    @Volatile var derniere: Meteo.Donnees? = null
        private set
    @Volatile var derniereHeure: Long = 0L
        private set
    @Volatile var dernierMessage: String = ""
        private set

    /**
     * Lit la météo ; l'envoie au tableau de bord si `envoyer` ; ajoute le message écrit demandé par `typeMessage`.
     * `Resultat.messageEnvoye` dit si ce message est bien parti.
     */
    fun actualiser(ctx: Context, envoyer: Boolean, positionFraiche: Boolean, typeMessage: Int = MSG_AUCUN): Resultat {
        val c = ctx.applicationContext
        val p = (if (positionFraiche) MeteoPosition.fraiche(c, 15_000L) else null) ?: MeteoPosition.trouver(c)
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
        val resume = "Météo : " + Meteo.resume(d.maintenant) + " ; air " + Meteo.nomAir(d.air) + " ; " + p.origine + "."
        if (!envoyer) return fin(false, "Lue (non envoyée au scooter). " + resume, d)
        if (!Liaison.connecte()) return fin(false, "Lue, mais le scooter n'est pas connecté. " + resume, d)
        Liaison.journal(resume)
        val ok = Liaison.envoyer("Météo", Protocol.CMD_UPDATE_WEATHER, Protocol.ATTR_WRITE, Meteo.charge(d), SequenceLink.Journal.NORMAL, false)
        var message = false
        if (ok && typeMessage != MSG_AUCUN) {
            try {
                Thread.sleep(1_500L)
            } catch (e: InterruptedException) {
                // on envoie quand même
            }
            message = if (typeMessage == MSG_COMPLET) {
                envoyerMessage(c, d)
            } else {
                envoyerTexte(Meteo.messageMiseAJour(d, SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date())))
            }
        }
        return fin(ok, if (ok) "Envoyée au tableau de bord. " + resume else "Envoi impossible. " + resume, d, message)
    }

    /** Pause entre deux notes : le scooter les reçoit une à une, dans l'ordre. */
    private const val PAUSE_ENTRE_NOTES_MS = 2_000L

    /**
     * Le message écrit pour l'écran du scooter (lieu, temps, heures suivantes) : une note par moment (réglage « une note par
     * moment », voir `Meteo.notesScooter`), sinon une seule note. Le texte n'est pas écrit au journal.
     * Attend quelques secondes entre les notes : à appeler depuis un fil d'arrière-plan.
     */
    fun envoyerMessage(ctx: Context, d: Meteo.Donnees): Boolean {
        if (!Reglages.meteoNotes(ctx)) return envoyerTexte(Meteo.messageUneNote(d))
        var ok = true
        for ((i, note) in Meteo.ordreEnvoi(Meteo.notesScooter(d)).withIndex()) {
            if (i > 0) {
                try {
                    Thread.sleep(PAUSE_ENTRE_NOTES_MS)
                } catch (e: InterruptedException) {
                    return false
                }
            }
            ok = envoyerTexte(note) && ok
        }
        return ok
    }

    fun envoyerTexte(texte: String): Boolean =
        Liaison.envoyerNotificationAppli("fr.kymco.meteo", "Météo", Messages.couperLignes(texte, Messages.MAX_TEXTE))

    private fun fin(ok: Boolean, msg: String, d: Meteo.Donnees?, messageEnvoye: Boolean = false): Resultat {
        dernierMessage = msg
        return Resultat(ok, msg, d, messageEnvoye)
    }
}

/**
 * Notification discrète (sans son) sur le téléphone : dit à chaque mise à jour si la météo est bien partie au scooter.
 * Une seule notification, remplacée à chaque fois : elle ne s'empile pas.
 */
object NotifMeteo {
    private const val CANAL = "meteo"
    private const val ID = 4202

    fun montrer(ctx: Context, r: MeteoEnvoi.Resultat) {
        val heure = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date())
        val d = r.donnees
        if (r.envoyee && d != null) {
            montrer(
                ctx, "Météo envoyée au scooter à " + heure,
                (if (d.lieu.isNotBlank()) d.lieu + " : " else "") + Meteo.resume(d.maintenant),
            )
        } else {
            montrer(ctx, "Météo non mise à jour à " + heure, r.message)
        }
    }

    fun montrer(ctx: Context, titre: String, texte: String) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CANAL, "Météo envoyée au scooter", NotificationManager.IMPORTANCE_LOW))
            val ouvrir = PendingIntent.getActivity(
                ctx, 2, Intent(ctx, MeteoActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = Notification.Builder(ctx, CANAL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(titre)
                .setContentText(texte)
                .setContentIntent(ouvrir)
                .setOnlyAlertOnce(true)
                .build()
            nm.notify(ID, n)
        } catch (e: Exception) {
            // notifications refusées : pas grave, le journal et l'écran Météo disent déjà ce qui s'est passé
        }
    }
}
