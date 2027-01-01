package fr.manu.essai;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ClipData;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;

/** Contrôle complet de Découpeur vidéo : appuie sur les vrais boutons, dans l'appli elle-même. Résultats dans le journal « ESSAI ». */
public final class Essai extends Instrumentation {
    private Activity a;
    private int num;

    @Override public void onCreate(Bundle b) { super.onCreate(b); start(); }

    // ------------------------------------------------ outils
    static void dire(String s) { Log.i("ESSAI", s); }
    static void verifier(String nom, boolean ok, String detail) { dire((ok ? "REUSSI " : "RATE ") + nom + (detail.isEmpty() ? "" : " :: " + detail.replace("\n", " / "))); }
    static void dormir(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { } }
    interface Test { boolean ok() throws Exception; }
    boolean attendre(Test t, int s) { for (int i = 0; i < s * 4; i++) { try { if (t.ok()) return true; } catch (Exception e) { } dormir(250); } return false; }

    Object champ(String n) throws Exception { Field f = a.getClass().getDeclaredField(n); f.setAccessible(true); return f.get(a); }
    boolean occupe() throws Exception { return (Boolean) champ("enCours"); }
    boolean libre(int s) { return attendre(new Test() { public boolean ok() throws Exception { return !occupe(); } }, s); }
    String texte(String c) throws Exception { return ((TextView) champ(c)).getText().toString(); }
    boolean vu(String c) throws Exception { return ((View) champ(c)).isShown(); }

    void textes(View v, List<TextView> l) {
        if (!v.isShown()) return;
        if (v instanceof TextView) l.add((TextView) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) textes(((ViewGroup) v).getChildAt(i), l);
    }
    List<TextView> textes() { final List<TextView> l = new ArrayList<TextView>(); runOnMainSync(new Runnable() { public void run() { textes(a.getWindow().getDecorView(), l); } }); return l; }
    TextView trouver(String motif) {
        Pattern p = Pattern.compile(motif, Pattern.DOTALL);
        for (TextView t : textes()) { if (p.matcher(t.getText()).find()) return t; CharSequence d = t.getContentDescription(); if (d != null && p.matcher(d).find()) return t; }
        return null;
    }
    /** Appuie sur un texte visible de la page. */
    boolean toucher(String motif) {
        final TextView t = trouver(motif);
        if (t == null) { dire("INTROUVABLE " + motif); return false; }
        final boolean[] ok = new boolean[1];
        runOnMainSync(new Runnable() { public void run() { View v = t; while (v != null && !v.isClickable()) v = v.getParent() instanceof View ? (View) v.getParent() : null; if (v != null && v.isEnabled()) ok[0] = v.performClick(); } });
        dormir(500);
        return ok[0];
    }
    AccessibilityNodeInfo noeud(AccessibilityNodeInfo n, Pattern p) {
        if (n == null) return null;
        if (n.getText() != null && p.matcher(n.getText()).find()) return n;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo r = noeud(n.getChild(i), p); if (r != null) return r; }
        return null;
    }
    boolean fenetre(final String motif, int s) { return attendre(new Test() { public boolean ok() { return noeud(getUiAutomation().getRootInActiveWindow(), Pattern.compile(motif, Pattern.CASE_INSENSITIVE | Pattern.DOTALL | Pattern.UNICODE_CASE)) != null; } }, s); }
    /** Appuie sur un bouton d'une fenêtre (dialogue). */
    boolean bouton(final String motif, int s) {
        boolean r = attendre(new Test() { public boolean ok() { AccessibilityNodeInfo n = noeud(getUiAutomation().getRootInActiveWindow(), Pattern.compile("^" + motif + "$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)); return n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK); } }, s);
        if (!r) dire("BOUTON INTROUVABLE " + motif);
        dormir(700);
        return r;
    }
    String shell(String c) {
        try {
            ParcelFileDescriptor p = getUiAutomation().executeShellCommand(c);
            InputStream i = new ParcelFileDescriptor.AutoCloseInputStream(p);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int k; (k = i.read(b)) >= 0; ) o.write(b, 0, k);
            i.close();
            return o.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }
    void sauver(Bitmap b, String nom) {
        try {
            File d = new File(getTargetContext().getExternalFilesDir(null), "cap");
            d.mkdirs();
            FileOutputStream s = new FileOutputStream(new File(d, String.format("%02d_%s.jpg", ++num, nom)));
            b.compress(Bitmap.CompressFormat.JPEG, 72, s);
            s.close();
        } catch (Exception e) { dire("CAPTURE RATEE " + nom + " " + e); }
    }
    /** La page entière, même ce qui dépasse de l'écran. */
    void page(final String nom) {
        dormir(300);
        runOnMainSync(new Runnable() { public void run() { try {
            View p = ((ScrollView) champ("defile")).getChildAt(0);
            float e = 480f / p.getWidth();
            Bitmap b = Bitmap.createBitmap(480, Math.min(9000, Math.round(p.getHeight() * e)), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(0xFFF4F1EE);
            c.scale(e, e);
            p.draw(c);
            sauver(b, nom);
        } catch (Exception x) { dire("CAPTURE RATEE " + nom + " " + x); } } });
    }
    void ecran(String nom) {
        dormir(400);
        Bitmap b = getUiAutomation().takeScreenshot();
        if (b == null) return;
        Bitmap c = b.copy(Bitmap.Config.ARGB_8888, false);
        sauver(Bitmap.createScaledBitmap(c, 480, 480 * c.getHeight() / c.getWidth(), true), nom);
    }

    /** Rend ces fichiers comme si la personne les avait cochés dans la fenêtre d'Android. */
    boolean choisir(String motif, String type, String... noms) throws Exception {
        IntentFilter f = new IntentFilter(Intent.ACTION_OPEN_DOCUMENT);
        f.addCategory(Intent.CATEGORY_OPENABLE);
        f.addDataType(type);
        Intent r = new Intent();
        Uri u = Uri.parse("content://fr.manu.fichiers/" + noms[0]);
        if (noms.length == 1) r.setData(u);
        else { ClipData c = ClipData.newRawUri("x", u); for (int i = 1; i < noms.length; i++) c.addItem(new ClipData.Item(Uri.parse("content://fr.manu.fichiers/" + noms[i]))); r.setClipData(c); }
        ActivityMonitor m = new ActivityMonitor(f, new ActivityResult(Activity.RESULT_OK, r), true);
        addMonitor(m);
        boolean t = toucher(motif);
        attendre(new Test() { public boolean ok() { return false; } }, 1);
        int h = m.getHits();
        removeMonitor(m);
        return t && h == 1;
    }
    List<?> liste(String c) throws Exception { return (List<?>) champ(c); }
    String noms(String c) throws Exception {
        StringBuilder b = new StringBuilder();
        for (Object o : liste(c)) { Object p = o; if (c.equals("photos")) { Field q = o.getClass().getDeclaredField("p"); q.setAccessible(true); p = q.get(o); } Field f = p.getClass().getDeclaredField("nom"); f.setAccessible(true); b.append(f.get(p)).append(' '); }
        return b.toString().trim();
    }
    String voix() throws Exception { StringBuilder b = new StringBuilder(); for (Object u : liste("voix")) b.append(((Uri) u).getLastPathSegment()).append(' '); return b.toString().trim(); }

    void etape(int n, boolean ouvrir) throws Exception {
        boolean[] o = (boolean[]) champ("ouverte");
        if (o[n - 1] != ouvrir) toucher("^[▶▼] " + n + " · ");
    }
    /** Une étape repliée (▶) ne doit rien montrer en dessous. */
    void repli(String quand) throws Exception {
        final StringBuilder b = new StringBuilder();
        final boolean[] o = (boolean[]) champ("ouverte");
        runOnMainSync(new Runnable() { public void run() { try {
            LinearLayout c = (LinearLayout) champ("colonne");
            for (int i = 0; i < 5; i++) {
                if (o[i]) continue;
                View h = (View) champ("etape" + (i + 1));
                int de = c.indexOfChild(h) + 1, a = i < 4 ? c.indexOfChild((View) champ("etape" + (i + 2))) : c.getChildCount();
                for (int k = de; k < a; k++) { View v = c.getChildAt(k); if (v.getVisibility() == View.VISIBLE && v.getHeight() > 0) b.append("étape ").append(i + 1).append(" repliée mais visible : ").append(v instanceof TextView ? ((TextView) v).getText().toString().split("\n")[0] : v.getClass().getSimpleName()).append(" ; "); }
            }
        } catch (Exception e) { b.append(e); } } });
        verifier("repli correct, " + quand, b.length() == 0, b.toString());
    }

    int recus; String message = "";
    /** Ce que la fausse appli Claude a reçu. */
    boolean recu() {
        if (!fenetre("^Bien recu", 20)) { dire("RIEN RECU"); return false; }
        String[] l = shell("logcat -d -v raw -s RECU").split("\n");
        int d = -1;
        for (int i = 0; i < l.length; i++) if (l[i].startsWith("DEBUT")) d = i;
        if (d < 0) return false;
        recus = Integer.parseInt(l[d].replaceAll(".*lus=", "").trim());
        StringBuilder b = new StringBuilder();
        for (int i = d + 1; i < l.length; i++) if (l[i].startsWith("| ")) b.append(l[i].substring(2)).append('\n');
        message = b.toString();
        getUiAutomation().performGlobalAction(1);
        dormir(1500);
        return true;
    }
    void lancer() {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setClassName("fr.manu.decoupeur", "fr.manu.decoupeur.MainActivity");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        a = startActivitySync(i);
        dormir(1500);
        libre(60);
        dormir(500);
    }
    void relancer() { runOnMainSync(new Runnable() { public void run() { a.finish(); } }); dormir(2000); lancer(); }
    int appelListe(String m) throws Exception { Method x = a.getClass().getDeclaredMethod(m); x.setAccessible(true); return ((List<?>) x.invoke(a)).size(); }

    boolean preparer(int s) throws Exception {
        etape(4, true);
        if (!toucher("^Préparer les fichiers$")) return false;
        boolean r = libre(s);
        dormir(700);
        return r;
    }

    // ------------------------------------------------ le contrôle
    @Override public void onStart() {
        try { controle(); } catch (Throwable e) { dire("ARRET " + Log.getStackTraceString(e)); ecran("arret"); }
        dire("FINI");
        finish(Activity.RESULT_OK, new Bundle());
    }

    void controle() throws Exception {
        lancer();
        page("depart");
        ecran("depart_ecran");
        repli("au premier démarrage");

        // ---- vidéos
        etape(1, true);
        page("etape1_ouverte");
        verifier("le bouton des vidéos ouvre la fenêtre et rend 3 vidéos", choisir("^Choisir des vidéos$", "video/*", "DJI_20261230125402_0111_D.mp4", "VID_20261230_120646.mp4", "DJI_20261230120649_0104_D.mp4"), "");
        verifier("pendant la lecture, le message « Lecture des vidéos » se voit", vu("etat"), "texte : " + texte("etat"));
        libre(60); dormir(500);
        verifier("trois vidéos choisies", liste("videos").size() == 3, noms("videos"));
        verifier("rangées par heure de prise", noms("videos").equals("VID_20261230_120646.mp4 DJI_20261230120649_0104_D.mp4 DJI_20261230125402_0111_D.mp4"), noms("videos"));
        repli("après l'ajout de vidéos");
        toucher("Vidéos choisies");
        page("videos_choisies");
        // ordre à la main
        toucher("^Descendre VID_20261230_120646");
        String ordre = noms("videos");
        verifier("▼ descend la vidéo", ordre.startsWith("DJI_20261230120649_0104_D.mp4 VID"), ordre);
        relancer();
        verifier("l'ordre choisi à la main est gardé à la réouverture", noms("videos").equals(ordre), noms("videos"));
        repli("à la réouverture");

        // ---- préparation en 1080p
        etape(4, true);
        page("etape4_avant");
        long t = System.nanoTime();
        verifier("préparation de 3 vidéos en 1080p", preparer(240), (System.nanoTime() - t) / 1000000000L + " s ; " + texte("etat"));
        verifier("trois .zip prêts", appelListe("lister") == 3, appelListe("lister") + " ; " + texte("resultat"));
        verifierVideo();
        page("etape4_apres");
        etape(4, false);
        repli("étape 4 refermée après la préparation");
        page("etape4_refermee");

        // ---- pause
        etape(1, true);
        toucher("^Mettre en pause$");
        verifier("la pause est expliquée", bouton("Compris", 8), "");
        relancer();
        verifier("le film est en pause à la réouverture", vu("blocPause") && liste("videos").size() == 3, noms("videos"));
        etape(5, true);
        toucher("^Rajouter des vidéos ou des photos$");
        dormir(600);
        verifier("« Rajouter » mène à un bouton d'ajout visible", vu("choisir"), "");
        etape(1, true);
        verifier("ajout de 3 vidéos après la pause", choisir("^Ajouter des vidéos$", "video/*", "VID_20261230_121133.mp4", "DJI_20261230121418_0106_D.mp4", "DJI_20261230121253_0105_D.mp4"), "");
        libre(60); dormir(500);
        verifier("six vidéos", liste("videos").size() == 6, noms("videos"));
        verifier("ajout d'une photo", choisir("^Choisir des photos$", "image/*", "IMG_20261230_123000.jpg") && libre(30), "");
        dormir(500);
        verifier("une photo", liste("photos").size() == 1, noms("photos"));
        verifier("seconde préparation", preparer(300), texte("etat"));
        verifier("sept fichiers, sans refaire les premiers", appelListe("lister") == 7, texte("resultat"));

        // ---- voix, cochées dans le désordre comme le fait la fenêtre d'Android (la plus récente d'abord)
        etape(4, false);
        etape(2, true);
        page("etape2");
        verifier("ajout de 2 fichiers audio", choisir("^Ajouter la voix", "audio/*", "cartesia_2026-12-31T09_29_20Z.wav", "cartesia_2026-12-31T09_25_42Z.wav"), voix());
        verifier("les voix sont rangées par heure, comme les vidéos", voix().startsWith("cartesia_2026-12-31T09_25"), voix());
        repli("après l'ajout de la voix");
        page("etape2_voix");
        etape(3, true);
        page("etape3");
        etape(2, false); etape(3, false); etape(4, true); etape(5, true);
        page("avant_envoi");
        int nb = 7;

        // ---- envoi 1
        verifier("bouton de l'envoi 1", toucher("^Envoyer à Claude : envoi 1 sur 2"), texte("envoyer"));
        verifier("la fiche incomplète est signalée", fenetre("La fiche n'est pas complète", 5), "");
        ecran("fiche_incomplete");
        bouton("Envoyer quand même", 5);
        ecran("envoi1");
        bouton("Envoyer", 5);
        boolean r = recu();
        verifier("l'envoi 1 arrive, tous les fichiers lisibles", r && recus == 4, recus + " fichiers");
        dire("MESSAGE1 " + message.replace("\n", " ¶ "));
        verifier("le message 1 tient compte de la voix déjà jointe", !message.contains("Écris-moi son texte"), "il demande encore d'écrire le texte et d'attendre l'audio");
        verifier("le message donne l'ordre choisi pour les vidéos", message.contains("0104") && message.contains("120646"), "l'ordre ▲ ▼ n'est écrit nulle part");
        bouton("Oui, c'est parti", 10);
        page("apres_envoi1");

        // ---- envoi 2, d'abord raté
        toucher("^Envoyer à Claude : envoi 2 sur 2");
        bouton("Oui, tout est là", 6);
        r = recu();
        verifier("l'envoi 2 arrive avec les 2 voix", r && recus == 5, recus + " fichiers");
        dire("MESSAGE2 " + message.replace("\n", " ¶ "));
        bouton("Non, à refaire", 10);
        toucher("^Envoyer à Claude : envoi 2 sur 2");
        bouton("Oui, tout est là", 6);
        r = recu();
        verifier("après « Non, à refaire », les voix repartent aussi", r && recus == 5, recus + " fichiers au lieu de 5");
        bouton("Oui, c'est parti", 10);
        dormir(500);
        verifier("tout est envoyé", appelListe("aEnvoyer") == 0, texte("resultat"));
        page("tout_envoye");
        etape(4, false); etape(4, true); etape(5, false); etape(5, true);
        verifier("après repli et dépli, pas de réglage ni de bouton en trop", !vu("blocParEnvoi") && !vu("envoyer") && !vu("relire"), "fichiers par envoi : " + vu("blocParEnvoi") + ", bouton envoyer : " + vu("envoyer") + ", relire : " + vu("relire"));
        page("tout_envoye_rouvert");

        // ---- créer le film
        toucher("^Tout est là : créer le film$");
        if (fenetre("La voix n'est pas encore envoyée", 2)) { bouton("Compris", 3); toucher("^(Envoyer|Renvoyer) la voix à Claude$"); r = recu(); verifier("envoi de la voix seule", r && recus == 2, recus + ""); toucher("^Tout est là : créer le film$"); }
        ecran("creer_le_film");
        bouton("Créer le film", 5);
        r = recu();
        verifier("« Créer le film » arrive chez Claude", r && message.contains("Tout est là"), message);

        // ---- supprimer les .zip
        toucher("^Supprimer les fichiers .zip$");
        bouton("Supprimer", 5);
        dormir(800);
        verifier("les .zip sont supprimés", appelListe("lister") == 0, "");
        verifier("sans .zip, la voix et « Créer le film » restent accessibles", trouver("Renvoyer la voix|Envoyer la voix") != null && trouver("créer le film") != null, "");
        page("zip_supprimes");

        // ---- annuler une préparation
        etape(1, true);
        choisir("^Ajouter des vidéos$", "video/*", "DJI_20261230130000_0112_D.mp4");
        libre(30); dormir(500);
        etape(4, true);
        toucher("^Préparer les fichiers$");
        dormir(1200);
        toucher("^Annuler$");
        verifier("annulation propre", libre(40) && appelListe("lister") == 0, texte("etat") + " ; restes : " + appelListe("lister"));

        // ---- nouveau film
        etape(5, true);
        toucher("^Commencer un nouveau film$");
        ecran("nouveau_film");
        bouton("Nouveau film", 5);
        dormir(800);
        verifier("nouveau film : vidéos et photos vidées", liste("videos").isEmpty() && liste("photos").isEmpty(), "");
        verifier("nouveau film : la voix de l'ancien film est oubliée", liste("voix").isEmpty(), "reste : " + voix());
        page("nouveau_film");
        relancer();
        verifier("nouveau film, rouvert : pas d'ancienne voix", liste("voix").isEmpty(), "reste : " + voix());

        // ---- grands caractères
        shell("settings put system font_scale 1.3");
        dormir(1500);
        relancer();
        for (int i = 1; i <= 1; i++) etape(i, true);
        choisir("^Choisir des vidéos$", "video/*", "DJI_20261230125402_0111_D.mp4", "VID_20261230_120646.mp4");
        libre(40); dormir(500);
        toucher("Vidéos choisies");
        for (int i = 2; i <= 5; i++) etape(i, true);
        page("grands_caracteres");
        shell("settings put system font_scale 1.0");
    }

    /** Recolle une vidéo préparée et vérifie qu'elle se lit. */
    void verifierVideo() throws Exception {
        Method m = a.getClass().getDeclaredMethod("lister");
        m.setAccessible(true);
        File f = new File(getTargetContext().getCacheDir(), "recollee.mp4");
        FileOutputStream s = new FileOutputStream(f);
        String n = "";
        for (Object p : (List<?>) m.invoke(a)) {
            Field fu = p.getClass().getDeclaredField("uri"), fn = p.getClass().getDeclaredField("nom");
            fu.setAccessible(true); fn.setAccessible(true);
            if (!((String) fn.get(p)).startsWith("DJI_20261230120649")) continue;
            n = (String) fn.get(p);
            ZipInputStream z = new ZipInputStream(getTargetContext().getContentResolver().openInputStream((Uri) fu.get(p)));
            z.getNextEntry();
            byte[] b = new byte[65536];
            for (int k; (k = z.read(b)) >= 0; ) s.write(b, 0, k);
            z.close();
        }
        s.close();
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        r.setDataSource(f.getPath());
        String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) + "x" + r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) + ", " + r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) + " ms, " + f.length() + " octets";
        Bitmap b = r.getFrameAtTime(1000000);
        r.release();
        verifier("la vidéo recollée se lit en 1920x1080", d.startsWith("1920x1080") && b != null, n + " : " + d);
    }
}
