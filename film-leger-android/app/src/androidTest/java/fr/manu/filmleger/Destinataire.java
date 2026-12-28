package fr.manu.filmleger;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.TextView;
import java.io.InputStream;

/**
 * Joue le rôle de WhatsApp. Reçoit un film partagé ou, ouverte normalement, demande un « document » avec le
 * sélecteur d'Android, puis affiche ce qu'elle a réussi à lire : taille, type et nom. En Java, car elle tourne sans
 * les bibliothèques de l'appli.
 */
public class Destinataire extends Activity {
  private TextView vue;

  @Override
  protected void onCreate(Bundle etat) {
    super.onCreate(etat);
    vue = new TextView(this);
    setContentView(vue);
    Uri uri = getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
    if (uri != null) {
      lire(uri);
    } else if (etat == null) {
      startActivityForResult(
          new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1);
    }
  }

  @Override
  protected void onActivityResult(int demande, int resultat, Intent donnees) {
    if (donnees != null && donnees.getData() != null) {
      lire(donnees.getData());
    } else {
      vue.setText("ECHEC rien choisi");
    }
  }

  private void lire(Uri uri) {
    try (InputStream flux = getContentResolver().openInputStream(uri);
        Cursor c = getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
      c.moveToFirst();
      long lus = 0;
      byte[] tampon = new byte[65536];
      for (int n = flux.read(tampon); n >= 0; n = flux.read(tampon)) {
        lus += n;
      }
      vue.setText("RECU " + lus + " " + getContentResolver().getType(uri) + " " + c.getString(0));
    } catch (Exception e) {
      vue.setText("ECHEC " + e);
    }
  }
}
