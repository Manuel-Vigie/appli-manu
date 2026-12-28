package fr.manu.filmleger

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/** Cherche la dernière version publiée dans les « Releases » GitHub du dépôt (lecture seule, publique). */
object MiseAJour {
    private const val ADRESSE = "https://api.github.com/repos/Manuel-Vigie/appli-manu/releases?per_page=100"
    private const val PREFIXE = "film-leger-v"

    data class Version(val numero: String, val apk: String)

    /** À appeler hors du fil principal. */
    fun derniere(): Version? {
        val connexion = URL(ADRESSE).openConnection() as HttpURLConnection
        try {
            connexion.connectTimeout = 10_000
            connexion.readTimeout = 15_000
            connexion.setRequestProperty("Accept", "application/vnd.github+json")
            connexion.setRequestProperty("User-Agent", "FilmLeger")
            if (connexion.responseCode != 200) error("HTTP ${connexion.responseCode}")
            return lire(connexion.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connexion.disconnect()
        }
    }

    fun lire(json: String): Version? {
        val liste = JSONArray(json)
        var meilleure: Version? = null
        for (i in 0 until liste.length()) {
            val r = liste.optJSONObject(i) ?: continue
            if (r.optBoolean("draft") || r.optBoolean("prerelease") || !r.optString("tag_name").startsWith(PREFIXE)) continue
            val numero = r.optString("tag_name").removePrefix(PREFIXE)
            val fichiers = r.optJSONArray("assets") ?: continue
            val apk = (0 until fichiers.length()).mapNotNull { fichiers.optJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk") }?.optString("browser_download_url") ?: continue
            if (meilleure == null || plusRecente(numero, meilleure.numero)) meilleure = Version(numero, apk)
        }
        return meilleure
    }

    fun plusRecente(a: String, b: String): Boolean {
        val x = a.split(".").map { it.toIntOrNull() ?: 0 }
        val y = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c > 0
        }
        return false
    }
}
