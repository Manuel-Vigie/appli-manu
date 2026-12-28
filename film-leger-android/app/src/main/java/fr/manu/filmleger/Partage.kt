package fr.manu.filmleger

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast
import java.io.File

object Partage {
    /** Modifiable seulement par les essais automatiques, qui jouent le rôle du destinataire. */
    internal var paquets = listOf("com.whatsapp", "com.whatsapp.w4b")

    /** WhatsApp ne prend pas plus gros en vidéo ordinaire. */
    const val MAX_VIDEO_DIRECTE = 100_000_000L

    /** WhatsApp installés : (nom de paquet, libellé). Deux si WhatsApp Business est là aussi. */
    fun installes(context: Context): List<Pair<String, String>> {
        val presents = paquets.filter { context.packageManager.getLaunchIntentForPackage(it) != null }
        return presents.map { it to if (it.endsWith("w4b")) "WhatsApp Business" else "WhatsApp" }
    }

    /**
     * Ouvre WhatsApp ; la personne joint ensuite le film par « Document ».
     * C'est le seul chemin qui garde à la fois la qualité et le « .mp4 » : donné directement comme document,
     * WhatsApp l'envoyait en « .bin », illisible (V1) ; donné comme vidéo, il le recompresse.
     */
    fun ouvrir(context: Context, paquet: String, nom: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(paquet) ?: return false
        if (!essayer(context, intent)) return false
        Toast.makeText(context, "Trombone › Document › $nom", Toast.LENGTH_LONG).show()
        return true
    }

    /** Joint le film comme une vidéo ordinaire : un seul geste, mais WhatsApp réduit l'image. */
    fun enVideo(context: Context, paquet: String, f: File): Boolean = essayer(context, envoi(f).setPackage(paquet))

    /** Toutes les applis sauf WhatsApp, qui abîmerait le film par ce chemin. */
    fun autreAppli(context: Context, f: File): Boolean {
        val intent = envoi(f)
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

    private fun envoi(f: File): Intent {
        val uri = FilmProvider.pourFichier(f)
        return Intent(Intent.ACTION_SEND)
            .setType(FilmProvider.TYPE)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri(f.name, uri) }
    }

    private fun essayer(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
