package fr.manu.decoupeur;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Ce qu'il y a dans un dossier du téléphone, sous-dossiers compris : les vidéos, les photos et les fichiers audio. */
final class Dossier {
    static final class Element {
        final Uri uri; final String nom; final long taille;
        Element(Uri u, String n, long t) { uri = u; nom = n; taille = t; }
    }

    /** Au-delà, ce n'est plus le dossier d'un film. */
    static final int LIMITE = 3000;

    String nom = "";
    final List<Element> videos = new ArrayList<Element>(), photos = new ArrayList<Element>(), sons = new ArrayList<Element>();
    /** Vidéos déjà converties, laissées de côté parce que leur original est dans le même dossier. */
    int converties;
    boolean coupe;

    private static final String VIDEO = " mp4 mov m4v mkv webm 3gp avi mts ", PHOTO = " jpg jpeg png heic heif webp dng ", SON = " wav mp3 m4a aac ogg oga opus flac amr ";

    /** 1 : vidéo, 2 : photo, 3 : son, 0 : autre chose. Les copies « .LRF » du drone et les sous-titres ne comptent pas. */
    static int genre(String nom, String type) {
        int p = nom.lastIndexOf('.');
        String x = p < 0 ? " " : " " + nom.substring(p + 1).toLowerCase(Locale.ROOT) + " ";
        if (x.equals(" lrf ") || x.equals(" srt ") || x.equals(" lrv ") || x.equals(" thm ")) return 0;
        if (x.length() > 2) {
            if (VIDEO.contains(x)) return 1;
            if (PHOTO.contains(x)) return 2;
            if (SON.contains(x)) return 3;
        }
        if (type == null) return 0;
        return type.startsWith("video/") ? 1 : type.startsWith("image/") ? 2 : type.startsWith("audio/") ? 3 : 0;
    }

    /** Lit tout le dossier. À appeler hors de l'écran : cela peut prendre quelques secondes. */
    static Dossier lire(ContentResolver cr, Uri arbre) {
        Dossier d = new Dossier();
        String racine = DocumentsContract.getTreeDocumentId(arbre);
        d.nom = nomDe(cr, DocumentsContract.buildDocumentUriUsingTree(arbre, racine), racine);
        ArrayDeque<String> reste = new ArrayDeque<String>();
        Set<String> vus = new HashSet<String>();
        reste.add(racine);
        vus.add(racine);
        List<Element> v = new ArrayList<Element>();
        String[] col = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE};
        while (!reste.isEmpty() && !d.coupe) {
            Cursor c = null;
            try {
                c = cr.query(DocumentsContract.buildChildDocumentsUriUsingTree(arbre, reste.poll()), col, null, null, null);
                while (c != null && c.moveToNext()) {
                    String id = c.getString(0), n = c.getString(1), t = c.getString(2);
                    if (id == null || n == null || n.startsWith(".")) continue;
                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(t)) { if (vus.add(id)) reste.add(id); continue; }
                    long o = c.isNull(3) ? -1 : c.getLong(3);
                    int g = o == 0 ? 0 : genre(n, t);
                    if (g == 0) continue;
                    if (v.size() + d.photos.size() + d.sons.size() >= LIMITE) { d.coupe = true; break; }
                    (g == 1 ? v : g == 2 ? d.photos : d.sons).add(new Element(DocumentsContract.buildDocumentUriUsingTree(arbre, id), n, o));
                }
            } catch (RuntimeException e) { /* sous-dossier illisible : on prend le reste */ }
            finally { if (c != null) c.close(); }
        }
        Set<String> originaux = new HashSet<String>();
        for (Element e : v) if (!Fiche.dejaConvertie(e.nom)) originaux.add(racineDe(e.nom));
        for (Element e : v) if (Fiche.dejaConvertie(e.nom) && originaux.contains(racineDe(e.nom))) d.converties++; else d.videos.add(e);
        return d;
    }

    /** Le nom sans son extension, et sans ce que l'appli ajoute en convertissant. */
    static String racineDe(String nom) { return nom.replaceAll("_(horizontal|vertical)_(1080p|720p).*$", "").replaceAll("\\.[A-Za-z0-9]{2,4}$", ""); }

    private static String nomDe(ContentResolver cr, Uri u, String id) {
        String n = null;
        try {
            Cursor c = cr.query(u, new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
            if (c != null) { try { if (c.moveToFirst()) n = c.getString(0); } finally { c.close(); } }
        } catch (RuntimeException e) { /* on lit le nom dans l'identifiant */ }
        if (n == null || n.isEmpty()) n = id.substring(Math.max(id.lastIndexOf('/'), id.lastIndexOf(':')) + 1);
        return n.isEmpty() ? "choisi" : n;
    }

    private static final String TELEPHONE = "com.android.externalstorage.documents";

    /** Où ouvrir la fenêtre d'Android : là où se trouve le dernier dossier choisi, sinon dans les images de l'appareil photo. */
    static Uri depart(String dernier) {
        String id = "primary:DCIM";
        try {
            if (dernier != null) {
                Uri u = Uri.parse(dernier);
                String x = DocumentsContract.getTreeDocumentId(u);
                if (!TELEPHONE.equals(u.getAuthority())) return DocumentsContract.buildDocumentUri(u.getAuthority(), x);
                int p = x.lastIndexOf('/');
                id = p > 0 ? x.substring(0, p) : x.substring(0, x.indexOf(':') + 1);
            }
        } catch (RuntimeException e) { /* l'adresse par défaut */ }
        return DocumentsContract.buildDocumentUri(TELEPHONE, id);
    }
}
