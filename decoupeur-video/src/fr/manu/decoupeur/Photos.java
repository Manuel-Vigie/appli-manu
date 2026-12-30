package fr.manu.decoupeur;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Range les photos dans des .zip, sans toucher à leur qualité. Une photo n'est jamais coupée en deux. */
final class Photos {
    interface Source { InputStream ouvrir() throws IOException; }
    static final class Photo { String nom; long taille, quand; Source source; }

    static final String DEBUT = "Photos_";
    private static final Pattern NOMBRE = Pattern.compile("^Photos_([0-9]+)_partie_[0-9]+_sur_[0-9]+.*");

    private static final Pattern LOT = Pattern.compile("_lot_([0-9]+)");

    static boolean estPhotos(String zip) { return NOMBRE.matcher(zip).matches(); }

    /** Nombre total de photos, lu dans le nom d'un .zip. */
    static int total(String zip) { Matcher m = NOMBRE.matcher(zip); return m.matches() ? Integer.parseInt(m.group(1)) : 0; }

    /** Numéro du lot de photos : 1 pour les premières, 2 et plus pour celles ajoutées ensuite. */
    static int lot(String zip) { Matcher m = LOT.matcher(zip); return m.find() ? Integer.parseInt(m.group(1)) : 1; }

    static List<List<Photo>> groupes(List<Photo> l, long partie) {
        List<List<Photo>> g = new ArrayList<List<Photo>>();
        List<Photo> c = null;
        long t = 0;
        for (Photo p : l) {
            if (c == null || t + p.taille > partie) { c = new ArrayList<Photo>(); g.add(c); t = 0; }
            c.add(p);
            t += p.taille;
        }
        return g;
    }

    static String unique(String nom, Set<String> pris) {
        String s = Decoupe.propre(nom), r = Decoupe.racine(s), x = s.substring(r.length());
        for (int k = 2; !pris.add(s.toLowerCase(Locale.ROOT)); k++) s = r + "_" + k + x;
        return s;
    }

    static int emballer(List<Photo> l, long partie, int lot, Decoupe.Sortie out, Decoupe.Suivi suivi) throws IOException {
        List<List<Photo>> g = groupes(l, partie);
        long total = 0, fait = 0;
        for (Photo p : l) total += p.taille;
        Set<String> pris = new HashSet<String>();
        byte[] b = new byte[1 << 18];
        for (int i = 0; i < g.size(); i++) {
            ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(out.ouvrir(String.format(Locale.ROOT, DEBUT + "%d_partie_%02d_sur_%02d%s.zip", l.size(), i + 1, g.size(), lot > 1 ? "_lot_" + lot : "")), 1 << 18));
            try {
                z.setLevel(0);
                z.setComment("photos entieres ; partie " + (i + 1) + "/" + g.size() + " ; " + g.get(i).size() + " photos sur " + l.size());
                for (Photo p : g.get(i)) {
                    ZipEntry e = new ZipEntry(unique(p.nom, pris));
                    if (p.quand > 0) e.setTime(p.quand);
                    z.putNextEntry(e);
                    InputStream in = p.source.ouvrir();
                    if (in == null) throw new IOException("Photo inaccessible : " + p.nom);
                    try {
                        for (int k; (k = in.read(b)) >= 0; ) {
                            if (suivi.annule()) throw new Decoupe.Annule();
                            z.write(b, 0, k);
                            fait += k;
                            suivi.progres((float) Math.min(1.0, (double) fait / Math.max(1, total)));
                        }
                    } finally { in.close(); }
                    z.closeEntry();
                }
            } finally { z.close(); }
            out.fini();
        }
        return g.size();
    }
}
