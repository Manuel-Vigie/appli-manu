package fr.manu.decoupeur;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Cherche la dernière version publiée sur GitHub (dépôt public appli-manu), la télécharge, la vérifie,
 * puis la confie à l'installateur d'Android, qui demande toujours confirmation.
 * Internet ne sert qu'à lire ces deux fichiers : rien n'est envoyé.
 */
final class MiseAJour {
    static final int REPOS = 0, CHERCHE = 1, A_JOUR = 2, TELECHARGE = 3, PRETE = 4, ERREUR = 5;
    private static final String[] ADRESSES = {
            "https://raw.githubusercontent.com/Manuel-Vigie/appli-manu/main/decoupeur-video/",
            "https://manuel-vigie.github.io/appli-manu/decoupeur-video/"};
    private static final long ENTRE_DEUX = 5 * 60_000L;

    // Gardé tant que l'application vit, même si l'écran est recréé.
    static int etat = REPOS;
    static String message = "";
    static Version dispo;
    static Runnable quand;
    private static boolean occupe;
    private static long derniere;
    private static final Handler ui = new Handler(Looper.getMainLooper());

    private MiseAJour() { }

    static File fichier(Context c) { return new File(new File(c.getCacheDir(), "maj"), "DecoupeurVideo.apk"); }

    static Version installee(Context c) {
        Version v = new Version();
        try {
            InputStream e = c.getAssets().open("version.json");
            try { v = Version.lire(new String(Version.toutLire(e, 1_000_000), "UTF-8")); } finally { e.close(); }
        } catch (IOException e) { /* la version vient alors du paquet */ } catch (JSONException e) { /* idem */ }
        try {
            PackageInfo i = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            v.code = i.versionCode;
            v.nom = i.versionName;
        } catch (PackageManager.NameNotFoundException e) { /* impossible : c'est cette application */ }
        return v;
    }

    /** Une nouvelle version est téléchargée, vérifiée et prête à installer. */
    static boolean prete(Context c) { return etat == PRETE && dispo != null && fichier(c).isFile(); }

    private static void changer(final int e, final String m) {
        ui.post(new Runnable() { @Override public void run() { etat = e; message = m; if (quand != null) quand.run(); } });
    }

    /** À l'ouverture : au plus une recherche toutes les cinq minutes, sans rien dire s'il n'y a pas de réseau. */
    static void verifierSiBesoin(Context c) {
        if (derniere == 0 || SystemClock.elapsedRealtime() - derniere > ENTRE_DEUX) verifier(c, false);
    }

    static void verifier(Context contexte, final boolean demande) {
        if (occupe) return;
        occupe = true;
        derniere = SystemClock.elapsedRealtime();
        final Context c = contexte.getApplicationContext();
        final Version prete = prete(c) ? dispo : null;
        if (prete == null) { etat = CHERCHE; message = ""; if (quand != null) quand.run(); }
        new Thread(new Runnable() { @Override public void run() {
            try {
                chercher(c, prete);
            } catch (IOException e) {
                if (prete != null) changer(PRETE, "");
                else if (demande) changer(ERREUR, e instanceof Refus ? e.getMessage() : "Je n'arrive pas à joindre GitHub. Vérifie ta connexion, puis réessaie.");
                else changer(REPOS, "");
            } catch (Exception e) {
                changer(prete != null ? PRETE : ERREUR, prete != null ? "" : "Recherche impossible (" + e.getClass().getSimpleName() + ").");
            } finally {
                ui.post(new Runnable() { @Override public void run() { occupe = false; } });
            }
        } }, "mise-a-jour").start();
    }

    private static final class Refus extends IOException { Refus(String m) { super(m); } }

    private static void chercher(Context c, Version prete) throws IOException, JSONException {
        int installee = installee(c).code;
        IOException souci = null;
        for (String base : ADRESSES) {
            try {
                final Version v = Version.lire(new String(ouvrir(base + "version.json?t=" + System.currentTimeMillis(), 1_000_000), "UTF-8"));
                if (v.code <= installee) { fichier(c).delete(); changer(A_JOUR, ""); return; }
                if (prete != null && v.code <= prete.code) { changer(PRETE, ""); return; }
                if (!v.complete()) throw new Refus("La nouvelle version n'est pas encore complète sur GitHub. Réessaie dans quelques minutes.");
                ui.post(new Runnable() { @Override public void run() { dispo = v; } });
                changer(TELECHARGE, "");
                byte[] b = ouvrir(base + v.apk + "?v=" + v.sha256, v.taille);
                if (b.length != v.taille || !Version.empreinte(b).equals(v.sha256)) throw new Refus("Le fichier reçu n'est pas le bon. Réessaie dans quelques minutes.");
                File f = fichier(c);
                f.getParentFile().mkdirs();
                FileOutputStream s = new FileOutputStream(f);
                try { s.write(b); } finally { s.close(); }
                PackageInfo i = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
                if (i == null || !c.getPackageName().equals(i.packageName) || i.versionCode <= installee) {
                    f.delete();
                    throw new Refus("Le fichier reçu n'est pas une nouvelle version de cette application.");
                }
                changer(PRETE, "");
                return;
            } catch (IOException e) { if (souci == null || e instanceof Refus) souci = e; }
        }
        throw souci;
    }

    private static byte[] ouvrir(String adresse, long max) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(adresse).openConnection();
        h.setConnectTimeout(12_000);
        h.setReadTimeout(25_000);
        h.setUseCaches(false);
        try {
            if (h.getResponseCode() != 200) throw new IOException("code " + h.getResponseCode());
            InputStream e = h.getInputStream();
            try { return Version.toutLire(e, max); } finally { e.close(); }
        } finally { h.disconnect(); }
    }

    /** Android 8 et plus : l'autorisation « Installer des applis inconnues » se donne une fois pour cette application. */
    static boolean autorisee(Context c) {
        try { return (Boolean) PackageManager.class.getMethod("canRequestPackageInstalls").invoke(c.getPackageManager()); }
        catch (Exception e) { return true; }
    }

    static void reglage(Activity a) {
        a.startActivity(new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES", Uri.parse("package:" + a.getPackageName())));
    }

    static void installer(Activity a) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(Uri.parse("content://" + Partage.AUTORITE + "/" + fichier(a).getName()), Partage.TYPE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        a.startActivity(i);
    }
}
