package fr.kymco

import java.time.LocalDate

/**
 * Ce que le tableau de bord répond au message d'état (commande 0x22, celle du « garde-liaison » toutes les 10 s) :
 * tension de la batterie, température du moteur et pression de chaque pneu.
 * Octets vérifiés avec le tableau de bord d'un vrai CV3 (voir PROTOCOLE.md). Aucune dépendance à Android : testé sur ordinateur.
 */
class Pneu(
    val nom: String,
    val court: String,
    /** Pression en kPa, telle que le scooter l'envoie. */
    val kpa: Int,
    /** État donné par le scooter (voir [EtatScooter.STATUT_NORMAL] et suivants). */
    val statut: Int,
    /** Pression conseillée à froid et limites du système du scooter, en kgf/cm² (manuel du CV3). */
    val conseille: Double,
    val limiteBasse: Double,
    val limiteHaute: Double,
) {
    /** Faux quand le capteur ne donne rien (pas de capteur, pas encore réveillé, valeur non valable). */
    val mesure: Boolean get() = kpa > 0 && statut !in EtatScooter.STATUTS_SANS_MESURE

    /** kgf/cm² : l'unité du tableau de bord et du manuel (à peu près le bar). */
    val kgf: Double get() = kpa / EtatScooter.KPA_PAR_KGF
}

/**
 * `tripA` et `tripB` : trajets A et B du tableau de bord, en dixièmes de km (null si absents).
 */
class EtatScooter(
    val batterieV: Double?,
    val moteurC: Int?,
    val pneus: List<Pneu>,
    val tripA: Int? = null,
    val tripB: Int? = null,
) {

    companion object {
        const val KPA_PAR_KGF = 98.0665
        const val OCTETS_MIN = 19

        const val STATUT_NORMAL = 0
        const val STATUT_TROP_HAUTE = 1
        const val STATUT_TROP_BASSE = 2
        const val STATUT_PILE_FAIBLE = 3
        const val STATUT_FUITE_RAPIDE = 4
        const val STATUT_FUITE_LENTE = 5
        val STATUTS_SANS_MESURE = setOf(6, 7, 8)

        private fun u8(d: ByteArray, i: Int): Int = d[i].toInt() and 0xFF
        private fun u16(d: ByteArray, i: Int): Int = u8(d, i) or (u8(d, i + 1) shl 8)

        // Pressions du manuel du CV3 550 (à froid) et limites d'alarme du système du scooter.
        private val NOMS = listOf("Avant gauche", "Avant droit", "Arrière")
        private val COURTS = listOf("avant gauche", "avant droit", "arrière")
        private val CONSEILLEES = doubleArrayOf(2.0, 2.0, 2.7)
        private val BASSES = doubleArrayOf(1.6, 1.6, 1.65)
        private val HAUTES = doubleArrayOf(3.2, 3.2, 3.75)

        /**
         * Lit les données de la réponse (27 octets en pratique). Positions constatées sur un vrai CV3 :
         * 5, 7, 9 : pression des 3 pneus (2 octets, petit bout d'abord ; 10 bits de pression + 4 bits d'état ; FFFF = rien) ;
         * 13 et 15 : trajets A et B en dixièmes de km (14 bits) ;
         * 17 : batterie en dixièmes de volt ; 18 : température du moteur en °C.
         * Renvoie null si les données sont trop courtes.
         */
        fun depuis(d: ByteArray): EtatScooter? {
            if (d.size < OCTETS_MIN) return null
            val bat = u8(d, 17)
            val mot = u8(d, 18)
            val batterie = if (bat == 0 || bat == 255) null else bat / 10.0
            val moteur = if (mot > 150) null else mot
            val pneus = ArrayList<Pneu>()
            for (i in 0 until 3) {
                val w = u16(d, 5 + 2 * i)
                val kpa = if (w == 0xFFFF) 0 else (w and 0x3FF)
                val statut = if (w == 0xFFFF) 6 else ((w and 0x3C00) shr 10)
                pneus.add(Pneu(NOMS[i], COURTS[i], kpa, statut, CONSEILLEES[i], BASSES[i], HAUTES[i]))
            }
            val bruteA = u16(d, 13)
            val bruteB = u16(d, 15)
            val tripA = if (bruteA == 0xFFFF) null else (bruteA and 0x3FFF)
            val tripB = if (bruteB == 0xFFFF) null else (bruteB and 0x3FFF)
            return EtatScooter(batterie, moteur, pneus, tripA, tripB)
        }
    }
}

enum class Gravite { INFO, ATTENTION, URGENT }

private const val HEURE_MS = 3_600_000L

private fun rappelPourGravite(g: Gravite): Long = when (g) {
    Gravite.URGENT -> HEURE_MS
    Gravite.ATTENTION -> 6 * HEURE_MS
    Gravite.INFO -> 24 * HEURE_MS
}

/**
 * Une chose à savoir. `cle` identifie le sujet (la batterie, le pneu arrière…), `detail` est lu sur le téléphone,
 * `tableau` est la phrase courte envoyée au tableau de bord. `rappelMs` : au bout de ce temps, si c'est toujours vrai, on le redit.
 * `surScooter` : la phrase part aussi sur l'écran du scooter (par défaut tout sauf les simples infos ; les rappels d'entretien
 * « bientôt » y vont aussi depuis la V32).
 */
class Alerte(
    val cle: String,
    val gravite: Gravite,
    val titre: String,
    val detail: String,
    val tableau: String,
    val rappelMs: Long = rappelPourGravite(gravite),
    val surScooter: Boolean = gravite != Gravite.INFO,
)

object Alertes {
    /** Le manuel du CV3 dit de recharger la batterie à 11,8 V. */
    const val BATTERIE_A_RECHARGER = 11.8
    const val BATTERIE_TROP_HAUTE = 15.0

    /** Écart sous la pression conseillée à partir duquel on dit de gonfler (kgf/cm²). */
    const val ECART_GONFLAGE = 0.3

    /** Début de la clé des rappels d'entretien (« entretien:Huile moteur »). */
    const val PREFIXE_ENTRETIEN = "entretien:"

    /** La clé 🔧 devant les rappels d'entretien sur l'écran du scooter (essai V32 : le scooter sait-il dessiner ce symbole ?). */
    const val SYMBOLE_ENTRETIEN = "\uD83D\uDD27"

    /** Identifiant et nom d'appli sous lesquels la phrase part sur l'écran du scooter. */
    fun appliPourTableau(a: Alerte): Pair<String, String> =
        if (a.cle.startsWith(PREFIXE_ENTRETIEN)) "fr.kymco.entretien" to "Entretien" else "fr.kymco.alerte" to "Alerte scooter"

    /** Phrase d'entretien pour l'écran du scooter : « 🔧 Huile moteur : dans 400 km », espaces insécables remplacées. */
    fun tableauEntretien(nom: String, phrase: String): String =
        (SYMBOLE_ENTRETIEN + " " + nom + " : " + phrase).replace('\u00A0', ' ').replace('\u202F', ' ')

    fun evaluer(e: EtatScooter): List<Alerte> {
        val r = ArrayList<Alerte>()
        val v = e.batterieV
        if (v != null) {
            if (v <= BATTERIE_A_RECHARGER) {
                r.add(
                    Alerte(
                        "batterie", Gravite.ATTENTION, "Batterie à recharger",
                        "La batterie est à " + Fmt.un(v) + " V. Le manuel du scooter dit de la recharger à " + Fmt.un(BATTERIE_A_RECHARGER) +
                            " V. Si le démarrage devient mou, faites-la tester.",
                        "Batterie faible : " + Fmt.un(v) + " V",
                    ),
                )
            } else if (v >= BATTERIE_TROP_HAUTE) {
                r.add(
                    Alerte(
                        "batterie", Gravite.ATTENTION, "Tension de la batterie trop haute",
                        "La tension est à " + Fmt.un(v) + " V, c'est trop. Faites vérifier la recharge du scooter.",
                        "Tension trop haute : " + Fmt.un(v) + " V",
                    ),
                )
            }
        }
        for ((i, p) in e.pneus.withIndex()) {
            if (!p.mesure) continue
            val a = alertePneu(i, p)
            if (a != null) r.add(a)
        }
        return r
    }

    private fun alertePneu(i: Int, p: Pneu): Alerte? {
        val cle = "pneu" + i
        val kgf = p.kgf
        val val1 = Fmt.un(kgf)
        val conseil = Fmt.un(p.conseille)
        return when {
            p.statut == EtatScooter.STATUT_FUITE_RAPIDE -> Alerte(
                cle, Gravite.URGENT, p.nom + " : le pneu se dégonfle vite",
                "Le capteur dit que le pneu " + p.court + " se dégonfle vite (" + val1 + " kgf/cm²). Arrêtez-vous et vérifiez-le.",
                "Pneu " + p.court + " : il se dégonfle vite !",
            )
            p.statut == EtatScooter.STATUT_TROP_BASSE || kgf < p.limiteBasse -> Alerte(
                cle, Gravite.URGENT, p.nom + " : pression trop basse",
                "Le pneu " + p.court + " est à " + val1 + " kgf/cm² (conseillé " + conseil + "). C'est sous la limite du scooter : gonflez-le avant de rouler.",
                "Pneu " + p.court + " trop bas : " + val1 + " (conseillé " + conseil + ")",
            )
            p.statut == EtatScooter.STATUT_FUITE_LENTE -> Alerte(
                cle, Gravite.ATTENTION, p.nom + " : fuite lente",
                "Le capteur dit que le pneu " + p.court + " perd de la pression doucement (" + val1 + " kgf/cm²). Surveillez-le et faites-le vérifier.",
                "Pneu " + p.court + " : fuite lente (" + val1 + ")",
            )
            p.statut == EtatScooter.STATUT_TROP_HAUTE || kgf >= p.limiteHaute -> Alerte(
                cle, Gravite.ATTENTION, p.nom + " : pression trop haute",
                "Le pneu " + p.court + " est à " + val1 + " kgf/cm² (conseillé " + conseil + "). Laissez sortir un peu d'air.",
                "Pneu " + p.court + " trop haut : " + val1 + " (conseillé " + conseil + ")",
            )
            kgf <= p.conseille - ECART_GONFLAGE -> Alerte(
                cle, Gravite.ATTENTION, p.nom + " : à gonfler",
                "Le pneu " + p.court + " est à " + val1 + " kgf/cm². Le manuel conseille " + conseil + " (à froid). Pensez à le gonfler.",
                "Pneu " + p.court + " à gonfler : " + val1 + " (conseillé " + conseil + ")",
            )
            p.statut == EtatScooter.STATUT_PILE_FAIBLE -> Alerte(
                cle, Gravite.INFO, p.nom + " : pile du capteur faible",
                "La pile du capteur du pneu " + p.court + " est faible. Faites-la changer à l'occasion.",
                "Capteur pneu " + p.court + " : pile faible",
            )
            else -> null
        }
    }

    /** « dans 1 200 km · dans 25 jours » ou « en retard de 200 km ». */
    fun phraseEtat(e: EtatPiece): String {
        val parts = ArrayList<String>()
        val km = e.resteKm
        if (km != null) parts.add(if (km >= 0) "dans " + Fmt.entier(km) + " km" else "en retard de " + Fmt.entier(-km) + " km")
        val j = e.resteJours
        if (j != null) {
            parts.add(
                if (j >= 0) "dans " + j + (if (j > 1) " jours" else " jour")
                else "en retard de " + (-j) + (if (-j > 1) " jours" else " jour"),
            )
        }
        return parts.joinToString(" · ")
    }

    /**
     * Les entretiens « bientôt » (à savoir) ou « en retard » (urgent pour le portefeuille, pas pour la sécurité : attention).
     * Les deux partent aussi sur l'écran du scooter, une fois par jour au plus, sous le nom « Entretien ».
     */
    fun entretien(c: Carnet, auj: LocalDate): List<Alerte> {
        val r = ArrayList<Alerte>()
        for (p in c.pieces) {
            val e = c.etat(p, auj)
            val phrase = phraseEtat(e)
            when (e.niveau) {
                Niveau.RETARD -> r.add(
                    Alerte(
                        PREFIXE_ENTRETIEN + p.nom, Gravite.ATTENTION, "Entretien en retard : " + p.nom,
                        p.nom + " : " + phrase + ". Pensez à prendre rendez-vous au garage.",
                        tableauEntretien(p.nom, phrase),
                        24 * HEURE_MS,
                        surScooter = true,
                    ),
                )
                Niveau.BIENTOT -> r.add(
                    Alerte(
                        PREFIXE_ENTRETIEN + p.nom, Gravite.INFO, "Entretien bientôt : " + p.nom,
                        p.nom + " : " + phrase + ".",
                        tableauEntretien(p.nom, phrase),
                        24 * HEURE_MS,
                        surScooter = true,
                    ),
                )
                else -> {}
            }
        }
        return r
    }
}

/**
 * Décide quand dire une alerte, pour ne pas harceler : il faut la voir sur [confirmations] lectures de suite
 * (un creux de tension au démarrage ne compte pas), on la dit une fois, puis on la redit seulement si elle devient plus grave
 * ou si elle dure (voir `rappelMs`). Quand elle a disparu [confirmations] lectures de suite, elle est oubliée.
 */
class SuiviAlertes(private val confirmations: Int = 2) {
    private class Suivi {
        var vus = 0
        var absents = 0
        var annoncee: Gravite? = null
        var dernierMs = 0L
    }

    private val suivis = HashMap<String, Suivi>()

    /** À appeler à chaque lecture avec ce qui est vrai maintenant. Renvoie ce qu'il faut annoncer tout de suite. */
    @Synchronized
    fun mettreAJour(actives: List<Alerte>, maintenantMs: Long): List<Alerte> {
        val annonces = ArrayList<Alerte>()
        val presentes = HashSet<String>()
        for (a in actives) {
            presentes.add(a.cle)
            val s = suivis.getOrPut(a.cle) { Suivi() }
            s.absents = 0
            if (s.vus < confirmations) s.vus += 1
            if (s.vus < confirmations) continue
            val deja = s.annoncee
            val dire = deja == null || a.gravite.ordinal > deja.ordinal || maintenantMs - s.dernierMs >= a.rappelMs
            if (dire) {
                annonces.add(a)
                s.annoncee = a.gravite
                s.dernierMs = maintenantMs
            }
        }
        val it = suivis.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.key in presentes) continue
            e.value.vus = 0
            e.value.absents += 1
            if (e.value.absents >= confirmations) it.remove()
        }
        return annonces
    }
}
