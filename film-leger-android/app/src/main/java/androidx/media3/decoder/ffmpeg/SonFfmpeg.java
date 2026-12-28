package androidx.media3.decoder.ffmpeg;

import android.media.MediaCodec;
import android.view.Surface;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.decoder.SimpleDecoderOutputBuffer;
import androidx.media3.transformer.Codec;
import androidx.media3.transformer.ExportException;
import java.nio.ByteBuffer;

/**
 * Branche le décodeur de son FFmpeg (Dolby, DTS, TrueHD…) sur le moteur d'export de Media3, qui ne
 * connaît normalement que les décodeurs du téléphone.
 *
 * <p>Rangé dans ce paquet car FfmpegAudioDecoder n'est visible que d'ici.
 */
@OptIn(markerClass = UnstableApi.class)
public final class SonFfmpeg implements Codec {

  /** Assez grand pour un bloc TrueHD ou DTS-HD ; agrandi au besoin par le décodeur. */
  private static final int TAILLE_ENTREE = 256 * 1024;

  private static final int NOMBRE_TAMPONS = 8;

  private final Format format;
  private final FfmpegAudioDecoder decodeur;
  private final MediaCodec.BufferInfo infos = new MediaCodec.BufferInfo();

  @Nullable private DecoderInputBuffer entree;
  @Nullable private SimpleDecoderOutputBuffer sortie;
  @Nullable private Format formatSortie;
  private boolean entreeFinie;
  private boolean termine;

  /** Vrai si ce type de son peut être lu ici. */
  public static boolean saitLire(@Nullable String mime) {
    return mime != null && FfmpegLibrary.isAvailable() && FfmpegLibrary.supportsFormat(mime);
  }

  public SonFfmpeg(Format format) throws ExportException {
    this.format = format;
    try {
      decodeur =
          new FfmpegAudioDecoder(
              format, NOMBRE_TAMPONS, NOMBRE_TAMPONS, TAILLE_ENTREE, /* outputFloat= */ false);
    } catch (FfmpegDecoderException e) {
      throw erreur(e, ExportException.ERROR_CODE_DECODER_INIT_FAILED);
    }
  }

  @Override
  public Format getConfigurationFormat() {
    return format;
  }

  @Override
  public String getName() {
    return "ffmpeg";
  }

  @Override
  public Surface getInputSurface() {
    throw new UnsupportedOperationException();
  }

  @Override
  public boolean maybeDequeueInputBuffer(DecoderInputBuffer inputBuffer) throws ExportException {
    if (entreeFinie) {
      return false;
    }
    if (entree == null) {
      try {
        entree = decodeur.dequeueInputBuffer();
      } catch (FfmpegDecoderException e) {
        throw erreur(e, ExportException.ERROR_CODE_DECODING_FAILED);
      }
      if (entree == null) {
        return false;
      }
      entree.ensureSpaceForWrite(TAILLE_ENTREE);
      inputBuffer.data = entree.data;
      inputBuffer.clear();
    }
    return true;
  }

  @Override
  public void queueInputBuffer(DecoderInputBuffer inputBuffer) throws ExportException {
    DecoderInputBuffer remplie = entree;
    if (remplie == null) {
      throw new IllegalStateException("Aucun tampon en attente");
    }
    if (inputBuffer.isEndOfStream()) {
      remplie.clear();
      remplie.addFlag(C.BUFFER_FLAG_END_OF_STREAM);
      entreeFinie = true;
    } else {
      // Mêmes octets (tampon partagé) : seul l'instant est à recopier.
      remplie.timeUs = inputBuffer.timeUs;
    }
    entree = null;
    inputBuffer.data = null;
    try {
      decodeur.queueInputBuffer(remplie);
    } catch (FfmpegDecoderException e) {
      throw erreur(e, ExportException.ERROR_CODE_DECODING_FAILED);
    }
  }

  @Override
  public void signalEndOfInputStream() {
    throw new UnsupportedOperationException();
  }

  @Override
  public Format getInputFormat() {
    return format;
  }

  @Override
  @Nullable
  public Format getOutputFormat() throws ExportException {
    preparerSortie();
    return formatSortie;
  }

  @Override
  @Nullable
  public ByteBuffer getOutputBuffer() throws ExportException {
    return preparerSortie() ? sortie.data : null;
  }

  @Override
  @Nullable
  public MediaCodec.BufferInfo getOutputBufferInfo() throws ExportException {
    return preparerSortie() ? infos : null;
  }

  @Override
  public void releaseOutputBuffer(boolean render) {
    if (sortie != null) {
      sortie.release();
      sortie = null;
    }
  }

  @Override
  public void releaseOutputBuffer(long renderPresentationTimeUs) {
    releaseOutputBuffer(false);
  }

  @Override
  public boolean isEnded() {
    return termine && sortie == null;
  }

  @Override
  public void release() {
    releaseOutputBuffer(false);
    decodeur.release();
  }

  /** Prend le prochain morceau de son décodé, s'il est prêt. */
  private boolean preparerSortie() throws ExportException {
    if (sortie != null) {
      return true;
    }
    if (termine) {
      return false;
    }
    SimpleDecoderOutputBuffer prochaine;
    try {
      prochaine = decodeur.dequeueOutputBuffer();
    } catch (FfmpegDecoderException e) {
      throw erreur(e, ExportException.ERROR_CODE_DECODING_FAILED);
    }
    if (prochaine == null) {
      return false;
    }
    if (prochaine.isEndOfStream()) {
      prochaine.release();
      termine = true;
      return false;
    }
    if (formatSortie == null) {
      formatSortie =
          new Format.Builder()
              .setSampleMimeType(MimeTypes.AUDIO_RAW)
              .setChannelCount(decodeur.getChannelCount())
              .setSampleRate(decodeur.getSampleRate())
              .setPcmEncoding(decodeur.getEncoding())
              .build();
    }
    infos.set(0, prochaine.data.limit(), prochaine.timeUs, 0);
    sortie = prochaine;
    return true;
  }

  private ExportException erreur(Exception cause, int code) {
    return ExportException.createForCodec(
        cause,
        code,
        new ExportException.CodecInfo(
            format.toString(), /* isVideo= */ false, /* isDecoder= */ true, "ffmpeg"));
  }
}
