package fr.manu.decoupeur;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.res.AssetManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Essais seulement : donne les fausses vidéos, photos et voix, comme le ferait la fenêtre de fichiers d'Android. */
public final class FichiersEssai extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    private File fichier(Uri u) throws FileNotFoundException {
        String n = u.getLastPathSegment();
        File f = new File(getContext().getCacheDir(), "essai_" + n);
        if (f.isFile()) return f;
        try {
            InputStream e = getContext().getAssets().open("essai/" + n, AssetManager.ACCESS_STREAMING);
            FileOutputStream s = new FileOutputStream(f);
            byte[] b = new byte[65536];
            for (int k; (k = e.read(b)) >= 0; ) s.write(b, 0, k);
            s.close();
            e.close();
        } catch (IOException e) { throw new FileNotFoundException(n + " " + e); }
        return f;
    }
    @Override public Cursor query(Uri u, String[] c, String s, String[] a, String o) {
        MatrixCursor m = new MatrixCursor(new String[]{"_display_name", "_size"});
        try { m.addRow(new Object[]{u.getLastPathSegment(), fichier(u).length()}); } catch (FileNotFoundException e) { return null; }
        return m;
    }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException { return ParcelFileDescriptor.open(fichier(u), ParcelFileDescriptor.MODE_READ_ONLY); }
    @Override public String getType(Uri u) { String n = u.getLastPathSegment(); return n.endsWith(".mp4") ? "video/mp4" : n.endsWith(".wav") ? "audio/x-wav" : "image/jpeg"; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
