package fr.manu.filmleger.moteur

import android.content.Context
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.inspector.MediaExtractorCompat
import androidx.media3.inspector.MetadataRetriever
import fr.manu.filmleger.logique.Film
import fr.manu.filmleger.logique.PisteSon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Un film choisi, avec ce que le moteur doit garder pour le retrouver. */
@OptIn(UnstableApi::class)
class FilmChoisi(val uri: Uri, val film: Film, val groupes: TrackGroupArray)

class FilmIllisible(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Lit la fiche technique d'un film sans le décoder. */
@OptIn(UnstableApi::class)
object Sonde {
    fun usineSources(context: Context): MediaSource.Factory =
        DefaultMediaSourceFactory(context, DefaultExtractorsFactory())

    suspend fun lire(context: Context, uri: Uri): FilmChoisi = withContext(Dispatchers.IO) {
        val (nom, taille) = nomEtTaille(context, uri)
        val (groupes, dureeUs) = try {
            MetadataRetriever.Builder(context, MediaItem.fromUri(uri))
                .setMediaSourceFactory(usineSources(context))
                .build()
                .use {
                    val pistes: TrackGroupArray = it.retrieveTrackGroups().get(90, TimeUnit.SECONDS)
                    val duree: Long = it.retrieveDurationUs().get(90, TimeUnit.SECONDS)
                    pistes to duree
                }
        } catch (e: Exception) {
            throw FilmIllisible("Ce fichier n'est pas un film que l'appli sait ouvrir (ou il est abîmé).", e)
        }

        var image: Format? = null
        val sons = mutableListOf<PisteSon>()
        var sousTitres = 0
        for (g in 0 until groupes.length) {
            val f = groupes.get(g).getFormat(0)
            when (MimeTypes.getTrackType(f.sampleMimeType)) {
                C.TRACK_TYPE_VIDEO -> if (image == null) image = f
                C.TRACK_TYPE_AUDIO -> sons += PisteSon(
                    groupe = g,
                    langue = f.language,
                    nom = f.label,
                    mime = f.sampleMimeType.orEmpty(),
                    canaux = f.channelCount.coerceAtLeast(0),
                    frequence = f.sampleRate.coerceAtLeast(0),
                    parDefaut = f.selectionFlags and C.SELECTION_FLAG_DEFAULT != 0,
                    debit = f.bitrate.coerceAtLeast(0).toLong(),
                )
                C.TRACK_TYPE_TEXT -> sousTitres++
            }
        }
        val img = image ?: throw FilmIllisible("Il n'y a pas d'image dans ce fichier.")
        if (dureeUs == C.TIME_UNSET || dureeUs <= 0) throw FilmIllisible("La durée de ce film est introuvable : le fichier est sans doute incomplet.")
        val l = (img.width * (if (img.pixelWidthHeightRatio > 0) img.pixelWidthHeightRatio else 1f)).roundToInt()
        val couche = img.rotationDegrees == 90 || img.rotationDegrees == 270
        val ips = cadence(context, uri).takeIf { it > 0 } ?: img.frameRate.takeIf { it > 0 } ?: 24f
        FilmChoisi(
            uri,
            Film(
                nom = nom,
                taille = taille,
                dureeMs = dureeUs / 1000,
                largeur = if (couche) img.height else l,
                hauteur = if (couche) l else img.height,
                imagesParSeconde = ips,
                codecImage = img.sampleMimeType.orEmpty(),
                hdr = ColorInfo.isTransferHdr(img.colorInfo),
                sons = sons,
                sousTitres = sousTitres,
            ),
            groupes,
        )
    }

    private fun nomEtTaille(context: Context, uri: Uri): Pair<String, Long> {
        if (uri.scheme == "file") return File(uri.path!!).let { it.name to it.length() }
        var nom = "Film"
        var taille = 0L
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !c.isNull(it) }?.let { nom = c.getString(it) }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { taille = c.getLong(it) }
                }
            }
        } catch (_: Exception) {
        }
        if (taille <= 0) {
            taille = try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
            } catch (_: Exception) {
                0L
            }
        }
        return nom to taille.coerceAtLeast(0)
    }

    private inline fun <T> avecExtracteur(context: Context, uri: Uri, defaut: T, action: (MediaExtractorCompat) -> T): T {
        val ex = MediaExtractorCompat(context)
        return try {
            ex.setDataSource(context, uri, null)
            val piste = (0 until ex.trackCount).firstOrNull {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return defaut
            ex.selectTrack(piste)
            action(ex)
        } catch (_: Exception) {
            defaut
        } finally {
            ex.release()
        }
    }

    /** Images par seconde, mesurées sur le début du film (l'indication du fichier manque souvent). */
    private fun cadence(context: Context, uri: Uri): Float = avecExtracteur(context, uri, 0f) { ex ->
        val instants = mutableListOf<Long>()
        while (instants.size < 100 && ex.sampleTime >= 0) {
            instants += ex.sampleTime
            if (!ex.advance()) break
        }
        instants.sort()
        // Les dernières images lues arrivent dans le désordre : on ne s'en sert pas.
        val utiles = instants.take((instants.size * 4 / 5).coerceAtLeast(minOf(instants.size, 2)))
        val etendue = if (utiles.size >= 2) utiles.last() - utiles.first() else 0L
        if (etendue <= 0) 0f else ((utiles.size - 1) * 1_000_000f / etendue).takeIf { it in 5f..240f } ?: 0f
    }

    /** Image complète la plus proche de cet instant (−1 si inconnue) : on coupe toujours là. */
    suspend fun repere(context: Context, uri: Uri, instantUs: Long): Long = withContext(Dispatchers.IO) {
        avecExtracteur(context, uri, -1L) { ex ->
            ex.seekTo(instantUs, MediaExtractorCompat.SEEK_TO_CLOSEST_SYNC)
            ex.sampleTime
        }
    }
}
