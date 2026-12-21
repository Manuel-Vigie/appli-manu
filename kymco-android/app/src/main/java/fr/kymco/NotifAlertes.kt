package fr.kymco

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Notification du téléphone pour une alerte (batterie, pneus, entretien). Une notification par sujet, remplacée si elle revient :
 * elle ne s'empile pas. Touchée, elle ouvre l'écran « Infos du scooter ».
 */
object NotifAlertes {
    private const val CANAL = "alertes"
    private const val ID_BASE = 4300

    fun montrer(ctx: Context, a: Alerte) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            val importance = if (a.gravite == Gravite.INFO) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_HIGH
            nm.createNotificationChannel(NotificationChannel(CANAL, "Alertes du scooter", importance))
            val ouvrir = PendingIntent.getActivity(
                ctx, 3, Intent(ctx, InfosActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = Notification.Builder(ctx, CANAL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(a.titre)
                .setContentText(a.detail)
                .setStyle(Notification.BigTextStyle().bigText(a.detail))
                .setContentIntent(ouvrir)
                .setAutoCancel(true)
                .build()
            nm.notify(ID_BASE + Math.floorMod(a.cle.hashCode(), 1000), n)
        } catch (e: Exception) {
            // notifications refusées : l'écran « Infos du scooter » et le tableau de bord disent déjà la même chose
        }
    }
}
