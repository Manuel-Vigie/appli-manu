package fr.kymco

import java.time.Instant
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Un point GPS. vitesse en m/s (-1 = inconnue), prec = précision en mètres. */
class Point(val t: Long, val lat: Double, val lon: Double, val alt: Double, val vitesse: Float, val prec: Float)

class Stats(val distanceM: Double, val dureeMs: Long, val mouvementMs: Long, val moyenneKmh: Double, val maxKmh: Double)

/** Calculs sur les trajets (sans Android, testés sur ordinateur). */
object Trajet {
    private const val RAYON_TERRE = 6371000.0

    /** Distance en mètres entre deux points (formule de haversine). */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = p2 - p1
        val dl = Math.toRadians(lon2 - lon1)
        val h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * RAYON_TERRE * asin(min(1.0, sqrt(h)))
    }

    fun stats(points: List<Point>): Stats {
        if (points.size < 2) return Stats(0.0, 0L, 0L, 0.0, 0.0)
        var dist = 0.0
        var mouvement = 0L
        var vmax = 0.0
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val d = distance(a.lat, a.lon, b.lat, b.lon)
            val dt = b.t - a.t
            dist += d
            if (dt > 0) {
                val v = if (b.vitesse >= 0f) b.vitesse.toDouble() else d / (dt / 1000.0)
                if (v > 1.0 && dt <= 30000L) mouvement += dt
                if (v < 90.0 && v > vmax) vmax = v
            }
        }
        val duree = points[points.size - 1].t - points[0].t
        val moyenne = if (mouvement > 0) dist / (mouvement / 1000.0) * 3.6 else 0.0
        return Stats(dist, duree, mouvement, moyenne, vmax * 3.6)
    }

    // ------------------------------------------------------------ Fichier d'un trajet (une ligne par point)

    fun ligne(p: Point): String =
        String.format(Locale.ROOT, "%d;%.6f;%.6f;%.1f;%.2f;%.1f", p.t, p.lat, p.lon, p.alt, p.vitesse, p.prec)

    fun lire(texte: String): List<Point> {
        val r = ArrayList<Point>()
        for (l in texte.split('\n')) {
            val t = l.split(';')
            if (t.size < 6) continue
            val ms = t[0].toLongOrNull() ?: continue
            val lat = t[1].toDoubleOrNull() ?: continue
            val lon = t[2].toDoubleOrNull() ?: continue
            r.add(Point(ms, lat, lon, t[3].toDoubleOrNull() ?: 0.0, t[4].toFloatOrNull() ?: -1f, t[5].trim().toFloatOrNull() ?: 0f))
        }
        return r
    }

    private fun xml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** Fichier GPX (lisible par Komoot, Strava, Google Earth, etc.). */
    fun gpx(nom: String, points: List<Point>): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"Kymco CV3 (appli non officielle)\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        sb.append("<trk><name>").append(xml(nom)).append("</name><trkseg>\n")
        for (p in points) {
            sb.append("<trkpt lat=\"").append(String.format(Locale.ROOT, "%.6f", p.lat))
                .append("\" lon=\"").append(String.format(Locale.ROOT, "%.6f", p.lon)).append("\">")
                .append("<ele>").append(String.format(Locale.ROOT, "%.1f", p.alt)).append("</ele>")
                .append("<time>").append(Instant.ofEpochSecond(p.t / 1000).toString()).append("</time></trkpt>\n")
        }
        sb.append("</trkseg></trk></gpx>\n")
        return sb.toString()
    }

    /** « 48.856600,2.352200 » : toujours avec un point, quel que soit le réglage de langue du téléphone. */
    fun coord(lat: Double, lon: Double): String = String.format(Locale.ROOT, "%.6f,%.6f", lat, lon)

    /** Direction en lettres (0° = nord). */
    fun cardinal(degres: Float): String {
        val noms = arrayOf("nord", "nord-est", "est", "sud-est", "sud", "sud-ouest", "ouest", "nord-ouest")
        val i = (((degres % 360f) + 360f) % 360f / 45f + 0.5f).toInt() % 8
        return noms[i]
    }
}
