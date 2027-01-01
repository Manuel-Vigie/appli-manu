package fr.manu.decoupeur;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Convertit une vidéo (4K par exemple) en H.264 1080p ou 720p, horizontal ou vertical.
 * Décodeur -> texture -> recadrage OpenGL -> encodeur -> fichier MP4.
 */
final class Convertisseur implements SurfaceTexture.OnFrameAvailableListener {

    private static final String VS =
            "attribute vec2 aPos;\n" +
            "uniform mat4 uTex;\n" +
            "uniform vec4 uCadre;\n" +
            "varying vec2 vTex;\n" +
            "void main() {\n" +
            "  gl_Position = vec4(aPos * 2.0 - 1.0, 0.0, 1.0);\n" +
            "  vec2 t = uCadre.xy + aPos * uCadre.zw;\n" +
            "  vTex = (uTex * vec4(t, 0.0, 1.0)).xy;\n" +
            "}\n";

    static final String FS =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision highp float;\n" +
            "uniform samplerExternalOES uImg;\n" +
            "uniform vec4 uPas;\n" +
            "varying vec2 vTex;\n" +
            "void main() {\n" +
            "  vec4 c = texture2D(uImg, vTex + uPas.xy + uPas.zw);\n" +
            "  c += texture2D(uImg, vTex + uPas.xy - uPas.zw);\n" +
            "  c += texture2D(uImg, vTex - uPas.xy + uPas.zw);\n" +
            "  c += texture2D(uImg, vTex - uPas.xy - uPas.zw);\n" +
            "  gl_FragColor = vec4(c.rgb * 0.25, 1.0);\n" +
            "}\n";

    private static final int EGL_RECORDABLE_ANDROID = 0x3142;

    private MediaExtractor lecteur, lecteurSon;
    private MediaCodec dec, enc;
    private MediaMuxer mux;
    private boolean muxLance;
    private int pisteVideo = -1, pisteSon = -1;
    private MediaFormat formatSon;
    private ByteBuffer tamponSon;
    private boolean sonFini = true;

    private EGLDisplay affichage = EGL14.EGL_NO_DISPLAY;
    private EGLContext contexte = EGL14.EGL_NO_CONTEXT;
    private EGLSurface surfaceEgl = EGL14.EGL_NO_SURFACE;
    private Surface surfaceEnc, surfaceDec;
    private SurfaceTexture texture;
    private HandlerThread fil;
    private int prog, locPos, locTex, locCadre, locPas;
    private final float[] mTex = new float[16];
    private FloatBuffer carre; // gardé en champ : OpenGL lit cette mémoire à chaque image

    private final Object verrou = new Object();
    private boolean imagePrete;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

    @Override public void onFrameAvailable(SurfaceTexture t) {
        synchronized (verrou) { imagePrete = true; verrou.notifyAll(); }
    }

    static int piste(MediaExtractor x, String debut) {
        for (int i = 0; i < x.getTrackCount(); i++) {
            String m = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (m != null && m.startsWith(debut) && !m.contains("jpeg")) return i;
        }
        return -1;
    }

    static int entier(MediaFormat f, String cle, int defaut) {
        if (!f.containsKey(cle)) return defaut;
        try { return f.getInteger(cle); } catch (RuntimeException e) {
            try { return Math.round(f.getFloat(cle)); } catch (RuntimeException e2) { return defaut; }
        }
    }

    void convertir(Context c, Uri source, FileDescriptor sortie, int outL, int outH, float pos, int debit, Decoupe.Suivi suivi) throws Exception {
        try {
            lecteur = new MediaExtractor();
            lecteur.setDataSource(c, source, null);
            int pv = piste(lecteur, "video/");
            if (pv < 0) throw new IOException("Aucune image trouvée dans ce fichier");
            lecteur.selectTrack(pv);
            MediaFormat fs = lecteur.getTrackFormat(pv);
            int sl = fs.getInteger(MediaFormat.KEY_WIDTH), sh = fs.getInteger(MediaFormat.KEY_HEIGHT);
            if (entier(fs, "rotation-degrees", 0) % 180 != 0) { int t = sl; sl = sh; sh = t; }
            long duree = fs.containsKey(MediaFormat.KEY_DURATION) ? fs.getLong(MediaFormat.KEY_DURATION) : 0;
            int ips = Math.max(1, Math.min(120, entier(fs, MediaFormat.KEY_FRAME_RATE, 30)));
            preparerSon(c, source);

            enc = creerEncodeur(outL, outH, ips, ips > 35 ? debit * 3 / 2 : debit);
            surfaceEnc = enc.createInputSurface();
            enc.start();
            preparerGl();

            int[] tx = new int[1];
            GLES20.glGenTextures(1, tx, 0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tx[0]);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            texture = new SurfaceTexture(tx[0]);
            fil = new HandlerThread("images");
            fil.start();
            texture.setOnFrameAvailableListener(this, new Handler(fil.getLooper()));
            surfaceDec = new Surface(texture);

            int transfert = entier(fs, "color-transfer", 0);
            if (transfert == 6 || transfert == 7) fs.setInteger("color-transfer-request", 3);
            dec = MediaCodec.createDecoderByType(fs.getString(MediaFormat.KEY_MIME));
            dec.configure(fs, surfaceDec, null, 0);
            dec.start();

            mux = MediaMuxer.class.getConstructor(FileDescriptor.class, int.class)
                    .newInstance(sortie, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            Cadre k = Cadre.calculer(sl, sh, outL, outH, pos);
            GLES20.glUseProgram(prog);
            GLES20.glViewport(0, 0, outL, outH);
            // La texture a son origine en bas : on retourne la position verticale du cadre.
            GLES20.glUniform4f(locCadre, k.x, 1f - k.y - k.h, k.l, k.h);
            // Forte réduction (4K vers 720p) : 4 lectures par pixel pour éviter le scintillement.
            boolean lisser = sh * k.h / outH > 2.2f;
            float pasX = lisser ? 0.25f * k.l / outL : 0f, pasY = lisser ? 0.25f * k.h / outH : 0f;

            boolean entreeFinie = false, decFini = false, fini = false;
            long dernier = System.nanoTime();
            MediaCodec.BufferInfo di = new MediaCodec.BufferInfo();
            while (!fini) {
                if (suivi.annule()) throw new Decoupe.Annule();
                while (!entreeFinie) {
                    int i = dec.dequeueInputBuffer(0);
                    if (i < 0) break;
                    ByteBuffer b = dec.getInputBuffer(i);
                    int n = lecteur.readSampleData(b, 0);
                    if (n < 0) {
                        dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        entreeFinie = true;
                    } else {
                        dec.queueInputBuffer(i, 0, n, lecteur.getSampleTime(), 0);
                        lecteur.advance();
                    }
                    dernier = System.nanoTime();
                }
                if (vider(decFini ? 10000 : 0)) { fini = true; break; }
                if (!decFini) {
                    int i = dec.dequeueOutputBuffer(di, 5000);
                    if (i >= 0) {
                        boolean eos = (di.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                        boolean image = di.size > 0 || !eos;
                        dec.releaseOutputBuffer(i, image);
                        if (image) {
                            attendreImage();
                            dessiner(pasX, pasY);
                            EGLExt.eglPresentationTimeANDROID(affichage, surfaceEgl, di.presentationTimeUs * 1000);
                            if (!EGL14.eglSwapBuffers(affichage, surfaceEgl)) throw new IOException("eglSwapBuffers " + EGL14.eglGetError());
                            if (duree > 0) suivi.progres(Math.min(1f, (float) di.presentationTimeUs / duree));
                        }
                        if (eos) { enc.signalEndOfInputStream(); decFini = true; }
                        dernier = System.nanoTime();
                    }
                }
                if (System.nanoTime() - dernier > 30_000_000_000L) throw new IOException("Conversion bloquée (aucune image depuis 30 s)");
            }
            ecrireSon(Long.MAX_VALUE);
            mux.stop();
            muxLance = false;
        } finally {
            liberer();
        }
    }

    private static MediaCodec creerEncodeur(int l, int h, int ips, int debit) throws IOException {
        for (int essai = 0; ; essai++) {
            MediaFormat f = MediaFormat.createVideoFormat("video/avc", l, h);
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            f.setInteger(MediaFormat.KEY_BIT_RATE, debit);
            f.setInteger(MediaFormat.KEY_FRAME_RATE, ips);
            f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2); // moins d'images complètes : plus net au même poids
            if (essai < 2) {
                f.setInteger("color-standard", 1);
                f.setInteger("color-range", 2);
                f.setInteger("color-transfer", 3);
            }
            if (essai < 1) {
                f.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh);
                f.setInteger("level", ips > 35 ? MediaCodecInfo.CodecProfileLevel.AVCLevel42 : MediaCodecInfo.CodecProfileLevel.AVCLevel41);
            }
            MediaCodec m = MediaCodec.createEncoderByType("video/avc");
            try {
                m.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                return m;
            } catch (RuntimeException e) {
                m.release();
                if (essai >= 2) throw new IOException("L'encodeur refuse " + l + "x" + h + " : " + e, e);
            }
        }
    }

    /** Récupère ce que l'encodeur a produit. Renvoie vrai à la fin de la vidéo. */
    private boolean vider(long attente) throws IOException {
        while (true) {
            int i = enc.dequeueOutputBuffer(info, attente);
            if (i == MediaCodec.INFO_TRY_AGAIN_LATER) return false;
            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (muxLance) continue;
                pisteVideo = mux.addTrack(enc.getOutputFormat());
                if (formatSon != null) pisteSon = mux.addTrack(formatSon);
                mux.start();
                muxLance = true;
                continue;
            }
            if (i < 0) continue;
            ByteBuffer b = enc.getOutputBuffer(i);
            boolean config = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
            if (!config && info.size > 0) {
                if (!muxLance) throw new IOException("Image reçue avant le format");
                b.position(info.offset);
                b.limit(info.offset + info.size);
                mux.writeSampleData(pisteVideo, b, info);
                ecrireSon(info.presentationTimeUs);
            }
            boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            enc.releaseOutputBuffer(i, false);
            if (eos) return true;
        }
    }

    /** Le son AAC, s'il y en a un, est recopié tel quel. */
    private void preparerSon(Context c, Uri source) throws IOException {
        lecteurSon = new MediaExtractor();
        lecteurSon.setDataSource(c, source, null);
        int p = piste(lecteurSon, "audio/mp4a");
        if (p < 0) return;
        lecteurSon.selectTrack(p);
        formatSon = lecteurSon.getTrackFormat(p);
        tamponSon = ByteBuffer.allocateDirect(Math.max(1 << 18, entier(formatSon, MediaFormat.KEY_MAX_INPUT_SIZE, 0)));
        sonFini = false;
    }

    private void ecrireSon(long jusque) {
        MediaCodec.BufferInfo s = new MediaCodec.BufferInfo();
        while (!sonFini && muxLance) {
            long t = lecteurSon.getSampleTime();
            if (t < 0) { sonFini = true; return; }
            if (t > jusque) return;
            tamponSon.clear();
            int n = lecteurSon.readSampleData(tamponSon, 0);
            if (n < 0) { sonFini = true; return; }
            s.set(0, n, t, MediaCodec.BUFFER_FLAG_KEY_FRAME);
            mux.writeSampleData(pisteSon, tamponSon, s);
            lecteurSon.advance();
        }
    }

    private void attendreImage() throws IOException {
        synchronized (verrou) {
            long fin = System.nanoTime() + 5_000_000_000L;
            while (!imagePrete) {
                long ms = (fin - System.nanoTime()) / 1_000_000;
                if (ms <= 0) throw new IOException("Image non reçue du décodeur");
                try { verrou.wait(ms); } catch (InterruptedException e) { throw new Decoupe.Annule(); }
            }
            imagePrete = false;
        }
        texture.updateTexImage();
        texture.getTransformMatrix(mTex);
    }

    private void dessiner(float pasX, float pasY) {
        GLES20.glUniformMatrix4fv(locTex, 1, false, mTex, 0);
        // Les décalages suivent la même transformation que l'image (rotation comprise).
        GLES20.glUniform4f(locPas, mTex[0] * pasX, mTex[1] * pasX, mTex[4] * pasY, mTex[5] * pasY);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    private void preparerGl() throws IOException {
        affichage = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] v = new int[2];
        if (!EGL14.eglInitialize(affichage, v, 0, v, 1)) throw new IOException("eglInitialize");
        int[] at = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE};
        EGLConfig[] cf = new EGLConfig[1];
        int[] n = new int[1];
        if (!EGL14.eglChooseConfig(affichage, at, 0, cf, 0, 1, n, 0) || n[0] < 1) throw new IOException("eglChooseConfig");
        contexte = EGL14.eglCreateContext(affichage, cf[0], EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        surfaceEgl = EGL14.eglCreateWindowSurface(affichage, cf[0], surfaceEnc, new int[]{EGL14.EGL_NONE}, 0);
        if (!EGL14.eglMakeCurrent(affichage, surfaceEgl, surfaceEgl, contexte)) throw new IOException("eglMakeCurrent " + EGL14.eglGetError());

        prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, shader(GLES20.GL_VERTEX_SHADER, VS));
        GLES20.glAttachShader(prog, shader(GLES20.GL_FRAGMENT_SHADER, FS));
        GLES20.glLinkProgram(prog);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new IOException("OpenGL : " + GLES20.glGetProgramInfoLog(prog));
        locPos = GLES20.glGetAttribLocation(prog, "aPos");
        locTex = GLES20.glGetUniformLocation(prog, "uTex");
        locCadre = GLES20.glGetUniformLocation(prog, "uCadre");
        locPas = GLES20.glGetUniformLocation(prog, "uPas");
        carre = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
        carre.put(new float[]{0, 0, 1, 0, 0, 1, 1, 1}).position(0);
        GLES20.glEnableVertexAttribArray(locPos);
        GLES20.glVertexAttribPointer(locPos, 2, GLES20.GL_FLOAT, false, 0, carre);
    }

    private static int shader(int type, String src) throws IOException {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IOException("Shader : " + GLES20.glGetShaderInfoLog(s));
        return s;
    }

    private void liberer() {
        try { if (dec != null) dec.stop(); } catch (RuntimeException e) { /* déjà arrêté */ }
        try { if (dec != null) dec.release(); } catch (RuntimeException e) { /* rien */ }
        try { if (enc != null) enc.stop(); } catch (RuntimeException e) { /* déjà arrêté */ }
        try { if (enc != null) enc.release(); } catch (RuntimeException e) { /* rien */ }
        try { if (mux != null) mux.release(); } catch (RuntimeException e) { /* fichier incomplet, supprimé ensuite */ }
        if (surfaceDec != null) surfaceDec.release();
        if (texture != null) texture.release();
        if (affichage != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(affichage, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (surfaceEgl != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(affichage, surfaceEgl);
            if (contexte != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(affichage, contexte);
            EGL14.eglReleaseThread();
        }
        if (surfaceEnc != null) surfaceEnc.release();
        if (fil != null) fil.quitSafely();
        if (lecteur != null) lecteur.release();
        if (lecteurSon != null) lecteurSon.release();
    }
}
