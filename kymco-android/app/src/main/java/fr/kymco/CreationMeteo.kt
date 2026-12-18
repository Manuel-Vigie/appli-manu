package fr.kymco

import android.content.Context

/**
 * Notre page météo « maison » : les 22 fichiers dessinés pour cette appli (voir creations/gen_creation_meteo.py), rangés dans
 * les ressources de l'appli. Rien n'est emprunté à Kymco ni à Noodoe. Lue puis contrôlée par [Creation.verifier] avant tout envoi.
 */
object CreationMeteo {
    private const val DOSSIER = "creation_meteo"

    fun charger(c: Context): Creation? {
        return try {
            val noms = c.assets.list(DOSSIER) ?: return null
            val liste = ArrayList<FichierCreation>()
            for (nom in noms.sorted()) {
                val octets = c.assets.open(DOSSIER + "/" + nom).use { it.readBytes() }
                liste.add(FichierCreation(nom, octets))
            }
            Creation.creer(liste)
        } catch (e: Exception) {
            null
        }
    }
}
