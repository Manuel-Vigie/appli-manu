package fr.kymco

import android.content.Context
import java.io.File
import java.io.IOException

/** Lit et écrit le carnet d'entretien (petit fichier texte sur le téléphone), pour l'écran Entretien et pour les alertes. */
object CarnetStore {
    private val verrou = Any()

    fun fichier(ctx: Context): File = File(ctx.filesDir, "entretien.txt")

    fun charger(ctx: Context): Carnet {
        val f = fichier(ctx)
        if (!f.isFile) return Carnet.parDefaut()
        return try {
            Carnet.depuisTexte(f.readText(Charsets.UTF_8))
        } catch (e: IOException) {
            Carnet.parDefaut()
        }
    }

    /** Écrit le carnet ; faux si ça n'a pas pu se faire. */
    fun ecrire(ctx: Context, c: Carnet): Boolean = synchronized(verrou) {
        try {
            fichier(ctx).writeText(c.enTexte(), Charsets.UTF_8)
            true
        } catch (e: IOException) {
            false
        }
    }

    /**
     * Ajoute des kilomètres au compteur du carnet (kilométrage fait depuis le dernier relevé des trajets du scooter).
     * Renvoie le nouveau compteur, ou null si le carnet n'existe pas encore ou si son compteur n'a jamais été réglé.
     */
    fun ajouterKm(ctx: Context, km: Int): Int? {
        if (km <= 0) return null
        synchronized(verrou) {
            if (!fichier(ctx).isFile) return null
            val c = charger(ctx)
            if (c.kmActuel <= 0) return null
            c.kmActuel += km
            return try {
                fichier(ctx).writeText(c.enTexte(), Charsets.UTF_8)
                c.kmActuel
            } catch (e: IOException) {
                null
            }
        }
    }
}
