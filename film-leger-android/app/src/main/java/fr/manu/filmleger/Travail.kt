package fr.manu.filmleger

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import fr.manu.filmleger.moteur.Demande
import fr.manu.filmleger.moteur.Resultat
import kotlinx.coroutines.flow.MutableStateFlow

sealed interface Etat {
    data object Repos : Etat
    data class EnCours(val titre: String, val fraction: Float, val etape: String?, val debut: Long) : Etat
    data class Fini(val titre: String, val resultat: Resultat) : Etat
    data class Echec(val message: String, val detail: String) : Etat
}

/** Compression en cours, partagée entre l'écran et le service qui travaille en arrière-plan. */
object Travail {
    val etat = MutableStateFlow<Etat>(Etat.Repos)

    @Volatile
    var demande: Demande? = null
        private set

    fun lancer(context: Context, d: Demande) {
        demande = d
        etat.value = Etat.EnCours(d.choisi.film.nom, 0f, null, System.currentTimeMillis())
        val intent = Intent(context, CompressionService::class.java)
        try {
            // L'autorisation de lire le film suit le service : elle survit à la fermeture de l'écran.
            if (d.choisi.uri.scheme == "content") {
                intent.setData(d.choisi.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ContextCompat.startForegroundService(context, intent)
        } catch (_: SecurityException) {
            ContextCompat.startForegroundService(context, Intent(context, CompressionService::class.java))
        }
    }

    fun annuler(context: Context) {
        context.startService(Intent(context, CompressionService::class.java).setAction(CompressionService.ANNULER))
    }

    fun effacer() {
        if (etat.value !is Etat.EnCours) etat.value = Etat.Repos
    }
}
