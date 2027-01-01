package fr.manu.decoupeur;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Reçoit la réponse d'Android quand on installe une mise à jour. Aucune autre application ne peut l'appeler. */
public final class RetourInstallation extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { MiseAJour.reponse(c, i); }
}
