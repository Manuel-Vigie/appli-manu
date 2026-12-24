package fr.kymco

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Le lien entre Google Maps et l'écran du scooter : `NotifService` passe ici chaque notification de navigation de
 * Google Maps ; on la lit ([Guidage.lire]) puis, sur un fil à part (il faut attendre les réponses du scooter) :
 * 1. on ouvre la page navigation du scooter (négociation 0x0A, réponse en ~9 s constatée le 21/12/2026) ;
 * 2. on envoie l'image de la flèche si elle n'est pas déjà sur le scooter (0x0B, 0x0D, 0x0B) (V35) ;
 * 3. on envoie la consigne 0x08 qui cite le numéro de l'image ;
 * 4. (V40) le nom de la prochaine rue (image du haut de l'écran 1) et l'écran « Destination » (écran 2 : arrivée,
 *    temps et distance restants, météo, batterie du téléphone), dessinés par [GuidageDessin].
 * Les textes de Google Maps (noms de rues) ne sont jamais écrits au journal : seulement « À droite dans 200 m ».
 */
object GuidageScooter {
    private val ui = Handler(Looper.getMainLooper())
    private val fil = Executors.newSingleThreadExecutor()
    private val reponses = LinkedBlockingQueue<Protocol.Command>()

    private const val ATTENTE_OUVERTURE_MS = 15_000L
    private const val ATTENTE_REPONSE_MS = 8_000L
    private const val ESSAI_PAR_ETAPE_MS = 5000L

    /** Au-delà de ce nombre de refus d'images, on n'en envoie plus pendant cette navigation (flèches sans image). */
    private const val REFUS_MAX = 3

    /** Code du dernier refus d'image (8 = données incorrectes), pour passer du PNG au JPEG. */
    private var dernierCodeRefus = 0

    /** Vrai si le scooter a refusé une image PNG : on envoie alors les copies JPEG. */
    @Volatile private var pngRefuse = false

    @Volatile private var appli: Context? = null

    /** La dernière consigne lue (pour l'écran de l'appli), même si le scooter n'est pas connecté. */
    @Volatile var derniere: Guidage.Etape? = null
        private set

    @Volatile var derniereHeure = 0L
        private set

    /** Vrai pendant une navigation Google Maps (sa notification est là). */
    @Volatile var enCours = false
        private set

    @Volatile var essaiEnCours = false
        private set

    /** Résumé du dernier envoi d'image, pour l'écran de l'appli (« image 2 acceptée », « refusée : plus de mémoire »). */
    @Volatile var etatImages: String = ""
        private set

    // État partagé entre le fil principal (lecture des notifications) et le fil du guidage.
    @Volatile private var aMontrer: Guidage.Etape? = null
    @Volatile private var travailPrevu = false
    @Volatile private var dernierEnvoi = 0L
    @Volatile private var envoyee: Guidage.Etape? = null
    @Volatile private var illisibleSignale = false
    @Volatile private var attenteSignalee = false

    // Seulement sur le fil du guidage.
    @Volatile private var ouverte = false
    @Volatile private var tacheOuverte = 0
    /** V50 : la liaison (son numéro) sur laquelle la page navigation a été ouverte ; une autre = le scooter a redémarré. */
    @Volatile private var liaisonOuverte = -1
    private var derniereReouverture = 0L

    /** V50 : « suite » toutes les 10 s tant que la page navigation est ouverte, comme l'appli d'origine. */
    private const val INTERVALLE_SUITE_MS = 10_000L
    /** V50 : après une nouvelle prise de contact, on laisse passer l'heure et l'état du téléphone avant de rouvrir. */
    private const val DELAI_REPRISE_MS = 3_000L
    private const val REOUVERTURE_MIN_MS = 30_000L

    private val entretien = object : Runnable {
        override fun run() {
            if (!ouverte || (!enCours && !essaiEnCours)) return
            if (liaisonOuverte == Liaison.numeroLiaison) Liaison.envoyerOuvertureGuidage(tacheOuverte, Guidage.Ouverture.SUITE)
            ui.postDelayed(this, INTERVALLE_SUITE_MS)
        }
    }
    private var compteurTache = 0
    private var compteurTransfert = 0
    private val imagesSurScooter = HashSet<Int>()
    private var refus = 0

    // V40 : noms de rues et écran « Destination » (seulement sur le fil du guidage).
    /** Noms de rues déjà sur le scooter pendant cette navigation : nom → numéro d'image (les plus anciens sont remplacés). */
    private val rues = LinkedHashMap<String, Int>()
    private var prochaineRue = 0
    private var prochainResume = 0

    // V46 : rue actuelle, mode nuit, et numéros d'images occupés sur le scooter (seulement sur le fil du guidage).
    private val ruesActuelles = LinkedHashMap<String, Int>()
    private var prochaineRueActuelle = 0
    /** Numéros qui portent une image sur le scooter dans cette navigation : à effacer avant de les réutiliser. */
    private val occupees = HashSet<Int>()
    private var nuitEnvoyee: Boolean? = null
    private var idResume = 0
    private var contenuResume: Guidage.Resume? = null
    /** V49 : la plus grande distance restante vue depuis le départ (mètres), pour l'anneau d'avancement. */
    private var departM: Int? = null
    private var dernierResume = 0L
    private const val INTERVALLE_RESUME_MS = 30_000L
    /** Refus des images de rues et de l'écran Destination : comptés à part, pour ne jamais priver des flèches. */
    private var refusExtras = 0
    private var envoiExtra = false
    private const val REFUS_EXTRAS_MAX = 3
    private const val METEO_VIEILLE_MS = 2L * 3600_000L
    private const val METEO_A_RELIRE_MS = 30L * 60_000L

    private fun nouvelleTache(): Int {
        compteurTache = (compteurTache % 0x0FFF) + 1
        return 0x4000 + compteurTache
    }

    private fun nouveauTransfert(): Int {
        compteurTransfert = (compteurTransfert % 0x7FFF) + 1
        return compteurTransfert
    }

    /** Une notification de navigation de Google Maps vient d'arriver ou de changer (fil principal). */
    fun surNotification(ctx: Context, titre: String?, texte: String?, sousTexte: String?, dessin: Drawable? = null) {
        appli = ctx.applicationContext
        if (!Reglages.guidage(ctx) || essaiEnCours) return
        val maintenant = SystemClock.elapsedRealtime()
        if (!enCours) {
            enCours = true
            envoyee = null
            illisibleSignale = false
            attenteSignalee = false
            sansDessinSignale = false
            Liaison.journal("Guidage : Google Maps a démarré une navigation.")
            // V46 : les dessins de Google Maps servent à reconnaître ses manœuvres (préparés une fois par version).
            val n = ManoeuvresMaps.nombreReferences(ctx)
            Liaison.journal(
                if (n > 0) "Guidage : $n dessins de Google Maps connus pour reconnaître les manœuvres."
                else "Guidage : dessins de Google Maps illisibles ; le scooter montre quand même leur image.",
            )
        }
        var e = Guidage.lire(titre, texte, sousTexte)
        if (e != null && e.fleche.montrable && dessin != null) {
            val cle = empreinte(dessin)
            if (cle != null) {
                // V45 : chaque dessin est gardé sous son empreinte (avant : seulement le dernier, perdu si un autre arrivait
                // avant l'envoi, et on retombait sur « tout droit »).
                if (!sources.containsKey(cle)) {
                    if (sources.size >= 24) sources.clear()
                    sources[cle] = dessin
                }
                e = e.copy(dessin = cle)
                // V46 : quelle manœuvre montre ce dessin ? (« » : pas reconnue ; une seule recherche par dessin)
                if (manoeuvres.size >= 64) manoeuvres.clear()
                val nom = manoeuvres.getOrPut(cle) { ManoeuvresMaps.reconnaitre(ctx, dessin) ?: "" }
                val f = if (nom.isEmpty()) null else Guidage.flecheManoeuvre(nom)
                if (f != null) e = e.copy(fleche = f, manoeuvre = nom, sortie = if (f == Guidage.Fleche.ROND_POINT) e.sortie else null)
            }
        }
        if (dessin == null && !sansDessinSignale) {
            sansDessinSignale = true
            Liaison.journal("Guidage : Google Maps ne donne pas de dessin de flèche, j'utilise les miennes.")
        }
        if (e == null) {
            if (!illisibleSignale) {
                illisibleSignale = true
                Liaison.journal(
                    "Guidage : consigne de Google Maps non comprise (" +
                        (if (titre.isNullOrBlank() && texte.isNullOrBlank()) "notification sans texte" else "mots inconnus") + ").",
                )
            }
            return
        }
        derniere = e
        derniereHeure = maintenant
        if (!Liaison.connecte()) {
            if (!attenteSignalee) {
                attenteSignalee = true
                Liaison.journal("Guidage : le scooter n'est pas connecté, j'attends la liaison pour envoyer les flèches.")
                // V51 : navigation lancée avant de monter sur le scooter : on le cherche plus souvent (page GPS dès le contact).
                VeilleService.accelerer()
            }
            return
        }
        if (!e.fleche.montrable) return
        if (!Guidage.aEnvoyer(envoyee, e, maintenant - dernierEnvoi)) return
        dernierEnvoi = maintenant
        envoyee = e
        aMontrer = e
        if (!travailPrevu) {
            travailPrevu = true
            fil.execute { boucle() }
        }
    }

    /** Fil du guidage : montre la dernière consigne demandée (les plus anciennes sont sautées). */
    private fun boucle() {
        try {
            while (true) {
                val e = aMontrer ?: break
                aMontrer = null
                if (!enCours) break
                val avant = derniereMontree
                montrer(e, avant == null || avant.fleche != e.fleche || avant.consigne != e.consigne || avant.sortie != e.sortie || avant.dessin != e.dessin)
                derniereMontree = e
            }
        } catch (t: Throwable) {
            Liaison.journal("Guidage : erreur (" + t.javaClass.simpleName + ").")
        } finally {
            travailPrevu = false
            if (aMontrer != null && enCours) {
                travailPrevu = true
                fil.execute { boucle() }
            }
        }
    }

    @Volatile private var derniereMontree: Guidage.Etape? = null

    // V44 : le dessin de manœuvre de Google Maps (empreinte, image) et ceux déjà sur le scooter.
    private val sources = ConcurrentHashMap<String, Drawable>()
    /** V46 : empreinte d'un dessin → nom du dessin de Google Maps reconnu (« » si aucun). Fil principal. */
    private val manoeuvres = HashMap<String, String>()
    @Volatile private var sansDessinSignale = false
    /** Dessins déjà sur le scooter : empreinte → numéro, du moins récemment montré au plus récent. */
    private val dessins = LinkedHashMap<String, Int>(32, 0.75f, true)
    /** V45 : refus des dessins comptés à part (avant : avec les rues et l'écran Destination, qui pouvaient les couper). */
    private var refusDessins = 0
    private var envoiDessin = false
    private var codeRefusDessin = 0
    private const val REFUS_DESSINS_MAX = 3

    /** Empreinte d'un dessin (sur une petite copie) : deux manœuvres différentes donnent deux empreintes. */
    private fun empreinte(d: Drawable): String? = try {
        val b = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 48, 48)
        d.draw(Canvas(b))
        val pixels = IntArray(48 * 48)
        b.getPixels(pixels, 0, 48, 0, 0, 48, 48)
        Integer.toHexString(pixels.contentHashCode())
    } catch (t: Throwable) {
        null
    }

    /** Le dessin de Google Maps sur le scooter (envoyé si besoin) : son numéro, ou 0. */
    private fun imageDessin(cle: String): Int {
        dessins[cle]?.let { return it }
        if (refusDessins >= REFUS_DESSINS_MAX) return 0
        val source = sources[cle] ?: return 0
        val octets = try {
            GuidageDessin.manoeuvre(source, pngRefuse)
        } catch (t: Throwable) {
            Liaison.journal("Guidage : flèche de Google Maps non dessinée (" + t.javaClass.simpleName + ").")
            return 0
        }
        // Un numéro libre ; sinon celui du dessin le moins récemment montré.
        val pris = dessins.values.toHashSet()
        var n = Guidage.IDS_DESSINS.firstOrNull { it !in pris } ?: 0
        if (n == 0) {
            val vieux = dessins.entries.first()
            n = vieux.value
            dessins.remove(vieux.key)
        }
        // V46 : un numéro déjà pris est d'abord effacé sur le scooter (sinon « existe déjà » et l'ancien dessin reste).
        if (!liberer(n)) return 0
        envoiDessin = true
        codeRefusDessin = 0
        val ok = try {
            envoyerImage(n, "maps." + (if (pngRefuse) "jpg" else "png"), octets)
        } finally {
            envoiDessin = false
        }
        if (!ok) return 0
        dessins[cle] = n
        return n
    }

    /** La notification de navigation de Google Maps a disparu : navigation finie, on ferme la page navigation. */
    /**
     * V50 : le scooter vient de (re)prendre contact (contact remis, retour à portée). Si Google Maps guide encore, on
     * rouvre sa page navigation tout de suite (avant : rien jusqu'à la consigne suivante, et la page restait fermée).
     */
    fun surLiaisonPrete() {
        attenteSignalee = false
        if (!enCours || derniere == null) return
        ui.postDelayed({
            if (enCours && Liaison.connecte()) {
                Liaison.journal("Guidage : le scooter est de nouveau là, je rouvre la page navigation.")
                relancer()
            }
        }, DELAI_REPRISE_MS)
    }

    /** Remontre la dernière consigne sur le fil du guidage (la page navigation est rouverte si besoin). */
    private fun relancer() {
        val e = derniere ?: return
        if (!enCours) return
        dernierEnvoi = SystemClock.elapsedRealtime()
        envoyee = e
        aMontrer = e
        if (!travailPrevu) {
            travailPrevu = true
            fil.execute { boucle() }
        }
    }

    /**
     * V50 : réponse du scooter à la « suite » (appelé par la liaison, sans attendre). Une erreur veut dire que la tâche
     * navigation n'existe plus sur le scooter : on la rouvre (au plus une fois toutes les 30 s). Vrai si c'en était une.
     */
    private fun surReponseSuite(c: Protocol.Command): Boolean {
        if (c.id != Transfert.CMD_NEGOCIATION) return false
        val r = Transfert.lireNegociation(c.data) ?: return false
        if (r.attribut != Guidage.Ouverture.SUITE.code) return false
        val code = Transfert.codeReponse(c)
        if (r.tache != tacheOuverte || !ouverte || code == Transfert.REPONSE_REUSSI || code == REPONSE_OCCUPE) return true
        val maintenant = SystemClock.elapsedRealtime()
        if (maintenant - derniereReouverture < REOUVERTURE_MIN_MS) return true
        derniereReouverture = maintenant
        Liaison.journal("Guidage : le scooter a fermé sa page navigation (" + Transfert.nomReponse(code) + "), je la rouvre.")
        ouverte = false
        ui.removeCallbacks(entretien)
        relancer()
        return true
    }

    private const val REPONSE_OCCUPE = 13

    fun finNavigation() {
        if (!enCours) return
        enCours = false
        envoyee = null
        aMontrer = null
        Liaison.journal("Guidage : navigation finie dans Google Maps.")
        fil.execute { fermer() }
    }

    // ------------------------------------------------------------------ sur le fil du guidage

    /** Précision du GPS annoncée au scooter : celle du téléphone pendant une vraie navigation, 10 m pendant l'essai. */
    @Volatile private var precisionEssai: Float? = null
    private var dernierEtat = 0L
    private const val INTERVALLE_ETAT_MS = 15_000L

    private fun envoyerEtat() {
        val ctx = appli
        val p = precisionEssai ?: (ctx?.let { EtatTelephone.precisionRecente(it) } ?: EtatTelephone.PRECISION_DEMO.toFloat())
        Liaison.envoyerEtatTelephone(p)
        dernierEtat = SystemClock.elapsedRealtime()
    }

    /** V47 : vrai pendant que le scooter montre « tout droit » parce que la manœuvre est loin (plus de 500 m, V48). */
    @Volatile private var montreLoin: Boolean? = null

    private fun montrer(consigne: Guidage.Etape, journaliser: Boolean): Boolean {
        if (!Liaison.connecte()) {
            ouverte = false
            return false
        }
        // V50 : le scooter a redémarré depuis l'ouverture (nouvelle prise de contact) : la page est à rouvrir.
        if (ouverte && liaisonOuverte != Liaison.numeroLiaison) ouverte = false
        if (!ouverte && !ouvrir()) return false
        if (SystemClock.elapsedRealtime() - dernierEtat >= INTERVALLE_ETAT_MS) envoyerEtat()
        // V47 : loin de la manœuvre, « tout droit » (comme l'appli d'origine) ; elle apparaît à 500 m (V48).
        val e = Guidage.etapeAffichee(consigne)
        val loin = e != consigne
        val journal = journaliser || loin != montreLoin
        if (montreLoin == true && !loin) {
            Liaison.journal("Guidage : à " + Guidage.distanceLisible(Guidage.VIRAGE_VISIBLE_M) + " de la manœuvre, je l'affiche.")
        }
        montreLoin = loin
        var id = e.dessin?.let { imageDessin(it) } ?: 0
        if (id == 0 && e.dessin != null && !pngRefuse && codeRefusDessin == Transfert.REPONSE_DONNEES_INCORRECTES) {
            pngRefuse = true
            Liaison.journal("Guidage : images PNG refusées, on passe aux images JPEG.")
            id = imageDessin(e.dessin)
        }
        // Sans dessin de Google Maps (ou s'il n'a pas pu partir) : nos flèches.
        val nom = if (id == 0) Guidage.nomImage(e) else null
        if (nom != null && Guidage.idImage(nom) > 0) {
            id = image(nom)
            if (id == 0 && !pngRefuse && dernierCodeRefus == Transfert.REPONSE_DONNEES_INCORRECTES) {
                // Le scooter n'a pas aimé le PNG : on passe aux copies JPEG (acceptées en V38).
                pngRefuse = true
                Liaison.journal("Guidage : images PNG refusées, on passe aux images JPEG.")
                id = image(nom)
            }
        }
        val rue = Guidage.rueSuivante(e.consigne)
        val idRue = if (rue != null) imageRue(rue) else 0
        // V46 : la rue où l'on roule (bas de l'écran 1) et le mode nuit, d'après la position du téléphone.
        val ctx = appli
        if (ctx != null) RueActuelle.actualiser(ctx)
        val actuelle = RueActuelle.nom
        val idActuelle = if (actuelle != null && actuelle != rue) imageRueActuelle(actuelle) else 0
        val nuit = ctx != null && RueActuelle.nuit(ctx)
        if (nuit != nuitEnvoyee) {
            nuitEnvoyee = nuit
            Liaison.journal("Guidage : affichage " + (if (nuit) "de nuit" else "de jour") + " (soleil " + (if (nuit) "couché" else "levé") + ").")
        }
        attendreLienLibre(2000)
        val ok = Liaison.envoyerGuidage(e, journal, id, idRue, idResume, idActuelle, nuit)
        // L'écran « Destination » : au plus toutes les 30 s, et seulement s'il a changé.
        val contenu = nouveauResume(e, nuit)
        // V45 : jamais si une nouvelle consigne attend (la flèche passe avant l'écran Destination).
        if (aMontrer == null && contenu != contenuResume &&
            (idResume == 0 || SystemClock.elapsedRealtime() - dernierResume >= INTERVALLE_RESUME_MS)
        ) {
            if (imageResume(contenu)) {
                attendreLienLibre(3000)
                Liaison.envoyerGuidage(e, false, id, idRue, idResume, idActuelle, nuit)
            }
        }
        return ok
    }

    /** V49 : le contenu de l'écran « Destination » (heure, temps, distance, météo, batterie, avancement, nuit). */
    private fun nouveauResume(e: Guidage.Etape, nuit: Boolean): Guidage.Resume {
        val t = Guidage.trajet(e.reste)
        val d = MeteoEnvoi.derniere
        val maintenant = if (d != null && System.currentTimeMillis() - MeteoEnvoi.derniereHeure < METEO_VIEILLE_MS) d.maintenant else null
        val batterie = appli?.let { EtatTelephone.batterie(it) }
        val resteM = t.distance?.let { Guidage.distance(it) }
        val depart = departM
        if (resteM != null && (depart == null || resteM > depart)) departM = resteM
        return Guidage.resume(
            t, maintenant?.let { it.tempC.roundToInt().toString() + "°" }, maintenant?.ciel, batterie,
            Guidage.avancement(resteM, departM), nuit,
        )
    }

    /** Image du nom de la prochaine rue (envoyée si besoin) : son numéro, ou 0. */
    private fun imageRue(nom: String): Int {
        rues[nom]?.let { return it }
        if (refusExtras >= REFUS_EXTRAS_MAX) return 0
        val octets = try {
            GuidageDessin.rue(nom, pngRefuse)
        } catch (t: Throwable) {
            Liaison.journal("Guidage : nom de rue non dessiné (" + t.javaClass.simpleName + ").")
            return 0
        }
        val places = Guidage.PLAGE_RUES.last - Guidage.PLAGE_RUES.first + 1
        val n = Guidage.PLAGE_RUES.first + prochaineRue
        prochaineRue = (prochaineRue + 1) % places
        rues.entries.removeAll { it.value == n }
        if (!liberer(n)) return 0
        if (!envoyerExtra(n, "rue." + (if (pngRefuse) "jpg" else "png"), octets)) return 0
        rues[nom] = n
        return n
    }

    /** V46 : image du nom de la rue où l'on roule (envoyée si besoin) : son numéro, ou 0. */
    private fun imageRueActuelle(nom: String): Int {
        ruesActuelles[nom]?.let { return it }
        if (refusExtras >= REFUS_EXTRAS_MAX) return 0
        val octets = try {
            GuidageDessin.rueActuelle(nom, pngRefuse)
        } catch (t: Throwable) {
            Liaison.journal("Guidage : rue actuelle non dessinée (" + t.javaClass.simpleName + ").")
            return 0
        }
        val places = Guidage.PLAGE_RUES_ACTUELLES.last - Guidage.PLAGE_RUES_ACTUELLES.first + 1
        val n = Guidage.PLAGE_RUES_ACTUELLES.first + prochaineRueActuelle
        prochaineRueActuelle = (prochaineRueActuelle + 1) % places
        ruesActuelles.entries.removeAll { it.value == n }
        if (!liberer(n)) return 0
        if (!envoyerExtra(n, "rue-actuelle." + (if (pngRefuse) "jpg" else "png"), octets)) return 0
        ruesActuelles[nom] = n
        return n
    }

    /** Envoie un nouvel écran « Destination » ; vrai s'il est accepté (son numéro est alors dans [idResume]). */
    private fun imageResume(contenu: Guidage.Resume): Boolean {
        if (refusExtras >= REFUS_EXTRAS_MAX) return false
        val octets = try {
            GuidageDessin.resume(contenu)
        } catch (t: Throwable) {
            Liaison.journal("Guidage : écran Destination non dessiné (" + t.javaClass.simpleName + ").")
            return false
        }
        val places = Guidage.PLAGE_RESUMES.last - Guidage.PLAGE_RESUMES.first + 1
        val n = Guidage.PLAGE_RESUMES.first + prochainResume
        prochainResume = (prochainResume + 1) % places
        dernierResume = SystemClock.elapsedRealtime()
        if (!liberer(n)) return false
        if (!envoyerExtra(n, "destination.jpg", octets)) return false
        idResume = n
        contenuResume = contenu
        return true
    }

    private fun envoyerExtra(n: Int, nom: String, octets: ByteArray): Boolean {
        envoiExtra = true
        try {
            return envoyerImage(n, nom, octets)
        } finally {
            envoiExtra = false
        }
    }

    /** L'image de la flèche sur le scooter (envoyée si besoin) : son numéro, ou 0 si elle n'a pas pu partir. */
    private fun image(nom: String): Int {
        val jpeg = pngRefuse
        val n = Guidage.idImage(nom) + (if (jpeg) Guidage.DECALAGE_JPEG else 0)
        if (n in imagesSurScooter) return n
        if (refus >= REFUS_MAX) return 0
        val octets = lireImage(nom, if (jpeg) "jpg" else "png") ?: return 0
        if (!envoyerImage(n, "$nom." + (if (jpeg) "jpg" else "png"), octets)) return 0
        imagesSurScooter.add(n)
        return n
    }

    private fun lireImage(nom: String, extension: String): ByteArray? {
        val ctx = appli ?: return null
        return try {
            // V49 : flèche habillée (relief, contour, ombre), l'ancienne flèche plate en secours.
            GuidageDessin.fleche(ctx, nom, extension == "jpg")
        } catch (t: Throwable) {
            Liaison.journal("Guidage : image « $nom.$extension » introuvable dans l'appli.")
            null
        }
    }

    /** Attend qu'il n'y ait plus de message en attente d'accusé (au plus `ms`). */
    private fun attendreLienLibre(ms: Long) {
        val fin = SystemClock.elapsedRealtime() + ms
        while (!Liaison.lienLibre() && SystemClock.elapsedRealtime() < fin) Thread.sleep(50)
    }

    /** Attend une réponse du scooter à la commande `id` (au plus `ms`) ; les autres réponses sont laissées de côté. */
    private fun attendre(id: Int, ms: Long, accepte: (Protocol.Command) -> Boolean = { true }): Protocol.Command? {
        val fin = SystemClock.elapsedRealtime() + ms
        while (true) {
            val reste = fin - SystemClock.elapsedRealtime()
            if (reste <= 0) return null
            val c = reponses.poll(reste, TimeUnit.MILLISECONDS) ?: return null
            if (c.id == id && accepte(c)) return c
        }
    }

    private fun ouvrir(): Boolean {
        ui.removeCallbacks(entretien)
        Liaison.ecouteTransfert = { c -> if (!surReponseSuite(c)) reponses.offer(c) }
        reponses.clear()
        imagesSurScooter.clear()
        refus = 0
        dernierCodeRefus = 0
        rues.clear()
        prochaineRue = 0
        ruesActuelles.clear()
        prochaineRueActuelle = 0
        occupees.clear()
        nuitEnvoyee = null
        montreLoin = null
        RueActuelle.oublier()
        dessins.clear()
        refusDessins = 0
        prochainResume = 0
        idResume = 0
        contenuResume = null
        departM = null
        dernierResume = 0L
        refusExtras = 0
        relireMeteo()
        // V36 : d'abord dire au scooter que le GPS du téléphone capte et que les cartes sont disponibles.
        envoyerEtat()
        Thread.sleep(500)
        tacheOuverte = nouvelleTache()
        if (!Liaison.envoyerOuvertureGuidage(tacheOuverte, Guidage.Ouverture.DEBUT)) return false
        val t = tacheOuverte
        val r = attendre(Transfert.CMD_NEGOCIATION, ATTENTE_OUVERTURE_MS) { Transfert.lireNegociation(it.data)?.tache == t }
        if (r == null) {
            Liaison.journal("Guidage : pas de réponse à l'ouverture de la page navigation ; on continue quand même.")
        } else {
            val code = Transfert.codeReponse(r)
            if (code != Transfert.REPONSE_REUSSI) {
                Liaison.journal("Guidage : le scooter refuse d'ouvrir la page navigation (" + Transfert.nomReponse(code) + ").")
                return false
            }
            Liaison.journal("Guidage : page navigation ouverte.")
        }
        ouverte = true
        liaisonOuverte = Liaison.numeroLiaison
        // V50 : « suite » toutes les 10 s, sinon le scooter ferme la page dès qu'on affiche un autre écran.
        ui.postDelayed(entretien, INTERVALLE_SUITE_MS)
        return true
    }

    /** Météo pour l'écran Destination : relue en arrière-plan si elle a plus de 30 minutes (sans rien envoyer au scooter). */
    private fun relireMeteo() {
        val ctx = appli ?: return
        if (MeteoEnvoi.derniere != null && System.currentTimeMillis() - MeteoEnvoi.derniereHeure < METEO_A_RELIRE_MS) return
        Thread {
            try {
                MeteoEnvoi.actualiser(ctx, envoyer = false, positionFraiche = false)
            } catch (t: Throwable) {
                // sans météo, l'écran Destination affiche « – »
            }
        }.start()
    }

    private fun fermer() {
        ui.removeCallbacks(entretien)
        if (!ouverte) return
        ouverte = false
        if (Liaison.connecte()) Liaison.envoyerOuvertureGuidage(tacheOuverte, Guidage.Ouverture.FIN)
        imagesSurScooter.clear()
    }

    private fun refuser(message: String, code: Int = 0): Boolean {
        if (envoiDessin) {
            refusDessins++
            codeRefusDessin = code
            Liaison.journal("Guidage : $message" + (if (refusDessins >= REFUS_DESSINS_MAX) " On continue avec nos flèches." else ""))
            return false
        }
        if (envoiExtra) {
            refusExtras++
            Liaison.journal("Guidage : $message" + (if (refusExtras >= REFUS_EXTRAS_MAX) " On continue sans noms de rues ni écran Destination." else ""))
            return false
        }
        dernierCodeRefus = code
        refus++
        etatImages = message
        Liaison.journal("Guidage : $message" + (if (refus >= REFUS_MAX) " On continue sans image." else ""))
        return false
    }

    /**
     * V46 : efface l'image `n` du scooter si elle y est (comme l'appli d'origine avant de réutiliser un numéro).
     * Vrai si la place est libre.
     */
    private fun liberer(n: Int): Boolean = n !in occupees || effacerImage(n)

    /** V46 : contrôle 0B « supprimer » pour l'image `n`, puis attente de la réponse (réussi ou introuvable : place libre). */
    private fun effacerImage(n: Int): Boolean {
        val tache = tacheOuverte
        attendreLienLibre(3000)
        if (!Liaison.envoyerImageGuidage(
                Transfert.CMD_CONTROLE,
                Guidage.controleEffacer(tache, nouveauTransfert(), n),
                "Guidage : effacer l'image $n",
            )
        ) {
            Liaison.journal("Guidage : image $n non effacée (liaison occupée).")
            return false
        }
        val r = attendre(Transfert.CMD_CONTROLE, ATTENTE_REPONSE_MS) { Transfert.lireControle(it.data)?.tache == tache }
        if (r == null) {
            Liaison.journal("Guidage : pas de réponse du scooter à l'effacement de l'image $n.")
            return false
        }
        val code = Transfert.codeReponse(r)
        if (code != Transfert.REPONSE_REUSSI && code != Transfert.REPONSE_INTROUVABLE) {
            Liaison.journal("Guidage : effacement de l'image $n refusé (" + Transfert.nomReponse(code) + ").")
            return false
        }
        occupees.remove(n)
        imagesSurScooter.remove(n)
        Liaison.journal("Guidage : image $n effacée sur le scooter.")
        return true
    }

    /**
     * Envoie une image dans la tâche navigation ouverte : contrôle « envoyer », données, contrôle « terminer ».
     * V46 : si le scooter répond « existe déjà », l'ancienne image est effacée et l'envoi recommencé une fois.
     */
    private fun envoyerImage(n: Int, nom: String, octets: ByteArray, reessai: Boolean = true): Boolean {
        val tache = tacheOuverte
        var transfert = nouveauTransfert()
        Liaison.journal("Guidage : envoi de l'image $n (« $nom », " + octets.size + " octets)…")
        attendreLienLibre(3000)
        if (!Liaison.envoyerImageGuidage(
                Transfert.CMD_CONTROLE,
                Guidage.controleImage(tache, Guidage.IMAGE_ENVOYER, transfert, n, octets),
                "Guidage : image $n",
            )
        ) {
            return refuser("image $n non envoyée (liaison occupée).")
        }
        val r1 = attendre(Transfert.CMD_CONTROLE, ATTENTE_REPONSE_MS) { Transfert.lireControle(it.data)?.tache == tache }
            ?: return refuser("pas de réponse du scooter pour l'image $n.")
        val code1 = Transfert.codeReponse(r1)
        if (code1 == Transfert.REPONSE_EXISTE_DEJA && reessai) {
            // V46 : une ancienne image porte encore ce numéro (autre navigation, ou place mal libérée) : on l'efface et on renvoie.
            Liaison.journal("Guidage : une ancienne image porte déjà le numéro $n : je l'efface.")
            occupees.add(n)
            if (effacerImage(n)) return envoyerImage(n, nom, octets, false)
        }
        if (code1 != Transfert.REPONSE_REUSSI) return refuser("image $n refusée au début (" + Transfert.nomReponse(code1) + ").", code1)
        val c1 = Transfert.lireControle(r1.data)
        if (c1 != null && c1.idFichier > 0) transfert = c1.idFichier
        var position = if (c1 != null && c1.recu in 0..octets.size) c1.recu else 0
        while (position < octets.size) {
            attendreLienLibre(5000)
            val fin = minOf(position + Transfert.MORCEAU, octets.size)
            if (!Liaison.envoyerImageGuidage(
                    Transfert.CMD_DONNEES,
                    Guidage.donneesImage(tache, transfert, octets, position, fin),
                    "Guidage : image $n, données",
                )
            ) {
                return refuser("image $n coupée (liaison occupée).")
            }
            position = fin
        }
        attendreLienLibre(5000)
        // Une erreur sur les données arrive en réponse 0x0D.
        reponses.firstOrNull { it.id == Transfert.CMD_DONNEES && Transfert.codeReponse(it) != Transfert.REPONSE_REUSSI }?.let {
            return refuser("données de l'image $n refusées (" + Transfert.nomReponse(Transfert.codeReponse(it)) + ").")
        }
        Liaison.envoyerImageGuidage(
            Transfert.CMD_CONTROLE,
            Guidage.controleImage(tache, Guidage.IMAGE_TERMINER, transfert, n, octets),
            "Guidage : image $n terminée",
        )
        val r2 = attendre(Transfert.CMD_CONTROLE, ATTENTE_REPONSE_MS) { Transfert.lireControle(it.data)?.tache == tache }
            ?: return refuser("pas de réponse du scooter à la fin de l'image $n.")
        val code2 = Transfert.codeReponse(r2)
        if (code2 != Transfert.REPONSE_REUSSI) return refuser("image $n refusée à la fin (" + Transfert.nomReponse(code2) + ").", code2)
        if (!envoiExtra) etatImages = "image $n acceptée par le scooter"
        Liaison.journal("Guidage : image $n acceptée par le scooter.")
        occupees.add(n)
        return true
    }

    // ------------------------------------------------------------------ essai

    /**
     * Bouton d'essai : ouvre la page navigation du scooter, montre les principales flèches (5 s chacune, avec leur image),
     * puis la ferme. `etape` est appelé (sur le fil principal) à chaque flèche, `fini` à la fin.
     */
    fun essai(ctx: Context, etape: (Guidage.Etape) -> Unit, fini: (String) -> Unit) {
        appli = ctx.applicationContext
        if (essaiEnCours) {
            fini("Un essai est déjà en cours.")
            return
        }
        if (enCours) {
            fini("Une navigation Google Maps est en cours : arrêtez-la d'abord.")
            return
        }
        if (!Liaison.connecte()) {
            fini("Connectez d'abord le scooter (écran principal).")
            return
        }
        essaiEnCours = true
        etatImages = ""
        precisionEssai = EtatTelephone.PRECISION_DEMO.toFloat()
        fil.execute {
            var message = "Essai terminé."
            try {
                val etapes = Guidage.etapesEssai()
                Liaison.journal("Guidage : essai des flèches en images (" + etapes.size + " flèches, 5 s chacune).")
                ouverte = false
                if (!ouvrir()) {
                    message = "Le scooter n'a pas ouvert sa page navigation (voir le journal)."
                } else {
                    for (e in etapes) {
                        if (!Liaison.connecte()) {
                            message = "Essai arrêté : le scooter s'est déconnecté."
                            break
                        }
                        ui.post { etape(e) }
                        montrer(e, true)
                        Thread.sleep(ESSAI_PAR_ETAPE_MS)
                    }
                    fermer()
                }
                Liaison.journal("Guidage : essai terminé.")
            } catch (e: InterruptedException) {
                message = "Essai interrompu."
            } catch (t: Throwable) {
                message = "Essai arrêté (erreur " + t.javaClass.simpleName + ")."
                Liaison.journal("Guidage : $message")
            } finally {
                essaiEnCours = false
                precisionEssai = null
                val m = message
                ui.post { fini(m) }
            }
        }
    }
}
