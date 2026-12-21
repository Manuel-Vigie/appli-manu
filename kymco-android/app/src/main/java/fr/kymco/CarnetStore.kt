package fr.kymco

import android.content.Context
import java.io.File
import java.io.IOException

/** Lit et écrit le carnet d'entretien (petit fichier texte sur le téléphone), pour l'écran Entretien et pour les alertes. */
object CarnetStore {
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
}
