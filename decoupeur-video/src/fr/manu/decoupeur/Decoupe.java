package fr.manu.decoupeur;

import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Découpe un flux en parties .zip sans compression. Les octets de la vidéo ne changent pas. */
final class Decoupe {
    interface Sortie { OutputStream ouvrir(String nom) throws IOException; void fini() throws IOException; }
    interface Suivi { void progres(float f); boolean annule(); }
    static final class Annule extends IOException { Annule() { super("annule"); } }

    static int nombre(long taille, long partie) { return (int) Math.max(1, (taille + partie - 1) / partie); }

    static String propre(String nom) {
        String s = nom == null ? "" : nom.replaceAll("[^\\p{L}\\p{N} ._\\-]", "_").trim();
        return s.isEmpty() ? "video.mp4" : s;
    }

    static String racine(String nom) {
        int i = nom.lastIndexOf('.');
        return i > 0 ? nom.substring(0, i) : nom;
    }

    static int couper(InputStream in, long taille, long partie, String nom, Sortie out, Suivi suivi) throws IOException {
        String sur = propre(nom);
        int n = nombre(taille, partie);
        long s = (taille + n - 1) / n, fait = 0;
        byte[] b = new byte[1 << 18];
        for (int i = 0; i < n; i++) {
            long reste = Math.min(s, taille - fait);
            String zip = String.format(Locale.ROOT, "%s_partie_%02d_sur_%02d.zip", racine(sur), i + 1, n);
            ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(out.ouvrir(zip), 1 << 18));
            try {
                z.setLevel(0);
                z.setComment("partie " + (i + 1) + "/" + n + " ; taille totale " + taille);
                z.putNextEntry(new ZipEntry(String.format(Locale.ROOT, "%s.%03d", sur, i + 1)));
                while (reste > 0) {
                    if (suivi.annule()) throw new Annule();
                    int k = in.read(b, 0, (int) Math.min(b.length, reste));
                    if (k < 0) throw new EOFException("Vidéo plus courte que prévu : " + fait + " / " + taille);
                    z.write(b, 0, k);
                    reste -= k;
                    fait += k;
                    suivi.progres((float) ((double) fait / taille));
                }
                z.closeEntry();
            } finally {
                z.close();
            }
            out.fini();
        }
        return n;
    }
}
