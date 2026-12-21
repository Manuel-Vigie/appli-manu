package fr.kymco

import android.content.Context

/**
 * Le scooter n'envoie pas son compteur total par Bluetooth, mais ses trajets A et B (en dixièmes de km).
 * On ajoute au compteur du carnet les kilomètres dont ces trajets ont avancé depuis le dernier relevé :
 * pour chacun, la différence (ou la nouvelle valeur si le trajet a été remis à zéro entre-temps), puis on garde
 * la plus grande des deux (A et B comptent la même route : on ne les additionne pas).
 * `reste` garde les dixièmes de km pas encore ajoutés (le compteur du carnet est en km entiers).
 */
class SuiviKm(var a: Int? = null, var b: Int? = null, var reste: Int = 0, var recaler: Boolean = false) {

    companion object {
        /** Kilomètres (en dixièmes) faits sur un trajet entre deux relevés. */
        fun ecart(ancien: Int?, nouveau: Int?): Int =
            if (ancien == null || nouveau == null) 0 else if (nouveau >= ancien) nouveau - ancien else nouveau
    }

    /** Un relevé des trajets A et B ; renvoie les km entiers à ajouter au compteur du carnet. */
    @Synchronized
    fun relever(nouveauA: Int?, nouveauB: Int?): Int {
        val ajout = if (recaler) 0 else maxOf(ecart(a, nouveauA), ecart(b, nouveauB))
        recaler = false
        if (nouveauA != null) a = nouveauA
        if (nouveauB != null) b = nouveauB
        val total = reste + ajout
        reste = total % 10
        return total / 10
    }

    /** Le compteur vient d'être réglé à la main alors que le scooter est connecté : on repart de ses trajets actuels. */
    @Synchronized
    fun recalerSur(nouveauA: Int?, nouveauB: Int?) {
        a = nouveauA
        b = nouveauB
        reste = 0
        recaler = false
    }

    /** Le compteur vient d'être réglé à la main hors connexion : le prochain relevé sert seulement de point de départ. */
    @Synchronized
    fun recalerAuProchainReleve() {
        reste = 0
        recaler = true
    }
}

/** Garde le suivi sur le téléphone entre deux connexions. */
object SuiviKmStore {
    private fun p(ctx: Context) = ctx.getSharedPreferences("suivi_km", Context.MODE_PRIVATE)

    fun charger(ctx: Context): SuiviKm {
        val p = p(ctx)
        val a = p.getInt("a", -1)
        val b = p.getInt("b", -1)
        return SuiviKm(if (a >= 0) a else null, if (b >= 0) b else null, p.getInt("reste", 0).coerceIn(0, 9), p.getBoolean("recaler", false))
    }

    @Synchronized
    fun sauver(ctx: Context, s: SuiviKm) {
        p(ctx).edit()
            .putInt("a", s.a ?: -1)
            .putInt("b", s.b ?: -1)
            .putInt("reste", s.reste)
            .putBoolean("recaler", s.recaler)
            .apply()
    }
}
