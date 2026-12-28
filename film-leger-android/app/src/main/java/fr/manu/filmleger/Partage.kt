package fr.manu.filmleger

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.io.File

object Partage {
    /** Modifiable seulement par les essais automatiques, qui jouent le rôle du destinataire. */
    internal var paquets = listOf("com.whatsapp", "com.whatsapp.w4b")

    /** WhatsApp installés : (nom de paquet, libellé). Deux si WhatsApp Business est là aussi. */
    fun installes(context: Context): List<Pair<String, String>> {
        val presents = paquets.filter { context.packageManager.getLaunchIntentForPackage(it) != null }
        return presents.map { it to if (it.endsWith("w4b")) "WhatsApp Business" else "WhatsApp" }
    }

    /**
     * Ouvre WhatsApp sur le choix du contact, avec le film dans un zip : envoi direct, image intacte.
     * Un film donné directement arrivait en « .bin » (V1) ou recompressé (V2) ; un zip garde son type et WhatsApp n'y touche pas.
     */
    fun zip(context: Context, paquet: String, zip: File): Boolean =
        essayer(context, envoi(FilmProvider.pourZip(zip), zip.name, FilmProvider.TYPE_ZIP).setPackage(paquet))

    /** Ouvre WhatsApp ; la personne joint elle-même le film par « Document » : il arrive en .mp4, image intacte. */
    fun ouvrir(context: Context, paquet: String, nom: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(paquet) ?: return false
        if (!essayer(context, intent)) return false
        Toast.makeText(context, "Trombone › Document › $nom", Toast.LENGTH_LONG).show()
        return true
    }

    /** Toutes les applis sauf WhatsApp, qui abîmerait le film par ce chemin. */
    fun autreAppli(context: Context, f: File): Boolean {
        val intent = envoi(FilmProvider.pourFichier(f), f.name, FilmProvider.TYPE)
        val exclues = context.packageManager.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName in paquets }
            .map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
        return essayer(
            context,
            Intent.createChooser(intent, "Envoyer le film avec…")
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, exclues.toTypedArray()),
        )
    }

    fun regarder(context: Context, f: File): Boolean = essayer(
        context,
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(FilmProvider.pourFichier(f), FilmProvider.TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
    )

    private fun envoi(uri: Uri, nom: String, type: String): Intent = Intent(Intent.ACTION_SEND)
        .setType(type)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .apply { clipData = ClipData.newRawUri(nom, uri) }

    private fun essayer(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
