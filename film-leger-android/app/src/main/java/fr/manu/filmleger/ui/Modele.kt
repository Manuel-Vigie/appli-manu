package fr.manu.filmleger.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.manu.filmleger.VersionInstallee
import fr.manu.filmleger.MiseAJour
import fr.manu.filmleger.Travail
import fr.manu.filmleger.logique.Calcul
import fr.manu.filmleger.logique.Devis
import fr.manu.filmleger.logique.Mode
import fr.manu.filmleger.logique.PisteSon
import fr.manu.filmleger.moteur.Capacites
import fr.manu.filmleger.moteur.Compresseur
import fr.manu.filmleger.moteur.Demande
import fr.manu.filmleger.moteur.FilmChoisi
import fr.manu.filmleger.moteur.Sonde
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Page {
    data object Accueil : Page
    data object Lecture : Page
    data class Reglages(val choisi: FilmChoisi) : Page
    data class Envoi(val fichier: File) : Page
    data class Illisible(val message: String, val detail: String) : Page
}

class Modele(application: Application) : AndroidViewModel(application) {
    var page by mutableStateOf<Page>(Page.Accueil)
        private set
    var mode by mutableStateOf(Mode.MAXIMALE)
        private set
    var parties by mutableStateOf(1)
    var son by mutableStateOf<PisteSon?>(null)
    var vieilAppareil by mutableStateOf(false)
        private set
    var miseAJour by mutableStateOf<String?>(null)
        private set
    var apk by mutableStateOf<String?>(null)
        private set

    private var lecture: Job? = null

    fun choisir(uri: Uri) {
        lecture?.cancel()
        page = Page.Lecture
        lecture = viewModelScope.launch {
            page = try {
                val c = Sonde.lire(getApplication(), uri)
                son = Calcul.sonPropose(c.film.sons)
                vieilAppareil = false
                mode = Mode.MAXIMALE
                parties = Calcul.partiesConseillees(c.film, mode, son, hevc(c, mode))
                Page.Reglages(c)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Page.Illisible(Compresseur.expliquer(e), Compresseur.detail(e))
            }
        }
    }

    /** Renvoyer un film déjà prêt, sans le recompresser. */
    fun renvoyer(f: File) {
        page = Page.Envoi(f)
    }

    fun retour() {
        lecture?.cancel()
        page = Page.Accueil
    }

    private fun hevc(c: FilmChoisi, m: Mode): Boolean {
        val (l, h) = Calcul.dimensions(c.film, m)
        return !vieilAppareil && Capacites.hevc(l, h)
    }

    fun hevcPossible(c: FilmChoisi): Boolean = Calcul.dimensions(c.film, mode).let { (l, h) -> Capacites.hevc(l, h) }

    /** L'image d'origine n'est copiable que si son format a sa place dans un MP4. */
    fun modes(c: FilmChoisi): List<Mode> =
        if (Regex("avc|hevc|av01|vp9|mp4v").containsMatchIn(c.film.codecImage)) Mode.entries else Mode.entries - Mode.ORIGINALE

    fun devis(c: FilmChoisi, m: Mode = mode, n: Int = parties): Devis = Calcul.devis(c.film, m, n, son, hevc(c, m))

    /** Devis de chaque ligne du choix : au mieux pour ce mode. */
    fun devisConseille(c: FilmChoisi, m: Mode): Devis =
        devis(c, m, if (m == mode) parties else Calcul.partiesConseillees(c.film, m, son, hevc(c, m)))

    fun partiesUtiles(c: FilmChoisi): Int = Calcul.partiesUtiles(c.film, mode, son, hevc(c, mode))

    fun choisirMode(c: FilmChoisi, m: Mode) {
        mode = m
        parties = Calcul.partiesConseillees(c.film, m, son, hevc(c, m))
    }

    fun changerCompatibilite(c: FilmChoisi, vieux: Boolean) {
        vieilAppareil = vieux
        parties = Calcul.partiesConseillees(c.film, mode, son, hevc(c, mode))
    }

    fun compresser(c: FilmChoisi) {
        Travail.lancer(getApplication(), Demande(c, devis(c), son, hevc(c, mode)))
        page = Page.Accueil
    }

    fun chercherMiseAJour() {
        miseAJour = "Recherche…"
        viewModelScope.launch {
            val actuelle = VersionInstallee.nom(getApplication())
            try {
                val v = withContext(Dispatchers.IO) { MiseAJour.derniere() }
                if (v != null && MiseAJour.plusRecente(v.numero, actuelle)) {
                    apk = v.apk
                    miseAJour = "Installer la version ${v.numero}"
                } else {
                    miseAJour = "Vous avez la dernière version"
                }
            } catch (_: Exception) {
                miseAJour = "Pas de réponse : vérifiez la connexion"
            }
        }
    }
}
