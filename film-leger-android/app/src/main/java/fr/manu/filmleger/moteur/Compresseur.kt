package fr.manu.filmleger.moteur

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.trackselection.TrackSelector
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExoPlayerAssetLoader
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import fr.manu.filmleger.logique.Calcul
import fr.manu.filmleger.logique.Devis
import fr.manu.filmleger.logique.Mode
import fr.manu.filmleger.logique.PisteSon
import fr.manu.filmleger.logique.Textes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Une compression demandée. */
@OptIn(UnstableApi::class)
class Demande(val choisi: FilmChoisi, val devis: Devis, val son: PisteSon?, val hevc: Boolean)

/** Ce qui sort : les fichiers prêts à envoyer. */
class Resultat(val fichiers: List<File>, val tailleAvant: Long, val avertissement: String?)

class PlusDePlace(val manque: Long) : Exception("Place insuffisante")

@OptIn(UnstableApi::class)
class Compresseur(private val context: Context) {

    /** `suivi` reçoit l'avancement total (0 à 1) et, s'il y en a plusieurs, le numéro de la partie. */
    suspend fun executer(d: Demande, suivi: (Float, String?) -> Unit): Resultat {
        val film = d.choisi.film
        val dureeUs = film.dureeMs * 1000
        val sansPerte = d.devis.mode == Mode.ORIGINALE
        val besoin = d.devis.tailleTotale + 200_000_000L.coerceAtMost(d.devis.tailleTotale)
        val libre = withContext(Dispatchers.IO) { Dossier.placeLibre() }
        if (libre < besoin) throw PlusDePlace(besoin - libre)

        val tranches = if (d.devis.parties <= 1) {
            listOf(0L..dureeUs)
        } else {
            val reperes = (1 until d.devis.parties)
                .map { dureeUs * it / d.devis.parties }
                .associateWith { Sonde.repere(context, d.choisi.uri, it) }
            Calcul.decoupe(dureeUs, d.devis.parties) { reperes[it] ?: -1L }
        }

        val bruts = mutableListOf<File>()
        var hevc = d.hevc
        var sansPuce = false
        var tropCourt = false
        try {
            tranches.forEachIndexed { i, tranche ->
                val etape = if (tranches.size > 1) "Partie ${i + 1} sur ${tranches.size}" else null
                val clip = tranche.takeIf { tranches.size > 1 }
                val avance = { f: Float -> suivi((i + f) / tranches.size, etape) }
                avance(0f)
                val sortie = Dossier.nouveauPartiel()
                bruts += sortie
                var export: ExportResult? = null
                while (export == null) {
                    try {
                        export = exporter(d, clip, sansPerte, hevc, sansPuce, sortie, avance)
                    } catch (e: ExportException) {
                        // Chaque secours n'est tenté qu'une fois ; sinon l'erreur est montrée.
                        when {
                            sansPerte -> throw e
                            // La puce ne fabrique pas ce H.265 : on passe au H.264.
                            e.errorCode / 1000 == 4 && hevc -> hevc = false
                            // La puce bute sur l'image d'origine : on la lit par logiciel.
                            e.errorCode / 1000 == 3 && e.codecInfo?.isVideo == true && !sansPuce -> sansPuce = true
                            else -> throw e
                        }
                        Log.w("FilmLeger", "Nouvel essai (hevc=$hevc, sansPuce=$sansPuce)", e)
                    }
                }
                val attendu = (tranche.last - tranche.first) / 1000
                if (export.approximateDurationMs > 0 && export.approximateDurationMs < attendu * 0.97 - 1000) tropCourt = true
                // Fichier un peu trop gros malgré la marge : on le coupe en deux, sans perte.
                if (sortie.length() > Calcul.LIMITE_WHATSAPP) {
                    val moities = couperEnDeux(sortie)
                    bruts.remove(sortie)
                    bruts += moities
                }
            }
            val titre = Textes.titre(film.nom)
            val definitifs = withContext(Dispatchers.IO) {
                bruts.mapIndexed { i, brut ->
                    val final = Dossier.libre(Textes.nomPartie(titre, i + 1, bruts.size))
                    if (brut.renameTo(final)) final else error("Impossible de nommer le fichier final")
                }
            }
            Dossier.signaler(context, definitifs)
            return Resultat(
                definitifs,
                film.taille,
                if (tropCourt) "Le résultat est plus court que le film d'origine : vérifiez la fin avant de l'envoyer. Le fichier de départ est peut-être abîmé." else null,
            )
        } catch (e: Throwable) {
            bruts.forEach { it.delete() }
            throw e
        }
    }

    private suspend fun couperEnDeux(fichier: File): List<File> {
        val uri = Uri.fromFile(fichier)
        val choisi = Sonde.lire(context, uri)
        val dureeUs = choisi.film.dureeMs * 1000
        val repere = Sonde.repere(context, uri, dureeUs / 2)
        val morceaux = mutableListOf<File>()
        try {
            for (tranche in Calcul.decoupe(dureeUs, 2) { repere }) {
                val sortie = Dossier.nouveauPartiel()
                morceaux += sortie
                val copie = Demande(
                    choisi,
                    Devis(Mode.ORIGINALE, 1, choisi.film.largeur, choisi.film.hauteur, 0, 0, 0, 5),
                    choisi.film.sons.firstOrNull(),
                    true,
                )
                exporter(copie, tranche, sansPerte = true, hevc = true, sansPuce = false, sortie = sortie) {}
            }
        } catch (e: Throwable) {
            morceaux.forEach { it.delete() }
            throw e
        }
        fichier.delete()
        return morceaux
    }

    private suspend fun exporter(
        d: Demande,
        clip: LongRange?,
        sansPerte: Boolean,
        hevc: Boolean,
        sansPuce: Boolean,
        sortie: File,
        avance: (Float) -> Unit,
    ): ExportResult = withContext(Dispatchers.Main) {
        val fin = CompletableDeferred<ExportResult>()
        val transformer = transformateur(d, sansPerte, hevc, sansPuce)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    fin.complete(exportResult)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    fin.completeExceptionally(exportException)
                }
            })
            .build()
        try {
            coroutineScope {
                transformer.start(montage(d, clip, sansPerte), sortie.path)
                val suivi = launch {
                    val jauge = ProgressHolder()
                    while (isActive) {
                        if (transformer.getProgress(jauge) == Transformer.PROGRESS_STATE_AVAILABLE) avance(jauge.progress / 100f)
                        delay(500)
                    }
                }
                val resultat = fin.await()
                suivi.cancel()
                resultat
            }
        } catch (e: Throwable) {
            runCatching { transformer.cancel() }
            throw e
        }
    }

    private fun transformateur(d: Demande, sansPerte: Boolean, hevc: Boolean, sansPuce: Boolean): Transformer.Builder {
        val reglages = DefaultEncoderFactory.Builder(context)
        if (!sansPerte) {
            val debit = if (d.hevc && !hevc) minOf(d.devis.debitImage * 3L / 2, plafond(d)).toInt() else d.devis.debitImage
            reglages.setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(debit)
                    // Une image complète toutes les 4 s au lieu de 1 s : la place gagnée va aux détails.
                    .setiFrameIntervalSeconds(4f)
                    .build()
            )
        }
        if (Calcul.sonAConvertir(d.son)) {
            reglages.setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(Calcul.DEBIT_SON).build())
        }
        val encodeurs = EncodeursCadence(reglages.build(), d.choisi.film.imagesParSeconde)
        val chargeur = ExoPlayerAssetLoader.Factory(
            context,
            Decodeurs(context, sansPuce),
            Clock.DEFAULT,
            Sonde.usineSources(context),
            choixDesPistes(d),
            /* logSessionId = */ null,
            /* loadControl = */ null,
        )
        return Transformer.Builder(context)
            .setAssetLoaderFactory(chargeur)
            .setEncoderFactory(encodeurs)
            .setMaxDelayBetweenMuxerSamplesMs(120_000)
            .apply {
                if (d.son != null) setAudioMimeType(MimeTypes.AUDIO_AAC)
                if (!sansPerte) setVideoMimeType(if (hevc) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264)
            }
    }

    /** Débit d'image maximal pour rester sous la limite de WhatsApp. */
    private fun plafond(d: Demande): Long =
        Calcul.CIBLE_FICHIER * 8000 / d.choisi.film.dureeMs.coerceAtLeast(1) * d.devis.parties - d.devis.debitSon

    /** Garde la piste son choisie (VF, VO…) et pas une autre. */
    private fun choixDesPistes(d: Demande) = TrackSelector.Factory { ctx ->
        DefaultTrackSelector(ctx).apply {
            val choix = DefaultTrackSelector.Parameters.Builder()
                .setForceHighestSupportedBitrate(true)
                .setConstrainAudioChannelCountToDeviceCapabilities(false)
            d.son?.let { son ->
                choix.setPreferredAudioLanguage(son.langue)
                choix.addOverride(TrackSelectionOverride(d.choisi.groupes.get(son.groupe), 0))
            }
            setParameters(choix.build())
        }
    }

    private fun montage(d: Demande, clip: LongRange?, sansPerte: Boolean): Composition {
        val film = d.choisi.film
        val element = MediaItem.Builder().setUri(d.choisi.uri)
        if (clip != null) {
            element.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionUs(clip.first)
                    .apply { if (clip.last < film.dureeMs * 1000) setEndPositionUs(clip.last) }
                    .setStartsAtKeyFrame(sansPerte)
                    .build()
            )
        }
        val image = mutableListOf<Effect>()
        if (!sansPerte && (d.devis.largeur != film.largeur || d.devis.hauteur != film.hauteur)) {
            image += Presentation.createForWidthAndHeight(d.devis.largeur, d.devis.hauteur, Presentation.LAYOUT_SCALE_TO_FIT)
        }
        val son = mutableListOf<AudioProcessor>()
        if (Calcul.sonAConvertir(d.son)) {
            son += melangeStereo()
            if ((d.son?.frequence ?: 0) > 48_000) son += SonicAudioProcessor().apply { setOutputSampleRateHz(48_000) }
        }
        val edite = EditedMediaItem.Builder(element.build())
            .setRemoveAudio(d.son == null)
            .setEffects(Effects(son, image))
            .build()
        val composition = Composition.Builder(EditedMediaItemSequence.Builder(edite).build())
        // Films HDR : ramenés en couleurs normales, sinon l'image est grise chez la plupart des destinataires.
        if (film.hdr && !sansPerte) {
            composition.setHdrMode(
                if (Build.VERSION.SDK_INT >= 29) Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL
                else Composition.HDR_MODE_EXPERIMENTAL_FORCE_INTERPRET_HDR_AS_SDR
            )
        }
        return composition.build()
    }

    companion object {
        /** Explication simple d'un échec. */
        fun expliquer(e: Throwable): String = when {
            e is FilmIllisible -> e.message!!
            e is PlusDePlace -> "Il manque ${Textes.taille(e.manque)} de place sur le téléphone. Libérez de la place puis recommencez."
            e is ExportException -> when (e.errorCode) {
                ExportException.ERROR_CODE_DECODER_INIT_FAILED,
                ExportException.ERROR_CODE_DECODING_FAILED,
                ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                    if (e.codecInfo?.isVideo == false) "Le son de ce film est dans un format que l'appli ne sait pas lire. Essayez une autre piste son."
                    else "La puce vidéo du téléphone ne sait pas lire l'image de ce film (format rare ou fichier abîmé)."
                ExportException.ERROR_CODE_IO_FILE_NOT_FOUND,
                ExportException.ERROR_CODE_IO_NO_PERMISSION,
                ExportException.ERROR_CODE_IO_UNSPECIFIED ->
                    "Le film n'est plus accessible, ou le téléphone est plein. Choisissez-le de nouveau."
                ExportException.ERROR_CODE_MUXING_FAILED ->
                    "Impossible d'écrire le fichier : la mémoire du téléphone est peut-être pleine."
                else -> "La compression a échoué."
            }
            else -> "La compression a échoué."
        }

        /** Détail à copier pour demander de l'aide. */
        fun detail(e: Throwable): String = buildString {
            append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(", Android ").append(Build.VERSION.RELEASE)
            if (e is ExportException) {
                append('\n').append(e.errorCodeName)
                e.codecInfo?.let { append('\n').append(it) }
            }
            generateSequence(e) { it.cause }.take(4).forEach { append('\n').append(it.javaClass.simpleName).append(" : ").append(it.message?.take(300)) }
        }
    }
}
