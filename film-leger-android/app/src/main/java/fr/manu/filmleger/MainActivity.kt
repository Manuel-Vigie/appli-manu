package fr.manu.filmleger

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import fr.manu.filmleger.moteur.Dossier
import fr.manu.filmleger.ui.Appli
import fr.manu.filmleger.ui.Modele
import fr.manu.filmleger.ui.ThemeFilm
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private val modele: Modele by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Travail.etat.value !is Etat.EnCours) thread { runCatching { Dossier.effacerRestes() } }
        if (savedInstanceState == null) recevoir(intent)
        setContent { ThemeFilm { Appli(modele) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        recevoir(intent)
    }

    /** Film envoyé par « Partager » depuis une autre appli. */
    private fun recevoir(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND || Travail.etat.value is Etat.EnCours) return
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: return
        Travail.effacer()
        modele.choisir(uri)
    }
}
