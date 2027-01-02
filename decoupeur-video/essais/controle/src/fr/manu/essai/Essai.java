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

    private String partie;

    @Override public void onCreate(Bundle b) { super.onCreate(b); partie = b.getString("partie", "general"); if (partie.equals("dossier")) num = 50; start(); }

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
    /** Touche l'écran à l'endroit d'un texte, comme un doigt : marche aussi dans la fenêtre de fichiers d'Android. */
    boolean doigt(final String motif, int s) {
        final android.graphics.Rect r = new android.graphics.Rect();
        boolean ok = attendre(new Test() { public boolean ok() { AccessibilityNodeInfo n = noeud(getUiAutomation().getRootInActiveWindow(), Pattern.compile("^" + motif + "$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)); if (n == null) return false; n.getBoundsInScreen(r); return r.width() > 0; } }, s);
        if (!ok) { dire("PAS A L'ECRAN " + motif); return false; }
        shell("input tap " + r.centerX() + " " + r.centerY());
        dormir(1200);
        return true;
    }
    /** Choisit un dossier dans la vraie fenêtre d'Android. */
    boolean dossier(String nom, String capture) {
        if (!toucher("^Choisir un dossier complet$")) return false;
        dormir(2500);
        if (capture != null) ecran(capture);
        boolean r = doigt(nom, 15) && doigt("Use this folder", 10) && doigt("Allow", 10);
        if (!r) { ecran("dossier_bloque"); getUiAutomation().performGlobalAction(1); dormir(800); getUiAutomation().performGlobalAction(1); dormir(800); }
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
            c.drawColor(0xFFE6ECF6);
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

    /** Aucun texte coupé, aucun élément qui dépasse, et des boutons assez grands pour le doigt. */
    void lisible(String quand) {
        final StringBuilder b = new StringBuilder();
        final float d = a.getResources().getDisplayMetrics().density;
        final int large = a.getResources().getDisplayMetrics().widthPixels;
        final List<TextView> l = textes();
        runOnMainSync(new Runnable() { public void run() {
            for (TextView t : l) {
                String n = t.getText().length() > 24 ? t.getText().subSequence(0, 24) + "…" : t.getText().toString();
                android.text.Layout y = t.getLayout();
                if (y == null || n.isEmpty()) continue;
                int place = t.getWidth() - t.getCompoundPaddingLeft() - t.getCompoundPaddingRight();
                for (int i = 0; i < y.getLineCount(); i++) if (y.getLineMax(i) > place + 2 || y.getEllipsisCount(i) > 0) { b.append("coupé : ").append(n).append(" ; "); break; }
                if (!(t instanceof EditText) && y.getHeight() > t.getHeight() - t.getCompoundPaddingTop() - t.getCompoundPaddingBottom() + 2) b.append("trop haut : ").append(n).append(" ; ");
                int[] o = new int[2];
                t.getLocationOnScreen(o);
                if (o[0] < 0 || o[0] + t.getWidth() > large) b.append("dépasse : ").append(n).append(" ; ");
                if (t.isClickable() && (t.getHeight() < 44 * d || t.getWidth() < 44 * d)) b.append("trop petit : ").append(n).append(" ; ");
            }
        } });
        verifier("textes entiers et boutons assez grands, " + quand, b.length() == 0, l.size() + " textes ; " + b);
    }

    /** Rend ces fichiers comme si la personne les avait cochés dans la fenêtre d'Android. */
    volatile boolean lecture;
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
        lecture = false;
        Thread guet = new Thread() { @Override public void run() { for (int i = 0; i < 200; i++) { try { if (vu("etat") && texte("etat").startsWith("Lecture")) lecture = true; } catch (Exception e) { } dormir(8); } } };
        guet.start();
        boolean t = toucher(motif);
        guet.join();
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

    Object pas(int n) throws Exception { return ((Object[]) champ("pas"))[n - 1]; }
    Object de(Object o, String n) throws Exception { Field f = o.getClass().getDeclaredField(n); f.setAccessible(true); return f.get(o); }
    void etape(int n, boolean ouvrir) throws Exception { if ((Boolean) de(pas(n), "ouverte") != ouvrir) toucher("^" + n + " · "); }
    /** Une étape repliée ne montre rien, et son titre dit où on en est. */
    void repli(String quand) throws Exception {
        StringBuilder b = new StringBuilder(), t = new StringBuilder();
        for (int i = 1; i <= 5; i++) {
            Object e = pas(i);
            if (((View) de(e, "corps")).isShown() != ((Boolean) de(e, "ouverte") && ((View) e).isShown())) b.append("étape ").append(i).append(" ; ");
            t.append(((View) e).isShown() ? i + "=" + ((TextView) de(e, "sous")).getText() + " ; " : i + " cachée ; ");
        }
        verifier("repli correct, " + quand, b.length() == 0, b + "" + t);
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
        try { if (partie.equals("dossier")) { lancer(); dossierComplet(); } else controle(); } catch (Throwable e) { dire("ARRET " + Log.getStackTraceString(e)); ecran("arret"); }
        dire("FINI");
        finish(Activity.RESULT_OK, new Bundle());
    }

    void controle() throws Exception {
        lancer();
        page("depart");
        ecran("depart_ecran");
        repli("au premier démarrage");
        verifier("au départ, seule l'étape 1 se voit", !vu("nouveau") && ((View) pas(1)).isShown() && !((View) pas(2)).isShown() && !((View) pas(5)).isShown(), "");

        // ---- vidéos
        etape(1, true);
        verifier("le bouton des vidéos ouvre la fenêtre et rend 3 vidéos", choisir("^Choisir des vidéos$", "video/*", "DJI_20261230125402_0111_D.mp4", "VID_20261230_120646.mp4", "DJI_20261230120649_0104_D.mp4"), "");
        verifier("pendant la lecture, le message « Lecture des vidéos » se voit", lecture, "");
        libre(60); dormir(500);
        verifier("rangées par heure de prise", noms("videos").equals("VID_20261230_120646.mp4 DJI_20261230120649_0104_D.mp4 DJI_20261230125402_0111_D.mp4"), noms("videos"));
        repli("après l'ajout de vidéos");
        verifier("les 5 étapes se voient", ((View) pas(5)).isShown(), "");
        lisible("vidéos choisies");
        toucher("^Continuer : la voix");
        dormir(600);
        verifier("« Continuer » replie l'étape 1 et ouvre l'étape 2", !(Boolean) de(pas(1), "ouverte") && (Boolean) de(pas(2), "ouverte"), "");
        toucher("^Continuer : la fiche du film");
        dormir(600);
        verifier("« Continuer » mène à la fiche", (Boolean) de(pas(3), "ouverte") && trouver("^Belle intro incluse$") != null, "");
        ecran("continuer_fiche");
        etape(3, false);
        final ViewGroup ch = (ViewGroup) champ("chemin");
        runOnMainSync(new Runnable() { public void run() { ch.getChildAt(3).performClick(); } });
        dormir(600);
        verifier("le chemin en haut mène à l'étape 4", (Boolean) de(pas(4), "ouverte"), "");
        etape(4, false); etape(1, true);
        toucher("Vidéos choisies");
        page("videos_choisies");
        toucher("^Descendre VID_20261230_120646");
        String ordre = noms("videos");
        verifier("▼ descend la vidéo", ordre.startsWith("DJI_20261230120649_0104_D.mp4 VID"), ordre);
        relancer();
        verifier("l'ordre choisi à la main est gardé à la réouverture", noms("videos").equals(ordre), noms("videos"));
        repli("à la réouverture");

        // ---- préparation en 1080p
        long t = System.nanoTime();
        verifier("préparation de 3 vidéos en 1080p", preparer(240), (System.nanoTime() - t) / 1000000000L + " s ; " + texte("etat"));
        verifier("trois .zip prêts", appelListe("lister") == 3, appelListe("lister") + " ; " + texte("resultat"));
        verifierVideo("DJI_20261230120649", 1920);
        verifier("après la préparation, l'étape 5 s'ouvre", (Boolean) de(pas(5), "ouverte") && vu("envoyer"), "");
        ecran("apres_preparation");
        repli("après la préparation");

        // ---- pause
        etape(1, true);
        toucher("^Mettre en pause$");
        verifier("la pause est expliquée", bouton("Compris", 8), "");
        relancer();
        verifier("le film est en pause à la réouverture", vu("blocPause") && liste("videos").size() == 3, noms("videos"));
        page("pause");
        etape(5, true);
        toucher("^Rajouter des vidéos ou des photos$");
        dormir(900);
        verifier("« Rajouter » mène à un bouton d'ajout visible", vu("choisir"), "");
        ecran("rajouter");
        verifier("ajout de 3 vidéos après la pause", choisir("^Ajouter des vidéos$", "video/*", "VID_20261230_121133.mp4", "DJI_20261230121418_0106_D.mp4", "DJI_20261230121253_0105_D.mp4"), "");
        libre(60); dormir(500);
        verifier("six vidéos", liste("videos").size() == 6, noms("videos"));
        verifier("ajout d'une photo", choisir("^Choisir des photos$", "image/*", "IMG_20261230_123000.jpg") && libre(30), "");
        dormir(500);
        verifier("une photo", liste("photos").size() == 1, noms("photos"));
        verifier("seconde préparation", preparer(300), texte("etat"));
        verifier("sept fichiers, sans refaire les premiers", appelListe("lister") == 7, texte("resultat"));

        // ---- voix, cochées dans le désordre comme le fait la fenêtre d'Android (la plus récente d'abord)
        etape(2, true);
        verifier("ajout de 2 fichiers audio", choisir("^Ajouter la voix", "audio/*", "cartesia_2026-12-31T09_29_20Z.wav", "cartesia_2026-12-31T09_25_42Z.wav"), voix());
        verifier("les voix sont rangées par heure", voix().startsWith("cartesia_2026-12-31T09_25"), voix());
        toucher("^Descendre la voix 1$");
        verifier("▼ descend la voix", voix().startsWith("cartesia_2026-12-31T09_29"), voix());
        toucher("^Monter la voix 2$");
        repli("après l'ajout de la voix");
        page("etape2_voix");
        etape(2, false); etape(3, true);
        final EditText idee = (EditText) ((java.util.Map<?, ?>) champ("champs")).get("intro");
        runOnMainSync(new Runnable() { public void run() { idee.setText("une étoile qui tombe"); } });
        page("etape3");
        lisible("fiche");
        etape(3, false); etape(1, false); etape(4, true); etape(5, true);
        page("avant_envoi");

        // ---- envoi 1
        verifier("bouton de l'envoi 1", toucher("^Envoyer à Claude : envoi 1 sur 2"), texte("envoyer"));
        verifier("la fiche incomplète est signalée", fenetre("La fiche n'est pas complète", 5), "");
        bouton("Envoyer quand même", 5);
        ecran("envoi1");
        bouton("Envoyer", 5);
        boolean r = recu();
        verifier("l'envoi 1 arrive, tous les fichiers lisibles", r && recus == 4, recus + " fichiers");
        dire("MESSAGE1 " + message.substring(Math.max(0, message.indexOf("LA VOIX DU FILM"))).replace("\n", " ¶ "));
        verifier("le message 1 tient compte de la voix déjà prête", !message.contains("Écris-moi son texte") && message.contains("LA VOIX DU FILM") && message.contains("1. cartesia_2026-12-31T09_25_42Z.wav ; 2. cartesia_2026-12-31T09_29_20Z.wav") && message.contains("dernier envoi"), "");
        verifier("le message demande une belle intro, avec mon idée", message.contains("Une belle intro de cinéma") && message.contains("Mon idée pour l'intro : une étoile qui tombe"), "");
        int o = message.indexOf("L'ORDRE DES VIDÉOS");
        verifier("le message donne l'ordre choisi pour les vidéos", o > 0 && message.indexOf("0104", o) < message.indexOf("120646", o) && message.indexOf("0104", o) > 0, "");
        bouton("Oui, c'est parti", 10);
        dormir(600);
        verifier("après l'envoi 1, le mot de suite se voit", vu("etat") && texte("etat").startsWith("C'est noté"), texte("etat"));
        ecran("apres_envoi1");

        // ---- envoi 2, d'abord raté
        toucher("^Envoyer à Claude : envoi 2 sur 2");
        bouton("Oui, tout est là", 6);
        r = recu();
        verifier("l'envoi 2 arrive avec les 2 voix", r && recus == 5, recus + " fichiers");
        bouton("Non, à refaire", 10);
        toucher("^Envoyer à Claude : envoi 2 sur 2");
        bouton("Oui, tout est là", 6);
        r = recu();
        verifier("après « Non, à refaire », les voix repartent aussi", r && recus == 5, recus + " fichiers");
        dire("MESSAGE2 " + message.replace("\n", " ¶ "));
        verifier("le message 2 parle de la voix jointe", message.contains("Elle est jointe à ce message") && message.contains("C'est le dernier envoi"), "");
        bouton("Oui, c'est parti", 10);
        dormir(500);
        verifier("tout est envoyé, voix comprise", appelListe("aEnvoyer") == 0 && appelListe("voixAEnvoyer") == 0, texte("resultat"));
        etape(4, false); etape(5, false); etape(5, true);
        verifier("après repli et dépli, pas de réglage ni de bouton en trop", !vu("blocParEnvoi") && !vu("envoyer") && !vu("relire") && vu("creer"), "");
        page("tout_envoye");
        relancer();
        verifier("rouvert : toujours tout envoyé", appelListe("voixAEnvoyer") == 0, "");

        // ---- une ligne par vidéo
        etape(5, true);
        verifier("une ligne par vidéo", trouver("^Vidéo 0104 · 12:06$") != null && trouver("^Vidéo de 12:06:46$") != null && trouver("^Fichier 1 sur 1") == null, "");
        toucher("^Vidéo 0104 · 12:06$");
        verifier("un appui montre ses fichiers", trouver("^Fichier 1 sur 1") != null, "");
        toucher("^Vidéo 0104 · 12:06$");

        // ---- créer le film, sans puis avec une nouvelle voix
        toucher("^Tout est là : créer le film$");
        bouton("Créer le film", 5);
        r = recu();
        verifier("« Créer le film » arrive chez Claude", r && message.startsWith("Tout est là"), message);
        etape(2, true);
        toucher("^Retirer la voix 2$");
        verifier("ajout d'une voix plus tard", choisir("^Ajouter un autre fichier audio$", "audio/*", "cartesia_2027-01-02T00_10_00Z.wav") && appelListe("voixAEnvoyer") == 1, voix());
        etape(2, false); etape(5, true);
        page("nouvelle_voix");
        toucher("^Tout est là : créer le film$");
        ecran("creer_le_film");
        bouton("Créer le film", 5);
        r = recu();
        verifier("« Créer le film » emporte la nouvelle voix, et elle seule", r && recus == 1 && message.contains("1. cartesia_2026-12-31T09_25_42Z.wav ; 2. cartesia_2027-01-02T00_10_00Z.wav"), recus + " " + message);
        bouton("Oui, c'est parti", 10);
        dormir(500);
        verifier("la nouvelle voix est notée envoyée", appelListe("voixAEnvoyer") == 0, texte("resultat"));

        // ---- supprimer les .zip
        toucher("^Supprimer les fichiers .zip$");
        bouton("Supprimer", 5);
        dormir(800);
        verifier("les .zip sont supprimés", appelListe("lister") == 0, "");
        verifier("sans .zip, la voix et « Créer le film » restent accessibles", vu("envoyerVoix") && vu("creer"), "");
        page("zip_supprimes");

        // ---- annuler une préparation, étape 4 repliée : le bandeau reste là
        etape(1, true);
        choisir("^Ajouter des vidéos$", "video/*", "DJI_20261230130000_0112_D.mp4");
        libre(30); dormir(500);
        etape(1, false); etape(4, true);
        toucher("^Préparer les fichiers$");
        etape(4, false);
        boolean vu = vu("etat") && vu("barre");
        ecran("preparation_en_cours");
        toucher("^Annuler$");
        verifier("annulation propre, depuis le bandeau", vu && libre(40) && appelListe("lister") == 0, "bandeau visible : " + vu + " ; " + texte("etat"));
        toucher("^OK$");
        verifier("OK ferme le bandeau", !vu("blocEtat"), "");

        // ---- nouveau film
        toucher("^Commencer un nouveau film$");
        ecran("nouveau_film");
        bouton("Nouveau film", 5);
        dormir(900);
        verifier("nouveau film : tout est vidé, la voix aussi", liste("videos").isEmpty() && liste("photos").isEmpty() && liste("voix").isEmpty(), "reste : " + voix());
        ecran("nouveau_film_pret");
        relancer();
        verifier("nouveau film, rouvert : rien de l'ancien", liste("voix").isEmpty() && liste("videos").isEmpty(), voix());

        // ---- mise à jour depuis la 1.29 : des voix déjà envoyées le restent
        getTargetContext().getSharedPreferences("voix", 0).edit().clear().putString("uris", "content://fr.manu.fichiers/cartesia_2026-12-31T09_25_42Z.wav").putBoolean("envoyee", true).commit();
        relancer();
        verifier("voix envoyée avec une version d'avant : reconnue", liste("voix").size() == 1 && appelListe("voixAEnvoyer") == 0, voix());
        etape(2, true);
        toucher("^Retirer la voix 1$");

        // ---- une grosse vidéo en qualité d'origine : deux morceaux
        etape(1, true);
        choisir("^Choisir des vidéos$", "video/*", "DJI_20261230140000_0200_D.mp4");
        libre(40); dormir(500);
        etape(4, true);
        toucher("^D'origine$");
        verifier("grosse vidéo découpée en deux", preparer(120) && appelListe("lister") == 2, texte("resultat") + " " + texte("etat"));
        verifierVideo("DJI_20261230140000", 1920);
        toucher("^Vidéo 0200");
        toucher("^Fichier 1 sur 2");
        bouton("Déjà envoyé", 5);
        dormir(500);
        verifier("un fichier coché à la main : 1 sur 2", trouver("^1 sur 2 envoyés") != null, "");
        verifier("la vidéo à moitié envoyée n'est pas notée « Envoyée »", trouver("^Envoyée$") == null, "");
        toucher("Vidéos choisies");
        verifier("…ni dans la liste des vidéos", trouver("^Envoyée$") == null && trouver("^Prête à envoyer$") != null, "");
        page("grosse_video");
        etape(4, true);
        toucher("^1080p$");

        // ---- grands caractères
        shell("settings put system font_scale 1.3");
        dormir(1500);
        relancer();
        for (int i = 1; i <= 5; i++) etape(i, true);
        toucher("Vidéos choisies");
        page("grands_caracteres");
        lisible("en grands caractères");
        shell("settings put system font_scale 1.0");

        // ---- un petit écran, large de 360 points comme beaucoup de téléphones
        shell("wm density 480");
        dormir(2500);
        relancer();
        ecran("petit_ecran");
        for (int i = 1; i <= 5; i++) etape(i, true);
        toucher("Vidéos choisies");
        page("petit_ecran_page");
        lisible("sur un petit écran");
        shell("wm density reset");
        dormir(1500);
    }

    void dossierComplet() throws Exception {
        // ---- un dossier complet, avec la vraie fenêtre d'Android
        etape(1, true);
        ecran("bouton_dossier");
        verifier("le dossier se choisit dans la fenêtre d'Android", dossier("Rando Ilonse", "fenetre_dossier"), "");
        verifier("l'appli montre ce qu'elle a trouvé", fenetre("Dossier « Rando Ilonse »", 15) && fenetre("^2 vidéos", 3) && fenetre("^1 photo ", 3) && fenetre("^2 fichiers audio pour la voix", 3) && fenetre("Une vidéo convertie est laissée de côté", 3), "");
        ecran("dossier_trouve");
        bouton("Annuler", 5);
        verifier("« Annuler » n'ajoute rien", libre(5) && liste("videos").isEmpty() && liste("photos").isEmpty() && liste("voix").isEmpty(), "");
        dossier("Rando Ilonse", null);
        bouton("Ajouter", 15);
        libre(60); dormir(800);
        verifier("le dossier donne ses vidéos, rangées par heure", noms("videos").equals("VID_20261230_120646.mp4 DJI_20261230120649_0104_D.mp4"), noms("videos"));
        verifier("…sa photo et ses deux voix", noms("photos").equals("IMG_20261230_123000.jpg") && liste("voix").size() == 2, noms("photos") + " ; " + voix());
        verifier("le résumé se voit", vu("etat") && texte("etat").equals("Ajouté depuis « Rando Ilonse » : 2 vidéos, 1 photo, 2 fichiers audio."), texte("etat"));
        ecran("dossier_ajoute");
        page("dossier_page");
        lisible("dossier ajouté");
        dossier("Rando Ilonse", null);
        verifier("choisi une seconde fois : rien en double", fenetre("Rien de nouveau", 15) && bouton("Compris", 5) && liste("videos").size() == 2 && liste("voix").size() == 2, "");
        dossier("Vide", null);
        verifier("un dossier vide est expliqué", fenetre("Je n'ai trouvé ni vidéo", 15) && bouton("Compris", 5), "");
        relancer();
        verifier("rouvert : le contenu du dossier est toujours là", liste("videos").size() == 2 && liste("photos").size() == 1 && liste("voix").size() == 2, noms("videos") + " " + noms("photos") + " " + voix());
        shell("am force-stop fr.manu.receveur");
        verifier("préparation du dossier", preparer(240) && appelListe("lister") == 3, texte("resultat"));
        toucher("^Tout envoyer à Claude$");
        bouton("Envoyer quand même", 5);
        bouton("Oui, tout est là", 6);
        boolean rd = recu();
        verifier("tout part chez Claude, la voix du dossier aussi", rd && recus == 5, recus + " fichiers");
        bouton("Oui, c'est parti", 10);
        dormir(500);
        etape(1, true);
        dossier("Rando Ilonse", null);
        verifier("après l'envoi, le même dossier n'ajoute rien", fenetre("Rien de nouveau", 15) && bouton("Compris", 5), "");
        toucher("^Commencer un nouveau film$");
        bouton("Nouveau film", 5);
        dormir(900);
        verifier("nouveau film après un dossier : tout est vidé", liste("videos").isEmpty() && liste("voix").isEmpty(), "");
    }

    /** Recolle une vidéo préparée et vérifie qu'elle se lit. */
    void verifierVideo(String debut, int largeur) throws Exception {
        Method m = a.getClass().getDeclaredMethod("lister");
        m.setAccessible(true);
        File f = new File(getTargetContext().getCacheDir(), "recollee.mp4");
        FileOutputStream s = new FileOutputStream(f);
        String n = "";
        for (Object p : (List<?>) m.invoke(a)) {
            Field fu = p.getClass().getDeclaredField("uri"), fn = p.getClass().getDeclaredField("nom");
            fu.setAccessible(true); fn.setAccessible(true);
            if (!((String) fn.get(p)).startsWith(debut)) continue;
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
        verifier("la vidéo recollée se lit", d.startsWith(largeur + "x1080") && b != null, n + " : " + d);
    }
}
