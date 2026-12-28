package fr.manu.filmleger.moteur

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.StatFs
import java.io.File

/** Où vont les films compressés : Téléchargements/Film Leger, facile à retrouver depuis WhatsApp. */
object Dossier {
    const val NOM = "Film Leger"
    private const val PARTIEL = ".partiel"

    fun films(): File = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), NOM)

    fun nouveauPartiel(): File {
        val dossier = films()
        dossier.mkdirs()
        return File(dossier, "en-cours-${System.nanoTime()}$PARTIEL")
    }

    /** Nom libre dans le dossier : « Titre.mp4 », puis « Titre (2).mp4 »… */
    fun libre(nom: String): File {
        val dossier = films()
        val base = nom.removeSuffix(".mp4")
        return generateSequence(1) { it + 1 }
            .map { File(dossier, if (it == 1) "$base.mp4" else "$base ($it).mp4") }
            .first { !it.exists() }
    }

    fun placeLibre(): Long = try {
        StatFs(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path).availableBytes
    } catch (_: Exception) {
        Long.MAX_VALUE
    }

    /** Restes d'une compression interrompue (téléphone éteint, appli fermée de force). */
    fun effacerRestes() {
        films().listFiles { f -> f.name.endsWith(PARTIEL) }?.forEach { it.delete() }
    }

    /** Pour que la galerie et le sélecteur de fichiers voient tout de suite les nouveaux films. */
    fun signaler(context: Context, fichiers: List<File>) {
        MediaScannerConnection.scanFile(
            context.applicationContext,
            fichiers.map { it.path }.toTypedArray(),
            fichiers.map { "video/mp4" }.toTypedArray(),
            null,
        )
    }
}
