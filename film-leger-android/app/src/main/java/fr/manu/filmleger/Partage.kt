package fr.manu.filmleger

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File

object Partage {
    /** Modifiable seulement par les essais automatiques, qui jouent le rôle du destinataire. */
    internal var paquets = listOf("com.whatsapp", "com.whatsapp.w4b")

    /** WhatsApp installés : (nom de paquet, libellé). Deux si WhatsApp Business est là aussi. */
    fun installes(context: Context): List<Pair<String, String>> {
        val presents = paquets.filter { context.packageManager.getLaunchIntentForPackage(it) != null }
        return presents.map { it to if (it.endsWith("w4b")) "WhatsApp Business" else "WhatsApp" }
    }

    /** Ouvre WhatsApp sur le choix du contact, film joint. Faux si ce n'est pas possible. */
    fun versWhatsApp(context: Context, paquet: String, uri: Uri, nom: String): Boolean =
        essayer(context, envoi(uri, nom, FilmProvider.TYPE_DOCUMENT).setPackage(paquet))

    fun autreAppli(context: Context, f: File): Boolean =
        essayer(context, Intent.createChooser(envoi(FilmProvider.pourFichier(f), f.name, "video/mp4"), "Envoyer le film avec…"))

    fun regarder(context: Context, f: File): Boolean = essayer(
        context,
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(FilmProvider.pourFichier(f), "video/mp4")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
    )

    private fun envoi(uri: Uri, nom: String, type: String) = Intent(Intent.ACTION_SEND)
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
