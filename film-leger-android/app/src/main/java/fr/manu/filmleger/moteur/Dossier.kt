package fr.manu.filmleger.moteur

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.StatFs
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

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

    /**
     * Donne son nom définitif au film : « Titre.mp4 », sinon « Titre (2).mp4 »…
     * Android refuse parfois un nom pourtant libre (souvenir d'un fichier effacé) : on passe alors au suivant.
     */
    fun nommer(brut: File, nom: String): File {
        val base = nom.removeSuffix(".mp4")
        for (n in 1..200) {
            val final = File(films(), if (n == 1) "$base.mp4" else "$base ($n).mp4")
            if (!final.exists() && brut.renameTo(final)) return final
        }
        error("Impossible de nommer le fichier final")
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

    /** Films déjà prêts, du plus récent au plus ancien. */
    fun prets(): List<File> =
        films().listFiles { f -> f.isFile && f.name.endsWith(".mp4") }.orEmpty().sortedByDescending { it.lastModified() }

    /**
     * Fait connaître les nouveaux films à Android et attend que ce soit fait (15 s au plus) :
     * sinon la liste « Document » de WhatsApp peut s'ouvrir vide.
     */
    suspend fun signaler(context: Context, fichiers: List<File>) {
        withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine { suite ->
                val reste = AtomicInteger(fichiers.size)
                MediaScannerConnection.scanFile(
                    context.applicationContext,
                    fichiers.map { it.path }.toTypedArray(),
                    fichiers.map { "video/mp4" }.toTypedArray(),
                ) { _, _ -> if (reste.decrementAndGet() == 0 && suite.isActive) suite.resume(Unit) }
            }
        }
    }
}
