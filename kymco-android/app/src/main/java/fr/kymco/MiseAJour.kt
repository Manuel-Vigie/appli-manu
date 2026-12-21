package fr.kymco

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Mise à jour de l'appli depuis ses publications GitHub (dépôt public) : cherche la dernière version, la télécharge,
 * vérifie que c'est bien cette appli et qu'elle est plus récente, puis la confie à l'installateur d'Android.
 * Android demande en général un appui sur « Installer » : une appli installée à la main ne peut pas se mettre à jour en cachette.
 * Internet ne sert qu'à ça (rien du scooter ni du téléphone n'est envoyé).
 *
 * V42 (Manuel : « l'appli reste bloquée sur Installer, assez souvent ») : la fenêtre de confirmation d'Android était ouverte
 * depuis un récepteur en arrière-plan, ce que le téléphone (ColorOS) peut refuser sans rien dire ; l'appli restait alors
 * 2 minutes sur « Installation… » sans rien pouvoir faire. Maintenant : la fenêtre est ouverte par l'écran visible, le bouton
 * permet de la rouvrir, et si Android ne répond pas en 15 s, on lui donne le fichier directement (autre méthode).
 */
object MiseAJour {
    enum class Etat { INCONNU, VERIFICATION, A_JOUR, TELECHARGEMENT, PRET, INSTALLATION, ERREUR }

    interface Ecoute {
        /** Appelé sur le fil principal. */
        fun miseAJourChangee()

        /** Android demande de confirmer : l'écran visible ouvre sa fenêtre (fil principal). */
        fun ouvrirConfirmation(i: Intent)
    }

    private const val DEPOT = "Manuel-Vigie/appli-manu"
    private const val PREFIXE = "kymco-v"
    private const val NOM_APK = "KymcoCV3.apk"
    private const val ACTION_RESULTAT = "fr.kymco.RESULTAT_INSTALLATION"
    /**
     * Depuis la V30, l'appli reste ouverte en arrière-plan (veille du scooter) : son « lancement » n'arrive presque plus.
     * On cherche donc à chaque ouverture de l'écran principal, au plus toutes les 2 minutes (V37 ; avant : une fois par
     * lancement puis toutes les 6 h, d'où l'obligation de forcer l'arrêt pour voir une nouvelle version).
     */
    private const val RECHERCHE_MIN_MS = 60L * 1000L

    /** Au-delà, une installation restée « en cours » est considérée comme abandonnée. */
    private const val INSTALLATION_MAX_MS = 2L * 60L * 1000L

    /** Sans nouvelle de l'installateur d'Android au bout de ce délai, on passe à l'autre méthode. */
    private const val ATTENTE_ANDROID_MS = 15_000L

    private val ui = Handler(Looper.getMainLooper())

    @Volatile var ecoute: Ecoute? = null
    @Volatile var etat: Etat = Etat.INCONNU
        private set
    @Volatile var message: String = ""
        private set
    @Volatile var versionDispo: String = ""
        private set
    @Volatile var pourcent: Int = 0
        private set
    /** Version pour laquelle l'installation automatique a déjà été lancée : on ne la relance pas (annulation, échec). */
    @Volatile var autoTentee: String = ""
    @Volatile private var fichierPret: File? = null
    /** Étiquette GitHub de la version téléchargée (« kymco-v0.36.0 »). */
    @Volatile private var etiquettePrete: String = ""
    @Volatile private var occupe = false
    /** Heure (horloge depuis le démarrage) de la dernière recherche, 0 = jamais. */
    @Volatile private var derniereRecherche = 0L
    @Volatile private var debutInstallation = 0L

    /** La fenêtre « Installer ? » d'Android, en attente d'être ouverte ou rouverte par l'écran. */
    @Volatile var confirmation: Intent? = null
        private set

    /** Vrai si l'installateur d'Android n'a pas répondu ou a échoué : on lui donne alors le fichier directement. */
    @Volatile private var secours = false
    @Volatile private var sessionEnCours = -1

    private fun changer(e: Etat, msg: String = "") {
        if (e != Etat.INSTALLATION) confirmation = null
        etat = e
        message = msg
        ui.post { ecoute?.miseAJourChangee() }
    }

    /** « V8 · 0.8.0 » : le numéro de version montré à l'écran (V + numéro de version de l'appli). */
    @Suppress("DEPRECATION")
    fun etiquetteInstallee(ctx: Context): String = try {
        val i = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) i.longVersionCode.toInt() else i.versionCode
        "V" + code + " · " + (i.versionName ?: "?")
    } catch (e: Exception) {
        "version inconnue"
    }

    fun versionInstallee(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    /** À chaque ouverture de l'écran principal : cherche si la dernière recherche date de plus d'une minute (V42 ; 2 avant). */
    fun verifierSiBesoin(ctx: Context) {
        val c = ctx.applicationContext
        val maintenant = SystemClock.elapsedRealtime()
        if (etat == Etat.INSTALLATION && maintenant - debutInstallation > INSTALLATION_MAX_MS) {
            changer(Etat.PRET, "L'installation n'a pas abouti : touchez « Installer » pour réessayer.")
        }
        if (derniereRecherche != 0L && maintenant - derniereRecherche < RECHERCHE_MIN_MS) return
        verifier(c, false)
    }

    /** Cherche une nouvelle version ; si elle existe, la télécharge tout de suite (prête à installer d'un appui). */
    fun verifier(ctx: Context, manuel: Boolean) {
        if (occupe) return
        if (etat == Etat.INSTALLATION || etat == Etat.TELECHARGEMENT) return
        val c = ctx.applicationContext
        occupe = true
        derniereRecherche = SystemClock.elapsedRealtime()
        // Une version déjà prête reste affichée pendant qu'on regarde s'il y en a une plus récente encore.
        val dejaPrete = etat == Etat.PRET && fichierPret?.isFile == true
        if (!dejaPrete) changer(Etat.VERIFICATION)
        Thread {
            try {
                val installee = versionInstallee(c)
                val derniere = chercherDerniere()
                c.getSharedPreferences("kymco", Context.MODE_PRIVATE).edit().putLong("maj_derniere", System.currentTimeMillis()).apply()
                if (derniere == null) {
                    if (dejaPrete) changer(Etat.PRET) else changer(Etat.A_JOUR, "Aucune version trouvée sur GitHub.")
                } else if (!Versions.plusRecente(derniere.etiquette, installee)) {
                    changer(Etat.A_JOUR)
                } else if (dejaPrete && !Versions.plusRecente(derniere.etiquette, etiquettePrete)) {
                    changer(Etat.PRET)
                } else {
                    versionDispo = Versions.affichable(derniere.etiquette)
                    telecharger(c, derniere)
                }
            } catch (e: IOException) {
                // Pas de réseau : on le dit seulement si on a demandé la recherche nous-mêmes.
                if (dejaPrete) changer(Etat.PRET)
                else if (manuel) changer(Etat.ERREUR, "Pas de réseau, ou GitHub ne répond pas. Réessayez plus tard.")
                else changer(Etat.INCONNU)
            } catch (e: Exception) {
                changer(Etat.ERREUR, "Recherche impossible (" + e.javaClass.simpleName + ").")
            } finally {
                occupe = false
            }
        }.start()
    }

    private fun ouvrir(url: String): HttpURLConnection {
        val u = URL(url)
        require(u.protocol == "https") { "https seulement" }
        val cx = u.openConnection() as HttpURLConnection
        cx.connectTimeout = 15_000
        cx.readTimeout = 30_000
        cx.setRequestProperty("User-Agent", "KymcoCV3-miseajour")
        cx.setRequestProperty("Accept", "application/vnd.github+json")
        return cx
    }

    private fun chercherDerniere(): Versions.Publication? {
        val cx = ouvrir("https://api.github.com/repos/$DEPOT/releases?per_page=100")
        try {
            if (cx.responseCode != 200) throw IOException("GitHub : code " + cx.responseCode)
            val texte = cx.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val tableau = JSONArray(texte)
            val liste = ArrayList<Versions.Publication>()
            for (i in 0 until tableau.length()) {
                val r = tableau.getJSONObject(i)
                if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
                val etiquette = r.optString("tag_name")
                val assets = r.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    val a = assets.getJSONObject(j)
                    if (a.optString("name") == NOM_APK) {
                        liste.add(Versions.Publication(etiquette, a.optString("browser_download_url"), a.optLong("size")))
                    }
                }
            }
            return Versions.derniere(liste, PREFIXE)
        } finally {
            cx.disconnect()
        }
    }

    private fun telecharger(c: Context, p: Versions.Publication) {
        changer(Etat.TELECHARGEMENT)
        pourcent = 0
        val dossier = File(c.cacheDir, "maj")
        dossier.mkdirs()
        dossier.listFiles()?.forEach { it.delete() }
        val fichier = File(dossier, "KymcoCV3-" + Versions.affichable(p.etiquette) + ".apk")
        val cx = ouvrir(p.urlApk)
        try {
            if (cx.responseCode != 200) throw IOException("Téléchargement : code " + cx.responseCode)
            val total = if (cx.contentLengthLong > 0) cx.contentLengthLong else p.taille
            var recu = 0L
            cx.inputStream.use { entree ->
                FileOutputStream(fichier).use { sortie ->
                    val buf = ByteArray(16 * 1024)
                    var dernier = -1
                    while (true) {
                        val n = entree.read(buf)
                        if (n < 0) break
                        sortie.write(buf, 0, n)
                        recu += n
                        if (total > 0) {
                            val pc = (recu * 100 / total).toInt().coerceIn(0, 100)
                            if (pc != dernier) {
                                dernier = pc
                                pourcent = pc
                                ui.post { ecoute?.miseAJourChangee() }
                            }
                        }
                    }
                }
            }
        } finally {
            cx.disconnect()
        }
        // Contrôles avant de donner le fichier à Android : bien notre appli, et bien plus récente.
        val info = c.packageManager.getPackageArchiveInfo(fichier.absolutePath, 0)
        if (info == null || info.packageName != c.packageName) {
            fichier.delete()
            changer(Etat.ERREUR, "Le fichier téléchargé n'est pas l'appli Kymco CV3 : mise à jour abandonnée.")
            return
        }
        if (!Versions.plusRecente(info.versionName ?: "", versionInstallee(c))) {
            fichier.delete()
            changer(Etat.ERREUR, "Le fichier téléchargé n'est pas plus récent : mise à jour abandonnée.")
            return
        }
        fichierPret = fichier
        etiquettePrete = p.etiquette
        changer(Etat.PRET)
    }

    /** Peut-on installer des applis depuis celle-ci ? Sinon, on ouvre le réglage Android à cocher une fois. */
    fun autorisationInstaller(ctx: Context): Boolean = ctx.packageManager.canRequestPackageInstalls()

    fun ouvrirReglageInstaller(ctx: Context) {
        val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    /**
     * Donne le fichier téléchargé à l'installateur d'Android, depuis l'écran visible `a`. Android demande en général de confirmer
     * (sa fenêtre est ouverte par [Ecoute.ouvrirConfirmation]). Après un silence ou un échec d'Android : autre méthode.
     */
    fun installer(a: Activity) {
        val c = a.applicationContext
        val f = fichierPret
        if (etat == Etat.INSTALLATION) return // double appui : l'installation est déjà demandée
        if (etat != Etat.PRET || f == null || !f.isFile) {
            changer(Etat.ERREUR, "Rien à installer : cherchez d'abord une mise à jour.")
            return
        }
        if (secours) {
            installerParFichier(a, f)
            return
        }
        abandonnerSession(c)
        confirmation = null
        val debut = SystemClock.elapsedRealtime()
        debutInstallation = debut
        changer(Etat.INSTALLATION)
        Liaison.journal("Mise à jour : installation de la $versionDispo demandée à Android.")
        ui.postDelayed({ surveiller(debut) }, ATTENTE_ANDROID_MS)
        Thread {
            try {
                val pi = c.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(c.packageName)
                if (Build.VERSION.SDK_INT >= 31) {
                    // Sans appui si Android le permet (appli déjà installée par cette appli) ; sinon il demande.
                    params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                val id = pi.createSession(params)
                sessionEnCours = id
                pi.openSession(id).use { session ->
                    f.inputStream().use { entree ->
                        session.openWrite(NOM_APK, 0, f.length()).use { sortie ->
                            entree.copyTo(sortie)
                            session.fsync(sortie)
                        }
                    }
                    val intent = Intent(c, ResultatInstallation::class.java).setAction(ACTION_RESULTAT)
                    val drapeaux = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    val attente = PendingIntent.getBroadcast(c, id, intent, drapeaux)
                    session.commit(attente.intentSender)
                }
            } catch (e: Exception) {
                secours = true
                Liaison.journal("Mise à jour : l'installateur d'Android refuse (" + e.javaClass.simpleName + ") ; autre méthode au prochain appui.")
                changer(Etat.PRET, "Android a refusé (" + e.javaClass.simpleName + ") : touchez de nouveau « Installer » (autre méthode).")
            }
        }.start()
    }

    /** Quinze secondes après la demande : si Android n'a toujours rien dit, on passe à l'autre méthode. */
    private fun surveiller(debut: Long) {
        if (etat != Etat.INSTALLATION || debutInstallation != debut || confirmation != null) return
        secours = true
        Liaison.journal("Mise à jour : pas de réponse de l'installateur d'Android en 15 s ; autre méthode.")
        changer(Etat.PRET, "Android n'a pas répondu : touchez « Installer » pour essayer l'autre méthode.")
        val e = ecoute
        if (e is Activity) installer(e)
    }

    /**
     * Autre méthode : ouvre la fenêtre d'installation d'Android avec le fichier (comme quand on touche un fichier .apk dans
     * « Mes fichiers »). Le fichier est prêté en lecture par [FichiersProvider], le temps de l'installation.
     */
    private fun installerParFichier(a: Activity, f: File) {
        try {
            val dossier = File(a.cacheDir, "partage")
            dossier.mkdirs()
            f.copyTo(File(dossier, NOM_APK), overwrite = true)
            val uri = Uri.parse("content://" + FichiersProvider.AUTORITE + "/" + NOM_APK)
            val i = Intent(Intent.ACTION_VIEW)
            i.setDataAndType(uri, FichiersProvider.TYPE_APK)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            a.startActivity(i)
            Liaison.journal("Mise à jour : fenêtre d'installation d'Android ouverte avec le fichier de la $versionDispo (autre méthode).")
            changer(Etat.PRET, "Fenêtre d'installation d'Android ouverte : touchez « Installer » ou « Mettre à jour » dedans.")
        } catch (e: Exception) {
            secours = false
            changer(Etat.ERREUR, "Installation impossible (" + e.javaClass.simpleName + " " + (e.message ?: "") + ").")
        }
    }

    private fun abandonnerSession(c: Context) {
        val id = sessionEnCours
        if (id < 0) return
        sessionEnCours = -1
        try {
            c.packageManager.packageInstaller.abandonSession(id)
        } catch (e: Exception) {
            // déjà terminée ou envoyée : rien à faire
        }
    }

    /** Android demande de confirmer : on garde sa fenêtre (le bouton peut la rouvrir) et l'écran visible l'ouvre. */
    fun demanderConfirmation(c: Context, i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ui.post {
            if (etat != Etat.INSTALLATION) return@post
            confirmation = i
            Liaison.journal("Mise à jour : Android demande de confirmer l'installation.")
            ecoute?.miseAJourChangee()
            val e = ecoute
            if (e != null) {
                e.ouvrirConfirmation(i)
            } else {
                try {
                    c.startActivity(i)
                } catch (x: Exception) {
                    // l'écran principal la rouvrira (bouton « Confirmer l'installation »)
                }
            }
        }
    }

    /** Appelé par [ResultatInstallation] quand l'installation échoue ou est annulée. `secoursEnsuite` : essayer l'autre méthode. */
    fun echec(msg: String, secoursEnsuite: Boolean = false) {
        // On garde le fichier : on peut réessayer d'un appui.
        if (secoursEnsuite) secours = true
        sessionEnCours = -1
        Liaison.journal("Mise à jour : $msg")
        changer(Etat.PRET, msg)
    }
}

/** Reçoit le résultat de l'installateur d'Android : demande de confirmation, réussite ou échec. */
class ResultatInstallation : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(c: Context, i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmer = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirmer != null) {
                    MiseAJour.demanderConfirmation(c, confirmer)
                } else {
                    MiseAJour.echec("Android n'a pas donné sa fenêtre d'installation : touchez « Installer » (autre méthode).", true)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                // L'appli va être remplacée et fermée par Android : rien d'autre à faire.
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> MiseAJour.echec("Installation annulée. Touchez « Installer » pour réessayer.")
            else -> {
                val m = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
                MiseAJour.echec("Installation refusée par Android : $m. Touchez « Installer » pour essayer l'autre méthode.", true)
            }
        }
    }
}
