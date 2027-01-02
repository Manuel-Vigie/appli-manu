package fr.manu.receveur;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;

import java.io.InputStream;
import java.util.ArrayList;

/** Pour les essais seulement : reçoit l'envoi à la place de l'appli Claude, lit chaque fichier et note le message dans le journal. */
public final class Receveur extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        ArrayList<Uri> u = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
        if (Intent.ACTION_SEND.equals(i.getAction())) { u = new ArrayList<Uri>(); u.add((Uri) i.getParcelableExtra(Intent.EXTRA_STREAM)); }
        int lus = 0;
        for (Uri x : u) try { InputStream f = getContentResolver().openInputStream(x); if (f.read() >= 0) lus++; f.close(); } catch (Exception e) { Log.i("RECU", "illisible " + e); }
        String m = String.valueOf(i.getStringExtra(Intent.EXTRA_TEXT));
        Log.i("RECU", "DEBUT fichiers=" + u.size() + " lus=" + lus);
        for (String l : m.split("\n")) Log.i("RECU", "| " + l);
        Log.i("RECU", "FIN");
        TextView t = new TextView(this);
        t.setText("Bien recu " + lus);
        t.setTextSize(24);
        setContentView(t);
    }
}
//
