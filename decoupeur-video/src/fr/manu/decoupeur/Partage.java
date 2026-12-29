package fr.manu.decoupeur;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/** Prête à l'installateur d'Android le fichier de la mise à jour, en lecture seule. Rien d'autre n'est accessible. */
public final class Partage extends ContentProvider {
    static final String AUTORITE = "fr.manu.decoupeur.maj", TYPE = "application/vnd.android.package-archive";

    private File fichier(Uri u) {
        File f = MiseAJour.fichier(getContext());
        return f.getName().equals(u.getLastPathSegment()) && f.isFile() ? f : null;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return TYPE; }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        File f = fichier(u);
        if (f == null || !"r".equals(mode)) throw new FileNotFoundException(String.valueOf(u));
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        File f = fichier(u);
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        if (f != null) c.addRow(new Object[]{f.getName(), f.length()});
        return c;
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
