package fr.kymco

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.os.Bundle
import android.os.SystemClock
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Reçoit les notifications du téléphone (une fois l'« Accès aux notifications » donné) et envoie au tableau de bord
 * celles que Manuel a choisies : les SMS, et les applis cochées dans « Notifications ».
 * Les textes ne sont jamais écrits au journal.
 */
class NotifService : NotificationListenerService() {
    private val doublons = Messages.Doublons()
    private var mapsSansNavigationSignale = false

    companion object {
        /** Vrai quand Android nous passe bien les notifications (V43). */
        @Volatile var branche = false
            private set

        /** L'« Accès aux notifications » est-il donné à l'appli ? */
        fun accesDonne(ctx: Context): Boolean {
            val liste = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            val moi = ComponentName(ctx, NotifService::class.java).flattenToString()
            return liste.split(':').any { it == moi }
        }

        /**
         * V43 : après une mise à jour ou un « Forcer l'arrêt », Android (surtout ColorOS) peut oublier de rebrancher la
         * lecture des notifications, même avec l'accès donné : plus de guidage ni de SMS, sans rien dire.
         * On lui demande de la rebrancher (sans effet si elle l'est déjà).
         */
        fun rebrancher(ctx: Context) {
            if (branche || !accesDonne(ctx)) return
            try {
                requestRebind(ComponentName(ctx, NotifService::class.java))
            } catch (e: Exception) {
                // rien : on réessaiera à la prochaine ouverture
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Liaison.init(applicationContext)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        branche = true
        Liaison.journal("Lecture des notifications prête (guidage GPS, SMS, applis).")
    }

    override fun onListenerDisconnected() {
        branche = false
        Liaison.journal("Lecture des notifications coupée par Android : je demande à la rebrancher.")
        try {
            requestRebind(ComponentName(this, NotifService::class.java))
        } catch (e: Exception) {
            // rien
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            if (guidage(sbn)) return
            traiter(sbn)
        } catch (e: Exception) {
            Liaison.journal("Notification ignorée (erreur " + e.javaClass.simpleName + ").")
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        try {
            if (estNavigation(sbn)) GuidageScooter.finNavigation()
        } catch (e: Exception) {
            // rien : la navigation reste marquée en cours jusqu'à la prochaine
        }
    }

    /** La notification de navigation de Google Maps (en cours, catégorie « navigation »). */
    private fun estNavigation(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName != Guidage.PAQUET_GOOGLE_MAPS) return false
        val n = sbn.notification ?: return false
        return n.category == Notification.CATEGORY_NAVIGATION || (n.flags and Notification.FLAG_ONGOING_EVENT) != 0
    }

    /** Guidage (V33) : la consigne de Google Maps part vers le scooter, pas comme une note. Vrai si c'était elle. */
    private fun guidage(sbn: StatusBarNotification): Boolean {
        if (!estNavigation(sbn)) {
            if (sbn.packageName == Guidage.PAQUET_GOOGLE_MAPS && !mapsSansNavigationSignale) {
                mapsSansNavigationSignale = true
                Liaison.journal("Guidage : une notification de Google Maps vue, mais ce n'est pas une navigation (ignorée).")
            }
            return false
        }
        val x = sbn.notification?.extras ?: return true
        // V44 : la manœuvre n'est souvent donnée que par le dessin de la notification.
        val dessin = try {
            sbn.notification.getLargeIcon()?.loadDrawable(applicationContext)
        } catch (e: Exception) {
            null
        }
        GuidageScooter.surNotification(
            applicationContext,
            x.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            x.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            x.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            dessin,
        )
        return true
    }

    @Suppress("DEPRECATION")
    private fun dernierMessage(extras: Bundle): CharSequence? {
        val liste = extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return null
        val dernier = liste.lastOrNull() as? Bundle ?: return null
        return dernier.getCharSequence("text")
    }

    private fun nomAppli(paquet: String): String = try {
        val pm = applicationContext.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(paquet, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        paquet
    }

    private fun traiter(sbn: StatusBarNotification) {
        val ctx = applicationContext
        if (!Reglages.notifications(ctx)) return
        val paquet = sbn.packageName ?: return
        if (paquet == packageName) return
        val n = sbn.notification ?: return
        // Pas les groupes (les messages sont déjà comptés un par un), ni la musique, la navigation, les téléchargements…
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return
        // Les appels sont suivis à part (l'état du téléphone).
        if (n.category == Notification.CATEGORY_CALL) return

        val smsParDefaut = try {
            Telephony.Sms.getDefaultSmsPackage(ctx)
        } catch (e: Exception) {
            null
        }
        val estSms = paquet == smsParDefaut
        if (estSms) {
            if (!Reglages.sms(ctx)) return
        } else if (!Reglages.appliActive(ctx, paquet)) {
            return
        }

        val extras = n.extras ?: return
        val titre = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        var texte = extras.getCharSequence(Notification.EXTRA_TEXT)
        val lignes = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.toList()
        if (texte.isNullOrBlank()) texte = dernierMessage(extras)
        val masquer = Reglages.masquerTexte(ctx)

        if (estSms) {
            val corps = if (!texte.isNullOrBlank()) texte else lignes?.joinToString(" ")
            if (corps.isNullOrBlank() && titre.isNullOrBlank()) return
            val sms = Messages.sms(titre, corps, masquer)
            if (doublons.deja(paquet + "|" + sms.expediteur + "|" + sms.message, SystemClock.elapsedRealtime())) return
            Liaison.envoyerSms(sms.expediteur, sms.message)
            return
        }

        val complet = if (masquer) Messages.couper(titre ?: "", Messages.MAX_TEXTE)
        else Messages.texteNotification(titre, texte, lignes)
        if (complet.isEmpty()) return
        if (doublons.deja(paquet + "|" + complet, SystemClock.elapsedRealtime())) return
        val nom = Messages.couper(nomAppli(paquet), Messages.MAX_NOM)
        Liaison.envoyerNotificationAppli(Messages.identifiantAppli(paquet, n.category), nom, complet)
    }
}
