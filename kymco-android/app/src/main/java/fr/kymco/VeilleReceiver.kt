package fr.kymco

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Réveille la veille quand le téléphone redémarre, après une mise à jour de l'appli, ou quand le tableau de bord
 * du scooter se lie au téléphone (même si l'appli n'était pas ouverte). Il ne fait rien d'autre.
 */
class VeilleReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            Intent.ACTION_BOOT_COMPLETED, "android.intent.action.QUICKBOOT_POWERON", Intent.ACTION_MY_PACKAGE_REPLACED ->
                VeilleService.demarrerSiVoulu(c)
            BluetoothDevice.ACTION_ACL_CONNECTED ->
                if (VeilleService.adresseDe(i) == VeilleService.adresseScooter(c)) VeilleService.demarrerSiVoulu(c)
        }
    }
}
