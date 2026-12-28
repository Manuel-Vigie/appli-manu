package fr.manu.filmleger.moteur

import android.content.Context
import android.media.metrics.LogSessionId
import android.os.Build
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.SonFfmpeg
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.transformer.Codec
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.EncoderUtil
import androidx.media3.transformer.ExportException

/**
 * Image : puce du téléphone. Son de cinéma : FFmpeg, fourni avec l'appli.
 * `sansPuce` : lit l'image par logiciel (plus lent), quand la puce bute sur un film.
 */
@OptIn(UnstableApi::class)
class Decodeurs(context: Context, sansPuce: Boolean = false) : Codec.DecoderFactory {
    private val telephone = DefaultDecoderFactory.Builder(context)
        .setEnableDecoderFallback(true)
        .setMediaCodecSelector { mime, securise, tunnel ->
            val tous = MediaCodecUtil.getDecoderInfos(mime, securise, tunnel)
            if (sansPuce) tous.sortedByDescending { it.softwareOnly } else tous
        }
        .build()

    override fun createForAudioDecoding(format: Format, logSessionId: LogSessionId?): Codec {
        val mime = format.sampleMimeType
        if (mime in SONS_DE_CINEMA && SonFfmpeg.saitLire(mime)) return SonFfmpeg(format)
        return try {
            telephone.createForAudioDecoding(format, logSessionId)
        } catch (e: ExportException) {
            if (SonFfmpeg.saitLire(mime)) SonFfmpeg(format) else throw e
        }
    }

    override fun createForVideoDecoding(
        format: Format,
        outputSurface: Surface,
        requestSdrToneMapping: Boolean,
        logSessionId: LogSessionId?,
    ): Codec = telephone.createForVideoDecoding(format, outputSurface, requestSdrToneMapping, logSessionId)

    private companion object {
        val SONS_DE_CINEMA = setOf(
            MimeTypes.AUDIO_AC3,
            MimeTypes.AUDIO_E_AC3,
            MimeTypes.AUDIO_E_AC3_JOC,
            MimeTypes.AUDIO_DTS,
            MimeTypes.AUDIO_DTS_HD,
            MimeTypes.AUDIO_TRUEHD,
        )
    }
}

/** Donne à l'encodeur la vraie cadence du film : il répartit mieux la place entre les images. */
@OptIn(UnstableApi::class)
class EncodeursCadence(private val base: Codec.EncoderFactory, private val ips: Float) : Codec.EncoderFactory {
    override fun createForAudioEncoding(format: Format, logSessionId: LogSessionId?): Codec =
        base.createForAudioEncoding(format, logSessionId)

    override fun createForVideoEncoding(format: Format, logSessionId: LogSessionId?): Codec =
        base.createForVideoEncoding(format.buildUpon().setFrameRate(ips).build(), logSessionId)

    override fun audioNeedsEncoding(): Boolean = base.audioNeedsEncoding()

    override fun videoNeedsEncoding(): Boolean = base.videoNeedsEncoding()
}

@OptIn(UnstableApi::class)
object Capacites {
    /** Le téléphone sait-il fabriquer du H.265 à cette taille avec sa puce (rapide) ? */
    fun hevc(largeur: Int, hauteur: Int): Boolean = try {
        val l = maxOf(largeur, hauteur)
        val h = minOf(largeur, hauteur)
        EncoderUtil.getSupportedEncoders(MimeTypes.VIDEO_H265).any {
            (Build.VERSION.SDK_INT < 29 || EncoderUtil.isHardwareAccelerated(it, MimeTypes.VIDEO_H265)) &&
                EncoderUtil.isSizeSupported(it, MimeTypes.VIDEO_H265, l, h)
        }
    } catch (_: Exception) {
        false
    }
}

/** Ramène les sons 5.1 ou 7.1 en stéréo, avec les dialogues (enceinte centrale) bien présents. */
@OptIn(UnstableApi::class)
fun melangeStereo(): AudioProcessor = ChannelMixingAudioProcessor().apply {
    putChannelMixingMatrix(ChannelMixingMatrix(1, 1, floatArrayOf(1f)))
    putChannelMixingMatrix(ChannelMixingMatrix(2, 2, floatArrayOf(1f, 0f, 0f, 1f)))
    val gauche = floatArrayOf(0.55f, 0f)
    val droite = floatArrayOf(0f, 0.55f)
    val centre = floatArrayOf(0.5f, 0.5f)
    val basses = floatArrayOf(0f, 0f)
    val arriereG = floatArrayOf(0.3f, 0f)
    val arriereD = floatArrayOf(0f, 0.3f)
    val arriereC = floatArrayOf(0.2f, 0.2f)
    fun table(vararg canaux: FloatArray) =
        putChannelMixingMatrix(ChannelMixingMatrix(canaux.size, 2, canaux.flatMap { it.toList() }.toFloatArray()))
    table(gauche, droite, centre)
    table(gauche, droite, arriereG, arriereD)
    table(gauche, droite, centre, arriereG, arriereD)
    table(gauche, droite, centre, basses, arriereG, arriereD)
    table(gauche, droite, centre, basses, arriereC, arriereG, arriereD)
    table(gauche, droite, centre, basses, arriereG, arriereD, arriereG, arriereD)
}
