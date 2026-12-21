package fr.kymco

/** Ce que dit un module du scooter à l'auto-vérification : en ordre, en défaut, ou non concerné (255). */
enum class EtatPartie { OK, EN_DEFAUT, SANS_OBJET, INCONNU }

class PartieDiag(val nom: String, val brut: Int, val etat: EtatPartie)

/**
 * Réponse à la commande « GET_DIAGNOSTIC_RESULT » (0x23, lecture, sans données). Lue dans l'appli d'origine, jamais vue sur un
 * vrai CV3 avant la V23. Les données commencent par 2 octets de code (0 = réussi), puis 7 octets, un par module, dans cet ordre :
 * alimentation, ECU, clé sans contact, moteur électrique, batterie (BMS), VCU, moteur thermique. 0 = en ordre, 1 = en défaut,
 * 255 = non concerné.
 */
class ResultatDiagnostic(val parties: List<PartieDiag>) {

    val enDefaut: List<PartieDiag> get() = parties.filter { it.etat == EtatPartie.EN_DEFAUT }
    val nonConcernees: List<PartieDiag> get() = parties.filter { it.etat == EtatPartie.SANS_OBJET }
    val aVerifier: List<PartieDiag> get() = parties.filter { it.etat == EtatPartie.OK || it.etat == EtatPartie.EN_DEFAUT || it.etat == EtatPartie.INCONNU }

    companion object {
        const val OCTETS_MIN = 9

        private val NOMS = listOf(
            "Alimentation électrique", "Calculateur moteur (ECU)", "Clé sans contact", "Moteur électrique",
            "Batterie de traction (BMS)", "Calculateur du véhicule (VCU)", "Moteur thermique",
        )

        fun etatDe(v: Int): EtatPartie = when (v) {
            0 -> EtatPartie.OK
            1 -> EtatPartie.EN_DEFAUT
            255 -> EtatPartie.SANS_OBJET
            else -> EtatPartie.INCONNU
        }

        /** null si les données sont trop courtes. */
        fun depuis(d: ByteArray): ResultatDiagnostic? {
            if (d.size < OCTETS_MIN) return null
            val l = ArrayList<PartieDiag>()
            for (i in NOMS.indices) {
                val v = d[2 + i].toInt() and 0xFF
                l.add(PartieDiag(NOMS[i], v, etatDe(v)))
            }
            return ResultatDiagnostic(l)
        }
    }
}

enum class Verdict(val phrase: String) {
    BON("Tout va bien"),
    A_SURVEILLER("À surveiller"),
    PROBLEME("Problème : faites vérifier le scooter"),
    INCONNU("Pas assez d'informations"),
}

object Bilan {
    /**
     * Le bilan en une phrase. `aDesChiffres` : le scooter a déjà envoyé son état (batterie, pneus…).
     * Problème : un module en défaut ou une alerte urgente. À surveiller : une alerte « attention ».
     * Les simples rappels d'entretien (info) ne changent pas le bilan.
     */
    fun verdict(diag: ResultatDiagnostic?, alertes: List<Alerte>, aDesChiffres: Boolean): Verdict {
        if (diag != null && diag.enDefaut.isNotEmpty()) return Verdict.PROBLEME
        if (alertes.any { it.gravite == Gravite.URGENT }) return Verdict.PROBLEME
        if (diag == null && !aDesChiffres) return Verdict.INCONNU
        if (alertes.any { it.gravite == Gravite.ATTENTION }) return Verdict.A_SURVEILLER
        return Verdict.BON
    }
}
