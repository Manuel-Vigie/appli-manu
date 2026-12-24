package fr.kymco

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * La liaison Bluetooth avec le tableau de bord, hors de tout écran : elle continue quand l'appli est fermée ou le téléphone verrouillé
 * (le petit service [LiaisonService] la garde en vie). Les écrans, les appels et les notifications s'en servent.
 *
 * Règles apprises sur un vrai CV3 (voir PROTOCOLE.md) :
 *  - « Compatible » doit être le tout premier message, sinon le tableau de bord n'écoute plus ;
 *  - un message de lecture toutes les 10 s garde la liaison ouverte (comme l'appli d'origine).
 */
object Liaison {
    /** Ce qu'un écran veut savoir ; un seul écran à la fois écoute. Tous les appels arrivent sur le fil principal. */
    interface Ecoute {
        fun etatChange(e: EtatCockpit)
        fun compteursChanges(envoyes: Int, recus: Int)
        fun impulsion(fort: Boolean)
        fun journalChange()
    }

    private const val INTERVALLE_GARDE_MS = 10_000L
    private const val GARDE_VISIBLES = 3
    private const val INTERVALLE_METEO_MS = 20L * 60L * 1000L
    private const val RETENTE_METEO_MS = 5L * 60L * 1000L
    private const val DELAI_METEO_MS = 8_000L

    private val spp: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val ui = Handler(Looper.getMainLooper())
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val lignes = ArrayList<String>()

    private var ctx: Context? = null

    @Volatile var ecoute: Ecoute? = null
    @Volatile var etat: EtatCockpit = EtatCockpit.HORS_LIGNE
        private set
    @Volatile var tx = 0
        private set
    @Volatile var rx = 0
        private set

    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var link: SequenceLink? = null
    @Volatile private var accueil: Accueil? = null
    @Volatile private var busy = false
    @Volatile private var voulu = false

    /** Vrai pendant un essai de la veille (connexion automatique) : on n'écrit rien au journal et on ne montre rien tant que ça échoue. */
    @Volatile private var silencieux = false

    /** Dernière fois (SystemClock.elapsedRealtime) où quelqu'un a demandé la déconnexion : la veille attend un peu avant de reconnecter. -1 = jamais. */
    @Volatile var derniereDeconnexionVoulue = -1L
        private set
    @Volatile private var compatible = false
    @Volatile private var pret = false
    @Volatile private var gardeCompte = 0
    @Volatile private var prochaineGarde = 0L
    @Volatile private var dernierAvertissement = 0L
    @Volatile private var prochaineMeteo = 0L
    @Volatile private var meteoEnCours = false
    @Volatile private var messageMeteoEnvoye = false
    @Volatile private var envoi: EnvoiCreation? = null
    private val suiviAlertes = SuiviAlertes()

    /** Dernier état lu sur le scooter (batterie, moteur, pneus), l'heure (horloge du téléphone) et les alertes qui en découlent. */
    @Volatile var etatScooter: EtatScooter? = null
        private set
    @Volatile var etatScooterHeure: Long = 0L
        private set
    @Volatile var alertesActives: List<Alerte> = emptyList()
        private set

    /** Dernier envoi de page (ou retour à l'écran d'origine) : résultat et phrase simple, pour l'écran « Météo ». */
    @Volatile var envoiMessage: String = ""
    @Volatile var envoiResultat: EnvoiCreation.Resultat? = null

    fun init(contexte: Context) {
        if (ctx == null) ctx = contexte.applicationContext
    }

    // ------------------------------------------------------------------------------ Journal

    fun journal(msg: String) {
        synchronized(lignes) {
            lignes.add(timeFmt.format(Date()) + "  " + msg)
            if (lignes.size > 3000) lignes.subList(0, 1000).clear()
        }
        ui.removeCallbacks(notifierJournal)
        ui.postDelayed(notifierJournal, 100)
    }

    private val notifierJournal = Runnable { ecoute?.journalChange() }

    fun journalVide(): Boolean = synchronized(lignes) { lignes.isEmpty() }

    fun dernieresLignes(n: Int): List<String> = synchronized(lignes) { ArrayList(lignes.takeLast(n)) }

    fun texteJournal(): String = synchronized(lignes) {
        val sb = StringBuilder()
        var i = lignes.size - 1
        while (i >= 0 && sb.length < 60_000) {
            sb.insert(0, lignes[i] + "\n")
            i--
        }
        sb.toString()
    }

    // ------------------------------------------------------------------------------ État

    private fun changerEtat(e: EtatCockpit) {
        etat = e
        ui.post { ecoute?.etatChange(e) }
    }

    private fun majCompteurs() {
        val a = tx
        val b = rx
        ui.post { ecoute?.compteursChanges(a, b) }
    }

    private fun impulsion(fort: Boolean) {
        ui.post { ecoute?.impulsion(fort) }
    }

    /** Vrai quand le tableau de bord a répondu à la prise de contact : on peut lui envoyer des messages. */
    fun connecte(): Boolean = link != null && accueil?.etat == Accueil.Etat.FINI

    fun enCours(): Boolean = busy

    // ------------------------------------------------------------------------------ Connexion

    /**
     * `discret` : essai de la veille (connexion automatique). Rien n'est écrit ni montré tant que le scooter ne répond pas ;
     * le service de liaison ne démarre qu'une fois la connexion faite.
     */
    fun connecter(dev: BluetoothDevice, discret: Boolean = false): Boolean {
        if (busy) {
            if (!discret) journal("Déjà connecté ou connexion en cours.")
            return false
        }
        busy = true
        voulu = false
        silencieux = discret
        compatible = false
        pret = false
        gardeCompte = 0
        tx = 0
        rx = 0
        majCompteurs()
        if (!discret) {
            changerEtat(EtatCockpit.CONNEXION)
            demarrerService()
        }
        ui.removeCallbacks(ticker)
        ui.postDelayed(ticker, 500)
        Thread { lancerConnexion(dev) }.start()
        return true
    }

    private fun demarrerService() {
        val c = ctx ?: return
        try {
            c.startForegroundService(Intent(c, LiaisonService::class.java))
        } catch (e: Exception) {
            journal("La liaison ne pourra pas rester ouverte écran éteint : " + e.javaClass.simpleName)
        }
    }

    private fun arreterService() {
        val c = ctx ?: return
        try {
            c.stopService(Intent(c, LiaisonService::class.java))
        } catch (e: Exception) {
            // rien à arrêter
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            val maintenant = SystemClock.elapsedRealtime()
            accueil?.tick(maintenant)
            link?.tick(maintenant)
            envoi?.pomper(maintenant)
            garder(maintenant)
            meteoSiBesoin(maintenant)
            if (busy) ui.postDelayed(this, 500)
        }
    }

    /** Un message de lecture toutes les 10 s : comme l'appli d'origine, ça garde la liaison ouverte. */
    private fun garder(maintenant: Long) {
        if (!pret || maintenant < prochaineGarde) return
        prochaineGarde = maintenant + INTERVALLE_GARDE_MS
        gardeCompte += 1
        val visible = gardeCompte <= GARDE_VISIBLES
        envoyer(
            "Garder la liaison", Protocol.CMD_GET_LATEST_STATUS, Protocol.ATTR_READ, ByteArray(0),
            if (visible) SequenceLink.Journal.NORMAL else SequenceLink.Journal.DISCRET, false,
        )
        if (gardeCompte == GARDE_VISIBLES) {
            journal("Garde-liaison : un message de lecture toutes les 10 s ; on ne l'écrit plus ici sauf problème.")
        } else if (gardeCompte % 30 == 0) {
            journal("Garde-liaison : " + gardeCompte + " échanges envoyés.")
        }
    }

    /**
     * Météo sur le tableau de bord : un peu après la prise de contact, puis toutes les 20 minutes
     * (5 minutes plus tard si Internet manquait). Désactivable dans l'écran « Météo ».
     */
    private fun meteoSiBesoin(maintenant: Long) {
        val c = ctx ?: return
        if (!pret || meteoEnCours || maintenant < prochaineMeteo) return
        if (envoiEnCours()) {
            // Pas de météo automatique pendant l'envoi d'une page : on ne mélange rien.
            prochaineMeteo = maintenant + 30_000L
            return
        }
        if (!Reglages.meteoAuto(c)) {
            prochaineMeteo = maintenant + 60_000L
            return
        }
        meteoEnCours = true
        Thread {
            try {
                // Message écrit : le complet (lieu, heures suivantes) une fois par connexion, ensuite le court « Météo à jour ».
                val type = when {
                    !Reglages.meteoMessage(c) -> MeteoEnvoi.MSG_AUCUN
                    !messageMeteoEnvoye -> MeteoEnvoi.MSG_COMPLET
                    else -> MeteoEnvoi.MSG_MISE_A_JOUR
                }
                val r = MeteoEnvoi.actualiser(c, true, true, type)
                if (type == MeteoEnvoi.MSG_COMPLET && r.messageEnvoye) messageMeteoEnvoye = true
                if (Reglages.meteoNotifTel(c)) NotifMeteo.montrer(c, r)
                prochaineMeteo = SystemClock.elapsedRealtime() + (if (r.envoyee) INTERVALLE_METEO_MS else RETENTE_METEO_MS)
                if (!r.envoyee) journal("Météo non envoyée : " + r.message)
            } catch (e: Exception) {
                prochaineMeteo = SystemClock.elapsedRealtime() + RETENTE_METEO_MS
                journal("Météo non envoyée (" + e.javaClass.simpleName + ").")
                if (Reglages.meteoNotifTel(c)) NotifMeteo.montrer(c, "Météo non mise à jour", "Erreur : " + e.javaClass.simpleName)
            } finally {
                meteoEnCours = false
            }
        }.start()
    }

    /**
     * Le scooter répond à chaque message de garde (toutes les 10 s) avec son état : batterie, moteur, pneus.
     * On le garde pour l'écran « Infos du scooter » et on regarde s'il y a quelque chose à signaler.
     */
    private fun traiterEtat(c: Protocol.Command) {
        if (c.statut != 0) return
        val e = EtatScooter.depuis(c.data) ?: return
        etatScooter = e
        etatScooterHeure = System.currentTimeMillis()
        val contexte = ctx ?: return
        suivreKm(contexte, e)
        try {
            val actives = ArrayList(Alertes.evaluer(e))
            actives.addAll(Alertes.entretien(CarnetStore.charger(contexte), java.time.LocalDate.now()))
            alertesActives = actives
            val aDire = suiviAlertes.mettreAJour(actives, SystemClock.elapsedRealtime())
            if (aDire.isNotEmpty()) ui.post { annoncer(contexte, aDire) }
        } catch (ex: Exception) {
            journal("Alertes : lecture impossible (" + ex.javaClass.simpleName + ").")
        }
    }

    /** Dernier résultat d'auto-vérification reçu du scooter, et quand ; `diagnosticDemande` : quand on l'a demandé (0 = jamais). */
    @Volatile var diagnostic: ResultatDiagnostic? = null
        private set
    @Volatile var diagnosticHeure: Long = 0L
        private set
    @Volatile var diagnosticDemande: Long = 0L
        private set

    /** Demande l'auto-vérification au scooter (lecture, sans données). Faux si on ne peut pas l'envoyer maintenant. */
    fun demanderDiagnostic(): Boolean {
        if (envoi?.enCours() == true) return false
        val ok = envoyer("Diagnostic du scooter", Protocol.CMD_GET_DIAGNOSTIC_RESULT, Protocol.ATTR_READ, ByteArray(0))
        diagnosticDemande = if (ok) System.currentTimeMillis() else 0L
        return ok
    }

    private fun traiterDiagnostic(c: Protocol.Command) {
        val code = Transfert.codeReponse(c)
        if (code != 0) {
            journal("Diagnostic : le scooter répond « " + Transfert.nomReponse(code) + " » (code " + code + ").")
            return
        }
        val r = ResultatDiagnostic.depuis(c.data)
        if (r == null) {
            journal("Diagnostic : réponse trop courte (" + c.data.size + " octets).")
            return
        }
        diagnostic = r
        diagnosticHeure = System.currentTimeMillis()
        journal("Diagnostic : " + r.parties.joinToString(" ; ") { it.nom + " = " + it.brut })
    }

    private var suiviKm: SuiviKm? = null

    private fun suiviKmCharge(contexte: Context): SuiviKm = suiviKm ?: SuiviKmStore.charger(contexte).also { suiviKm = it }

    /** Ajoute au compteur du carnet les km dont les trajets A et B du scooter ont avancé depuis le dernier relevé. */
    private fun suivreKm(contexte: Context, e: EtatScooter) {
        try {
            val s = suiviKmCharge(contexte)
            val ajout = s.relever(e.tripA, e.tripB)
            SuiviKmStore.sauver(contexte, s)
            if (ajout > 0) {
                val km = CarnetStore.ajouterKm(contexte, ajout)
                if (km != null) {
                    journal("Compteur du carnet : +" + ajout + " km (trajets du scooter), maintenant " + km + " km.")
                } else {
                    journal("Compteur du carnet : " + ajout + " km roulés, mais le compteur n'est pas encore réglé (Entretien, touchez le compteur).")
                }
            }
        } catch (ex: Exception) {
            journal("Compteur du carnet : mise à jour impossible (" + ex.javaClass.simpleName + ").")
        }
    }

    /** Le compteur vient d'être réglé à la main : les prochains km se comptent à partir de maintenant. */
    fun recalerKm(contexte: Context) {
        val s = suiviKmCharge(contexte)
        val e = etatScooter
        if (e != null && System.currentTimeMillis() - etatScooterHeure < 60_000L) s.recalerSur(e.tripA, e.tripB) else s.recalerAuProchainReleve()
        SuiviKmStore.sauver(contexte, s)
    }

    /** Dit les alertes : notification du téléphone et, si l'alerte le demande (pas les simples infos, sauf l'entretien), message sur le tableau de bord. */
    private fun annoncer(c: Context, liste: List<Alerte>) {
        for (a in liste) {
            journal("Alerte : " + a.titre)
            if (Reglages.alertesTel(c)) NotifAlertes.montrer(c, a)
            if (a.surScooter && Reglages.alertesScooter(c)) {
                val (idAppli, nomAppli) = Alertes.appliPourTableau(a)
                envoyerNotificationAppli(idAppli, nomAppli, Messages.couper(a.tableau, Messages.MAX_TEXTE))
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun lancerConnexion(dev: BluetoothDevice) {
        var s: BluetoothSocket? = null
        var connecte = false
        var debutLiaison = 0L
        val writer = Executors.newSingleThreadExecutor()
        try {
            if (!silencieux) journal("Connexion à « " + dev.name + " »… (jusqu'à 15 secondes)")
            val sock = dev.createRfcommSocketToServiceRecord(spp)
            s = sock
            socket = sock
            sock.connect()
            connecte = true
            debutLiaison = SystemClock.elapsedRealtime()
            if (silencieux) {
                journal("Connexion automatique : le scooter est là.")
                silencieux = false
                ui.post { demarrerService() }
            }

            val out = sock.outputStream
            val commandes = Protocol.CommandStream()
            val ecrire: (ByteArray) -> Unit = { bytes ->
                try {
                    writer.execute {
                        try {
                            out.write(bytes)
                            out.flush()
                        } catch (e: IOException) {
                            journal("Erreur d'envoi : " + e.message)
                            try {
                                socket?.close()
                            } catch (e2: IOException) {
                                // déjà fermé : rien à faire
                            }
                        }
                    }
                } catch (e: RejectedExecutionException) {
                    // la liaison se ferme
                }
            }
            val l = SequenceLink(
                write = ecrire,
                onPayload = { charge ->
                    for (c in commandes.feed(charge)) {
                        // V50 : les réponses réussies à la « suite » du guidage (toutes les 10 s) : les 2 premières seulement.
                        val suiteReussie = c.id == Transfert.CMD_NEGOCIATION &&
                            Transfert.lireNegociation(c.data)?.attribut == Guidage.Ouverture.SUITE.code &&
                            Transfert.codeReponse(c) == Transfert.REPONSE_REUSSI
                        val calme = (c.id == Protocol.CMD_GET_LATEST_STATUS && gardeCompte > GARDE_VISIBLES) ||
                            (suiteReussie && suitesVues++ >= 2)
                        if (!calme) journal("← " + c.toString())
                        if (c.id == Protocol.CMD_IS_VERSION_MATCHED) {
                            journal("Le tableau de bord a accepté l'appli : les autres boutons peuvent servir.")
                            pret = true
                            numeroLiaison++
                            suitesVues = 0
                            // V50 : une navigation en cours reprend sur le scooter (redémarré, revenu à portée).
                            ui.post { GuidageScooter.surLiaisonPrete() }
                            // Comme l'appli d'origine au démarrage : l'heure et l'état réel du téléphone (GPS, Internet, cartes).
                            ui.post { envoyerEtatTelephone() }
                            prochaineGarde = SystemClock.elapsedRealtime() + INTERVALLE_GARDE_MS
                            prochaineMeteo = SystemClock.elapsedRealtime() + DELAI_METEO_MS
                            messageMeteoEnvoye = false
                        }
                        if (c.id == Protocol.CMD_GET_LATEST_STATUS) traiterEtat(c)
                        if (c.id == Protocol.CMD_GET_DIAGNOSTIC_RESULT) traiterDiagnostic(c)
                        if (c.id == Transfert.CMD_NEGOCIATION || c.id == Transfert.CMD_CONTROLE || c.id == Transfert.CMD_DONNEES) {
                            // Réponse d'envoi de page : traitée sur le fil principal (jamais sous le verrou de la liaison).
                            ui.post { envoi?.surReponse(c, SystemClock.elapsedRealtime()) }
                            // Guidage (V35) : la réponse est aussi déposée pour le fil du guidage (sans attendre).
                            ecouteTransfert?.invoke(c)
                        }
                        rx++
                        majCompteurs()
                        if (!calme) impulsion(true)
                    }
                },
                log = { msg -> journal(msg) },
                onAccuse = { ui.post { envoi?.pomper(SystemClock.elapsedRealtime()) } },
            )
            link = l
            val a = Accueil(
                write = { bytes ->
                    tx++
                    majCompteurs()
                    ecrire(bytes)
                },
                log = { msg -> journal(msg) },
            )
            accueil = a
            changerEtat(EtatCockpit.EN_LIGNE)
            ui.post { ecoute?.impulsion(false) }
            journal("Connecté. Prise de contact avec le tableau de bord (comme l'appli d'origine)…")
            a.demarrer(SystemClock.elapsedRealtime())

            val input = sock.inputStream
            val buf = ByteArray(4096)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                impulsion(false)
                val maintenant = SystemClock.elapsedRealtime()
                val avant = a.etat
                val reste = a.feed(buf.copyOf(n), maintenant)
                if (avant == Accueil.Etat.ATTENTE && a.etat == Accueil.Etat.FINI) {
                    rx++
                    majCompteurs()
                    impulsion(true)
                    journal("Le tableau de bord a répondu. Envoi de « Compatible » (il l'attend en premier, comme avec l'appli d'origine)…")
                    envoyer("Dire « compatible »", Protocol.CMD_IS_VERSION_MATCHED, Protocol.ATTR_WRITE, byteArrayOf(1))
                }
                if (reste.isNotEmpty()) l.feed(reste, maintenant)
            }
            journal("Le tableau de bord a fermé la connexion.")
        } catch (e: IOException) {
            if (!silencieux) journal("Connexion impossible ou coupée : " + e.message)
        } catch (e: SecurityException) {
            journal("Autorisation Bluetooth refusée : " + e.message)
        } finally {
            silencieux = false
            try {
                s?.close()
            } catch (e: IOException) {
                // déjà fermé : rien à faire
            }
            writer.shutdownNow()
            if (connecte) {
                val duree = (SystemClock.elapsedRealtime() - debutLiaison) / 1000L
                journal("Liaison restée ouverte " + duree + " s.")
            }
            val envoiAInterrompre = envoi
            if (envoiAInterrompre != null) {
                ui.post { envoiAInterrompre.perdreLiaison("La liaison avec le scooter s'est coupée pendant l'envoi.") }
            }
            socket = null
            link = null
            accueil = null
            pret = false
            busy = false
            ui.removeCallbacks(ticker)
            changerEtat(EtatCockpit.HORS_LIGNE)
            arreterService()
            // Coupure qu'on n'a pas demandée (scooter éteint, éloignement) : on note où le scooter est garé.
            val c = ctx
            if (connecte && !voulu && c != null) {
                if (ParkingStore.garerIci(c, "Bluetooth coupé", 5L * 60L * 1000L)) {
                    journal("Place du scooter notée (voir « Où est-il ? »).")
                }
            }
        }
    }

    /** Met la veille en pause 10 minutes (pendant l'installation d'une mise à jour), sans rien couper. */
    fun pauseVeille() {
        derniereDeconnexionVoulue = SystemClock.elapsedRealtime()
    }

    fun deconnecter() {
        val s = socket
        if (s != null) {
            voulu = true
            derniereDeconnexionVoulue = SystemClock.elapsedRealtime()
            journal("Déconnexion.")
            try {
                s.close()
            } catch (e: IOException) {
                // déjà fermé : rien à faire
            }
        }
    }

    // ------------------------------------------------------------------------------ Envoi

    /**
     * Envoie une commande. « Compatible » part toujours en premier (voir plus haut).
     * `signaler` : écrire au journal si l'envoi est impossible (faux pour les envois automatiques).
     */
    @Synchronized
    fun envoyer(
        tag: String,
        id: Int,
        attr: Int,
        data: ByteArray,
        mode: SequenceLink.Journal = SequenceLink.Journal.NORMAL,
        signaler: Boolean = true,
    ): Boolean {
        val l = link
        if (l == null) {
            if (signaler) journal("Pas connecté : touchez d'abord « Se connecter ».")
            return false
        }
        if (accueil?.etat == Accueil.Etat.ATTENTE) {
            if (signaler) journal("Patientez : le tableau de bord n'a pas encore répondu à la prise de contact.")
            return false
        }
        if (id == Protocol.CMD_IS_VERSION_MATCHED) {
            compatible = true
        } else if (!compatible) {
            // Constaté sur un vrai CV3 : sans « Compatible » en premier, le tableau de bord n'écoute plus après le 1er message.
            compatible = true
            journal("« Compatible » n'était pas encore parti : on l'envoie d'abord.")
            l.send(
                Protocol.buildCommand(Protocol.CMD_IS_VERSION_MATCHED, Protocol.ATTR_WRITE, byteArrayOf(1)),
                Protocol.SESSION_CONTROL, "Dire « compatible »", SystemClock.elapsedRealtime(),
            )
            tx++
        }
        l.send(Protocol.buildCommand(id, attr, data), Protocol.SESSION_CONTROL, tag, SystemClock.elapsedRealtime(), mode)
        tx++
        majCompteurs()
        if (mode != SequenceLink.Journal.DISCRET) impulsion(false)
        return true
    }

    /**
     * Guidage : flèche et distance pour l'écran du scooter (commande 0x08), avec le numéro de l'image du virage déjà
     * envoyée (0 = aucune). `journaliser` : seulement quand la consigne change.
     */
    fun envoyerGuidage(
        e: Guidage.Etape,
        journaliser: Boolean,
        idImage: Int = 0,
        idRue: Int = 0,
        idResume: Int = 0,
        idRueActuelle: Int = 0,
        nuit: Boolean = false,
    ): Boolean {
        if (!connecte() || !pret || envoiEnCours()) return false
        if (journaliser) {
            journal(
                "Guidage : " + e.resume() + " (symbole " + e.fleche.symbole(e.distanceM) +
                    (if (idImage > 0) ", image $idImage" else ", sans image") +
                    (if (idRue > 0) ", rue $idRue" else "") + (if (idRueActuelle > 0) ", rue actuelle $idRueActuelle" else "") +
                    (if (idResume > 0) ", écran Destination $idResume" else "") + ").",
            )
        }
        val mode = if (journaliser) SequenceLink.Journal.NORMAL else SequenceLink.Journal.DISCRET
        val d = Guidage.charge(e, nuit = nuit, idImage = idImage, idRueSuivante = idRue, idResume = idResume, idRueActuelle = idRueActuelle)
        return envoyer("Guidage", Guidage.CMD_NAVIGATION, Guidage.ATTRIBUT_NAVIGATION, d, mode, false)
    }

    /**
     * « État du téléphone » (0x02) : l'heure, GPS, Internet, précision du GPS, batterie, cartes disponibles (V36, voir
     * [EtatTelephone]). `precisionM` : précision à annoncer (null = celle de la dernière position récente).
     */
    fun envoyerEtatTelephone(precisionM: Float? = null): Boolean {
        val c = ctx ?: return false
        if (!connecte() || !pret) return false
        val d = EtatTelephone.donnees(c, precisionM)
        journal("État du téléphone envoyé : " + EtatTelephone.resume(d) + ".")
        return envoyer("État du téléphone", Protocol.CMD_MOBILE_STATUS, Protocol.ATTR_WRITE, d, SequenceLink.Journal.NORMAL, false)
    }

    /** Guidage (V35) : reçoit aussi les réponses 0x0A, 0x0B, 0x0D (appelé sous le verrou : ne doit rien attendre). */
    @Volatile var ecouteTransfert: ((Protocol.Command) -> Unit)? = null

    /** V50 : augmente à chaque prise de contact réussie (le guidage sait ainsi que le scooter a redémarré). */
    @Volatile var numeroLiaison = 0
        private set
    private var suitesVues = 0

    /** Vrai si plus rien n'attend son accusé de réception. */
    fun lienLibre(): Boolean = link?.occupe() == false

    /** Guidage (V35) : un message d'image (0x0B ou 0x0D) sur le canal des fichiers, rien d'autre. */
    fun envoyerImageGuidage(id: Int, data: ByteArray, etiquette: String): Boolean {
        if (!connecte() || !pret || envoiEnCours()) return false
        if (id != Transfert.CMD_CONTROLE && id != Transfert.CMD_DONNEES) return false
        envoyerTransfert(id, Protocol.SESSION_FILE, data, etiquette)
        return true
    }

    /** Guidage (V33, essai) : ouvre ou ferme la tâche « navigation » du tableau de bord (négociation 0x0A, type données, 0x0100). */
    fun envoyerOuvertureGuidage(tache: Int, o: Guidage.Ouverture): Boolean {
        if (!connecte() || !pret || envoiEnCours()) return false
        // V50 : la « suite » (toutes les 10 s) ne remplit pas le journal.
        if (o == Guidage.Ouverture.SUITE) {
            return envoyer("Guidage : suite", Transfert.CMD_NEGOCIATION, Protocol.ATTR_WRITE, Guidage.negociation(tache, o), SequenceLink.Journal.DISCRET, false)
        }
        journal("Guidage : page navigation, " + (if (o == Guidage.Ouverture.DEBUT) "ouverture" else "fermeture") + " (tâche " + tache + ").")
        return envoyer("Guidage : navigation", Transfert.CMD_NEGOCIATION, Protocol.ATTR_WRITE, Guidage.negociation(tache, o), SequenceLink.Journal.NORMAL, false)
    }

    /** Envois automatiques (SMS, appels, applis) : si le scooter n'est pas connecté, on le note au plus une fois par minute. */
    private fun envoyerAuto(tag: String, id: Int, data: ByteArray, mode: SequenceLink.Journal): Boolean {
        if (envoiEnCours()) {
            journal("Message pour le tableau de bord mis de côté : une page est en cours d'envoi.")
            return false
        }
        if (!connecte()) {
            val maintenant = SystemClock.elapsedRealtime()
            if (maintenant - dernierAvertissement > 60_000L) {
                dernierAvertissement = maintenant
                journal("Message pour le tableau de bord non envoyé : le scooter n'est pas connecté.")
            }
            return false
        }
        return envoyer(tag, id, Protocol.ATTR_WRITE, data, mode, false)
    }

    /** Notification d'une appli (WhatsApp, courrier…). Le texte n'est jamais écrit au journal. */
    fun envoyerNotificationAppli(idAppli: String, nomAppli: String, texte: String): Boolean =
        envoyerAuto(
            "Notification de " + nomAppli, Protocol.CMD_APP_NOTIFICATION,
            Protocol.appNotification(idAppli, nomAppli, texte), SequenceLink.Journal.SANS_CONTENU,
        )

    fun envoyerSms(expediteur: String, message: String, avecContenuAuJournal: Boolean = false): Boolean =
        envoyerAuto(
            "SMS reçu", Protocol.CMD_SMS, Protocol.sms(expediteur, message),
            if (avecContenuAuJournal) SequenceLink.Journal.NORMAL else SequenceLink.Journal.SANS_CONTENU,
        )

    fun envoyerEtatAppel(statut: Int, appelant: String, avecContenuAuJournal: Boolean = false): Boolean {
        val nom = when (statut) {
            Protocol.APPEL_ENTRANT -> "Appel entrant"
            Protocol.APPEL_FIN_SONNERIE -> "Fin de sonnerie"
            else -> "Appel manqué"
        }
        return envoyerAuto(
            nom, Protocol.CMD_CALL_STATUS, Protocol.etatAppel(statut, appelant),
            if (avecContenuAuJournal) SequenceLink.Journal.NORMAL else SequenceLink.Journal.SANS_CONTENU,
        )
    }

    // ------------------------------------------------------------------------------ Page météo « maison » (essai protégé)

    fun envoiEnCours(): Boolean = envoi?.enCours() == true

    /** Avancement de l'envoi en pour cent (0 à 100), ou -1 s'il n'y en a pas. */
    fun envoiAvancement(): Int {
        val e = envoi ?: return -1
        if (!e.enCours()) return -1
        if (e.total <= 0) return 0
        return (e.envoyes.toLong() * 100L / e.total.toLong()).toInt().coerceIn(0, 100)
    }

    /** Raison pour laquelle on ne peut pas commencer, ou null si tout est prêt. */
    private fun envoiImpossible(): String? {
        if (Looper.myLooper() != Looper.getMainLooper()) return "Appel interne incorrect."
        if (envoiEnCours()) return "Un envoi est déjà en cours."
        if (!connecte() || !pret) return "Le scooter n'est pas connecté. Touchez d'abord « Se connecter » sur l'écran principal."
        return null
    }

    /** Fonction d'envoi donnée à [EnvoiCreation] : n'accepte que les trois messages de transfert, sur le bon canal. */
    private fun envoyerTransfert(id: Int, session: Int, data: ByteArray, etiquette: String) {
        val l = link ?: return
        val permis = (id == Transfert.CMD_NEGOCIATION && session == Protocol.SESSION_CONTROL) ||
            ((id == Transfert.CMD_CONTROLE || id == Transfert.CMD_DONNEES) && session == Protocol.SESSION_FILE)
        if (!permis) {
            journal("Envoi refusé par sécurité : message non prévu (0x" + Protocol.hex2(id) + ").")
            return
        }
        val mode = if (id == Transfert.CMD_DONNEES) SequenceLink.Journal.SANS_CONTENU else SequenceLink.Journal.NORMAL
        l.send(Protocol.buildCommand(id, Protocol.ATTR_WRITE, data), session, etiquette, SystemClock.elapsedRealtime(), mode)
        tx++
        majCompteurs()
    }

    private fun demarrerEnvoi(m: EnvoiCreation.Mode, creation: Creation?): String? {
        val e = EnvoiCreation(
            envoyer = { id, session, data, etiquette -> envoyerTransfert(id, session, data, etiquette) },
            lienLibre = { link?.occupe() == false },
            journal = { msg -> journal(msg) },
            fini = { r, msg ->
                envoiResultat = r
                envoiMessage = msg
            },
        )
        envoiResultat = null
        envoiMessage = ""
        envoi = e
        val erreur = e.demarrer(m, creation, SystemClock.elapsedRealtime())
        if (erreur != null) {
            envoi = null
            return erreur
        }
        return null
    }

    /** Envoie notre page météo au scooter (écran « météo » seulement). Renvoie une phrase d'erreur, ou null si c'est parti. */
    fun envoyerPageMeteo(): String? {
        val c = ctx ?: return "L'appli n'est pas prête."
        val impossible = envoiImpossible()
        if (impossible != null) return impossible
        val creation = CreationMeteo.charger(c) ?: return "La page n'a pas pu être lue dans l'appli (fichiers abîmés ?)."
        return demarrerEnvoi(EnvoiCreation.Mode.INSTALLER, creation)
    }

    /** ATTENTION : supprime la page météo du tableau de bord (la page de Kymco aussi : rien ne la remplace). Plus relié à aucun bouton depuis la V26. Renvoie une phrase d'erreur, ou null si c'est parti. */
    fun retablirEcranOrigine(): String? {
        val impossible = envoiImpossible()
        if (impossible != null) return impossible
        return demarrerEnvoi(EnvoiCreation.Mode.SUPPRIMER, null)
    }

    fun annulerEnvoiPage() {
        envoi?.annuler(SystemClock.elapsedRealtime())
    }
}
