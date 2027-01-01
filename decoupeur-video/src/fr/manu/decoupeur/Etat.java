package fr.manu.decoupeur;

import android.content.SharedPreferences;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Où en est le film : ce qui est choisi, préparé, envoyé. Tout est gardé quand l'application est fermée.
 * Une vidéo ou une photo est reconnue par sa clé « nom|taille », un fichier .zip par son nom.
 */
final class Etat {
    private final SharedPreferences p;

    Etat(SharedPreferences p) { this.p = p; }

    private Set<String> set(String c) { return new HashSet<String>(p.getStringSet("film_" + c, new HashSet<String>())); }
    private void set(String c, Set<String> s) { p.edit().putStringSet("film_" + c, s).apply(); }

    private Map<String, String[]> table(String c) {
        Map<String, String[]> m = new HashMap<String, String[]>();
        for (String x : set(c)) { String[] t = x.split("\t", -1); m.put(t[0], t); }
        return m;
    }
    private void table(String c, Map<String, String[]> m) {
        Set<String> s = new HashSet<String>();
        for (String[] t : m.values()) { StringBuilder b = new StringBuilder(t[0]); for (int i = 1; i < t.length; i++) b.append('\t').append(t[i]); s.add(b.toString()); }
        set(c, s);
    }

    boolean enPause() { return p.getBoolean("film_pause", false); }
    void pause(boolean oui) { p.edit().putBoolean("film_pause", oui).apply(); }

    void choix(String videos, String photos) { p.edit().putString("film_videos", videos).putString("film_photos", photos).apply(); }
    String choixVideos() { return p.getString("film_videos", ""); }
    String choixPhotos() { return p.getString("film_photos", ""); }

    /** Vrai si la personne a changé l'ordre à la main : il est alors gardé, et donné à Claude. */
    boolean ordreVideos() { return p.getBoolean("film_ordre_videos", false); }
    void ordreVideos(boolean oui) { p.edit().putBoolean("film_ordre_videos", oui).apply(); }
    boolean ordrePhotos() { return p.getBoolean("film_ordre_photos", false); }
    void ordrePhotos(boolean oui) { p.edit().putBoolean("film_ordre_photos", oui).apply(); }

    // ---- préparé

    synchronized void prete(String cle, String reglage, String debut) { Map<String, String[]> m = table("prets"); m.put(cle, new String[]{cle, reglage, debut}); table("prets", m); }
    synchronized void oublier(String cle) { Map<String, String[]> m = table("prets"); m.remove(cle); table("prets", m); }
    synchronized String reglage(String cle) { String[] t = table("prets").get(cle); return t == null ? null : t[1]; }
    /** Le début du nom des .zip de cette vidéo, ou null si elle n'est pas préparée. */
    synchronized String debut(String cle) { String[] t = table("prets").get(cle); return t == null ? null : t[2]; }
    /** Vrai si une autre vidéo utilise déjà ce début de nom. */
    synchronized boolean pris(String debut, String cle) {
        for (String[] t : table("prets").values()) if (t[2].equals(debut) && !t[0].equals(cle)) return true;
        return false;
    }

    synchronized int nouveauLot() { int n = p.getInt("film_lots", 0) + 1; p.edit().putInt("film_lots", n).apply(); return n; }
    synchronized void photo(String cle, int lot) { Map<String, String[]> m = table("lot"); m.put(cle, new String[]{cle, String.valueOf(lot)}); table("lot", m); }
    synchronized int lot(String cle) { String[] t = table("lot").get(cle); return t == null ? 0 : Integer.parseInt(t[1]); }
    synchronized void oublierLot(int lot) {
        Map<String, String[]> m = table("lot"), r = new HashMap<String, String[]>();
        for (String[] t : m.values()) if (!t[1].equals(String.valueOf(lot))) r.put(t[0], t);
        table("lot", r);
    }

    // ---- envoyé

    int envois() { return p.getInt("film_envois", 0); }
    boolean partie(String zip) { return p.getStringSet("film_partis", new HashSet<String>()).contains(zip); }
    void oublierPartie(String zip) { for (String c : new String[]{"partis", "annonces"}) { Set<String> s = set(c); if (s.remove(zip)) set(c, s); } }
    boolean envoyee(String cle) { return p.getStringSet("film_envoyees", new HashSet<String>()).contains(cle); }
    /** Les .zip dont Claude connaît déjà l'existence. */
    Set<String> annonces() { return set("annonces"); }

    /** Les fichiers donnés à l'appli Claude, en attendant de savoir s'ils sont bien partis. */
    void partis(Collection<String> zips) { set("attente", new HashSet<String>(zips)); }
    /** Vrai si la personne a dit que d'autres images viendraient encore. */
    boolean suitePrevue() { return p.getBoolean("film_suite", false); }
    void suitePrevue(boolean oui) { p.edit().putBoolean("film_suite", oui).apply(); }
    Set<String> enAttente() { return set("attente"); }

    /** L'envoi est bien parti. « tous » : les .zip présents sur le téléphone à ce moment-là. */
    synchronized void confirmer(Set<String> tous) {
        Set<String> a = set("attente"), partis = set("partis"), annonces = set("annonces");
        if (a.isEmpty()) return;
        partis.addAll(a);
        annonces.addAll(tous);
        annonces.addAll(a);
        noter(partis, annonces, annonces, envois() + 1);
        set("attente", new HashSet<String>());
    }

    /** Correction à la main : ce fichier est déjà chez Claude, ou il faut le renvoyer. « tous » : les .zip présents sur le téléphone. */
    synchronized void marquer(String zip, boolean envoye, Set<String> tous) {
        Set<String> partis = set("partis"), annonces = set("annonces");
        if (envoye) { partis.add(zip); annonces.add(zip); } else partis.remove(zip);
        Set<String> connus = new HashSet<String>(annonces);
        connus.addAll(tous);
        noter(partis, annonces, connus, envoye ? Math.max(1, envois()) : envois());
    }

    /** Enregistre les fichiers partis, et en déduit quelles vidéos et quelles photos sont entièrement envoyées. */
    private void noter(Set<String> partis, Set<String> annonces, Set<String> connus, int envois) {
        Set<String> envoyees = set("envoyees");
        for (String[] t : table("prets").values()) {
            boolean un = false, reste = false;
            for (String z : connus) if (z.startsWith(t[2])) { if (partis.contains(z)) un = true; else reste = true; }
            if (un && !reste) envoyees.add(t[0]); else if (reste) envoyees.remove(t[0]);
        }
        for (String[] t : table("lot").values()) {
            boolean un = false, reste = false;
            for (String z : connus) if (Photos.estPhotos(z) && String.valueOf(Photos.lot(z)).equals(t[1])) { if (partis.contains(z)) un = true; else reste = true; }
            if (un && !reste) envoyees.add(t[0]); else if (reste) envoyees.remove(t[0]);
        }
        p.edit().putStringSet("film_partis", partis).putStringSet("film_annonces", annonces).putStringSet("film_envoyees", envoyees).putInt("film_envois", envois).apply();
    }

    /** Nouveau film : tout oublier. */
    void vider() {
        SharedPreferences.Editor e = p.edit();
        for (String k : p.getAll().keySet()) if (k.startsWith("film_")) e.remove(k);
        e.apply();
    }
}
