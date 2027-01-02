package fr.manu.decoupeur;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class MainActivity extends Activity {
    private static final int NOIR = 0xFF17213D, ROUGE = 0xFFCB1B36, GRIS = 0xFF525D75, BLANC = 0xFFFFFFFF, VERT = 0xFF1B7F42, FOND = 0xFFE6ECF6, BLEU = 0xFF2460C4, ORANGE = 0xFFB9540B, VIOLET = 0xFF7036B8, TRAIT = 0xFFCBD5E6;
    /** Une couleur par étape : la même sur sa bille, son bandeau et son bouton principal. La voix est toujours en rouge. */
    private static final int[] COULEURS = {BLEU, ROUGE, ORANGE, VIOLET, VERT};
    private static final String DOSSIER = "Decoupeur";
    private static final Uri TELECHARGEMENTS = Uri.parse("content://media/external/downloads");
    private static final Uri VIDEOS = Uri.parse("content://media/external/video/media");
    /** Taille d'un .zip : le chat de Claude refuse les fichiers de plus de 30 Mo. */
    private static final long PARTIE = 25_000_000L;
    private static final int[] DEBITS = {0, 10_000_000, 6_000_000};

    private float d;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Apercu apercu;
    private TextView choisirDossier, choisir, choisirPhotos, titrePhotos, viderPhotos, resume, lancer, etat, etatBouton, resultat, aide, envoyer, creer, voir, supprimer, detail;
    private LinearLayout liste, grille, listeVoix, blocEtat;
    private final Map<String, EditText> champs = new LinkedHashMap<String, EditText>();
    private Choix filmFormat, filmDuree, filmMusique, filmSon, filmVoix, filmAnimaux, filmVillage, villageQuand, villageDuree, parEnvoi;
    private View blocVoix, blocVillage, blocPause;
    private TextView pauseTexte, mettrePause, rajouter;
    private LinearLayout fichiersEnvoi, blocParEnvoi;
    private ScrollView defile;
    private Etat film;
    private TextView relire, nouveau;
    private TextView pastille, majEtat, majBouton;
    private boolean attendAutorisation;
    private View blocFormat;
    private String dateAuto = "";
    private Choix qualite, format;
    private View blocCadrage;
    private SeekBar cadrage;
    private ProgressBar barre;

    private static final String CLAUDE = "com.anthropic.claude";

    /** La voix du film : un ou plusieurs fichiers audio, dans l'ordre, gardés entre deux ouvertures de l'appli. */
    private final List<Uri> voix = new ArrayList<Uri>();
    private TextView choisirVoix, envoyerVoix, voixTexte;
    private LinearLayout colonne;
    /** Les cinq étapes, dans l'ordre de l'écran. */
    private Etape[] pas;
    private LinearLayout chemin, placeImages, placeCadre;
    private final View[] suites = new View[3];
    private TextView videosTitre;
    private boolean videosOuvert = false;
    /** Vrai pendant la préparation des fichiers, que l'on peut annuler. */
    private boolean travail;
    /** Les lignes dépliées dans la liste des fichiers à envoyer. */
    private final Set<String> deplies = new HashSet<String>();

    /** Une étape : une carte avec sa bille, son titre, un mot sur où on en est, et un contenu qui se plie et se déplie. */
    private final class Etape extends LinearLayout {
        final LinearLayout corps;
        private final LinearLayout tete;
        private final TextView fleche, titre, sous, bille;
        private final int numero, couleur;
        boolean ouverte, faite;

        Etape(int n, String nom) {
            super(MainActivity.this);
            numero = n;
            couleur = COULEURS[n - 1];
            setOrientation(VERTICAL);
            GradientDrawable f = new GradientDrawable();
            f.setColor(BLANC);
            f.setCornerRadius(px(18));
            f.setStroke(px(1), 0xFFD9E1EE);
            setBackground(f);
            setElevation(px(4));
            tete = new LinearLayout(MainActivity.this);
            tete.setGravity(Gravity.CENTER_VERTICAL);
            tete.setPadding(px(12), px(12), px(14), px(12));
            tete.setMinimumHeight(px(72));
            tete.setClickable(true);
            tete.setFocusable(true);
            bille = bille(String.valueOf(n), 20, couleur);
            LayoutParams q = new LayoutParams(px(46), px(46));
            q.rightMargin = px(12);
            tete.addView(bille, q);
            LinearLayout t = new LinearLayout(MainActivity.this);
            t.setOrientation(VERTICAL);
            titre = texte(nom, 20, NOIR, true);
            titre.setContentDescription(n + " · " + nom);
            sous = texte("", 15, GRIS, false);
            t.addView(titre);
            t.addView(sous);
            tete.addView(t, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            fleche = texte("▼", 18, couleur, true);
            fleche.setPadding(px(10), 0, 0, 0);
            tete.addView(fleche);
            addView(tete);
            corps = new LinearLayout(MainActivity.this);
            corps.setOrientation(VERTICAL);
            corps.setPadding(px(14), px(12), px(14), px(18));
            corps.setVisibility(GONE);
            addView(corps);
            tete.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { ouvrir(!ouverte); etapes(); } });
            ouvrir(false);
        }

        void ouvrir(boolean oui) {
            ouverte = oui;
            fleche.setText(oui ? "▲" : "▼");
            montrer(corps, oui);
            // le haut de la carte prend la couleur de l'étape quand elle est ouverte
            GradientDrawable f = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Relief.melange(couleur, BLANC, oui ? 0.78f : 0.90f), oui ? Relief.melange(couleur, BLANC, 0.92f) : BLANC});
            float h = px(17), b = oui ? 0 : h;
            f.setCornerRadii(new float[]{h, h, h, h, b, b, b, b});
            tete.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22888888), f, null));
        }
        void dire(String s, int couleur) { sous.setText(s); sous.setTextColor(couleur); montrer(sous, s.length() > 0); }
        /** Une étape finie montre un ✓ à la place de son numéro. */
        void finie(boolean oui) { faite = oui; bille.setText(oui ? "✓" : String.valueOf(numero)); }
    }

    /** Une bille numérotée, en relief. */
    private TextView bille(String s, int sp, int couleur) {
        TextView v = texte(s, sp, BLANC, true);
        v.setGravity(Gravity.CENTER);
        v.setIncludeFontPadding(false);
        v.setPadding(0, 0, 0, px(2));
        v.setBackground(new Relief.Bille(d, couleur));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    /** Le chemin, en haut de la page : les cinq étapes d'un coup d'œil. Un appui mène à l'étape. */
    private void dessinerChemin(boolean ok) {
        chemin.removeAllViews();
        String[] noms = {"Images", "Voix", "Fiche", "Fichiers", "Envoi"};
        for (int i = 0; i < noms.length; i++) {
            final int n = i;
            boolean la = i == 0 || ok;
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            c.setPadding(0, px(8), 0, px(8));
            c.addView(bille(pas[i].faite && la ? "✓" : String.valueOf(i + 1), 16, la ? COULEURS[i] : 0xFF98A4BA), new LinearLayout.LayoutParams(px(38), px(38)));
            TextView t = texte(noms[i], 13, la ? NOIR : 0xFF667188, true);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(1);
            c.addView(t);
            c.setClickable(true);
            c.setFocusable(true);
            c.setContentDescription("Aller à l'étape " + (i + 1) + ", " + noms[i] + (pas[i].faite && la ? ", faite" : ""));
            c.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (pas[n].isShown()) allerA(n); else etat.setText("Choisis d'abord tes vidéos ou tes photos, à l'étape 1."); } });
            chemin.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
    }

    /** Au bas d'une étape : la replier et passer à la suivante. */
    private void continuer(final int de, String nom) {
        TextView b = bouton(nom + "  ›", BLANC, COULEURS[de + 1]);
        b.setContentDescription(nom);
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pas[de].ouvrir(false); allerA(de + 1); } });
        ajouter(pas[de].corps, b, 24);
        suites[de] = b;
    }

    /** Met à jour les titres des étapes. Les étapes 2 à 5 n'apparaissent qu'après un premier choix. */
    private void etapes() {
        if (pas == null) return;
        videosTitre.setText((videosOuvert ? "▼ " : "▶ ") + "Vidéos choisies (" + videos.size() + ")");
        montrer(liste, videosOuvert);
        montrer(videosTitre, !videos.isEmpty());
        placerApercu();
        boolean ok = !videos.isEmpty() || !photos.isEmpty() || !voix.isEmpty() || film.envois() > 0 || !zips().isEmpty();
        for (int i = 1; i < pas.length; i++) montrer(pas[i], ok);
        montrer(nouveau, ok);
        String s = "";
        if (!videos.isEmpty()) s = combien(videos.size(), "vidéo", "vidéos");
        if (!photos.isEmpty()) s += (s.isEmpty() ? "" : ", ") + combien(photos.size(), "photo", "photos");
        pas[0].dire(s.isEmpty() ? "Rien de choisi pour l'instant" : s, GRIS);
        pas[1].dire(voix.isEmpty() ? "Facultatif" : combien(voix.size(), "fichier audio", "fichiers audio"), voix.isEmpty() ? GRIS : ROUGE);
        String m = "";
        for (String[] x : new String[][]{{"lieu", "le lieu"}, {"activite", "l'activité"}, {"date", "la date"}, {"noms", "les prénoms"}}) if (valeur(x[0]).isEmpty()) m += (m.isEmpty() ? "" : ", ") + x[1];
        pas[2].dire(m.isEmpty() ? valeur("lieu") : "À compléter : " + m, GRIS);
        int nv = 0, n = aPreparer();
        for (Video v : videos) if (statut(v) == A_PREPARER) nv++;
        pas[3].dire(travail ? "En cours…" : n > 0 ? "À préparer : " + (nv > 0 ? combien(nv, "vidéo", "vidéos") : "") + (nv > 0 && n > nv ? ", " : "") + (n > nv ? combien(n - nv, "photo", "photos") : "") : videos.isEmpty() && photos.isEmpty() ? "" : "Tout est prêt ✓", n > 0 || travail ? GRIS : VERT);
        int reste = 0;
        for (Partie p : zips()) if (!film.partie(p.nom)) reste++;
        int vx = voixAEnvoyer().size();
        if (reste > 0) pas[4].dire("Reste " + combien(reste, "fichier", "fichiers") + " à envoyer, en " + combien(nombreLots(reste), "fois", "fois"), GRIS);
        else if (film.envois() > 0) pas[4].dire(vx > 0 ? "Reste la voix à envoyer" : "Tout est envoyé ✓", vx > 0 ? ROUGE : VERT);
        else pas[4].dire("Après l'étape 4", GRIS);
        pas[0].finie(!videos.isEmpty() || !photos.isEmpty());
        pas[1].finie(!voix.isEmpty());
        pas[2].finie(m.isEmpty());
        pas[3].finie(!travail && n == 0 && (!videos.isEmpty() || !photos.isEmpty()));
        pas[4].finie(reste == 0 && vx == 0 && n == 0 && film.envois() > 0);
        for (View x : suites) if (x != null) montrer(x, ok);
        dessinerChemin(ok);
    }

    /** L'image de la vidéo touchée : au-dessus de la liste à l'étape 1, ou à l'étape 4 quand il faut choisir la zone gardée. */
    private void placerApercu() {
        if (pas == null) return;
        LinearLayout ou = pas[3].ouverte && blocCadrage.getVisibility() == View.VISIBLE ? placeCadre : placeImages;
        if (apercu.getParent() != ou) {
            if (apercu.getParent() != null) ((ViewGroup) apercu.getParent()).removeView(apercu);
            ou.addView(apercu, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        montrer(placeImages, videosOuvert && !videos.isEmpty() && ou == placeImages);
    }

    /** Les vidéos et les photos qui ne sont pas encore dans des fichiers .zip. */
    private int aPreparer() {
        int n = 0;
        for (Video v : videos) if (statut(v) == A_PREPARER) n++;
        for (Photo p : photos) if (statut(p) == A_PREPARER) n++;
        return n;
    }

    /** Ouvre une étape et fait défiler la page jusqu'à elle. */
    private void allerA(final int n) {
        pas[n].ouvrir(true);
        etapes();
        defile.postDelayed(new Runnable() { @Override public void run() { defile.smoothScrollTo(0, colonne.getTop() + pas[n].getTop() - px(8)); } }, 150);
    }

    /** Le bandeau du bas : il reste visible quelle que soit l'étape ouverte. */
    private void bandeau() {
        boolean vu = etat.length() > 0 || barre.getVisibility() == View.VISIBLE;
        montrer(blocEtat, vu);
        etatBouton.setText(travail ? "Annuler" : "OK");
        montrer(etatBouton, travail || !enCours);
    }

    // ---------------------------------------------------------------- la voix

    private SharedPreferences pv() { return getSharedPreferences("voix", MODE_PRIVATE); }

    private Set<String> voixDites(String quoi) { return new HashSet<String>(pv().getStringSet(quoi, new HashSet<String>())); }

    private boolean voixEnvoyee(Uri u) { return voixDites("envoyees").contains(u.toString()); }

    /** Les fichiers audio que Claude n'a pas encore. */
    private List<Uri> voixAEnvoyer() {
        Set<String> e = voixDites("envoyees");
        List<Uri> l = new ArrayList<Uri>();
        for (Uri u : voix) if (!e.contains(u.toString())) l.add(u);
        return l;
    }

    /** Les fichiers audio donnés à l'appli Claude, en attendant de savoir s'ils sont bien partis. */
    private void voixEnAttente(List<Uri> l) {
        Set<String> a = new HashSet<String>();
        for (Uri u : l) a.add(u.toString());
        pv().edit().putStringSet("attente", a).apply();
    }

    private void retrouverVoix() {
        SharedPreferences p = pv();
        String g = p.getString("uris", null);
        if (g == null) g = p.getString("uri", null);
        if (g != null) for (String u : g.split("\n")) if (u.length() > 0) voix.add(Uri.parse(u));
        if (!p.contains("envoyees")) { // versions 1.29 et avant : une seule réponse pour tous les fichiers
            Set<String> e = new HashSet<String>();
            if (p.getBoolean("envoyee", false)) for (Uri u : voix) e.add(u.toString());
            p.edit().putStringSet("envoyees", e).apply();
        }
    }

    private void sauverVoix() {
        StringBuilder b = new StringBuilder();
        for (Uri x : voix) { if (b.length() > 0) b.append('\n'); b.append(x.toString()); }
        pv().edit().putString("uris", b.toString()).apply();
    }

    /** Ajoute un fichier audio à sa place : d'après l'heure écrite dans son nom, sinon d'après le nom. */
    private void ajouterVoix(Uri n) {
        if (voix.contains(n)) return;
        String nom = nomAudio(n);
        long poids = poidsAudio(n);
        for (Uri x : voix) if (nomAudio(x).equals(nom) && poidsAudio(x) == poids) return;
        long h = dateVers(nom, null);
        int i = 0;
        for (; i < voix.size(); i++) {
            String x = nomAudio(voix.get(i));
            long k = dateVers(x, null);
            if (h > 0 && k > 0 ? k > h : h == 0 && k == 0 && x.compareToIgnoreCase(nom) > 0) break;
        }
        voix.add(i, n);
    }

    private void montrerVoix() {
        listeVoix.removeAllViews();
        voixTexte.setText(voix.isEmpty() ? "Aucune voix ajoutée." : voix.size() == 1 ? "Elle partira toute seule avec le dernier envoi." : "Ils seront lus dans cet ordre. Ils partiront tout seuls avec le dernier envoi.");
        for (int k = 0; k < voix.size(); k++) ligneVoix(k);
        choisirVoix.setText(voix.isEmpty() ? "Ajouter la voix (fichier audio)" : "Ajouter un autre fichier audio");
        etapes();
    }

    /** « 1. a.wav ; 2. b.wav » : l'ordre de lecture, pour Claude. */
    private String listeAudio() {
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < voix.size(); k++) b.append(k == 0 ? "" : " ; ").append(k + 1).append(". ").append(nomAudio(voix.get(k)));
        return b.toString();
    }

    /** Vrai si tous ces fichiers audio sont encore sur le téléphone. Sinon, dit lequel manque. */
    private boolean lisibles(List<Uri> l) {
        for (Uri u : l) {
            try { ParcelFileDescriptor f = getContentResolver().openFileDescriptor(u, "r"); if (f != null) f.close(); }
            catch (Exception e) {
                new AlertDialog.Builder(this).setTitle("Un fichier audio est introuvable").setMessage(nomAudio(u) + "\n\nIl n'est plus sur ce téléphone. Retire-le à l'étape 2, puis ajoute-le de nouveau.").setPositiveButton("Compris", null).show();
                return false;
            }
        }
        return true;
    }

    /** Le vrai nom du fichier audio (ex. cartesia_….wav), et non un identifiant. */
    private String nomAudio(Uri u) {
        String n = null;
        try {
            Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null) { try { if (c.moveToFirst()) n = c.getString(0); } finally { c.close(); } }
        } catch (RuntimeException e) { /* nom inconnu : on garde un nom générique */ }
        if (n == null || n.length() == 0) n = u.getLastPathSegment();
        return n == null ? "fichier audio" : n;
    }

    private long poidsAudio(Uri u) {
        try {
            ParcelFileDescriptor f = getContentResolver().openFileDescriptor(u, "r");
            if (f != null) try { return f.getStatSize(); } finally { f.close(); }
        } catch (Exception e) { /* illisible */ }
        return -1;
    }

    /** Donne des fichiers et un message à l'appli Claude. Faux si elle n'a pas pu s'ouvrir. */
    private boolean donner(List<Uri> u, String m, String... types) {
        Intent i = new Intent(u.size() > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
        if (u.size() > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<Uri>(u));
        else if (u.size() == 1) i.putExtra(Intent.EXTRA_STREAM, u.get(0));
        i.putExtra(Intent.EXTRA_TEXT, m);
        if (!u.isEmpty()) {
            ClipData c = ClipData.newRawUri("Fichiers", u.get(0));
            for (int n = 1; n < u.size(); n++) c.addItem(new ClipData.Item(u.get(n)));
            i.setClipData(c);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        i.setPackage(CLAUDE);
        for (String t : types) {
            i.setType(t);
            try { startActivity(i); return true; }
            catch (ActivityNotFoundException e) { /* on essaie le type suivant */ }
            catch (RuntimeException e) { return false; }
        }
        return false;
    }

    /** Dire à Claude qu'il a tout et qu'il peut faire le film. La voix part avec, si elle n'est pas déjà chez lui. */
    private void confirmerFilm() {
        if (enCours) return;
        final List<Uri> vx = voixAEnvoyer();
        if (!lisibles(vx)) return;
        int n = aPreparer();
        new AlertDialog.Builder(this).setTitle("Créer le film ?")
                .setMessage((n > 0 ? "Attention : " + combien(n, "image choisie n'est pas encore préparée, elle ne sera pas dans le film.", "images choisies ne sont pas encore préparées, elles ne seront pas dans le film.") + "\n\n" : "")
                        + (vx.isEmpty() ? "" : "La voix part avec ce message (" + combien(vx.size(), "fichier audio", "fichiers audio") + ").\n\n")
                        + "Claude saura qu'il n'y a plus rien à ajouter. Ouvre d'abord la conversation de ce film dans l'appli Claude, puis reviens ici.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Créer le film", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) {
                    String m = "Tout est là : il n'y a plus rien à ajouter. Vérifie que tu as bien tout, puis fais le film complet." + ordres() + (voix.isEmpty() ? "" : "\n" + Fiche.voixPrete(listeAudio(), voix.size(), vx.isEmpty() ? Fiche.DEJA : Fiche.JOINTE));
                    if (!donner(vx, m, vx.isEmpty() ? "text/plain" : "*/*")) { etat.setText("Impossible d'ouvrir l'appli Claude."); return; }
                    film.suitePrevue(false);
                    voixEnAttente(vx);
                    montrerParties();
                } }).show();
    }

    /** La voix seule, quand tous les .zip sont déjà partis. */
    private void envoyerLaVoix() {
        if (enCours || voix.isEmpty()) return;
        List<Uri> vx = voixAEnvoyer();
        if (vx.isEmpty()) vx = new ArrayList<Uri>(voix); // « Renvoyer »
        if (!lisibles(vx)) return;
        String m = Fiche.voixPrete(listeAudio(), voix.size(), Fiche.JOINTE).trim() + "\n- Ne fais pas encore le montage : je te dirai quand tout est là.";
        if (!donner(vx, m, "*/*")) { etat.setText("Impossible d'ouvrir l'appli Claude."); return; }
        voixEnAttente(vx);
    }

    private static final class Video {
        Uri uri; String nom; long taille, duree, heure; int l, h; Bitmap img; float pos = 0.5f;
    }
    private static final class Partie {
        final Uri uri; final String nom; final long taille;
        Partie(Uri u, String n, long t) { uri = u; nom = n; taille = t; }
    }

    private static final class Photo { Uri uri; Bitmap img; long heure; final Photos.Photo p = new Photos.Photo(); }

    /** Date et heure sous forme de nombre (AAAAMMJJHHMMSS), lues dans le nom du fichier, sinon dans la date interne (heure universelle). 0 si inconnues. */
    private static long dateVers(String nom, String interne) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?<![0-9])(20[0-9]{2})[-_]?([01][0-9])[-_]?([0-3][0-9])[-_T ]{0,3}([0-2][0-9])[-_:.hH]?([0-5][0-9])[-_:.mM]?([0-5][0-9])").matcher(nom == null ? "" : nom);
        if (m.find()) return Long.parseLong(m.group(1) + m.group(2) + m.group(3) + m.group(4) + m.group(5) + m.group(6));
        m = java.util.regex.Pattern.compile("(20[0-9]{6})T([0-9]{6})").matcher(interne == null ? "" : interne);
        if (!m.find()) return 0;
        try {
            java.text.SimpleDateFormat u = new java.text.SimpleDateFormat("yyyyMMddHHmmss", Locale.US), l = new java.text.SimpleDateFormat("yyyyMMddHHmmss", Locale.US);
            u.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            return Long.parseLong(l.format(u.parse(m.group(1) + m.group(2))));
        } catch (java.text.ParseException e) { return 0; }
    }

    private static long heureDe(Photo p) { return p.heure > 0 ? p.heure : dateVers(p.p.nom, null); }

    private final List<Video> videos = new ArrayList<Video>();
    private final List<Photo> photos = new ArrayList<Photo>();
    private int actif;
    private volatile boolean annule;
    private boolean enCours;
    private Uri videoConvertie;

    /** Choix à deux ou trois boutons. */
    private final class Choix extends LinearLayout {
        private int choisi;
        private final TextView[] t;
        Runnable quand;

        Choix(int depart, String... noms) {
            super(MainActivity.this);
            choisi = depart;
            t = new TextView[noms.length];
            GradientDrawable f = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFC9D3E4, 0xFFDDE5F1});
            f.setStroke(px(1), 0xFFB9C5DA);
            f.setCornerRadius(px(14));
            setBackground(f);
            setPadding(px(4), px(4), px(4), px(3));
            for (int i = 0; i < noms.length; i++) {
                final int n = i;
                TextView v = texte(noms[i], 16, NOIR, true);
                v.setGravity(Gravity.CENTER);
                v.setMinHeight(px(50));
                v.setPadding(px(4), px(6), px(4), px(10));
                v.setClickable(true);
                v.setFocusable(true);
                v.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View x) { if (!enCours) { mettre(n); if (quand != null) quand.run(); } }
                });
                t[i] = v;
                addView(v, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            }
            mettre(depart);
        }

        void mettre(int n) {
            choisi = n;
            for (int i = 0; i < t.length; i++) {
                t[i].setBackground(i == n ? new Relief(d, 0xFF2B3A66, 0xFF131B35, 4, 11, true) : null);
                t[i].setTextColor(i == n ? BLANC : 0xFF3A4660);
                t[i].setSelected(i == n);
            }
        }
    }

    private int px(float dp) { return Math.round(dp * d); }

    private TextView texte(String s, int sp, int couleur, boolean gras) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(sp);
        v.setTextColor(couleur);
        if (gras) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return v;
    }

    private TextView bouton(String s, int fond, int couleur) {
        Relief.Bouton v = new Relief.Bouton(this, fond, couleur, 5, 15);
        habiller(v, s, 18, couleur);
        v.setMinHeight(px(64));
        v.marges(px(16), px(12), px(16), px(11));
        return v;
    }

    private void habiller(TextView v, String s, int sp, int couleur) {
        v.setText(s);
        v.setTextSize(sp);
        v.setTextColor(couleur);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        v.setGravity(Gravity.CENTER);
    }

    /** Une petite carte d'information sur fond de nuit, avec une étoile. */
    private LinearLayout carteNuit(String titre, String sous) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable f = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF101C45, 0xFF3A2E6E, 0xFF8A3F74});
        f.setCornerRadius(px(18));
        r.setBackground(f);
        r.setElevation(px(4));
        r.setPadding(px(12), px(12), px(14), px(12));
        LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(px(46), px(46));
        q.rightMargin = px(12);
        r.addView(bille("★", 22, 0xFFD08A14), q);
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(texte(titre, 18, BLANC, true));
        t.addView(texte(sous, 15, 0xFFE6E4F4, false));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return r;
    }

    private void ajouter(LinearLayout l, View v, int haut) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = px(haut);
        l.addView(v, p);
    }

    private static void montrer(View v, boolean oui) { v.setVisibility(oui ? View.VISIBLE : View.GONE); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = getResources().getDisplayMetrics().density;

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(FOND);
        LinearLayout tete = new LinearLayout(this);
        tete.setOrientation(LinearLayout.VERTICAL);
        boolean bouge = android.provider.Settings.Global.getFloat(getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0;
        tete.setBackground(new Ciel(d, bouge && b == null));
        tete.setPadding(px(20), px(12), px(20), px(98));
        pastille = texte("", 15, GRIS, true);
        pastille.setGravity(Gravity.CENTER);
        pastille.setMinHeight(px(48));
        pastille.setPadding(px(16), px(4), px(16), px(4));
        pastille.setClickable(true);
        pastille.setFocusable(true);
        pastille.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { ouvrirVersion(); } });
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.gravity = Gravity.END;
        tete.addView(pastille, pp);
        TextView nom = texte("Découpeur vidéo", 34, BLANC, true);
        nom.setShadowLayer(px(6), 0, px(2), 0x99060C22);
        ajouter(tete, nom, 4);
        TextView but = texte("Tes images, prêtes pour un vrai film.", 17, 0xFFF1EFFA, false);
        but.setShadowLayer(px(4), 0, px(1), 0x99060C22);
        ajouter(tete, but, 4);
        page.addView(tete);
        chemin = new LinearLayout(this);
        chemin.setPadding(px(8), 0, px(8), 0);
        chemin.setBackgroundColor(BLANC);
        chemin.setElevation(px(3));
        page.addView(chemin, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        apercu = new Apercu(this);

        colonne = new LinearLayout(this);
        colonne.setOrientation(LinearLayout.VERTICAL);
        colonne.setPadding(px(12), px(16), px(12), px(32));
        colonne.setClipToPadding(false);
        page.addView(colonne);
        final SharedPreferences pr = getPreferences(MODE_PRIVATE);
        film = new Etat(pr);

        LinearLayout bs = new LinearLayout(this);
        bs.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable fs = new GradientDrawable();
        fs.setColor(BLANC);
        fs.setStroke(px(3), ROUGE);
        fs.setCornerRadius(px(18));
        bs.setBackground(fs);
        bs.setPadding(px(14), px(12), px(14), px(14));
        ajouter(bs, texte("Film en pause", 19, NOIR, true), 0);
        pauseTexte = texte("", 16, GRIS, false);
        ajouter(bs, pauseTexte, 6);
        TextView reprendre = bouton("Reprendre", NOIR, BLANC);
        ajouter(bs, reprendre, 14);
        reprendre.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { film.pause(false); dessinerPause(); } });
        blocPause = bs;
        ajouter(colonne, bs, 0);
        ajouter(colonne, carteNuit("Une belle intro à chaque film", "Vos prénoms, un effet de lumière tiré de vos images, puis le titre. Claude la crée pour chaque film."), 0);

        Etape[] e = {new Etape(1, "Vidéos et photos"), new Etape(2, "La voix"), new Etape(3, "La fiche du film"), new Etape(4, "La préparation"), new Etape(5, "Envoyer à Claude")};
        for (Etape x : e) ajouter(colonne, x, 14);
        pas = e;

        // le texte de la voix, à demander à tout moment
        TextView texteHaut = bouton("Créer le texte pour l'audio", BLANC, ROUGE);
        ajouter(colonne, texteHaut, 20);
        ajouter(colonne, texte("Claude fait des recherches sur le lieu et la randonnée, puis t'écrit un texte prêt à copier.", 15, GRIS, false), 6);
        texteHaut.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { demanderTexte(); } });

        // ---- 1. les images
        LinearLayout c = e[0].corps;
        choisirDossier = bouton("Choisir un dossier complet", BLEU, BLANC);
        ajouter(c, choisirDossier, 4);
        ajouter(c, texte("Prend d'un coup les vidéos, les photos et la voix qui s'y trouvent, même dans ses sous-dossiers. Ouvre le dossier, touche «\u00A0Utiliser ce dossier\u00A0», puis «\u00A0Autoriser\u00A0».", 15, GRIS, false), 6);
        videosTitre = bouton("", FOND, NOIR);
        videosTitre.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        videosTitre.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { videosOuvert = !videosOuvert; etapes(); } });
        ajouter(c, videosTitre, 18);
        placeImages = new LinearLayout(this);
        ajouter(c, placeImages, 10);
        liste = new LinearLayout(this);
        liste.setOrientation(LinearLayout.VERTICAL);
        ajouter(c, liste, 8);
        choisir = bouton("Choisir des vidéos", BLANC, BLEU);
        ajouter(c, choisir, 14);
        titrePhotos = texte("", 17, NOIR, true);
        ajouter(c, titrePhotos, 22);
        grille = new LinearLayout(this);
        grille.setOrientation(LinearLayout.VERTICAL);
        ajouter(c, grille, 8);
        choisirPhotos = bouton("Choisir des photos", BLANC, BLEU);
        ajouter(c, choisirPhotos, 12);
        viderPhotos = bouton("Retirer toutes les photos", BLANC, ROUGE);
        ajouter(c, viderPhotos, 12);
        mettrePause = bouton("Mettre en pause", BLANC, NOIR);
        ajouter(c, mettrePause, 24);
        ajouter(c, texte("Si d'autres images doivent encore arriver, par exemple d'un autre téléphone. Tout est gardé, et tu enverras tout à la fin.", 15, GRIS, false), 6);
        continuer(0, "Continuer : la voix");

        // ---- 2. la voix
        c = e[1].corps;
        listeVoix = new LinearLayout(this);
        listeVoix.setOrientation(LinearLayout.VERTICAL);
        ajouter(c, listeVoix, 0);
        voixTexte = texte("", 15, GRIS, false);
        ajouter(c, voixTexte, 4);
        choisirVoix = bouton("Ajouter la voix (fichier audio)", ROUGE, BLANC);
        ajouter(c, choisirVoix, 10);
        ajouter(c, texte("Pas encore de voix ? Claude écrit le texte d'après tes images et te le donne à copier. Pour l'avoir tout de suite, touche « Créer le texte pour l'audio », en bas de la page.", 15, GRIS, false), 10);
        filmVoix = choixFilm(c, "Une voix raconte le film", "voix", 0, new String[]{"Oui", "Non"});
        LinearLayout bv = new LinearLayout(this);
        bv.setOrientation(LinearLayout.VERTICAL);
        ligneFiche(bv, Fiche.VOIX, pr);
        filmAnimaux = choixFilm(bv, "Montrer les animaux dont parle la voix", "animaux", 0, new String[]{"Oui", "Non"});
        ajouter(bv, texte("Claude cherche une photo libre de droits de chaque animal, dans la saison du film, et la fond dans le paysage.", 15, GRIS, false), 8);
        blocVoix = bv;
        ajouter(c, bv, 0);
        filmVoix.quand = new Runnable() { @Override public void run() { montrer(blocVoix, filmVoix.choisi == 0); } };
        filmVoix.quand.run();
        continuer(1, "Continuer : la fiche du film");

        // ---- 3. la fiche
        c = e[2].corps;
        for (String[] f : Fiche.CHAMPS) ligneFiche(c, f, pr);
        dateAuto = pr.getString("dateAuto", "");
        filmVillage = choixFilm(c, "Présenter un village visité ce jour-là", "village", 1, new String[]{"Oui", "Non"});
        LinearLayout bg = new LinearLayout(this);
        bg.setOrientation(LinearLayout.VERTICAL);
        ajouter(bg, texte("Claude cherche l'histoire du village et en fait une vraie partie du film, en plus du reste. Le mieux est d'avoir quelques images : le panneau d'entrée, la place, l'église, une ruelle, une fontaine, une vue large.", 15, GRIS, false), 8);
        for (String[] f : Fiche.VILLAGE) ligneFiche(bg, f, pr);
        villageQuand = choixFilm(bg, "Le village a été visité", "village_quand", 0, Fiche.VILLAGE_QUAND);
        villageDuree = choixFilm(bg, "Durée de cette partie", "village_duree", 1, Fiche.VILLAGE_DUREES);
        blocVillage = bg;
        ajouter(c, bg, 0);
        filmVillage.quand = new Runnable() { @Override public void run() { montrer(blocVillage, filmVillage.choisi == 0); } };
        filmVillage.quand.run();
        filmFormat = choixFilm(c, "Format du film", "format", 0, Fiche.FORMATS);
        filmDuree = choixFilm(c, "Durée", "duree", 2, Fiche.DUREES);
        filmMusique = choixFilm(c, "Musique", "musique", 0, Fiche.MUSIQUES);
        filmSon = choixFilm(c, "Son d'origine des vidéos", "son", 0, Fiche.SONS);
        ajouter(c, carteNuit("Belle intro incluse", "15 à 20 secondes, différente pour chaque film. Une envie ? Écris-la ici. Sinon, Claude la choisit d'après vos images."), 24);
        ligneFiche(c, Fiche.INTRO, pr);
        continuer(2, "Continuer : la préparation");

        // ---- 4. la préparation
        c = e[3].corps;
        ajouter(c, texte("Qualité des vidéos", 17, NOIR, true), 4);
        qualite = new Choix(borne(pr.getInt("c_qualite", 1), 3), "D'origine", "1080p", "720p");
        ajouter(c, qualite, 8);
        ajouter(c, texte("Garde 1080p : l'image est belle et l'envoi reste léger. D'origine demande beaucoup plus d'envois. Les photos partent toujours en qualité d'origine.", 15, GRIS, false), 8);
        LinearLayout bf = new LinearLayout(this);
        bf.setOrientation(LinearLayout.VERTICAL);
        ajouter(bf, texte("Cadrage des vidéos", 17, NOIR, true), 0);
        format = new Choix(borne(pr.getInt("c_cadrage", 0), 2), "Horizontal", "Vertical");
        ajouter(bf, format, 8);
        ajouter(bf, texte("Garde Horizontal, même pour un film vertical : Claude pourra suivre les personnes.", 15, GRIS, false), 8);
        blocFormat = bf;
        ajouter(c, bf, 20);
        LinearLayout bc = new LinearLayout(this);
        bc.setOrientation(LinearLayout.VERTICAL);
        ajouter(bc, texte("Zone gardée : glisse le cadre rouge sur l'image, ou utilise ce réglage.", 15, GRIS, false), 0);
        placeCadre = new LinearLayout(this);
        ajouter(bc, placeCadre, 8);
        cadrage = new SeekBar(this);
        cadrage.setMax(1000);
        cadrage.setProgress(500);
        cadrage.setPadding(px(18), px(14), px(18), px(14));
        cadrage.setContentDescription("Zone gardée, de gauche à droite");
        ajouter(bc, cadrage, 4);
        blocCadrage = bc;
        ajouter(c, bc, 12);
        resume = texte("", 16, GRIS, false);
        ajouter(c, resume, 18);
        lancer = bouton("Préparer les fichiers", VIOLET, BLANC);
        ajouter(c, lancer, 12);
        voir = bouton("Regarder la vidéo convertie", BLANC, VIOLET);
        ajouter(c, voir, 12);

        // ---- 5. l'envoi
        c = e[4].corps;
        resultat = texte("", 19, NOIR, true);
        ajouter(c, resultat, 0);
        aide = texte("", 16, GRIS, false);
        aide.setLineSpacing(px(3), 1);
        ajouter(c, aide, 6);
        blocParEnvoi = new LinearLayout(this);
        blocParEnvoi.setOrientation(LinearLayout.VERTICAL);
        parEnvoi = choixFilm(blocParEnvoi, "Fichiers par envoi, au plus", "par_envoi2", 0, new String[]{"5", "10"});
        parEnvoi.quand = new Runnable() { @Override public void run() { montrerParties(); } };
        ajouter(c, blocParEnvoi, 0);
        envoyer = bouton("Tout envoyer à Claude", ROUGE, BLANC);
        ajouter(c, envoyer, 16);
        creer = bouton("Tout est là : créer le film", VERT, BLANC);
        ajouter(c, creer, 16);
        envoyerVoix = bouton("", BLANC, ROUGE);
        ajouter(c, envoyerVoix, 12);
        relire = bouton("Relire le message pour Claude", BLANC, NOIR);
        ajouter(c, relire, 12);
        fichiersEnvoi = new LinearLayout(this);
        fichiersEnvoi.setOrientation(LinearLayout.VERTICAL);
        ajouter(c, fichiersEnvoi, 20);
        supprimer = bouton("Supprimer les fichiers .zip", BLANC, NOIR);
        ajouter(c, supprimer, 20);
        rajouter = bouton("Rajouter des vidéos ou des photos", BLANC, NOIR);
        ajouter(c, rajouter, 12);
        ajouter(c, texte("Même si une partie est déjà envoyée : seuls les nouveaux fichiers seront préparés et envoyés.", 15, GRIS, false), 6);

        nouveau = bouton("Commencer un nouveau film", BLANC, ROUGE);
        ajouter(colonne, nouveau, 28);
        detail = texte("", 13, GRIS, false);
        detail.setTextIsSelectable(true);
        ajouter(colonne, detail, 12);

        ScrollView s = new ScrollView(this);
        defile = s;
        s.setFillViewport(true);
        s.setBackgroundColor(FOND);
        page.setFocusableInTouchMode(true);
        s.addView(page);

        // ---- le bandeau du bas : messages et avancement, toujours visibles
        blocEtat = new LinearLayout(this);
        blocEtat.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable fe = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF101C45, 0xFF33306E});
        fe.setCornerRadii(new float[]{px(18), px(18), px(18), px(18), 0, 0, 0, 0});
        blocEtat.setBackground(fe);
        blocEtat.setPadding(px(18), px(10), px(12), px(10));
        barre = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        barre.setMax(1000);
        barre.setProgressTintList(ColorStateList.valueOf(0xFFFFB347));
        barre.setProgressBackgroundTintList(ColorStateList.valueOf(0xFFFFFFFF));
        barre.setVisibility(View.GONE);
        LinearLayout le = new LinearLayout(this);
        le.setGravity(Gravity.CENTER_VERTICAL);
        etat = texte("", 16, BLANC, false);
        le.addView(etat, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Relief.Bouton eb = new Relief.Bouton(this, BLANC, NOIR, 4, 12);
        habiller(eb, "OK", 16, NOIR);
        eb.setMinHeight(px(54));
        eb.setMinWidth(px(72));
        eb.marges(px(14), px(6), px(14), px(6));
        etatBouton = eb;
        LinearLayout.LayoutParams qe = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qe.leftMargin = px(10);
        etatBouton.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (travail) annuler(); else etat.setText(""); } });
        le.addView(etatBouton, qe);
        blocEtat.addView(le, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        blocEtat.addView(barre, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        etat.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int a, int n, int k) { }
            @Override public void onTextChanged(CharSequence t, int a, int n, int k) { }
            @Override public void afterTextChanged(Editable t) { bandeau(); }
        });
        LinearLayout racine = new LinearLayout(this);
        racine.setOrientation(LinearLayout.VERTICAL);
        racine.setBackgroundColor(FOND);
        racine.addView(s, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        racine.addView(blocEtat, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(racine);
        bandeau();
        retrouverVoix();
        montrerVoix();

        choisirDossier.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { ouvrirDossier(); } });
        choisir.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { ouvrir("video/*", 1); } });
        choisirPhotos.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { ouvrir("image/*", 2); } });
        choisirVoix.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { ouvrir("audio/*", 3); } });
        envoyerVoix.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { envoyerLaVoix(); } });
        viderPhotos.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (enCours) return; for (Photo p : new ArrayList<Photo>(photos)) retirer(p); } });
        lancer.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (enCours) annuler(); else demarrer(); } });
        creer.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { confirmerFilm(); } });
        relire.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { montrerMessage(); } });
        rajouter.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (!enCours) allerA(0); } });
        mettrePause.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pause(); } });
        nouveau.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { nouveauFilm(); } });
        envoyer.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { verifierPuisEnvoyer(); } });
        voir.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { regarder(); } });
        supprimer.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { confirmer(); } });
        qualite.quand = new Runnable() { @Override public void run() { if (qualite.choisi == 0) format.mettre(0); rafraichir(); } };
        format.quand = new Runnable() { @Override public void run() { if (format.choisi == 1 && qualite.choisi == 0) qualite.mettre(1); rafraichir(); } };
        cadrage.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar x, int v, boolean moi) { if (moi && actif < videos.size()) { videos.get(actif).pos = v / 1000f; apercu.position(v / 1000f); } }
            @Override public void onStartTrackingTouch(SeekBar x) { }
            @Override public void onStopTrackingTouch(SeekBar x) { }
        });
        apercu.quand = new Apercu.Deplacement() { @Override public void pos(float p) { if (!enCours && actif < videos.size()) { videos.get(actif).pos = p; cadrage.setProgress(Math.round(p * 1000)); } } };
        effacerResultat();
        dessinerPause();
        dessinerPhotos();
        montrerParties();
        retrouverChoix();
    }

    private static int borne(int v, int n) { return Math.max(0, Math.min(n - 1, v)); }

    // ---------------------------------------------------------------- version et mises à jour

    @Override protected void onResume() {
        super.onResume();
        MiseAJour.quand = new Runnable() { @Override public void run() { dessinerVersion(); } };
        dessinerVersion();
        if (attendAutorisation) {
            attendAutorisation = false;
            if (MiseAJour.prete(this) && MiseAJour.autorisee(this)) { installerVersion(); return; }
        }
        MiseAJour.verifierSiBesoin(this);
        verifierRetour();
    }

    private void dessinerVersion() {
        Version v = MiseAJour.installee(this);
        boolean neuve = MiseAJour.prete(this);
        pastille.setText(neuve ? "Nouvelle version " + MiseAJour.dispo.nom : "\u21BB  Version " + v.nom);
        pastille.setContentDescription(neuve ? "Nouvelle version " + MiseAJour.dispo.nom + " à installer" : "Version " + v.nom + ", chercher une mise à jour");
        pastille.setTextColor(BLANC);
        GradientDrawable f = new GradientDrawable();
        f.setCornerRadius(px(24));
        f.setColor(neuve ? VERT : 0x55101C45);
        f.setStroke(px(1), neuve ? 0xFF8FE0AE : 0x88FFFFFF);
        pastille.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), f, null));
        if (majEtat == null) return;
        int e = MiseAJour.etat;
        StringBuilder t = new StringBuilder();
        if (e == MiseAJour.CHERCHE) t.append("Je regarde s'il y a une nouvelle version…");
        else if (e == MiseAJour.TELECHARGE) t.append("Je télécharge la nouvelle version…");
        else if (e == MiseAJour.A_JOUR) t.append("Tu as la dernière version.");
        else if (e == MiseAJour.ERREUR) t.append(MiseAJour.message);
        else if (neuve) {
            t.append("La version ").append(MiseAJour.dispo.nom).append(" du ").append(MiseAJour.dispo.date).append(" est prête.");
            if (!MiseAJour.dispo.nouveautes.isEmpty()) t.append("\n\n").append(MiseAJour.dispo.nouveautes.get(0));
            t.append("\n\nAndroid te demandera de confirmer, puis fermera l'application : rouvre-la ensuite. Ta fiche est gardée.");
            if (!MiseAJour.souci.isEmpty()) t.append("\n\n").append(MiseAJour.souci);
        } else t.append("Appuie sur le bouton pour chercher une nouvelle version.");
        majEtat.setText(t);
        boolean attend = e == MiseAJour.CHERCHE || e == MiseAJour.TELECHARGE;
        majBouton.setText(neuve ? "Installer la version " + MiseAJour.dispo.nom : attend ? "Un instant…" : "Chercher une mise à jour");
        majBouton.setEnabled(!attend);
        majBouton.setAlpha(attend ? 0.5f : 1f);
    }

    private void ouvrirVersion() {
        if (majEtat != null) return;
        Version v = MiseAJour.installee(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(24), px(8), px(24), px(8));
        if (!v.date.isEmpty()) ajouter(l, texte("Version " + v.nom + " du " + v.date, 17, NOIR, true), 4);
        majEtat = texte("", 17, NOIR, false);
        ajouter(l, majEtat, 10);
        majBouton = bouton("", ROUGE, BLANC);
        ajouter(l, majBouton, 16);
        if (!v.nouveautes.isEmpty()) {
            ajouter(l, texte("Ce qui a changé", 17, NOIR, true), 24);
            for (String n : v.nouveautes) ajouter(l, texte(n, 16, GRIS, false), 8);
        }
        ScrollView s = new ScrollView(this);
        s.addView(l);
        majBouton.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) {
            if (MiseAJour.prete(MainActivity.this)) installerVersion(); else MiseAJour.verifier(MainActivity.this, true);
        } });
        AlertDialog a = new AlertDialog.Builder(this).setTitle("Découpeur vidéo").setView(s).setPositiveButton("Fermer", null).create();
        a.setOnDismissListener(new DialogInterface.OnDismissListener() { @Override public void onDismiss(DialogInterface x) { majEtat = null; majBouton = null; } });
        dessinerVersion();
        a.show();
        if (!MiseAJour.prete(this)) MiseAJour.verifier(this, true);
    }

    private void installerVersion() {
        if (enCours) { new AlertDialog.Builder(this).setMessage("Attends la fin de la préparation de tes fichiers, puis installe la nouvelle version.").setPositiveButton("Compris", null).show(); return; }
        if (!MiseAJour.autorisee(this)) {
            new AlertDialog.Builder(this).setTitle("Une autorisation à donner").setMessage("Android va ouvrir un réglage. Active l'interrupteur pour Découpeur vidéo, puis reviens ici. Si rien ne s'ouvre, appuie encore sur Installer. C'est à faire une seule fois.")
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Ouvrir le réglage", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) {
                        attendAutorisation = true;
                        try { MiseAJour.reglage(MainActivity.this); } catch (ActivityNotFoundException e) { attendAutorisation = false; }
                    } }).show();
            return;
        }
        try { MiseAJour.installer(this); return; } catch (IOException e) { /* secours ci-dessous */ } catch (RuntimeException e) { /* idem */ }
        try { MiseAJour.installerAutrement(this); }
        catch (RuntimeException e) { new AlertDialog.Builder(this).setMessage("Android n'a pas ouvert l'installation (" + e.getClass().getSimpleName() + "). Dis-le à Claude.").setPositiveButton("Fermer", null).show(); }
    }

    /** Pendant une préparation, le bouton Retour met l'appli de côté sans l'arrêter. */
    @Override public void onBackPressed() { if (enCours) moveTaskToBack(true); else super.onBackPressed(); }

    @Override protected void onPause() {
        super.onPause();
        if (!enCours) garderChoix();
        MiseAJour.quand = null;
        SharedPreferences.Editor e = getPreferences(MODE_PRIVATE).edit();
        for (Map.Entry<String, EditText> f : champs.entrySet()) e.putString("f_" + f.getKey(), f.getValue().getText().toString());
        e.putString("dateAuto", dateAuto).putInt("c_format", filmFormat.choisi).putInt("c_duree", filmDuree.choisi).putInt("c_musique", filmMusique.choisi).putInt("c_son", filmSon.choisi).putInt("c_voix", filmVoix.choisi).putInt("c_animaux", filmAnimaux.choisi).putInt("c_qualite", qualite.choisi).putInt("c_cadrage", format.choisi).putInt("c_par_envoi2", parEnvoi.choisi).putInt("c_village", filmVillage.choisi).putInt("c_village_quand", villageQuand.choisi).putInt("c_village_duree", villageDuree.choisi).apply();
    }

    // ---------------------------------------------------------------- fiche du film

    private EditText champ(String exemple, int lignes) {
        EditText e = new EditText(this);
        e.setTextSize(17);
        e.setTextColor(NOIR);
        e.setHintTextColor(0xFF6A758C);
        e.setHint(exemple);
        int t = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        if (lignes > 1) { t |= InputType.TYPE_TEXT_FLAG_MULTI_LINE; e.setMinLines(lignes); e.setGravity(Gravity.TOP | Gravity.START); }
        e.setInputType(t);
        android.graphics.drawable.StateListDrawable f = new android.graphics.drawable.StateListDrawable();
        f.addState(new int[]{android.R.attr.state_focused}, caseVide(3, BLEU));
        f.addState(new int[0], caseVide(2, 0xFF8895AE));
        e.setBackground(f);
        e.setMinHeight(px(50));
        e.setPadding(px(14), px(12), px(14), px(12));
        return e;
    }

    private GradientDrawable caseVide(int trait, int couleur) {
        GradientDrawable f = new GradientDrawable();
        f.setColor(0xFFF7F9FD);
        f.setStroke(px(trait), couleur);
        f.setCornerRadius(px(12));
        return f;
    }

    private Choix choixFilm(LinearLayout c, String nom, String cle, int defaut, String[] noms) {
        ajouter(c, texte(nom, 17, NOIR, true), 18);
        Choix x = new Choix(Math.max(0, Math.min(noms.length - 1, getPreferences(MODE_PRIVATE).getInt("c_" + cle, defaut))), noms);
        ajouter(c, x, 6);
        return x;
    }

    private String valeur(String cle) { return champs.get(cle).getText().toString().trim(); }

    /** Remplit la date à partir du nom des vidéos, sans écraser ce que la personne a écrit. */
    private void devinerDate() {
        List<String> n = new ArrayList<String>();
        for (Video v : videos) n.add(v.nom);
        for (Photo p : photos) n.add(p.p.nom);
        String d = Fiche.date(n);
        if (d.isEmpty() || film.envois() > 0 && !valeur("date").isEmpty() || !(valeur("date").isEmpty() || valeur("date").equals(dateAuto))) return;
        dateAuto = d;
        champs.get("date").setText(d);
    }

    private Map<String, String> fiche() {
        Map<String, String> f = new HashMap<String, String>();
        for (String k : champs.keySet()) f.put(k, valeur(k));
        if (filmVillage.choisi == 0) { f.put("village", "oui"); f.put("village_quand", String.valueOf(villageQuand.choisi)); f.put("village_duree", String.valueOf(villageDuree.choisi)); }
        return f;
    }

    private void ligneFiche(LinearLayout c, String[] f, SharedPreferences pr) {
        ajouter(c, texte(f[1], 17, NOIR, true), 18);
        EditText e = champ(f[2], Integer.parseInt(f[3]));
        e.setContentDescription(f[1]);
        e.setText(pr.getString("f_" + f[0], ""));
        champs.put(f[0], e);
        ajouter(c, e, 6);
    }

    // ---------------------------------------------------------------- le texte lu par la voix

    private void copier(String m) { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Message", m)); }

    private void demanderTexte() {
        if (enCours) return;
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(px(22), px(6), px(22), px(16));
        final String[] cles = {"lieu", "activite", "voix"};
        String[] noms = {"Lieu", "Randonnée ou activité", "Ce que la voix doit raconter (facultatif)"};
        String[] exemples = {"Exemple : col de la Couillole", "Exemple : crêtes du Countent en raquettes", "Exemple : parler du vieux moulin"};
        final EditText[] e = new EditText[cles.length];
        for (int i = 0; i < cles.length; i++) {
            ajouter(v, texte(noms[i], 17, NOIR, true), 14);
            e[i] = champ(exemples[i], i == 2 ? 2 : 1);
            e[i].setContentDescription(noms[i]);
            e[i].setText(valeur(cles[i]));
            ajouter(v, e[i], 6);
        }
        ajouter(v, texte("Où en est ce film ?", 17, NOIR, true), 22);
        TextView commence = bouton("Déjà commencé avec Claude", ROUGE, BLANC), neuf = bouton("Pas encore commencé", BLANC, NOIR);
        ajouter(v, commence, 8);
        ajouter(v, texte("La demande est copiée et Claude s'ouvre. Va dans la conversation du film, appuie longtemps dans la zone de message, choisis Coller, puis envoie.", 15, GRIS, false), 6);
        ajouter(v, neuf, 16);
        ajouter(v, texte("Claude s'ouvre dans une nouvelle conversation et écrit d'après ses recherches. Si tu veux aussi envoyer tes vidéos, envoie-les plutôt à l'étape 5 : la demande de texte part avec elles.", 15, GRIS, false), 6);
        ScrollView s = new ScrollView(this);
        s.addView(v);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("Créer le texte pour l'audio").setView(s).setNegativeButton("Annuler", null).create();
        View.OnClickListener k = new View.OnClickListener() { @Override public void onClick(View x) {
            if (e[0].getText().toString().trim().isEmpty()) { e[0].setError("Écris le lieu : Claude en a besoin pour ses recherches."); e[0].requestFocus(); return; }
            for (int i = 0; i < cles.length; i++) champs.get(cles[i]).setText(e[i].getText().toString().trim());
            filmVoix.mettre(0);
            filmVoix.quand.run();
            String m = Fiche.messageTexte(fiche(), filmFormat.choisi, filmDuree.choisi, filmMusique.choisi, filmSon.choisi, filmAnimaux.choisi == 0);
            d.dismiss();
            if ("commence".equals(x.getTag())) { copier(m); ouvrirClaude(); } else envoyerTexte(m);
        } };
        commence.setTag("commence");
        commence.setOnClickListener(k);
        neuf.setOnClickListener(k);
        d.show();
    }

    private void ouvrirClaude() {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        i.setPackage(CLAUDE);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(i); } catch (RuntimeException e) { demandeCopiee(); }
    }

    private void envoyerTexte(String m) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, m);
        i.setPackage(CLAUDE);
        try { startActivity(i); } catch (RuntimeException e) { copier(m); demandeCopiee(); }
    }

    private void demandeCopiee() {
        new AlertDialog.Builder(this).setTitle("La demande est copiée").setMessage("Ouvre l'appli Claude, appuie longtemps dans la zone de message, choisis Coller, puis envoie.").setPositiveButton("Compris", null).show();
    }

    /** Le message qui accompagne un lot. « fin » : il ne restera plus rien à envoyer après lui. */
    private String composer(List<Partie> lot, int numero, int total, boolean fin) {
        Set<String> annonces = film.annonces(), tous = new HashSet<String>(annonces);
        List<String> neufs = new ArrayList<String>();
        boolean nouvelles = false;
        for (Partie p : lister()) if (tous.add(p.nom)) neufs.add(p.nom);
        for (Partie p : lot) if (!annonces.contains(p.nom)) nouvelles = true;
        Fiche.Compte c = new Fiche.Compte(tous);
        Map<String, String> f = fiche();
        String envoi = Fiche.envoi(numero, total, lot.size(), fin), audio = null;
        boolean raconte = filmVoix.choisi == 0 || !voix.isEmpty();
        if (!voix.isEmpty()) audio = Fiche.voixPrete(listeAudio(), voix.size(), voixAEnvoyer().isEmpty() ? Fiche.DEJA : fin ? Fiche.JOINTE : Fiche.PLUS_TARD);
        if (numero == 1) return Fiche.message(f, filmFormat.choisi, filmDuree.choisi, filmMusique.choisi, filmSon.choisi, raconte, filmAnimaux.choisi == 0, audio, c.videos, c.zipVideos, c.photos, c.zipPhotos, envoi) + ordres();
        return Fiche.messageSuite(f, filmFormat.choisi, filmDuree.choisi, filmMusique.choisi, filmSon.choisi, raconte, filmAnimaux.choisi == 0, audio, nouvelles ? new Fiche.Compte(neufs) : null, c, fin, envoi) + (fin || nouvelles ? ordres() : "");
    }

    /** L'ordre choisi à la main avec ▲ et ▼. Rien si les images sont restées rangées par heure. */
    private String ordres() {
        StringBuilder b = new StringBuilder();
        if (film.ordreVideos() && videos.size() > 1) {
            b.append("\n\nL'ORDRE DES VIDÉOS\nJe les ai rangées moi-même. Suis cet ordre dans le film :");
            for (int i = 0; i < videos.size(); i++) {
                String x = film.debut(cle(videos.get(i).nom, videos.get(i).taille));
                b.append(i == 0 ? " " : " ; ").append(i + 1).append(". ").append(x == null ? Decoupe.racine(Decoupe.propre(videos.get(i).nom)) : x.replaceAll("_partie_$", ""));
            }
            b.append('.');
        }
        if (film.ordrePhotos() && photos.size() > 1) {
            b.append("\n\nL'ORDRE DES PHOTOS\nJe les ai rangées moi-même. Suis cet ordre :");
            for (int i = 0; i < photos.size(); i++) b.append(i == 0 ? " " : " ; ").append(i + 1).append(". ").append(photos.get(i).p.nom);
            b.append('.');
        }
        return b.toString();
    }

    /** Le prochain lot à envoyer : les fichiers restants sont partagés en lots de même taille. */
    private List<Partie> prochainLot(List<Partie> reste) {
        int n = nombreLots(reste.size());
        return n == 0 ? reste : reste.subList(0, (reste.size() + n - 1) / n);
    }

    private int nombreLots(int n) { int max = new int[]{5, 10}[parEnvoi.choisi]; return (n + max - 1) / max; }

    private void montrerMessage() {
        List<Partie> reste = aEnvoyer();
        if (reste.isEmpty()) return;
        int lots = nombreLots(reste.size()), k = film.envois() + 1;
        final String m = composer(prochainLot(reste), k, film.envois() + lots, lots == 1);
        new AlertDialog.Builder(this).setTitle("Message pour Claude").setMessage(m)
                .setPositiveButton("Fermer", null)
                .setNeutralButton("Copier", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) {
                    copier(m);
                    etat.setText("Message copié.");
                } }).show();
    }

    private void verifierPuisEnvoyer() {
        if (enCours) return;
        if (film.envois() > 0) { demanderEnvoi(); return; }
        String m = "";
        if (valeur("lieu").isEmpty()) m += "\n- le lieu";
        if (valeur("activite").isEmpty()) m += "\n- l'activité";
        if (valeur("date").isEmpty()) m += "\n- la date";
        if (valeur("noms").isEmpty()) m += "\n- les prénoms";
        if (m.isEmpty()) { demanderEnvoi(); return; }
        new AlertDialog.Builder(this).setTitle("La fiche n'est pas complète").setMessage("Il manque :" + m + "\n\nSans ces informations, le titre et la présentation seront moins réussis.")
                .setPositiveButton("Compléter", null)
                .setNegativeButton("Envoyer quand même", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { demanderEnvoi(); } }).show();
    }

    private void nouveauFilm() {
        if (enCours) return;
        final int n = lister().size();
        new AlertDialog.Builder(this).setTitle("Commencer un nouveau film ?")
                .setMessage("La fiche sera vidée, sauf les prénoms." + (n > 0 ? " Les " + n + " fichiers .zip du film précédent seront supprimés : vérifie que Claude les a bien reçus." : "") + (voix.isEmpty() ? "" : " La voix sera retirée de la liste.") + "\n\nTes vidéos, tes photos et tes fichiers audio ne seront pas touchés.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Nouveau film", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) {
                    for (Partie p : lister()) try { getContentResolver().delete(p.uri, null, null); } catch (RuntimeException e) { /* déjà supprimé */ }
                    for (Map.Entry<String, EditText> f : champs.entrySet()) if (!f.getKey().equals("noms")) f.getValue().setText("");
                    dateAuto = "";
                    film.vider();
                    memo = null;
                    for (UriPermission q : getContentResolver().getPersistedUriPermissions()) try { getContentResolver().releasePersistableUriPermission(q.getUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (RuntimeException e) { /* déjà rendue */ }
                    filmVillage.mettre(1);
                    filmVillage.quand.run();
                    dessinerPause();
                    videos.clear();
                    photos.clear();
                    voix.clear();
                    pv().edit().clear().apply();
                    deplies.clear();
                    videosOuvert = false;
                    for (Etape z : pas) z.ouvrir(false);
                    actif = 0;
                    videoConvertie = null;
                    effacerResultat();
                    dessinerListe();
                    dessinerPhotos();
                    montrerVoix();
                    montrerParties();
                    allerA(0);
                    etat.setText("C'est prêt pour un nouveau film. Choisis tes vidéos et tes photos.");
                } }).show();
    }

    // ---------------------------------------------------------------- pause, et images rajoutées plus tard

    private static String cle(String nom, long taille) { return nom + "|" + taille; }

    private void enHaut() { defile.post(new Runnable() { @Override public void run() { defile.smoothScrollTo(0, 0); } }); }

    private static String combien(int n, String un, String plusieurs) { return n + " " + (n > 1 ? plusieurs : un); }

    private String contenu() {
        int n = aEnvoyer().size();
        String s = "";
        if (!videos.isEmpty()) s += combien(videos.size(), "vidéo", "vidéos");
        if (!photos.isEmpty()) s += (s.isEmpty() ? "" : ", ") + combien(photos.size(), "photo", "photos");
        if (n > 0) s += (s.isEmpty() ? "" : ", ") + combien(n, "fichier prêt à envoyer", "fichiers prêts à envoyer");
        return s;
    }

    private void dessinerPause() {
        montrer(blocPause, film.enPause());
        String s = contenu();
        pauseTexte.setText((s.isEmpty() ? "Tout est gardé." : "Tout est gardé : " + s + ".") + " Quand les autres images sont sur ce téléphone, ajoute-les à l'étape 1, puis prépare-les à l'étape 4. Tu enverras tout à la fin.");
    }

    private void pause() {
        if (enCours) return;
        if (contenu().isEmpty()) { etat.setText("Il n'y a rien à garder : choisis d'abord des vidéos ou des photos."); return; }
        film.pause(true);
        garderChoix();
        dessinerPause();
        int reste = 0;
        for (Video v : videos) if (statut(v) == A_PREPARER) reste++;
        new AlertDialog.Builder(this).setTitle("Le film est en pause")
                .setMessage("Tout est gardé : " + contenu() + ".\n\nTu peux fermer l'application. Quand les autres vidéos sont sur ce téléphone, reviens ici et ajoute-les."
                        + (reste > 0 ? "\n\nEn attendant, ne supprime pas tes vidéos : elles ne sont pas encore préparées." : "")
                        + "\n\nPour passer les vidéos d'un autre téléphone, Quick Share garde la qualité d'origine. Évite WhatsApp : il abîme les images.")
                .setPositiveButton("Compris", null).show();
        enHaut();
    }

    private void garderChoix() {
        StringBuilder v = new StringBuilder(), p = new StringBuilder();
        for (Video x : videos) v.append(x.uri).append('\t').append(x.pos).append('\n');
        for (Photo x : photos) p.append(x.uri).append('\n');
        film.choix(v.toString(), p.toString());
    }

    /** Au démarrage, reprend les vidéos et les photos choisies la dernière fois. */
    private void retrouverChoix() {
        final String v = film.choixVideos(), p = film.choixPhotos();
        if (v.isEmpty() && p.isEmpty()) return;
        occuper(true);
        etat.setText("Je retrouve tes vidéos et tes photos…");
        new Thread(new Runnable() { @Override public void run() {
            int perdues = 0;
            for (String x : v.split("\n")) {
                if (x.isEmpty()) continue;
                String[] c = x.split("\t");
                final Video y = lire(Uri.parse(c[0]));
                if (y == null) { perdues++; continue; }
                try { y.pos = Float.parseFloat(c[1]); } catch (RuntimeException e) { /* au milieu */ }
                ui.post(new Runnable() { @Override public void run() { if (film.ordreVideos()) videos.add(y); else ajouterVideo(y); } });
            }
            for (String x : p.split("\n")) {
                if (x.isEmpty()) continue;
                final Photo y = lirePhoto(Uri.parse(x));
                if (y == null) perdues++; else ui.post(new Runnable() { @Override public void run() { if (film.ordrePhotos()) photos.add(y); else ajouterPhoto(y); } });
            }
            final int n = perdues;
            ui.post(new Runnable() { @Override public void run() {
                occuper(false);
                etat.setText(n == 0 ? "" : n > 1 ? n + " images choisies ne sont plus sur ce téléphone. Ce qui était déjà préparé est gardé." : "Une image choisie n'est plus sur ce téléphone. Ce qui était déjà préparé est gardé.");
                dessinerListe();
                dessinerPhotos();
                dessinerPause();
            } });
        } }).start();
    }

    private void occuper(boolean oui) {
        enCours = oui;
        activerChoix(!oui);
        bandeau();
        if (oui) { lancer.setEnabled(false); lancer.setAlpha(0.4f); }
    }

    // ---------------------------------------------------------------- où en est chaque vidéo et chaque photo

    private static final int A_PREPARER = 0, PRETE = 1, ENVOYEE = 2;

    /** Ce qui change les fichiers d'une vidéo. Le 0 final (taille des parties) est gardé pour reconnaître les fichiers des versions d'avant. */
    private String reglage(Video v) { return qualite.choisi + "," + (qualite.choisi == 0 ? "" : format.choisi + "," + Math.round(v.pos * 100) + ",") + "0"; }

    private int statut(Video v) {
        String k = cle(v.nom, v.taille);
        if (film.envoyee(k)) return ENVOYEE;
        String d = film.debut(k);
        if (d == null || !reglage(v).equals(film.reglage(k))) return A_PREPARER;
        for (Partie p : zips()) if (p.nom.startsWith(d)) return PRETE;
        return A_PREPARER;
    }

    private int statut(Photo p) {
        String k = cle(p.p.nom, p.p.taille);
        if (film.envoyee(k)) return ENVOYEE;
        int lot = film.lot(k);
        if (lot > 0) for (Partie z : zips()) if (Photos.estPhotos(z.nom) && Photos.lot(z.nom) == lot) return PRETE;
        return A_PREPARER;
    }

    /** La même liste que lister(), relue au plus une fois par affichage. */
    private List<Partie> memo;
    private long memoQuand;
    private List<Partie> zips() {
        long t = System.nanoTime();
        if (memo == null || t - memoQuand > 300_000_000L) { memo = lister(); memoQuand = t; }
        return memo;
    }

    private List<Partie> aEnvoyer() {
        List<Partie> l = new ArrayList<Partie>();
        for (Partie p : lister()) if (!film.partie(p.nom)) l.add(p);
        return l;
    }

    /** Rond vert avec un ✓ blanc : c'est chez Claude. Rond gris vide : pas encore. */
    private TextView voyant(boolean envoye) {
        TextView v = texte(envoye ? "✓" : "", 16, BLANC, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, 0, 0, 0);
        v.setIncludeFontPadding(false);
        GradientDrawable f = new GradientDrawable();
        f.setShape(GradientDrawable.OVAL);
        if (envoye) f.setColor(VERT); else f.setStroke(px(2), 0xFF8895AE);
        v.setBackground(f);
        v.setContentDescription(envoye ? "Envoyé" : "Pas encore envoyé");
        return v;
    }

    private LinearLayout avecVoyant(boolean envoye, View contenu) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(px(26), px(26));
        q.rightMargin = px(12);
        r.addView(voyant(envoye), q);
        r.addView(contenu, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return r;
    }

    // ---------------------------------------------------------------- choix de la vidéo

    private void ouvrir(String type, int code) {
        if (enCours) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(type);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(i, code); } catch (RuntimeException e) { etat.setText("Aucune appli de fichiers n'a été trouvée sur ce téléphone."); }
    }

    private void ouvrirDossier() {
        if (enCours) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        i.putExtra("android.provider.extra.INITIAL_URI", Dossier.depart(getSharedPreferences("dossier", MODE_PRIVATE).getString("dernier", null)));
        try { startActivityForResult(i, 4); } catch (RuntimeException e) { etat.setText("Ce téléphone ne permet pas de choisir un dossier. Choisis les vidéos et les photos une par une."); }
    }

    private void lireDossier(final Uri arbre) {
        try { getContentResolver().takePersistableUriPermission(arbre, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (RuntimeException e) { /* gardé tant que l'appli reste ouverte */ }
        getSharedPreferences("dossier", MODE_PRIVATE).edit().putString("dernier", arbre.toString()).apply();
        montrer(detail, false);
        occuper(true);
        etat.setText("Je regarde ce qu'il y a dans le dossier…");
        new Thread(new Runnable() { @Override public void run() {
            Dossier x;
            try { x = Dossier.lire(getContentResolver(), arbre); } catch (RuntimeException e) { x = null; }
            final Dossier d = x;
            ui.post(new Runnable() { @Override public void run() {
                occuper(false);
                etat.setText("");
                if (isFinishing()) return;
                if (d == null) etat.setText("Ce dossier n'a pas pu être lu. Essaie avec un dossier gardé sur le téléphone."); else proposer(d);
            } });
        } }).start();
    }

    private static long poids(List<Dossier.Element> l) { long t = 0; for (Dossier.Element e : l) t += Math.max(0, e.taille); return t; }

    private static List<Uri> adresses(List<Dossier.Element> l) { List<Uri> u = new ArrayList<Uri>(); for (Dossier.Element e : l) u.add(e.uri); return u; }

    /** Retire de la liste ce qui est déjà dans le film : même nom et même taille. Renvoie combien il y en avait. */
    private static int oterDeja(List<Dossier.Element> l, Set<String> deja) {
        int n = 0;
        for (java.util.Iterator<Dossier.Element> i = l.iterator(); i.hasNext(); ) {
            Dossier.Element e = i.next();
            if (deja.contains(cle(e.nom, e.taille))) { i.remove(); n++; }
        }
        return n;
    }

    /** Montre ce qui a été trouvé dans le dossier, avant d'ajouter quoi que ce soit. */
    private void proposer(final Dossier x) {
        // -1 : la taille que donne un dossier qui ne la connaît pas
        Set<String> v = new HashSet<String>(), p = new HashSet<String>(), a = new HashSet<String>();
        for (Video y : videos) { v.add(cle(y.nom, y.taille)); v.add(cle(y.nom, -1)); }
        for (Photo y : photos) { p.add(cle(y.p.nom, y.p.taille)); p.add(cle(y.p.nom, -1)); }
        for (Uri y : voix) { String n = nomAudio(y); a.add(cle(n, poidsAudio(y))); a.add(cle(n, -1)); }
        int deja = oterDeja(x.videos, v) + oterDeja(x.photos, p) + oterDeja(x.sons, a);
        int total = x.videos.size() + x.photos.size() + x.sons.size();
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("Dossier « " + x.nom + " »");
        if (total == 0) {
            b.setMessage(deja > 0 ? "Rien de nouveau : tout ce qu'il contient est déjà dans le film." : "Je n'ai trouvé ni vidéo, ni photo, ni fichier audio dans ce dossier.\n\nSi les fichiers sont gardés en ligne, télécharge-les d'abord sur le téléphone.").setPositiveButton("Compris", null).show();
            return;
        }
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(22), px(8), px(22), px(4));
        l.addView(texte("J'ai trouvé ceci. Décoche ce que tu ne veux pas.", 16, GRIS, false));
        final CheckBox cv = coche(l, x.videos, "vidéo", "vidéos"), cp = coche(l, x.photos, "photo", "photos"), ca = coche(l, x.sons, "fichier audio (voix)", "fichiers audio (voix)");
        if (deja > 0) ajouter(l, texte(deja > 1 ? deja + " autres sont déjà dans le film." : "Un autre est déjà dans le film.", 15, GRIS, false), 8);
        if (x.converties > 0) ajouter(l, texte(x.converties > 1 ? x.converties + " vidéos converties sont laissées de côté : leurs originaux sont là." : "Une vidéo convertie est laissée de côté : son original est là.", 15, GRIS, false), 8);
        if (x.coupe) ajouter(l, texte("Ce dossier est énorme : je me suis arrêté aux " + Dossier.LIMITE + " premiers fichiers. Choisis plutôt le dossier du film.", 15, ROUGE, true), 8);
        else if (x.videos.size() + x.photos.size() > 200) ajouter(l, texte("C'est beaucoup pour un seul film. Vérifie que c'est le bon dossier.", 15, ROUGE, true), 8);
        ScrollView s = new ScrollView(this);
        s.addView(l);
        b.setView(s).setNegativeButton("Annuler", null).setPositiveButton("Ajouter", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface q, int w) {
            List<Uri> rien = new ArrayList<Uri>();
            List<Uri> sons = ca != null && ca.isChecked() ? adresses(x.sons) : rien;
            int avant = voix.size();
            for (Uri y : sons) ajouterVoix(y);
            if (!sons.isEmpty()) { sauverVoix(); montrerVoix(); montrerParties(); }
            lireImages(cv != null && cv.isChecked() ? adresses(x.videos) : rien, cp != null && cp.isChecked() ? adresses(x.photos) : rien, voix.size() - avant, x.nom);
        } }).show();
    }

    private CheckBox coche(LinearLayout l, List<Dossier.Element> e, String un, String plusieurs) {
        if (e.isEmpty()) return null;
        CheckBox c = new CheckBox(this);
        c.setText(combien(e.size(), un, plusieurs) + " · " + mo(poids(e)).replace(' ', '\u00A0'));
        c.setTextSize(18);
        c.setTextColor(NOIR);
        c.setChecked(true);
        c.setMinHeight(px(52));
        ajouter(l, c, 4);
        return c;
    }

    @Override protected void onActivityResult(int req, int res, Intent i) {
        super.onActivityResult(req, res, i);
        if (req == 4) { if (!enCours && res == RESULT_OK && i != null && i.getData() != null) lireDossier(i.getData()); return; }
        if (req == 3) {
            if (enCours) { etat.setText("Attends la fin de la préparation en cours, puis ajoute la voix."); return; }
            if (res != RESULT_OK || i == null) return;
            List<Uri> nouveaux = new ArrayList<Uri>();
            if (i.getClipData() != null) for (int k = 0; k < i.getClipData().getItemCount(); k++) nouveaux.add(i.getClipData().getItemAt(k).getUri());
            else if (i.getData() != null) nouveaux.add(i.getData());
            for (Uri x : nouveaux) {
                try { getContentResolver().takePersistableUriPermission(x, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (RuntimeException e) { /* gardé tant que l'appli reste ouverte */ }
                ajouterVoix(x);
            }
            sauverVoix();
            montrerVoix();
            montrerParties();
            return;
        }
        if ((req != 1 && req != 2) || res != RESULT_OK || i == null || enCours) return;
        final List<Uri> u = new ArrayList<Uri>();
        if (i.getClipData() != null) for (int k = 0; k < i.getClipData().getItemCount(); k++) u.add(i.getClipData().getItemAt(k).getUri());
        else if (i.getData() != null) u.add(i.getData());
        if (u.isEmpty()) return;
        for (Uri x : u) try { getContentResolver().takePersistableUriPermission(x, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (RuntimeException e) { /* choix gardé seulement tant que l'appli reste ouverte */ }
        List<Uri> rien = new ArrayList<Uri>();
        lireImages(req == 1 ? u : rien, req == 2 ? u : rien, 0, null);
    }

    /** Lit les vidéos et les photos choisies, puis les range dans le film. « dossier » : le nom du dossier d'où elles viennent, ou null. */
    private void lireImages(final List<Uri> v, final List<Uri> p, final int sons, final String dossier) {
        if (v.isEmpty() && p.isEmpty()) { if (sons > 0) etat.setText("Ajouté depuis « " + dossier + " » : " + combien(sons, "fichier audio.", "fichiers audio.")); return; }
        montrer(detail, false);
        film.pause(false);
        dessinerPause();
        occuper(true);
        new Thread(new Runnable() { @Override public void run() {
            int rv = 0, rp = 0;
            for (int k = 0; k < v.size(); k++) {
                annoncer("Lecture des vidéos : " + (k + 1) + " sur " + v.size() + "…");
                final Video x = lire(v.get(k));
                if (x == null) rv++; else ui.post(new Runnable() { @Override public void run() { ajouterVideo(x); } });
            }
            for (int k = 0; k < p.size(); k++) {
                annoncer("Lecture des photos : " + (k + 1) + " sur " + p.size() + "…");
                final Photo x = lirePhoto(p.get(k));
                if (x == null) rp++; else ui.post(new Runnable() { @Override public void run() { ajouterPhoto(x); } });
            }
            final int fv = rv, fp = rp;
            ui.post(new Runnable() { @Override public void run() {
                occuper(false);
                garderChoix();
                String s = "";
                if (dossier != null) {
                    int nv = v.size() - fv, np = p.size() - fp;
                    if (nv > 0) s = combien(nv, "vidéo", "vidéos");
                    if (np > 0) s += (s.isEmpty() ? "" : ", ") + combien(np, "photo", "photos");
                    if (sons > 0) s += (s.isEmpty() ? "" : ", ") + combien(sons, "fichier audio", "fichiers audio");
                    if (!s.isEmpty()) s = "Ajouté depuis « " + dossier + " » : " + s + ".";
                }
                if (fv + fp > 0) s += (s.isEmpty() ? "" : " ") + combien(fv + fp, fp == 0 ? "vidéo" : fv == 0 ? "photo" : "image", fp == 0 ? "vidéos" : fv == 0 ? "photos" : "images") + (fv + fp > 1 ? " n'ont pas pu être lues. Si elles sont stockées en ligne, télécharge-les d'abord sur le téléphone." : " n'a pas pu être lue. Si elle est stockée en ligne, télécharge-la d'abord sur le téléphone.");
                etat.setText(s);
                if (!p.isEmpty()) dessinerPhotos();
                if (!v.isEmpty()) dessinerListe();
            } });
        } }).start();
    }

    private void annoncer(final String m) { ui.post(new Runnable() { @Override public void run() { etat.setText(m); } }); }

    private void activerChoix(boolean oui) {
        for (View v : new View[]{choisirDossier, choisir, choisirPhotos, viderPhotos, choisirVoix, mettrePause, rajouter, nouveau}) { v.setEnabled(oui); v.setAlpha(oui ? 1f : 0.4f); }
    }

    // ---------------------------------------------------------------- photos

    /** Classe une vidéo par date et heure de prise de vue, puis par nom. */
    private static int comparerVideo(Video a, Video b) { int c = Long.compare(a.heure, b.heure); return c != 0 ? c : a.nom.compareTo(b.nom); }

    /** Classe une photo par date et heure de prise de vue, puis par nom. */
    private static int comparerPhoto(Photo a, Photo b) { int c = Long.compare(heureDe(a), heureDe(b)); return c != 0 ? c : a.p.nom.compareTo(b.p.nom); }

    private void ajouterPhoto(Photo n) {
        for (Photo x : photos) if (x.p.nom.equals(n.p.nom) && x.p.taille == n.p.taille) return;
        int i = 0;
        while (i < photos.size() && comparerPhoto(photos.get(i), n) <= 0) i++;
        photos.add(i, n);
    }

    private long poidsPhotos() { long t = 0; for (Photo p : photos) t += p.p.taille; return t; }

    private List<Photos.Photo> lesPhotos(boolean aPreparer) {
        List<Photos.Photo> l = new ArrayList<Photos.Photo>();
        for (Photo p : photos) if (!aPreparer || statut(p) == A_PREPARER) l.add(p.p);
        return l;
    }

    private void dessinerPhotos() {
        etapes();
        grille.removeAllViews();
        int n = photos.size(), parLigne = 4;
        for (int i = 0; i < n; i += parLigne) {
            LinearLayout r = new LinearLayout(this);
            for (int k = 0; k < parLigne; k++) {
                View v;
                if (i + k < n) {
                    final Photo p = photos.get(i + k);
                    ImageView im = new ImageView(this) {
                        @Override protected void onMeasure(int l, int h) { super.onMeasure(l, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(l), MeasureSpec.EXACTLY)); }
                    };
                    im.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    im.setBackgroundColor(TRAIT);
                    if (p.img != null) im.setImageBitmap(p.img);
                    im.setContentDescription("Photo " + p.p.nom);
                    im.setClickable(true);
                    im.setFocusable(true);
                    im.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { voirPhoto(p); } });
                    v = im;
                    if (statut(p) == ENVOYEE) {
                        FrameLayout g = new FrameLayout(this);
                        g.addView(im);
                        FrameLayout.LayoutParams w = new FrameLayout.LayoutParams(px(24), px(24), Gravity.BOTTOM | Gravity.END);
                        w.setMargins(0, 0, px(4), px(4));
                        g.addView(voyant(true), w);
                        v = g;
                    }
                } else v = new View(this);
                LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
                if (k > 0) q.leftMargin = px(6);
                r.addView(v, q);
            }
            ajouter(grille, r, i == 0 ? 0 : 6);
        }
        titrePhotos.setText(n == 0 ? "" : (n > 1 ? n + " photos" : "1 photo") + " · " + mo(poidsPhotos()) + ". Touche une photo pour la voir ou la retirer.");
        montrer(titrePhotos, n > 0);
        montrer(grille, n > 0);
        montrer(viderPhotos, n > 0);
        choisirPhotos.setText(n == 0 ? "Choisir des photos" : "Ajouter des photos");
        devinerDate();
        rafraichir();
    }

    private void voirPhoto(final Photo p) {
        if (enCours) return;
        ImageView im = new ImageView(this);
        im.setAdjustViewBounds(true);
        im.setPadding(px(16), px(12), px(16), 0);
        if (p.img != null) im.setImageBitmap(p.img);
        new AlertDialog.Builder(this).setTitle(p.p.nom).setView(im)
                .setPositiveButton("Monter", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { deplacerPhoto(p, -1); } })
                .setNeutralButton("Descendre", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { deplacerPhoto(p, 1); } })
                .setNegativeButton("Retirer", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { retirer(p); } }).show();
    }

    /** Change la place d'une vidéo : -1 pour la monter, 1 pour la descendre. L'ordre est gardé et donné à Claude. */
    private void deplacerVideo(int i, int sens) {
        int j = i + sens;
        if (enCours || j < 0 || j >= videos.size()) return;
        Video t = videos.get(i);
        videos.set(i, videos.get(j));
        videos.set(j, t);
        actif = j;
        film.ordreVideos(true);
        garderChoix();
        dessinerListe();
    }

    /** Change la place d'une photo dans l'ordre : -1 pour la monter, 1 pour la descendre. */
    private void deplacerPhoto(Photo p, int sens) {
        if (enCours) return;
        int i = photos.indexOf(p), j = i + sens;
        if (i < 0 || j < 0 || j >= photos.size()) return;
        Photo tmp = photos.get(i);
        photos.set(i, photos.get(j));
        photos.set(j, tmp);
        film.ordrePhotos(true);
        garderChoix();
        dessinerPhotos();
    }

    /** Retire une photo. Si son lot est prêt mais pas envoyé, il sera refait sans elle. */
    private void retirer(Photo p) {
        String k = cle(p.p.nom, p.p.taille);
        if (statut(p) == PRETE) {
            int lot = film.lot(k);
            boolean parti = false;
            for (Partie z : lister()) if (Photos.estPhotos(z.nom) && Photos.lot(z.nom) == lot && film.partie(z.nom)) parti = true;
            if (!parti) {
                for (Partie z : lister()) if (Photos.estPhotos(z.nom) && Photos.lot(z.nom) == lot) effacer(z.uri);
                film.oublierLot(lot);
            }
        }
        photos.remove(p);
        garderChoix();
        dessinerPhotos();
        montrerParties();
    }

    private void retirer(Video v) {
        String k = cle(v.nom, v.taille), debut = film.debut(k);
        if (debut != null && !film.envoyee(k)) {
            for (Partie z : lister()) if (z.nom.startsWith(debut) && !film.partie(z.nom)) effacer(z.uri);
            film.oublier(k);
        }
        int n = videos.indexOf(v);
        videos.remove(v);
        if (actif > n) actif--;
        garderChoix();
        dessinerListe();
        montrerParties();
    }

    private void effacer(Uri u) { memo = null; try { getContentResolver().delete(u, null, null); } catch (RuntimeException e) { /* déjà supprimé */ } }

    /** Lit le nom, la taille, la date et une petite image. Renvoie null si la photo est illisible. */
    private Photo lirePhoto(final Uri u) {
        final Photo p = new Photo();
        final ContentResolver cr = getContentResolver();
        p.uri = u;
        p.p.taille = -1;
        try {
            Cursor q = cr.query(u, null, null, null, null);
            if (q != null) {
                if (q.moveToFirst()) {
                    int a = q.getColumnIndex(OpenableColumns.DISPLAY_NAME), z = q.getColumnIndex(OpenableColumns.SIZE), t = q.getColumnIndex("last_modified");
                    if (a >= 0) p.p.nom = q.getString(a);
                    if (z >= 0 && !q.isNull(z)) p.p.taille = q.getLong(z);
                    if (t >= 0 && !q.isNull(t)) p.p.quand = q.getLong(t);
                    int dt = q.getColumnIndex("datetaken");
                    if (dt >= 0 && !q.isNull(dt)) p.heure = Long.parseLong(new java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US).format(new java.util.Date(q.getLong(dt))));
                }
                q.close();
            }
        } catch (RuntimeException e) { /* on essaie autrement */ }
        if (p.p.nom == null) p.p.nom = "photo.jpg";
        try {
            ParcelFileDescriptor f = cr.openFileDescriptor(u, "r");
            if (f != null) { if (f.getStatSize() > 0) p.p.taille = f.getStatSize(); f.close(); }
        } catch (Exception e) { return null; }
        if (p.p.taille <= 0) return null;
        p.p.source = new Photos.Source() { @Override public InputStream ouvrir() throws IOException { return cr.openInputStream(u); } };
        try { p.img = (Bitmap) ContentResolver.class.getMethod("loadThumbnail", Uri.class, Size.class, CancellationSignal.class).invoke(cr, u, new Size(320, 320), null); }
        catch (Exception e) { p.img = petite(u); }
        return p;
    }

    private Bitmap petite(Uri u) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream a = getContentResolver().openInputStream(u);
            try { BitmapFactory.decodeStream(a, null, o); } finally { if (a != null) a.close(); }
            o.inJustDecodeBounds = false;
            o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.max(o.outWidth, o.outHeight) / 320)));
            InputStream b = getContentResolver().openInputStream(u);
            try { return BitmapFactory.decodeStream(b, null, o); } finally { if (b != null) b.close(); }
        } catch (Exception e) { return null; }
    }

    private void ajouterVideo(Video v) {
        for (Video x : videos) if (x.nom.equals(v.nom) && x.taille == v.taille) return;
        int i = 0;
        while (i < videos.size() && comparerVideo(videos.get(i), v) <= 0) i++;
        videos.add(i, v);
        actif = i;
        dessinerListe();
    }

    private void dessinerListe() {
        etapes();
        if (actif >= videos.size()) actif = Math.max(0, videos.size() - 1);
        liste.removeAllViews();
        for (int i = 0; i < videos.size(); i++) {
            final int n = i;
            Video v = videos.get(i);
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable f = new GradientDrawable();
            f.setColor(BLANC);
            f.setCornerRadius(px(14));
            f.setStroke(px(i == actif ? 3 : 1), i == actif ? BLEU : TRAIT);
            r.setBackground(f);
            r.setPadding(px(10), px(8), px(4), px(4));
            LinearLayout t = new LinearLayout(this);
            t.setOrientation(LinearLayout.VERTICAL);
            String clair = Fiche.clair(v.nom);
            t.addView(texte(clair, 20, NOIR, true));
            if (!clair.equals(v.nom)) t.addView(texte(v.nom, 13, GRIS, false));
            String s = mo(v.taille);
            if (v.l > 0) s += " · " + v.l + " × " + v.h + (Math.max(v.l, v.h) >= 3800 ? " (4K)" : "");
            if (v.duree > 0) s += " · " + temps(v.duree / 1000);
            t.addView(texte(s, 16, GRIS, false));
            if (Fiche.dejaConvertie(v.nom)) t.addView(texte("Vidéo déjà convertie : choisis plutôt celle du drone.", 15, ROUGE, true));
            int ou = statut(v);
            if (ou != A_PREPARER) t.addView(texte(ou == ENVOYEE ? "Envoyée" : "Prête à envoyer", 16, ou == ENVOYEE ? VERT : NOIR, true));
            if (ou == ENVOYEE) { LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(px(26), px(26)); q.rightMargin = px(12); r.addView(voyant(true), q); }
            ImageView mini = new ImageView(this);
            mini.setScaleType(ImageView.ScaleType.CENTER_CROP);
            mini.setBackgroundColor(TRAIT);
            if (v.img != null) mini.setImageBitmap(v.img);
            mini.setContentDescription("Miniature de " + v.nom);
            LinearLayout.LayoutParams lm = new LinearLayout.LayoutParams(px(88), px(50));
            lm.rightMargin = px(10);
            r.addView(mini, lm);
            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            acts.setGravity(Gravity.CENTER_VERTICAL);
            t.addView(acts);
            r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            final int fn = n;
            TextView haut = petit("▲", 20, NOIR, "Monter " + v.nom), bas = petit("▼", 20, NOIR, "Descendre " + v.nom), x = petit("Retirer", 15, ROUGE, "Retirer " + v.nom);
            haut.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View k) { deplacerVideo(fn, -1); } });
            bas.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View k) { deplacerVideo(fn, 1); } });
            x.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View k) { if (!enCours) retirer(videos.get(n)); } });
            if (videos.size() > 1) { cote(acts, haut); cote(acts, bas); }
            cote(acts, x);
            r.setClickable(true);
            r.setFocusable(true);
            r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View k) { if (enCours) return; actif = n; dessinerListe(); defile.post(new Runnable() { @Override public void run() { defile.smoothScrollTo(0, colonne.getTop() + pas[0].getTop() + pas[0].corps.getTop() + videosTitre.getTop() - px(8)); } }); } });
            ajouter(liste, r, i == 0 ? 0 : 8);
        }
        Video a = videos.isEmpty() ? null : videos.get(actif);
        apercu.image(a == null ? null : a.img);
        apercu.position(a == null ? 0.5f : a.pos);
        cadrage.setProgress(Math.round((a == null ? 0.5f : a.pos) * 1000));
        choisir.setText(videos.isEmpty() ? "Choisir des vidéos" : "Ajouter des vidéos");
        devinerDate();
        rafraichir();
    }

    /** Lit le nom, la taille et une image. Renvoie null si le fichier est illisible. */
    private Video lire(Uri u) {
        Video v = new Video();
        v.uri = u;
        v.taille = -1;
        ContentResolver cr = getContentResolver();
        try {
            Cursor q = cr.query(u, null, null, null, null);
            if (q != null) {
                if (q.moveToFirst()) {
                    int a = q.getColumnIndex(OpenableColumns.DISPLAY_NAME), z = q.getColumnIndex(OpenableColumns.SIZE);
                    if (a >= 0) v.nom = q.getString(a);
                    if (z >= 0 && !q.isNull(z)) v.taille = q.getLong(z);
                }
                q.close();
            }
        } catch (RuntimeException e) { /* on essaie autrement */ }
        if (v.nom == null) v.nom = "video.mp4";
        try {
            ParcelFileDescriptor f = cr.openFileDescriptor(u, "r");
            if (f != null) { if (f.getStatSize() > 0) v.taille = f.getStatSize(); f.close(); }
        } catch (Exception e) { return null; }
        if (v.taille <= 0) return null;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(this, u);
            v.l = nombre(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            v.h = nombre(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            if (nombre(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)) % 180 != 0) { int k = v.l; v.l = v.h; v.h = k; }
            v.duree = nombre(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            v.heure = dateVers(v.nom, r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE));
            Bitmap g = r.getFrameAtTime(v.duree * 1000 / 3);
            if (g != null) {
                float e = Math.min(1f, 960f / Math.max(g.getWidth(), g.getHeight()));
                v.img = Bitmap.createScaledBitmap(g, Math.max(1, Math.round(g.getWidth() * e)), Math.max(1, Math.round(g.getHeight() * e)), true);
                if (v.img != g) g.recycle();
            }
        } catch (RuntimeException e) { /* vidéo non lue par ce téléphone : la découpe d'origine reste possible */ }
        try { r.release(); } catch (Exception e) { /* rien */ }
        return v;
    }

    private static int nombre(String s) { try { return s == null ? 0 : (int) Long.parseLong(s); } catch (NumberFormatException e) { return 0; } }

    private static String mo(long o) {
        if (o >= 1_000_000_000L) return String.format(Locale.FRANCE, "%.2f Go", o / 1e9);
        return String.format(Locale.FRANCE, o < 10_000_000 ? "%.1f Mo" : "%.0f Mo", o / 1e6);
    }

    private static String temps(long s) { return s >= 60 ? (s / 60) + " min " + (s % 60) + " s" : s + " s"; }

    private int[] dimensions() {
        int g = qualite.choisi == 1 ? 1920 : 1280, p = qualite.choisi == 1 ? 1080 : 720;
        return format.choisi == 1 ? new int[]{p, g} : new int[]{g, p};
    }

    private long estimation(Video v) { return qualite.choisi == 0 ? v.taille : DEBITS[qualite.choisi] / 8L * v.duree / 1000; }

    private void rafraichir() {
        boolean conv = qualite.choisi != 0;
        int[] o = dimensions();
        apercu.format(conv ? o[0] : 0, conv ? o[1] : 0);
        Video a = videos.isEmpty() ? null : videos.get(actif);
        boolean cadre = conv && a != null && a.l > 0;
        if (cadre) { Cadre k = Cadre.calculer(a.l, a.h, o[0], o[1], 0); cadre = k.l < 0.995f || k.h < 0.995f; }
        montrer(blocCadrage, cadre);
        placerApercu();
        montrer(blocFormat, conv);
        boolean pret = (a != null || !photos.isEmpty()) && !enCours;
        lancer.setEnabled(pret);
        lancer.setAlpha(pret ? 1f : 0.4f);
        if (a == null && photos.isEmpty()) { resume.setText("Choisis d'abord des vidéos ou des photos, à l'étape 1."); return; }
        long e = 0;
        int n = 0, nv = 0;
        for (Video v : videos) if (statut(v) == A_PREPARER) { long x = estimation(v); e += x; nv++; n += Decoupe.nombre(x, PARTIE); }
        List<Photos.Photo> np = lesPhotos(true);
        if (nv == 0 && np.isEmpty()) {
            lancer.setEnabled(false);
            lancer.setAlpha(0.4f);
            resume.setText(aEnvoyer().isEmpty() ? "Tout est préparé et envoyé." : "Tout est préparé. Passe à l'étape 5.");
            return;
        }
        String s = "À préparer : ";
        if (nv > 0) s += combien(nv, "vidéo", "vidéos") + (conv ? " en " + o[0] + " × " + o[1] + ", environ " : " en qualité d'origine, ") + mo(e);
        if (!np.isEmpty()) {
            n += Photos.groupes(np, PARTIE).size();
            long t = 0;
            for (Photos.Photo x : np) t += x.taille;
            s += (nv == 0 ? "" : ", et ") + combien(np.size(), "photo", "photos") + ", " + mo(t);
        }
        resume.setText(s + ". Cela fera " + combien(n, "fichier.", "fichiers."));
    }

    // ---------------------------------------------------------------- travail

    private void effacerResultat() {
        detail.setText("");
        montrer(voir, false); montrer(detail, false); montrer(barre, false);
    }

    private void demarrer() {
        if ((videos.isEmpty() && photos.isEmpty()) || enCours) return;
        final List<Video> lot = new ArrayList<Video>();
        final List<String> reglages = new ArrayList<String>();
        for (Video v : videos) if (statut(v) == A_PREPARER) { lot.add(v); reglages.add(reglage(v)); }
        final List<Photos.Photo> lotPhotos = lesPhotos(true);
        if (lot.isEmpty() && lotPhotos.isEmpty()) return;
        effacerResultat();
        etat.setText("");
        final boolean conv = qualite.choisi != 0;
        long besoin = 50_000_000L;
        for (Photos.Photo x : lotPhotos) besoin += x.taille;
        for (Video v : lot) {
            if (conv && (v.duree <= 0 || v.l <= 0)) { etat.setText("Ce téléphone ne sait pas lire " + v.nom + ". Retire-la ou choisis la qualité d'origine."); return; }
            besoin += conv ? estimation(v) * 5 / 2 : v.taille;
        }
        long libre = Long.MAX_VALUE;
        try { libre = new StatFs(getExternalFilesDir(null).getPath()).getAvailableBytes(); } catch (RuntimeException e) { /* inconnu */ }
        if (libre < besoin) { etat.setText("Pas assez de place : il faut environ " + mo(besoin) + ", il reste " + mo(libre) + "."); return; }
        videoConvertie = null;
        annule = false;
        enCours = true;
        travail = true;
        lancer.setText("Annuler");
        activerChoix(false);
        cadrage.setEnabled(false);
        apercu.setEnabled(false);
        cacherParties();
        resultat.setText("Préparation en cours…");
        barre.setProgress(0);
        montrer(barre, true);
        bandeau();
        etapes();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        final int[] o = dimensions();
        final int debit = DEBITS[qualite.choisi];
        final long tp = PARTIE;
        final String suffixe = (format.choisi == 1 ? "_vertical_" : "_horizontal_") + (qualite.choisi == 1 ? "1080p" : "720p") + ".mp4";
        new Thread(new Runnable() { @Override public void run() { travaillerTout(lot, reglages, lotPhotos, conv, o, debit, tp, suffixe); } }).start();
    }

    private void annuler() { annule = true; etat.setText("Annulation…"); }

    private void travaillerTout(List<Video> lot, List<String> reglages, List<Photos.Photo> ph, boolean conv, int[] o, int debit, long tp, String suffixe) {
        final StringBuilder erreurs = new StringBuilder();
        Uri derniere = null;
        double total = 0, fait = 0;
        for (Video v : lot) total += conv ? v.duree : v.taille;
        double poids = 0;
        for (Photos.Photo x : ph) poids += conv ? x.taille / 20000.0 : x.taille;
        total += poids;
        for (int i = 0; i < lot.size() && !annule; i++) {
            Video v = lot.get(i);
            double p = conv ? v.duree : v.taille;
            List<Uri> ici = new ArrayList<Uri>();
            try {
                String[] debut = new String[1];
                Uri u = travailler(v, debut, conv, o, debit, tp, suffixe, ici, lot.size() > 1 ? "Vidéo " + (i + 1) + " sur " + lot.size() + ", " : "", (float) (fait / total), (float) ((fait + p) / total));
                if (u != null) derniere = u;
                film.prete(cle(v.nom, v.taille), reglages.get(i), debut[0]);
            } catch (Throwable e) {
                supprimerTout(ici);
                if (annule) break;
                StringWriter w = new StringWriter();
                e.printStackTrace(new PrintWriter(w));
                String s = w.toString();
                erreurs.append(v.nom).append("\n").append(s.length() > 1500 ? s.substring(0, 1500) : s).append("\n\n");
            }
            fait += p;
        }
        if (!annule && !ph.isEmpty()) {
            List<Uri> ici = new ArrayList<Uri>();
            try {
                int n = film.nouveauLot();
                emballer(ph, n, tp, ici, (float) (fait / total));
                for (Photos.Photo x : ph) film.photo(cle(x.nom, x.taille), n);
            }
            catch (Throwable e) {
                supprimerTout(ici);
                if (!annule) erreurs.append("Photos\n").append(e).append("\n\n");
            }
        }
        final Uri fv = derniere;
        ui.post(new Runnable() { @Override public void run() { finir(erreurs.toString(), fv); } });
    }

    private void supprimerTout(List<Uri> l) {
        for (Uri u : l) try { getContentResolver().delete(u, null, null); } catch (RuntimeException e) { /* déjà supprimé */ }
        l.clear();
    }

    private final class Suivi implements Decoupe.Suivi {
        private final String quoi;
        private final float de, a;
        private final long debut = System.nanoTime();
        private long dernier;
        Suivi(String quoi, float de, float a) { this.quoi = quoi.substring(0, 1).toUpperCase(Locale.FRANCE) + quoi.substring(1); this.de = de; this.a = a; }
        @Override public boolean annule() { return annule; }
        @Override public void progres(final float f) {
            long t = System.nanoTime();
            if (t - dernier < 200_000_000L && f < 1f) return;
            dernier = t;
            final long reste = f > 0.03f ? (long) ((t - debut) / 1e9 / f * (1 - f)) + 1 : -1;
            ui.post(new Runnable() { @Override public void run() {
                if (annule || !enCours) return;
                barre.setProgress(Math.round((de + (a - de) * f) * 1000));
                etat.setText(quoi + " : " + Math.round(f * 100) + " %" + (reste >= 0 && f < 1f ? ", encore " + temps(reste) : "") + ". Laisse l'appli ouverte.");
            } });
        }
    }

    private Uri creer(Uri ou, String n, String type, String dossier) throws IOException {
        ContentValues v = new ContentValues();
        v.put("_display_name", n);
        v.put("mime_type", type);
        v.put("relative_path", dossier + "/" + DOSSIER);
        v.put("is_pending", 1);
        Uri u = getContentResolver().insert(ou, v);
        if (u == null) throw new IOException("Impossible de créer " + n);
        return u;
    }

    private void valider(Uri u) {
        ContentValues v = new ContentValues();
        v.put("is_pending", 0);
        getContentResolver().update(u, v, null, null);
    }

    private static String debut(String nom) { return Decoupe.racine(Decoupe.propre(nom)) + "_partie_"; }

    /** Traite une vidéo. Ajoute à « ici » tout ce qui est créé. Renvoie la vidéo convertie, s'il y en a une. */
    private Uri travailler(Video v, String[] prefixe, boolean conv, int[] o, int debit, long tp, String suffixe, final List<Uri> ici, String avant, float de, float a) throws Exception {
        final ContentResolver cr = getContentResolver();
        Uri lire = v.uri, video = null;
        long t = v.taille;
        String n = v.nom, k = cle(v.nom, v.taille);
        // Deux téléphones peuvent donner le même nom à deux vidéos différentes.
        for (int i = 2; film.pris(debut(conv ? Decoupe.racine(Decoupe.propre(n)) + suffixe : n), k); i++) n = Decoupe.racine(Decoupe.propre(v.nom)) + "_" + i + Decoupe.propre(v.nom).substring(Decoupe.racine(Decoupe.propre(v.nom)).length());
        float milieu = conv ? de + (a - de) * 0.95f : de;
        if (conv) {
            n = Decoupe.racine(Decoupe.propre(n)) + suffixe;
            video = creer(VIDEOS, n, "video/mp4", "Movies");
            ici.add(video);
            ParcelFileDescriptor f = cr.openFileDescriptor(video, "rw");
            if (f == null) throw new IOException("Fichier vidéo inaccessible");
            try { new Convertisseur().convertir(this, v.uri, f.getFileDescriptor(), o[0], o[1], v.pos, debit, new Suivi(avant + "conversion", de, milieu)); }
            finally { f.close(); }
            valider(video);
            ParcelFileDescriptor g = cr.openFileDescriptor(video, "r");
            t = g.getStatSize();
            g.close();
            lire = video;
        }
        // Une nouvelle découpe de la même vidéo remplace l'ancienne.
        prefixe[0] = debut(n);
        String ancien = film.debut(k);
        for (Partie p : lister()) if (p.nom.startsWith(prefixe[0]) || ancien != null && p.nom.startsWith(ancien)) { cr.delete(p.uri, null, null); film.oublierPartie(p.nom); }
        final Uri[] courant = new Uri[1];
        InputStream in = cr.openInputStream(lire);
        if (in == null) throw new IOException("Vidéo inaccessible");
        try {
            Decoupe.couper(in, t, tp, n, new Decoupe.Sortie() {
                @Override public OutputStream ouvrir(String z) throws IOException {
                    Uri u = creer(TELECHARGEMENTS, z, "application/zip", "Download");
                    ici.add(u);
                    courant[0] = u;
                    OutputStream s = cr.openOutputStream(u);
                    if (s == null) throw new IOException("Impossible d'écrire " + z);
                    return s;
                }
                @Override public void fini() { valider(courant[0]); }
            }, new Suivi(avant + "découpe", milieu, a));
        } finally { in.close(); }
        return video;
    }

    private void emballer(List<Photos.Photo> ph, int lot, long tp, final List<Uri> ici, float de) throws IOException {
        final ContentResolver cr = getContentResolver();
        final Uri[] courant = new Uri[1];
        Photos.emballer(ph, tp, lot, new Decoupe.Sortie() {
            @Override public OutputStream ouvrir(String z) throws IOException {
                Uri u = creer(TELECHARGEMENTS, z, "application/zip", "Download");
                ici.add(u);
                courant[0] = u;
                OutputStream s = cr.openOutputStream(u);
                if (s == null) throw new IOException("Impossible d'écrire " + z);
                return s;
            }
            @Override public void fini() { valider(courant[0]); }
        }, new Suivi("photos", de, 1f));
    }

    private void finir(String erreurs, Uri video) {
        enCours = false;
        travail = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        lancer.setText("Préparer les fichiers");
        activerChoix(true);
        cadrage.setEnabled(true);
        apercu.setEnabled(true);
        montrer(barre, false);
        etat.setText("");
        memo = null;
        if (annule) etat.setText("Annulé. Ce qui était déjà terminé est gardé.");
        else if (erreurs.length() > 0) {
            etat.setText("Un fichier au moins n'a pas pu être traité. Fais une capture du texte tout en bas de la page et envoie-la à Claude."
                    + (qualite.choisi == 0 ? "" : " En attendant, choisis la qualité d'origine."));
            detail.setText(android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + ", Android " + android.os.Build.VERSION.RELEASE + "\n" + erreurs);
            montrer(detail, true);
        }
        videoConvertie = video;
        montrer(voir, video != null);
        bandeau();
        dessinerListe();
        dessinerPhotos();
        montrerParties();
        if (erreurs.length() > 0) defile.postDelayed(new Runnable() { @Override public void run() { defile.fullScroll(View.FOCUS_DOWN); } }, 200);
        else if (!annule) { pas[3].ouvrir(false); allerA(4); }
    }

    // ---------------------------------------------------------------- parties prêtes et envoi

    /** Les .zip créés par cette appli et encore présents, dans l'ordre. */
    private List<Partie> lister() {
        List<Partie> l = new ArrayList<Partie>();
        try {
            Cursor q = getContentResolver().query(TELECHARGEMENTS, new String[]{"_id", "_display_name", "_size"},
                    "relative_path=? AND is_pending=0 AND _display_name LIKE '%.zip'", new String[]{"Download/" + DOSSIER + "/"}, "_display_name");
            if (q != null) {
                while (q.moveToNext()) l.add(new Partie(ContentUris.withAppendedId(TELECHARGEMENTS, q.getLong(0)), q.getString(1), q.getLong(2)));
                q.close();
            }
        } catch (RuntimeException e) { /* liste vide */ }
        return l;
    }

    private void cacherParties() {
        for (View x : new View[]{aide, blocParEnvoi, fichiersEnvoi, relire, envoyer, creer, envoyerVoix, supprimer}) montrer(x, false);
    }

    /** L'étape 5 : ce qui reste à envoyer, ce qui est déjà chez Claude, et le bouton du moment. */
    private void montrerParties() {
        List<Partie> tous = lister(), l = new ArrayList<Partie>();
        for (Partie p : tous) if (!film.partie(p.nom)) l.add(p);
        cacherParties();
        fichiersEnvoi.removeAllViews();
        int fait = film.envois(), lots = nombreLots(l.size());
        List<Uri> vx = voixAEnvoyer();
        montrer(supprimer, !tous.isEmpty());
        if (!l.isEmpty()) {
            long t = 0;
            for (Partie p : l) t += p.taille;
            resultat.setText((fait > 0 ? "Il reste " : "") + combien(l.size(), "fichier", "fichiers") + (fait > 0 ? "" : " à envoyer") + ", " + mo(t));
            aide.setText((lots > 1 ? "Ils partiront en " + lots + " fois, l'un après l'autre. Claude attendra le dernier envoi avant de commencer.\n\n" : "")
                    + (fait > 0 ? "Ouvre d'abord la conversation de ce film dans l'appli Claude, puis reviens ici." : "Pour un nouveau film, ouvre d'abord une nouvelle conversation dans l'appli Claude, puis reviens ici.")
                    + " Utilise le Wi-Fi.");
            envoyer.setText(fait + lots > 1 ? "Envoyer à Claude : envoi " + (fait + 1) + " sur " + (fait + lots) : "Tout envoyer à Claude");
            montrer(envoyer, true);
            montrer(relire, true);
            montrer(blocParEnvoi, l.size() > 5);
        } else if (fait > 0) {
            resultat.setText(vx.isEmpty() ? "Tout est envoyé ✓" : "Il reste la voix");
            aide.setText((vx.isEmpty() ? "" : "Elle part avec le bouton vert ci-dessous.\n\n")
                    + (film.suitePrevue() ? "Claude attend que tu lui dises que tout est là. Touche le bouton vert quand tu n'as plus rien à ajouter." : "Si tu n'as plus rien à ajouter, touche le bouton vert.")
                    + (tous.isEmpty() ? "" : "\n\nQuand Claude a confirmé qu'il a tout reçu, tu peux supprimer les fichiers .zip pour libérer de la place."));
            montrer(creer, true);
        } else {
            resultat.setText("Rien à envoyer pour l'instant");
            aide.setText("Prépare d'abord tes fichiers à l'étape 4.");
        }
        montrer(aide, true);
        if (!voix.isEmpty() && l.isEmpty()) {
            envoyerVoix.setText(vx.isEmpty() ? "Renvoyer la voix" : "Envoyer seulement la voix");
            montrer(envoyerVoix, true);
        }
        // La voix, en rouge, puis une ligne par vidéo.
        if (!voix.isEmpty()) {
            ajouter(fichiersEnvoi, texte("La voix du film", 17, ROUGE, true), 0);
            for (int k = 0; k < voix.size(); k++) {
                boolean e = voixEnvoyee(voix.get(k));
                ajouter(fichiersEnvoi, avecVoyant(e, deux((k + 1) + ". " + nomAudio(voix.get(k)), ROUGE, e ? "Envoyée" : l.isEmpty() ? "Pas encore envoyée" : "Partira avec le dernier envoi")), 10);
            }
        }
        Map<String, List<Partie>> g = new LinkedHashMap<String, List<Partie>>();
        for (Partie p : tous) {
            String k = Photos.estPhotos(p.nom) ? "Photos " + Photos.lot(p.nom) : p.nom.replaceAll("_partie_[0-9]+_sur_[0-9]+.*", "");
            if (!g.containsKey(k)) g.put(k, new ArrayList<Partie>());
            g.get(k).add(p);
        }
        if (!g.isEmpty()) ajouter(fichiersEnvoi, texte("Les images", 17, NOIR, true), voix.isEmpty() ? 0 : 22);
        for (Map.Entry<String, List<Partie>> x : g.entrySet()) ligneGroupe(x.getKey(), x.getValue());
        montrer(fichiersEnvoi, !voix.isEmpty() || !g.isEmpty());
        etapes();
    }

    /** Deux lignes de texte : un nom, et où il en est. */
    private LinearLayout deux(String nom, int couleur, String ou) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(texte(nom, 16, couleur, true));
        t.addView(texte(ou, 15, GRIS, false));
        return t;
    }

    /** Une vidéo (ou un lot de photos) sur une seule ligne. Un appui montre ses fichiers, pour en corriger un. */
    private void ligneGroupe(final String cle, List<Partie> l) {
        int partis = 0;
        long t = 0;
        for (Partie p : l) { if (film.partie(p.nom)) partis++; t += p.taille; }
        boolean tout = partis == l.size(), ouvert = deplies.contains(cle);
        String nom = Photos.estPhotos(l.get(0).nom) ? combien(Photos.total(l.get(0).nom), "photo", "photos") : Fiche.clair(cle);
        LinearLayout r = avecVoyant(tout, deux(nom, NOIR, (tout ? combien(l.size(), "fichier envoyé", "fichiers envoyés") : partis > 0 ? partis + " sur " + l.size() + " envoyés" : combien(l.size(), "fichier à envoyer", "fichiers à envoyer")) + ", " + mo(t)));
        r.addView(texte(ouvert ? "▲" : "▼", 15, GRIS, true));
        r.setMinimumHeight(px(56));
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (!deplies.remove(cle)) deplies.add(cle); montrerParties(); } });
        ajouter(fichiersEnvoi, r, 6);
        if (ouvert) for (Partie p : l) ligneFichier(p, film.partie(p.nom));
    }

    /** Une voix à l'étape 2 : son nom, et ▲ ▼ Retirer comme pour les vidéos. */
    private void ligneVoix(final int k) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable f = new GradientDrawable();
        f.setColor(BLANC);
        f.setCornerRadius(px(14));
        f.setStroke(px(2), ROUGE);
        r.setBackground(f);
        r.setPadding(px(12), px(10), px(4), px(2));
        r.addView(texte((k + 1) + ". " + nomAudio(voix.get(k)), 17, ROUGE, true));
        if (voixEnvoyee(voix.get(k))) r.addView(texte("Envoyée", 15, VERT, true));
        LinearLayout acts = new LinearLayout(this);
        acts.setGravity(Gravity.CENTER_VERTICAL);
        TextView haut = petit("▲", 22, NOIR, "Monter la voix " + (k + 1)), bas = petit("▼", 22, NOIR, "Descendre la voix " + (k + 1)), x = petit("Retirer", 15, ROUGE, "Retirer la voix " + (k + 1));
        if (voix.size() > 1) { cote(acts, haut); cote(acts, bas); }
        cote(acts, x);
        r.addView(acts);
        haut.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { deplacerVoix(k, -1); } });
        bas.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { deplacerVoix(k, 1); } });
        x.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            if (enCours) return;
            voix.remove(k);
            sauverVoix(); montrerVoix(); montrerParties();
        } });
        ajouter(listeVoix, r, k == 0 ? 4 : 8);
    }

    private TextView petit(String s, int sp, int couleur, String dit) {
        Relief.Bouton t = new Relief.Bouton(this, BLANC, couleur, 3, 11);
        habiller(t, s, sp, couleur);
        t.setMinWidth(px(48));
        t.setMinHeight(px(50));
        t.marges(px(10), px(4), px(10), px(4));
        t.setContentDescription(dit);
        return t;
    }

    /** Range un petit bouton à côté des autres. */
    private void cote(LinearLayout l, View v) {
        LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        q.setMargins(0, px(6), px(8), px(4));
        l.addView(v, q);
    }

    private void deplacerVoix(int k, int sens) {
        int j = k + sens;
        if (enCours || j < 0 || j >= voix.size()) return;
        Uri t = voix.get(k);
        voix.set(k, voix.get(j));
        voix.set(j, t);
        sauverVoix(); montrerVoix(); montrerParties();
    }

    private void ligneFichier(final Partie p, final boolean envoye) {
        LinearLayout r = avecVoyant(envoye, texte(p.nom.replaceAll("^.*_partie_0*([0-9]+)_sur_0*([0-9]+).*$", "Fichier $1 sur $2") + " · " + mo(p.taille), 15, GRIS, false));
        r.setPadding(px(38), 0, 0, 0);
        r.setMinimumHeight(px(48));
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { corriger(p, envoye); } });
        ajouter(fichiersEnvoi, r, 2);
    }

    /** Un appui sur un fichier : changer son voyant à la main. */
    private void corriger(final Partie p, final boolean envoye) {
        if (enCours) return;
        new AlertDialog.Builder(this).setTitle(envoye ? "Renvoyer ce fichier ?" : "Déjà envoyé ?")
                .setMessage(p.nom + "\n\n" + (envoye ? "Si Claude dit qu'il lui manque, il repartira avec le prochain envoi." : "Si ce fichier est déjà chez Claude, son voyant passera au vert et il ne repartira pas."))
                .setNegativeButton("Ne rien changer", null)
                .setPositiveButton(envoye ? "À renvoyer" : "Déjà envoyé", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) {
                    film.marquer(p.nom, !envoye, new HashSet<String>(noms(lister())));
                    dessinerListe();
                    dessinerPhotos();
                    montrerParties();
                } }).show();
    }

    /** Avant chaque envoi : la bonne conversation, et pour le dernier, est-ce que tout y est ? */
    private void demanderEnvoi() {
        final List<Partie> l = aEnvoyer();
        if (l.isEmpty()) { montrerParties(); return; }
        final int fait = film.envois(), lots = nombreLots(l.size());
        String ou = fait > 0 ? "La conversation de ce film doit être ouverte dans l'appli Claude. Si ce n'est pas le cas, ouvre-la puis reviens ici." : "Pour un nouveau film, ouvre d'abord une nouvelle conversation dans l'appli Claude.";
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(fait + lots > 1 ? "Envoi " + (fait + 1) + " sur " + (fait + lots) : "Envoyer à Claude").setNegativeButton("Annuler", null);
        DialogInterface.OnClickListener k = new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { envoyer(w == DialogInterface.BUTTON_POSITIVE && lots == 1); } };
        if (lots > 1) b.setMessage(ou).setPositiveButton("Envoyer", k);
        else b.setMessage(ou + "\n\nEst-ce que toutes tes images sont là ? S'il en reste à ajouter plus tard, Claude attendra avant de faire le film.").setPositiveButton("Oui, tout est là", k).setNeutralButton("Il en restera", k);
        b.show();
    }

    private void envoyer(final boolean fin) {
        if (enCours) return;
        final List<Partie> tous = aEnvoyer();
        if (tous.isEmpty()) { montrerParties(); return; }
        // La voix part avec le dernier envoi, sans bouton séparé.
        final List<Uri> vx = fin ? voixAEnvoyer() : new ArrayList<Uri>();
        if (!lisibles(vx)) return;
        int lots = nombreLots(tous.size()), k = film.envois() + 1;
        final List<Partie> l = new ArrayList<Partie>(prochainLot(tous));
        List<Uri> u = new ArrayList<Uri>();
        for (Partie p : l) u.add(p.uri);
        u.addAll(vx);
        String m = composer(l, k, k - 1 + lots, fin);
        if (vx.isEmpty() ? donner(u, m, "application/zip", "*/*") : donner(u, m, "*/*")) {
            film.pause(false);
            dessinerPause();
            film.suitePrevue(!fin);
            film.partis(noms(l));
            voixEnAttente(vx);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Envoi direct impossible")
                .setMessage("L'appli Claude n'est pas installée, ou elle n'accepte pas ces fichiers depuis une autre appli.\n\nOuvre ta conversation avec Claude, appuie sur +, puis Fichiers, et choisis les .zip dans Téléchargements, dossier " + DOSSIER + ". Pour le texte, utilise Relire le message, puis Copier.")
                .setPositiveButton("Compris", null)
                .setNeutralButton("Je les ai envoyés", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { film.suitePrevue(!fin); film.partis(noms(l)); voixEnAttente(vx); confirmerEnvoi(true); } }).show();
    }

    private static List<String> noms(List<Partie> l) { List<String> n = new ArrayList<String>(); for (Partie p : l) n.add(p.nom); return n; }

    /** Au retour de Claude : l'application ne peut pas le savoir toute seule, elle demande si c'est parti. */
    private void verifierRetour() {
        int n = film.enAttente().size() + voixDites("attente").size();
        if (n == 0 || question != null) return;
        question = new AlertDialog.Builder(this).setTitle("C'est bien parti ?")
                .setMessage("Regarde dans Claude : " + (n > 1 ? "les " + n + " fichiers doivent être" : "le fichier doit être") + " dans la conversation, et le message envoyé.")
                .setCancelable(false)
                .setPositiveButton("Oui, c'est parti", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { question = null; confirmerEnvoi(true); } })
                .setNegativeButton("Non, à refaire", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { question = null; confirmerEnvoi(false); } }).show();
    }
    private AlertDialog question;

    private void confirmerEnvoi(boolean oui) {
        if (!oui) {
            film.partis(new ArrayList<String>());
            voixEnAttente(new ArrayList<Uri>());
            etat.setText("Rien n'est coché : tu peux recommencer cet envoi.");
            montrerParties();
            return;
        }
        Set<String> e = voixDites("envoyees");
        e.addAll(voixDites("attente"));
        pv().edit().putStringSet("envoyees", e).putStringSet("attente", new HashSet<String>()).apply();
        Set<String> noms = new HashSet<String>();
        for (Partie p : lister()) noms.add(p.nom);
        film.confirmer(noms);
        memo = null;
        int reste = nombreLots(aEnvoyer().size());
        etat.setText(reste > 0 ? "C'est noté. Il reste " + combien(reste, "envoi.", "envois.") + " Attends que Claude ait répondu, puis continue." : voixAEnvoyer().isEmpty() ? "Tout est envoyé." : "Les images sont envoyées. Il reste la voix.");
        dessinerListe();
        dessinerPhotos();
        montrerVoix();
        montrerParties();
    }

    private void regarder() {
        if (videoConvertie == null) return;
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(videoConvertie, "video/mp4");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(i); } catch (RuntimeException e) { etat.setText("Ouvre la vidéo depuis ta galerie, dossier " + DOSSIER + "."); }
    }

    private void confirmer() {
        if (enCours) return;
        new AlertDialog.Builder(this)
                .setTitle("Supprimer les fichiers .zip ?")
                .setMessage((aEnvoyer().isEmpty() ? "" : "Attention : " + combien(aEnvoyer().size(), "fichier n'est pas encore envoyé", "fichiers ne sont pas encore envoyés") + ".\n\n") + "Fais-le seulement quand Claude a bien tout reçu. Tes vidéos et tes photos d'origine ne sont pas touchées.")
                .setNegativeButton("Garder", null)
                .setPositiveButton("Supprimer", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface x, int w) {
                        for (Partie p : lister()) try { getContentResolver().delete(p.uri, null, null); } catch (RuntimeException e) { /* déjà supprimé */ }
                        memo = null;
                        dessinerListe();
                        dessinerPhotos();
                        montrerParties();
                        etat.setText("Fichiers supprimés.");
                    }
                }).show();
    }
}
