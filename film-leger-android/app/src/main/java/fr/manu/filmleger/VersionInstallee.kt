package fr.manu.filmleger

import android.content.Context

/** Numéro de version installé, lu dans l'appli elle-même. */
object VersionInstallee {
    fun nom(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
}
