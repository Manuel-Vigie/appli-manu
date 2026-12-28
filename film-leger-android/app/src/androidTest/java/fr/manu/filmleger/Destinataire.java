package fr.manu.filmleger;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;
import java.io.InputStream;

/** Fausse appli de messagerie : affiche ce qu'elle a réussi à lire. En Java, car elle tourne sans les bibliothèques de l'appli. */
public class Destinataire extends Activity {
  @Override
  protected void onCreate(Bundle etat) {
    super.onCreate(etat);
    TextView vue = new TextView(this);
    setContentView(vue);
    Uri uri = getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
    try (InputStream flux = getContentResolver().openInputStream(uri)) {
      long lus = 0;
      byte[] tampon = new byte[65536];
      for (int n = flux.read(tampon); n >= 0; n = flux.read(tampon)) {
        lus += n;
      }
      vue.setText("RECU " + lus + " " + getContentResolver().getType(uri) + " " + getIntent().getType());
    } catch (Exception e) {
      vue.setText("ECHEC " + e);
    }
  }
}
