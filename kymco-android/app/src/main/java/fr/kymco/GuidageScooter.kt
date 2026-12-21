package fr.kymco

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Le lien entre Google Maps et l'écran du scooter : `NotifService` passe ici chaque notification de navigation de
 * Google Maps ; on la lit ([Guidage.lire]) puis, sur un fil à part (il faut attendre les réponses du scooter) :
 * 1. on ouvre la page navigation du scooter (négociation 0x0A, réponse en ~9 s constatée le 21/12/2026) ;
 * 2. on envoie l'image de la flèche si elle n'est pas déjà sur le scooter (0x0B, 0x0D, 0x0B) (V35) ;
 * 3. on envoie la consigne 0x08 qui cite le numéro de l'image.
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

    // Seulement sur le fil du guidage.
    @Volatile private var ouverte = false
    private var tacheOuverte = 0
    private var compteurTache = 0
    private var compteurTransfert = 0
    private val imagesSurScooter = HashSet<Int>()
    private var refus = 0

    private fun nouvelleTache(): Int {
        compteurTache = (compteurTache % 0x0FFF) + 1
        return 0x4000 + compteurTache
    }

    private fun nouveauTransfert(): Int {
        compteurTransfert = (compteurTransfert % 0x7FFF) + 1
        return compteurTransfert
    }

    /** Une notification de navigation de Google Maps vient d'arriver ou de changer (fil principal). */
    fun surNotification(ctx: Context, titre: String?, texte: String?, sousTexte: String?) {
        appli = ctx.applicationContext
        if (!Reglages.guidage(ctx) || essaiEnCours) return
        val maintenant = SystemClock.elapsedRealtime()
        if (!enCours) {
            enCours = true
            envoyee = null
            illisibleSignale = false
            Liaison.journal("Guidage : Google Maps a démarré une navigation.")
        }
        val e = Guidage.lire(titre, texte, sousTexte)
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
        if (!Liaison.connecte() || !e.fleche.montrable) return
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
                montrer(e, avant == null || avant.fleche != e.fleche || avant.consigne != e.consigne || avant.sortie != e.sortie)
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

    /** La notification de navigation de Google Maps a disparu : navigation finie, on ferme la page navigation. */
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

    private fun montrer(e: Guidage.Etape, journaliser: Boolean): Boolean {
        if (!Liaison.connecte()) {
            ouverte = false
            return false
        }
        if (!ouverte && !ouvrir()) return false
        if (SystemClock.elapsedRealtime() - dernierEtat >= INTERVALLE_ETAT_MS) envoyerEtat()
        var id = 0
        val nom = Guidage.nomImage(e)
        if (nom != null && Guidage.idImage(nom) > 0) {
            id = image(nom)
            if (id == 0 && !pngRefuse && dernierCodeRefus == Transfert.REPONSE_DONNEES_INCORRECTES) {
                // Le scooter n'a pas aimé le PNG : on passe aux copies JPEG (acceptées en V38).
                pngRefuse = true
                Liaison.journal("Guidage : images PNG refusées, on passe aux images JPEG.")
                id = image(nom)
            }
        }
        return Liaison.envoyerGuidage(e, journaliser, id)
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
            ctx.assets.open("guidage/$nom.$extension").use { it.readBytes() }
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
        Liaison.ecouteTransfert = { c -> reponses.offer(c) }
        reponses.clear()
        imagesSurScooter.clear()
        refus = 0
        dernierCodeRefus = 0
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
        return true
    }

    private fun fermer() {
        if (!ouverte) return
        ouverte = false
        if (Liaison.connecte()) Liaison.envoyerOuvertureGuidage(tacheOuverte, Guidage.Ouverture.FIN)
        imagesSurScooter.clear()
    }

    private fun refuser(message: String, code: Int = 0): Boolean {
        dernierCodeRefus = code
        refus++
        etatImages = message
        Liaison.journal("Guidage : $message" + (if (refus >= REFUS_MAX) " On continue sans image." else ""))
        return false
    }

    /** Envoie une image de flèche dans la tâche navigation ouverte : contrôle « envoyer », données, contrôle « terminer ». */
    private fun envoyerImage(n: Int, nom: String, octets: ByteArray): Boolean {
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
        etatImages = "image $n acceptée par le scooter"
        Liaison.journal("Guidage : image $n acceptée par le scooter.")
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
