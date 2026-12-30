package fr.manu.decoupeur;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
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
import android.text.InputType;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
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
    private static final int NOIR = 0xFF171412, ROUGE = 0xFFC4122B, GRIS = 0xFF5E5651, BLANC = 0xFFFFFFFF, VERT = 0xFF1B7A3D;
    private static final String DOSSIER = "Decoupeur";
    private static final Uri TELECHARGEMENTS = Uri.parse("content://media/external/downloads");
    private static final Uri VIDEOS = Uri.parse("content://media/external/video/media");
    private static final long[] PARTIES = {100_000_000L, 200_000_000L, 400_000_000L};
    private static final int[] DEBITS = {0, 16_000_000, 8_000_000};

    private float d;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Apercu apercu;
    private TextView choisir, choisirPhotos, titrePhotos, viderPhotos, resume, lancer, etat, resultat, aide, essai, envoyer, voir, supprimer, detail;
    private LinearLayout liste, grille;
    private final Map<String, EditText> champs = new LinkedHashMap<String, EditText>();
    private Choix filmFormat, filmDuree, filmMusique, filmSon, filmVoix, filmAnimaux, filmVillage, villageQuand, villageDuree, filmSuite;
    private View blocVoix, blocVillage, blocSuite;
    private TextView suiteTitre, rajouter;
    private ScrollView defile;
    /** 1 pour le premier envoi du film, 2 et plus quand on rajoute des images ensuite. */
    private int etapeEnvoi = 1;
    private TextView relire, nouveau;
    private TextView pastille, majEtat, majBouton;
    private boolean attendAutorisation;
    private View blocFormat;
    private String dateAuto = "";
    private Choix qualite, format, partie;
    private View blocCadrage;
    private SeekBar cadrage;
    private ProgressBar barre;

    private static final String CLAUDE = "com.anthropic.claude";

    private static final class Video {
        Uri uri; String nom; long taille, duree; int l, h; Bitmap img; float pos = 0.5f;
    }
    private static final class Partie {
        final Uri uri; final String nom; final long taille;
        Partie(Uri u, String n, long t) { uri = u; nom = n; taille = t; }
    }

    private static final class Photo { Uri uri; Bitmap img; final Photos.Photo p = new Photos.Photo(); }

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
            GradientDrawable f = new GradientDrawable();
            f.setStroke(px(2), NOIR);
            f.setCornerRadius(px(6));
            setBackground(f);
            setPadding(px(2), px(2), px(2), px(2));
            for (int i = 0; i < noms.length; i++) {
                final int n = i;
                TextView v = texte(noms[i], 16, NOIR, true);
                v.setGravity(Gravity.CENTER);
                v.setMinHeight(px(48));
                v.setPadding(px(4), px(6), px(4), px(6));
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
                t[i].setBackgroundColor(i == n ? NOIR : BLANC);
                t[i].setTextColor(i == n ? BLANC : NOIR);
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
        TextView v = texte(s, 18, couleur, true);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(px(56));
        v.setPadding(px(16), px(12), px(16), px(12));
        GradientDrawable f = new GradientDrawable();
        f.setColor(fond);
        f.setCornerRadius(px(6));
        if (fond == BLANC) f.setStroke(px(2), NOIR);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), f, null));
        v.setClickable(true);
        v.setFocusable(true);
        return v;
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
        LinearLayout tete = new LinearLayout(this);
        tete.setOrientation(LinearLayout.VERTICAL);
        tete.setPadding(px(20), px(12), px(20), px(18));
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
        ajouter(tete, texte("Découpeur vidéo", 34, NOIR, true), 4);
        ajouter(tete, texte("Choisis tes vidéos et tes photos, remplis la fiche du film, et envoie le tout à Claude pour le montage.", 16, GRIS, false), 6);
        TextView texteHaut = bouton("Créer le texte pour l'audio", BLANC, ROUGE);
        ajouter(tete, texteHaut, 16);
        ajouter(tete, texte("Claude fait des recherches sur le lieu et la randonnée, puis t'écrit un texte prêt à copier.", 15, GRIS, false), 6);
        texteHaut.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { demanderTexte(); } });
        page.addView(tete);

        apercu = new Apercu(this);
        page.addView(apercu, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(px(20), px(20), px(20), px(40));
        page.addView(c);

        liste = new LinearLayout(this);
        liste.setOrientation(LinearLayout.VERTICAL);
        final SharedPreferences pr = getPreferences(MODE_PRIVATE);
        etapeEnvoi = Math.max(1, pr.getInt("etape", 1));
        ajouter(c, etape("1. Tes vidéos et tes photos"), 0);
        LinearLayout bs = new LinearLayout(this);
        bs.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable fs = new GradientDrawable();
        fs.setColor(BLANC);
        fs.setStroke(px(3), ROUGE);
        fs.setCornerRadius(px(6));
        bs.setBackground(fs);
        bs.setPadding(px(14), px(12), px(14), px(14));
        suiteTitre = texte("", 19, NOIR, true);
        ajouter(bs, suiteTitre, 0);
        ajouter(bs, texte("Choisis seulement les nouvelles images : celles d'avant sont déjà chez Claude.", 16, GRIS, false), 6);
        ligneFiche(bs, Fiche.ORIGINE, pr);
        TextView renoncer = bouton("Annuler cette suite", BLANC, ROUGE);
        ajouter(bs, renoncer, 14);
        renoncer.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { annulerSuite(); } });
        blocSuite = bs;
        ajouter(c, bs, 14);
        ajouter(c, liste, 12);
        choisir = bouton("Choisir des vidéos", ROUGE, BLANC);
        ajouter(c, choisir, 12);
        titrePhotos = texte("", 17, NOIR, true);
        ajouter(c, titrePhotos, 26);
        grille = new LinearLayout(this);
        grille.setOrientation(LinearLayout.VERTICAL);
        ajouter(c, grille, 8);
        choisirPhotos = bouton("Choisir des photos", BLANC, NOIR);
        ajouter(c, choisirPhotos, 12);
        viderPhotos = bouton("Retirer toutes les photos", BLANC, ROUGE);
        ajouter(c, viderPhotos, 12);
        filmSuite = choixFilm(c, "D'autres images arriveront plus tard", "suite", 1, new String[]{"Oui", "Non"});
        ajouter(c, texte("Par exemple les vidéos d'un autre téléphone. Claude attendra la suite avant de faire le film.", 15, GRIS, false), 8);

        ajouter(c, etape("2. La fiche du film"), 36);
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

        ajouter(c, etape("3. Le texte et la voix"), 36);
        ajouter(c, texte("Claude regarde tes images, cherche l'histoire du lieu sur Internet et écrit un texte prêt à copier. Tu en fais un audio, tu le lui envoies dans la même conversation, et il le pose sur le film.", 16, GRIS, false), 8);
        filmVoix = choixFilm(c, "Une voix raconte le film", "voix", 0, new String[]{"Oui", "Non"});
        LinearLayout bv = new LinearLayout(this);
        bv.setOrientation(LinearLayout.VERTICAL);
        ligneFiche(bv, Fiche.VOIX, pr);
        filmAnimaux = choixFilm(bv, "Montrer les animaux dont parle la voix", "animaux", 0, new String[]{"Oui", "Non"});
        ajouter(bv, texte("Claude cherche une photo libre de droits de chaque animal, dans la saison du film, et la fond dans le paysage.", 15, GRIS, false), 8);
        ajouter(bv, texte("La demande de texte part toute seule avec tes vidéos, à l'étape 5. Le bouton ci-dessous sert à demander le texte à part, par exemple pour un film déjà commencé avec Claude.", 15, GRIS, false), 14);
        TextView creerTexte = bouton("Créer le texte pour l'audio", ROUGE, BLANC);
        ajouter(bv, creerTexte, 12);
        blocVoix = bv;
        ajouter(c, bv, 0);
        creerTexte.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { demanderTexte(); } });
        filmVoix.quand = new Runnable() { @Override public void run() { montrer(blocVoix, filmVoix.choisi == 0); } };
        filmVoix.quand.run();

        ajouter(c, etape("4. La préparation"), 36);
        ajouter(c, texte("Qualité des vidéos", 17, NOIR, true), 14);
        qualite = new Choix(0, "D'origine", "1080p", "720p");
        ajouter(c, qualite, 8);
        ajouter(c, texte("D'origine donne le film le plus net. Prends 1080p ou 720p seulement si l'envoi est trop lourd. Les photos partent toujours en qualité d'origine.", 15, GRIS, false), 8);
        LinearLayout bf = new LinearLayout(this);
        bf.setOrientation(LinearLayout.VERTICAL);
        ajouter(bf, texte("Cadrage de la conversion", 17, NOIR, true), 0);
        format = new Choix(0, "Horizontal", "Vertical");
        ajouter(bf, format, 8);
        ajouter(bf, texte("Garde Horizontal pour Claude, même pour un film vertical : il pourra suivre les personnes.", 15, GRIS, false), 8);
        blocFormat = bf;
        ajouter(c, bf, 20);

        LinearLayout bc = new LinearLayout(this);
        bc.setOrientation(LinearLayout.VERTICAL);
        ajouter(bc, texte("Zone gardée : glisse le cadre rouge sur l'image, ou utilise ce réglage.", 15, GRIS, false), 0);
        cadrage = new SeekBar(this);
        cadrage.setMax(1000);
        cadrage.setProgress(500);
        cadrage.setPadding(px(18), px(14), px(18), px(14));
        cadrage.setContentDescription("Zone gardée, de gauche à droite");
        ajouter(bc, cadrage, 4);
        blocCadrage = bc;
        ajouter(c, bc, 12);

        ajouter(c, texte("Taille maximale d'une partie", 17, NOIR, true), 20);
        partie = new Choix(1, "100 Mo", "200 Mo", "400 Mo");
        ajouter(c, partie, 8);

        resume = texte("", 16, GRIS, false);
        ajouter(c, resume, 18);
        lancer = bouton("Préparer les fichiers", NOIR, BLANC);
        ajouter(c, lancer, 12);
        barre = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        barre.setMax(1000);
        barre.setProgressTintList(ColorStateList.valueOf(ROUGE));
        ajouter(c, barre, 16);
        etat = texte("", 16, NOIR, false);
        ajouter(c, etat, 4);

        resultat = texte("", 24, NOIR, true);
        ajouter(c, resultat, 26);
        aide = texte("", 16, GRIS, false);
        aide.setLineSpacing(px(3), 1);
        ajouter(c, aide, 6);
        relire = bouton("Relire le message pour Claude", BLANC, NOIR);
        ajouter(c, relire, 16);
        essai = bouton("Essayer avec un seul fichier", BLANC, NOIR);
        ajouter(c, essai, 16);
        envoyer = bouton("Tout envoyer à Claude", ROUGE, BLANC);
        ajouter(c, envoyer, 12);
        voir = bouton("Regarder la vidéo convertie", BLANC, NOIR);
        ajouter(c, voir, 12);
        supprimer = bouton("Supprimer les fichiers .zip", BLANC, NOIR);
        ajouter(c, supprimer, 12);
        ajouter(c, texte("Rajouter des images à ce film", 20, NOIR, true), 40);
        ajouter(c, texte("Quand le film est déjà envoyé et que d'autres vidéos ou photos arrivent ensuite. Seules les nouvelles partiront.", 16, GRIS, false), 6);
        rajouter = bouton("Rajouter des vidéos ou des photos", BLANC, NOIR);
        ajouter(c, rajouter, 12);
        nouveau = bouton("Commencer un nouveau film", BLANC, ROUGE);
        ajouter(c, nouveau, 36);
        detail = texte("", 13, GRIS, false);
        detail.setTextIsSelectable(true);
        ajouter(c, detail, 12);

        ScrollView s = new ScrollView(this);
        defile = s;
        s.setFillViewport(true);
        page.setFocusableInTouchMode(true);
        s.addView(page);
        setContentView(s);

        choisir.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { ouvrir("video/*", 1); } });
        choisirPhotos.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { ouvrir("image/*", 2); } });
        viderPhotos.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (enCours) return; photos.clear(); dessinerPhotos(); } });
        lancer.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (enCours) { annule = true; etat.setText("Annulation…"); } else demarrer(); } });
        relire.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { montrerMessage(); } });
        rajouter.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { demanderSuite(); } });
        nouveau.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { nouveauFilm(); } });
        essai.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { envoyer(true); } });
        envoyer.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { verifierPuisEnvoyer(); } });
        voir.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { regarder(); } });
        supprimer.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { confirmer(); } });
        qualite.quand = new Runnable() { @Override public void run() { if (qualite.choisi == 0) format.mettre(0); rafraichir(); } };
        format.quand = new Runnable() { @Override public void run() { if (format.choisi == 1 && qualite.choisi == 0) qualite.mettre(1); rafraichir(); } };
        partie.quand = new Runnable() { @Override public void run() { rafraichir(); } };
        cadrage.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar x, int v, boolean moi) { if (moi && actif < videos.size()) { videos.get(actif).pos = v / 1000f; apercu.position(v / 1000f); } }
            @Override public void onStartTrackingTouch(SeekBar x) { }
            @Override public void onStopTrackingTouch(SeekBar x) { }
        });
        apercu.quand = new Apercu.Deplacement() { @Override public void pos(float p) { if (!enCours && actif < videos.size()) { videos.get(actif).pos = p; cadrage.setProgress(Math.round(p * 1000)); } } };
        effacerResultat();
        dessinerSuite();
        dessinerPhotos();
        montrerParties();
    }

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
    }

    private void dessinerVersion() {
        Version v = MiseAJour.installee(this);
        boolean neuve = MiseAJour.prete(this);
        pastille.setText(neuve ? "Nouvelle version " + MiseAJour.dispo.nom : "\u21BB  Version " + v.nom);
        pastille.setContentDescription(neuve ? "Nouvelle version " + MiseAJour.dispo.nom + " à installer" : "Version " + v.nom + ", chercher une mise à jour");
        pastille.setTextColor(neuve ? BLANC : NOIR);
        GradientDrawable f = new GradientDrawable();
        f.setCornerRadius(px(24));
        f.setColor(neuve ? VERT : BLANC);
        if (!neuve) f.setStroke(px(1), GRIS);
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
            t.append("\n\nAndroid te demandera de confirmer. Ta fiche est gardée.");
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
        try { MiseAJour.installer(this); }
        catch (RuntimeException e) { new AlertDialog.Builder(this).setMessage("Android n'a pas ouvert l'installation (" + e.getClass().getSimpleName() + "). Dis-le à Claude.").setPositiveButton("Fermer", null).show(); }
    }

    @Override protected void onPause() {
        super.onPause();
        MiseAJour.quand = null;
        SharedPreferences.Editor e = getPreferences(MODE_PRIVATE).edit();
        for (Map.Entry<String, EditText> f : champs.entrySet()) e.putString("f_" + f.getKey(), f.getValue().getText().toString());
        e.putString("dateAuto", dateAuto).putInt("c_format", filmFormat.choisi).putInt("c_duree", filmDuree.choisi).putInt("c_musique", filmMusique.choisi).putInt("c_son", filmSon.choisi).putInt("c_voix", filmVoix.choisi).putInt("c_animaux", filmAnimaux.choisi).putInt("c_suite", filmSuite.choisi).putInt("c_village", filmVillage.choisi).putInt("c_village_quand", villageQuand.choisi).putInt("c_village_duree", villageDuree.choisi).apply();
    }

    // ---------------------------------------------------------------- fiche du film

    private TextView etape(String s) { return texte(s, 25, NOIR, true); }

    private EditText champ(String exemple, int lignes) {
        EditText e = new EditText(this);
        e.setTextSize(17);
        e.setTextColor(NOIR);
        e.setHintTextColor(0xFF857B75);
        e.setHint(exemple);
        int t = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        if (lignes > 1) { t |= InputType.TYPE_TEXT_FLAG_MULTI_LINE; e.setMinLines(lignes); e.setGravity(Gravity.TOP | Gravity.START); }
        e.setInputType(t);
        GradientDrawable f = new GradientDrawable();
        f.setColor(BLANC);
        f.setStroke(px(2), NOIR);
        f.setCornerRadius(px(6));
        e.setBackground(f);
        e.setMinHeight(px(50));
        e.setPadding(px(14), px(12), px(14), px(12));
        return e;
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
        if (d.isEmpty() || etapeEnvoi > 1 && !valeur("date").isEmpty() || !(valeur("date").isEmpty() || valeur("date").equals(dateAuto))) return;
        dateAuto = d;
        champs.get("date").setText(d);
    }

    private Map<String, String> fiche() {
        Map<String, String> f = new HashMap<String, String>();
        for (String k : champs.keySet()) f.put(k, valeur(k));
        if (filmSuite.choisi == 0) f.put("suite", "oui");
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
        ajouter(v, texte("Claude s'ouvre dans une nouvelle conversation et écrit d'après ses recherches. Si tu veux aussi envoyer tes vidéos, utilise plutôt « Tout envoyer à Claude », en bas de la page : la demande de texte part avec elles.", 15, GRIS, false), 6);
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

    private String composer(List<Partie> l) {
        Map<String, String> f = fiche();
        Set<String> v = new HashSet<String>();
        int ph = 0, zp = 0;
        for (Partie p : l) {
            if (Photos.estPhotos(p.nom)) { ph = Photos.total(p.nom); zp++; }
            else v.add(p.nom.replaceAll("_partie_[0-9]+_sur_[0-9]+.*", ""));
        }
        if (etapeEnvoi > 1) return Fiche.messageSuite(f, etapeEnvoi, filmFormat.choisi, filmDuree.choisi, filmMusique.choisi, filmSon.choisi, filmVoix.choisi == 0, filmAnimaux.choisi == 0, v.size(), l.size() - zp, ph, zp);
        return Fiche.message(f, filmFormat.choisi, filmDuree.choisi, filmMusique.choisi, filmSon.choisi, filmVoix.choisi == 0, filmAnimaux.choisi == 0, v.size(), l.size() - zp, ph, zp);
    }

    private void montrerMessage() {
        final String m = composer(aEnvoyer());
        new AlertDialog.Builder(this).setTitle("Message pour Claude").setMessage(m)
                .setPositiveButton("Fermer", null)
                .setNeutralButton("Copier", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) {
                    copier(m);
                    etat.setText("Message copié.");
                } }).show();
    }

    private void verifierPuisEnvoyer() {
        if (enCours) return;
        if (etapeEnvoi > 1) { confirmerConversation(); return; }
        String m = "";
        if (valeur("lieu").isEmpty()) m += "\n- le lieu";
        if (valeur("activite").isEmpty()) m += "\n- l'activité";
        if (valeur("date").isEmpty()) m += "\n- la date";
        if (valeur("noms").isEmpty()) m += "\n- les prénoms";
        if (m.isEmpty()) { envoyer(false); return; }
        new AlertDialog.Builder(this).setTitle("La fiche n'est pas complète").setMessage("Il manque :" + m + "\n\nSans ces informations, le titre et la présentation seront moins réussis.")
                .setPositiveButton("Compléter", null)
                .setNegativeButton("Envoyer quand même", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { envoyer(false); } }).show();
    }

    private void nouveauFilm() {
        if (enCours) return;
        final int n = lister().size();
        new AlertDialog.Builder(this).setTitle("Commencer un nouveau film ?")
                .setMessage("La fiche sera vidée, sauf les prénoms." + (n > 0 ? " Les " + n + " fichiers .zip du film précédent seront supprimés : vérifie que Claude les a bien reçues." : "") + "\n\nTes vidéos et tes photos ne seront pas touchées.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Nouveau film", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) {
                    for (Partie p : lister()) try { getContentResolver().delete(p.uri, null, null); } catch (RuntimeException e) { /* déjà supprimé */ }
                    for (Map.Entry<String, EditText> f : champs.entrySet()) if (!f.getKey().equals("noms")) f.getValue().setText("");
                    dateAuto = "";
                    etapeEnvoi = 1;
                    getPreferences(MODE_PRIVATE).edit().remove("etape").remove("anciens").remove("anciensAvant").remove("deja").remove("envoyees").apply();
                    filmSuite.mettre(1);
                    filmVillage.mettre(1);
                    filmVillage.quand.run();
                    dessinerSuite();
                    videos.clear();
                    photos.clear();
                    actif = 0;
                    videoConvertie = null;
                    effacerResultat();
                    dessinerListe();
                    dessinerPhotos();
                    montrerParties();
                    etat.setText("C'est prêt pour un nouveau film. Remonte en haut pour choisir tes vidéos et tes photos.");
                } }).show();
    }

    // ---------------------------------------------------------------- rajouter des images à un film déjà envoyé

    /** Un ensemble gardé dans les réglages, en copie modifiable. */
    private Set<String> garde(String cle) { return new HashSet<String>(getPreferences(MODE_PRIVATE).getStringSet(cle, new HashSet<String>())); }

    private static String numero(Uri u) { return String.valueOf(ContentUris.parseId(u)); }

    /** Les .zip de l'envoi en cours, sans ceux des envois d'avant. */
    private List<Partie> aEnvoyer() {
        Set<String> a = garde("anciens");
        List<Partie> l = new ArrayList<Partie>();
        for (Partie p : lister()) if (!a.contains(numero(p.uri))) l.add(p);
        return l;
    }

    private void noterChoisies(Set<String> s) {
        for (Video v : videos) s.add(v.nom + "|" + v.taille);
        for (Photo p : photos) s.add(p.p.nom + "|" + p.p.taille);
    }

    private void dessinerSuite() {
        suiteTitre.setText(etapeEnvoi + "e envoi du même film");
        montrer(blocSuite, etapeEnvoi > 1);
        envoyer.setText(etapeEnvoi > 1 ? "Envoyer la suite à Claude" : "Tout envoyer à Claude");
    }

    private void demanderSuite() {
        if (enCours) return;
        final boolean restent = !aEnvoyer().isEmpty(), jamais = garde("envoyees").isEmpty();
        new AlertDialog.Builder(this).setTitle("Rajouter des images à ce film ?")
                .setMessage((restent && jamais ? "Des fichiers sont prêts sur ce téléphone. S'ils ne sont pas encore chez Claude, envoie-les d'abord.\n\n" : "")
                        + "La fiche est gardée. Tu vas choisir seulement les nouvelles vidéos et photos, et elles partiront à part.\n\nSi elles sont sur un autre téléphone, passe-les d'abord sur celui-ci en qualité d'origine, par exemple avec Quick Share. Évite WhatsApp : il abîme les images.")
                .setNegativeButton("Pas maintenant", null)
                .setPositiveButton("Continuer", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { commencerSuite(); } }).show();
    }

    private void commencerSuite() {
        Set<String> avant = garde("anciens"), tous = new HashSet<String>(avant), deja = garde("envoyees");
        for (Partie p : lister()) tous.add(numero(p.uri));
        noterChoisies(deja);
        etapeEnvoi++;
        getPreferences(MODE_PRIVATE).edit().putInt("etape", etapeEnvoi).putStringSet("anciensAvant", avant).putStringSet("anciens", tous).putStringSet("deja", deja).apply();
        champs.get(Fiche.ORIGINE[0]).setText("");
        filmSuite.mettre(1);
        viderChoix();
        etat.setText("");
        defile.post(new Runnable() { @Override public void run() { defile.smoothScrollTo(0, 0); } });
    }

    private void annulerSuite() {
        if (enCours) return;
        new AlertDialog.Builder(this).setTitle("Annuler cette suite ?")
                .setMessage("Tu reviens à l'envoi d'avant. Rien n'est supprimé.")
                .setNegativeButton("Garder", null)
                .setPositiveButton("Annuler la suite", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) {
                    etapeEnvoi = Math.max(1, etapeEnvoi - 1);
                    Set<String> a = etapeEnvoi == 1 ? new HashSet<String>() : garde("anciensAvant");
                    getPreferences(MODE_PRIVATE).edit().putInt("etape", etapeEnvoi).putStringSet("anciens", a).putStringSet("anciensAvant", new HashSet<String>()).apply();
                    champs.get(Fiche.ORIGINE[0]).setText("");
                    viderChoix();
                } }).show();
    }

    private void viderChoix() {
        videos.clear();
        photos.clear();
        actif = 0;
        videoConvertie = null;
        effacerResultat();
        dessinerSuite();
        dessinerListe();
        dessinerPhotos();
        montrerParties();
    }

    private void confirmerConversation() {
        new AlertDialog.Builder(this).setTitle("Dans la même conversation")
                .setMessage("La suite doit arriver dans la conversation de ce film.\n\nOuvre-la d'abord dans l'appli Claude, puis reviens ici et appuie sur Envoyer.")
                .setPositiveButton("Envoyer", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { envoyer(false); } })
                .setNegativeButton("Ouvrir Claude", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { ouvrirClaude(); } }).show();
    }

    // ---------------------------------------------------------------- choix de la vidéo

    private void ouvrir(String type, int code) {
        if (enCours) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(type);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(i, code); } catch (RuntimeException e) { etat.setText("Aucune appli de fichiers n'a été trouvée sur ce téléphone."); }
    }

    @Override protected void onActivityResult(int req, int res, Intent i) {
        super.onActivityResult(req, res, i);
        if ((req != 1 && req != 2) || res != RESULT_OK || i == null || enCours) return;
        final List<Uri> u = new ArrayList<Uri>();
        if (i.getClipData() != null) for (int k = 0; k < i.getClipData().getItemCount(); k++) u.add(i.getClipData().getItemAt(k).getUri());
        else if (i.getData() != null) u.add(i.getData());
        if (u.isEmpty()) return;
        final boolean photo = req == 2;
        montrer(detail, false);
        enCours = true;
        activerChoix(false);
        lancer.setEnabled(false);
        lancer.setAlpha(0.4f);
        new Thread(new Runnable() { @Override public void run() {
            int rates = 0;
            for (int k = 0; k < u.size(); k++) {
                final String m = (photo ? "Lecture des photos : " : "Lecture des vidéos : ") + (k + 1) + " sur " + u.size() + "…";
                ui.post(new Runnable() { @Override public void run() { etat.setText(m); } });
                if (photo) {
                    final Photo p = lirePhoto(u.get(k));
                    if (p == null) rates++;
                    else ui.post(new Runnable() { @Override public void run() { ajouterPhoto(p); } });
                    continue;
                }
                final Video v = lire(u.get(k));
                if (v == null) { rates++; continue; }
                ui.post(new Runnable() { @Override public void run() { ajouterVideo(v); } });
            }
            final int fr = rates;
            ui.post(new Runnable() { @Override public void run() {
                enCours = false;
                activerChoix(true);
                etat.setText(fr == 0 ? "" : fr + (photo ? " photo" : " vidéo") + (fr > 1 ? "s n'ont pas pu être lues" : " n'a pas pu être lue") + ". Si elle est stockée en ligne, télécharge-la d'abord sur le téléphone.");
                if (photo) dessinerPhotos(); else dessinerListe();
            } });
        } }).start();
    }

    private void activerChoix(boolean oui) {
        for (View v : new View[]{choisir, choisirPhotos, viderPhotos}) { v.setEnabled(oui); v.setAlpha(oui ? 1f : 0.4f); }
    }

    // ---------------------------------------------------------------- photos

    private void ajouterPhoto(Photo n) {
        for (Photo x : photos) if (x.p.nom.equals(n.p.nom) && x.p.taille == n.p.taille) return;
        int i = 0;
        while (i < photos.size() && photos.get(i).p.nom.compareTo(n.p.nom) <= 0) i++;
        photos.add(i, n);
    }

    private long poidsPhotos() { long t = 0; for (Photo p : photos) t += p.p.taille; return t; }

    private List<Photos.Photo> lesPhotos() {
        List<Photos.Photo> l = new ArrayList<Photos.Photo>();
        for (Photo p : photos) l.add(p.p);
        return l;
    }

    private void dessinerPhotos() {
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
                    im.setBackgroundColor(0xFFDCD5D0);
                    if (p.img != null) im.setImageBitmap(p.img);
                    im.setContentDescription("Photo " + p.p.nom);
                    im.setClickable(true);
                    im.setFocusable(true);
                    im.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { voirPhoto(p); } });
                    v = im;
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
                .setPositiveButton("Garder", null)
                .setNegativeButton("Retirer", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { photos.remove(p); dessinerPhotos(); } }).show();
    }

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
        while (i < videos.size() && videos.get(i).nom.compareTo(v.nom) <= 0) i++;
        videos.add(i, v);
        actif = i;
        dessinerListe();
    }

    private void dessinerListe() {
        if (actif >= videos.size()) actif = Math.max(0, videos.size() - 1);
        liste.removeAllViews();
        Set<String> deja = garde("deja");
        for (int i = 0; i < videos.size(); i++) {
            final int n = i;
            Video v = videos.get(i);
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable f = new GradientDrawable();
            f.setColor(BLANC);
            f.setCornerRadius(px(6));
            f.setStroke(px(i == actif ? 3 : 1), i == actif ? ROUGE : 0xFFDCD5D0);
            r.setBackground(f);
            r.setPadding(px(14), px(8), px(4), px(8));
            LinearLayout t = new LinearLayout(this);
            t.setOrientation(LinearLayout.VERTICAL);
            t.addView(texte(v.nom, 16, NOIR, true));
            String s = mo(v.taille);
            if (v.l > 0) s += " · " + v.l + " × " + v.h + (Math.max(v.l, v.h) >= 3800 ? " (4K)" : "");
            if (v.duree > 0) s += " · " + temps(v.duree / 1000);
            t.addView(texte(s, 15, GRIS, false));
            if (Fiche.dejaConvertie(v.nom)) t.addView(texte("Vidéo déjà convertie : choisis plutôt celle du drone.", 15, ROUGE, true));
            if (etapeEnvoi > 1 && deja.contains(v.nom + "|" + v.taille)) t.addView(texte("Déjà envoyée à Claude : tu peux la retirer.", 15, ROUGE, true));
            r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView x = texte("Retirer", 15, ROUGE, true);
            x.setGravity(Gravity.CENTER);
            x.setMinHeight(px(48));
            x.setPadding(px(12), 0, px(12), 0);
            x.setClickable(true);
            x.setFocusable(true);
            x.setContentDescription("Retirer " + v.nom);
            x.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View k) { if (enCours) return; videos.remove(n); if (actif > n) actif--; dessinerListe(); } });
            r.addView(x);
            r.setClickable(true);
            r.setFocusable(true);
            r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View k) { if (enCours) return; actif = n; dessinerListe(); } });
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
        montrer(blocFormat, conv);
        boolean pret = (a != null || !photos.isEmpty()) && !enCours;
        lancer.setEnabled(pret);
        lancer.setAlpha(pret ? 1f : 0.4f);
        if (a == null && photos.isEmpty()) { resume.setText("Choisis d'abord des vidéos ou des photos, tout en haut."); return; }
        long e = 0;
        int n = 0;
        for (Video v : videos) { long x = estimation(v); e += x; n += Decoupe.nombre(x, PARTIES[partie.choisi]); }
        String s = "";
        if (!videos.isEmpty()) s = (videos.size() > 1 ? videos.size() + " vidéos" : "1 vidéo") + (conv ? " en " + o[0] + " × " + o[1] + ", environ " : " en qualité d'origine, ") + mo(e);
        if (!photos.isEmpty()) {
            n += Photos.groupes(lesPhotos(), PARTIES[partie.choisi]).size();
            s += (s.isEmpty() ? "" : ", et ") + (photos.size() > 1 ? photos.size() + " photos, " : "1 photo, ") + mo(poidsPhotos());
        }
        s += " : " + n + (n > 1 ? " fichiers à envoyer." : " fichier à envoyer.");
        if (n > 18) s += " C'est beaucoup pour un seul envoi (20 fichiers au plus) : " + (partie.choisi < 2 ? "choisis une taille plus grande." : "envoie une partie des vidéos, puis le reste avec « Rajouter des vidéos ou des photos ».");
        resume.setText(s);
    }

    // ---------------------------------------------------------------- travail

    private void effacerResultat() {
        detail.setText("");
        montrer(voir, false); montrer(detail, false); montrer(barre, false);
    }

    private void demarrer() {
        if ((videos.isEmpty() && photos.isEmpty()) || enCours) return;
        effacerResultat();
        etat.setText("");
        final boolean conv = qualite.choisi != 0;
        long besoin = 50_000_000L + poidsPhotos();
        for (Video v : videos) {
            if (conv && (v.duree <= 0 || v.l <= 0)) { etat.setText("Ce téléphone ne sait pas lire " + v.nom + ". Retire-la ou choisis la qualité d'origine."); return; }
            besoin += conv ? estimation(v) * 5 / 2 : v.taille;
        }
        long libre = Long.MAX_VALUE;
        try { libre = new StatFs(getExternalFilesDir(null).getPath()).getAvailableBytes(); } catch (RuntimeException e) { /* inconnu */ }
        if (libre < besoin) { etat.setText("Pas assez de place : il faut environ " + mo(besoin) + ", il reste " + mo(libre) + "."); return; }
        videoConvertie = null;
        annule = false;
        enCours = true;
        lancer.setText("Annuler");
        activerChoix(false);
        cadrage.setEnabled(false);
        apercu.setEnabled(false);
        cacherParties();
        barre.setProgress(0);
        montrer(barre, true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        final int[] o = dimensions();
        final int debit = DEBITS[qualite.choisi];
        final long tp = PARTIES[partie.choisi];
        final String suffixe = (format.choisi == 1 ? "_vertical_" : "_horizontal_") + (qualite.choisi == 1 ? "1080p" : "720p") + ".mp4";
        final List<Video> lot = new ArrayList<Video>(videos);
        final List<Photos.Photo> lotPhotos = lesPhotos();
        new Thread(new Runnable() { @Override public void run() { travaillerTout(lot, lotPhotos, conv, o, debit, tp, suffixe); } }).start();
    }

    private void travaillerTout(List<Video> lot, List<Photos.Photo> ph, boolean conv, int[] o, int debit, long tp, String suffixe) {
        final List<Uri> crees = new ArrayList<Uri>();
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
                Uri u = travailler(v, conv, o, debit, tp, suffixe, ici, lot.size() > 1 ? "Vidéo " + (i + 1) + " sur " + lot.size() + ", " : "", (float) (fait / total), (float) ((fait + p) / total));
                if (u != null) derniere = u;
                crees.addAll(ici);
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
            try { emballer(ph, tp, ici, (float) (fait / total)); crees.addAll(ici); }
            catch (Throwable e) {
                supprimerTout(ici);
                if (!annule) erreurs.append("Photos\n").append(e).append("\n\n");
            }
        }
        if (annule) { supprimerTout(crees); derniere = null; }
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

    /** Traite une vidéo. Ajoute à « ici » tout ce qui est créé. Renvoie la vidéo convertie, s'il y en a une. */
    private Uri travailler(Video v, boolean conv, int[] o, int debit, long tp, String suffixe, final List<Uri> ici, String avant, float de, float a) throws Exception {
        final ContentResolver cr = getContentResolver();
        Uri lire = v.uri, video = null;
        long t = v.taille;
        String n = v.nom;
        float milieu = conv ? de + (a - de) * 0.95f : de;
        if (conv) {
            n = Decoupe.racine(Decoupe.propre(v.nom)) + suffixe;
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
        String debut = Decoupe.racine(Decoupe.propre(n)) + "_partie_";
        for (Partie p : lister()) if (p.nom.startsWith(debut)) cr.delete(p.uri, null, null);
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

    private void emballer(List<Photos.Photo> ph, long tp, final List<Uri> ici, float de) throws IOException {
        final ContentResolver cr = getContentResolver();
        for (Partie p : aEnvoyer()) if (Photos.estPhotos(p.nom)) cr.delete(p.uri, null, null);
        final Uri[] courant = new Uri[1];
        Photos.emballer(ph, tp, etapeEnvoi > 1 ? "_envoi_" + etapeEnvoi : "", new Decoupe.Sortie() {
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
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        lancer.setText("Préparer les fichiers");
        activerChoix(true);
        cadrage.setEnabled(true);
        apercu.setEnabled(true);
        montrer(barre, false);
        etat.setText("");
        if (annule) etat.setText("Annulé. Les fichiers de cet essai ont été supprimés.");
        else if (erreurs.length() > 0) {
            etat.setText("Un fichier au moins n'a pas pu être traité. Fais une capture du texte en bas de l'écran et envoie-la à Claude."
                    + (qualite.choisi == 0 ? "" : " En attendant, choisis la qualité d'origine."));
            detail.setText(android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + ", Android " + android.os.Build.VERSION.RELEASE + "\n" + erreurs);
            montrer(detail, true);
        }
        videoConvertie = video;
        montrer(voir, video != null);
        rafraichir();
        montrerParties();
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
        View[] v = {resultat, aide, relire, essai, envoyer, supprimer};
        for (View x : v) montrer(x, false);
    }

    private void montrerParties() {
        List<Partie> l = aEnvoyer();
        int tous = lister().size(), avant = tous - l.size();
        cacherParties();
        if (tous == 0) return;
        montrer(supprimer, true);
        if (l.isEmpty()) {
            aide.setText(avant > 1 ? "Les " + avant + " fichiers .zip déjà envoyés sont encore sur le téléphone. Tu peux les supprimer si Claude les a bien reçus." : "Le fichier .zip déjà envoyé est encore sur le téléphone. Tu peux le supprimer si Claude l'a bien reçu.");
            montrer(aide, true);
            return;
        }
        long t = 0;
        for (Partie p : l) t += p.taille;
        int n = l.size();
        resultat.setText((etapeEnvoi > 1 ? "5. L'envoi de la suite : " : "5. L'envoi : ") + (n > 1 ? n + " fichiers, " : "1 fichier, ") + mo(t));
        aide.setText("Ils sont dans Téléchargements, dossier " + DOSSIER + ".\n\n"
                + (etapeEnvoi > 1 ? "Ouvre d'abord la conversation de ce film dans l'appli Claude, puis reviens ici. Utilise le Wi-Fi." : "Pour un nouveau film, ouvre d'abord une nouvelle conversation dans l'appli Claude, puis reviens ici. Utilise le Wi-Fi.")
                + (n > 18 ? " Attention : un envoi à Claude accepte 20 fichiers au plus." : ""));
        View[] v = {resultat, aide, relire, envoyer};
        for (View x : v) montrer(x, true);
        montrer(essai, n > 1 && etapeEnvoi == 1);
    }

    private void envoyer(boolean unSeul) {
        if (enCours) return;
        List<Partie> l = aEnvoyer();
        if (l.isEmpty()) { montrerParties(); return; }
        if (unSeul) l = l.subList(0, 1);
        ArrayList<Uri> u = new ArrayList<Uri>();
        for (Partie p : l) u.add(p.uri);
        String m;
        if (unSeul) m = "Essai d'envoi depuis l'appli Découpeur vidéo : voici un seul fichier, " + l.get(0).nom + ". Vérifie qu'il est arrivé entier : il doit faire exactement " + l.get(0).taille + " octets.";
        else m = composer(l);
        Intent i;
        if (u.size() == 1) { i = new Intent(Intent.ACTION_SEND); i.putExtra(Intent.EXTRA_STREAM, u.get(0)); }
        else { i = new Intent(Intent.ACTION_SEND_MULTIPLE); i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, u); }
        i.putExtra(Intent.EXTRA_TEXT, m);
        ClipData c = ClipData.newRawUri("Parties", u.get(0));
        for (int k = 1; k < u.size(); k++) c.addItem(new ClipData.Item(u.get(k)));
        i.setClipData(c);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setPackage(CLAUDE);
        String[] types = {"application/zip", "*/*"};
        for (String t : types) {
            i.setType(t);
            try {
                startActivity(i);
                if (!unSeul) { Set<String> e = garde("envoyees"); noterChoisies(e); for (Partie p : l) e.add(p.nom); getPreferences(MODE_PRIVATE).edit().putStringSet("envoyees", e).apply(); }
                return;
            }
            catch (ActivityNotFoundException e) { /* on essaie le type suivant */ }
            catch (RuntimeException e) { break; }
        }
        new AlertDialog.Builder(this)
                .setTitle("Envoi direct impossible")
                .setMessage("L'appli Claude n'est pas installée, ou elle n'accepte pas ces fichiers depuis une autre appli.\n\nOuvre ta conversation avec Claude, appuie sur +, puis Fichiers, et choisis les .zip dans Téléchargements, dossier " + DOSSIER + ". Pour le texte, utilise Relire le message, puis Copier.")
                .setPositiveButton("Compris", null).show();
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
                .setMessage((etapeEnvoi > 1 ? "Tous les .zip de ce film seront supprimés, ceux d'avant et ceux de la suite. " : "") + "Fais-le seulement quand Claude a bien tout reçu. Tes vidéos et tes photos d'origine ne sont pas touchées.")
                .setNegativeButton("Garder", null)
                .setPositiveButton("Supprimer", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface x, int w) {
                        for (Partie p : lister()) try { getContentResolver().delete(p.uri, null, null); } catch (RuntimeException e) { /* déjà supprimé */ }
                        montrerParties();
                        etat.setText("Fichiers supprimés.");
                    }
                }).show();
    }
}
