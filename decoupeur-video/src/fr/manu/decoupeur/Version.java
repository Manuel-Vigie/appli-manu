package fr.manu.decoupeur;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/** Le contenu de version.json : le même fichier est rangé dans l'application et publié sur GitHub. */
final class Version {
    int code; long taille;
    String nom = "", date = "", apk = "", sha256 = "";
    final List<String> nouveautes = new ArrayList<String>();

    static Version lire(String texte) throws JSONException {
        JSONObject o = new JSONObject(texte);
        Version v = new Version();
        v.code = o.getInt("code");
        v.nom = o.getString("version");
        v.date = o.optString("date");
        v.apk = o.optString("apk");
        v.taille = o.optLong("taille");
        v.sha256 = o.optString("sha256");
        JSONArray n = o.optJSONArray("nouveautes");
        for (int i = 0; n != null && i < n.length(); i++) v.nouveautes.add(n.getString(i));
        return v;
    }

    /** Une publication utilisable : nom de fichier simple, empreinte et taille présentes. */
    boolean complete() { return apk.matches("[A-Za-z0-9._-]+\\.apk") && sha256.matches("[0-9a-f]{64}") && taille > 0 && taille < 50_000_000L; }

    static byte[] toutLire(InputStream e, long max) throws IOException {
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        for (int n; (n = e.read(b)) > 0; ) { s.write(b, 0, n); if (s.size() > max) throw new IOException("Fichier trop gros"); }
        return s.toByteArray();
    }

    static String empreinte(byte[] b) {
        try {
            StringBuilder s = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
            return s.toString();
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
