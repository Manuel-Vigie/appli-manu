package fr.kymco

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/**
 * Ce que le téléphone montre sur le tableau de bord : appels, SMS, notifications d'applis.
 * Les autorisations sont expliquées en mots simples ; rien ne quitte le téléphone (Bluetooth seulement).
 */
class NotificationsActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var etatAcces: TextView
    private lateinit var etatAppels: TextView
    private lateinit var aideAcces: TextView
    private lateinit var listeApplis: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Liaison.init(applicationContext)
        val page = Ui.page(this, "NOTIFICATIONS", "Appels, SMS et applis sur le tableau de bord", Palette.rose)
        val contenu = page.contenu

        // --- autorisations
        contenu.addView(Ui.legende(this, "Autorisations"))
        val acces = Ui.panneau(this)
        acces.addView(Ui.texte(this, "Accès aux notifications", 15f, Palette.texte, true))
        etatAcces = Ui.texte(this, "", 13f, Palette.discret, false)
        acces.addView(etatAcces)
        aideAcces = Ui.texte(
            this,
            "Si l'interrupteur est grisé (cas courant avec une appli installée à la main) : touchez « Infos de l'appli », " +
                "puis les 3 points en haut à droite, puis « Autoriser les paramètres restreints ». Revenez ensuite ici et touchez de nouveau « Ouvrir les réglages ».",
            12f, Palette.discret, false,
        )
        aideAcces.setPadding(0, Ui.dpi(6f), 0, Ui.dpi(6f))
        acces.addView(aideAcces)
        acces.addView(
            Ui.rangee(
                this, 64f,
                Ui.touche(this, "Ouvrir les réglages", Icons.BELL, Palette.rose, true) {
                    try {
                        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    } catch (e: Exception) {
                        Toast.makeText(this, "Impossible d'ouvrir ce réglage.", Toast.LENGTH_LONG).show()
                    }
                },
                Ui.touche(this, "Infos de l'appli", Icons.INFO, Palette.ardoise, true) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                },
            ),
        )
        contenu.addView(acces, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        val appels = Ui.panneau(this)
        appels.addView(Ui.texte(this, "Appels et noms des contacts", 15f, Palette.texte, true))
        etatAppels = Ui.texte(this, "", 13f, Palette.discret, false)
        appels.addView(etatAppels)
        val lpAppels = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP)
        lpAppels.topMargin = Ui.dpi(10f)
        appels.addView(
            Ui.rangee(this, 64f, Ui.touche(this, "Autoriser", Icons.CHECK, Palette.vert, true) { demanderAutorisations() }),
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(8f) },
        )
        contenu.addView(appels, lpAppels)

        // --- ce qu'on envoie
        contenu.addView(Ui.legende(this, "Ce qui part vers le tableau de bord"))
        val choix = Ui.panneau(this)
        choix.addView(interrupteur("Notifications des applis cochées", "notifications", Reglages.notifications(this)))
        choix.addView(interrupteur("Appels (entrant, manqué)", "appels", Reglages.appels(this)))
        choix.addView(interrupteur("SMS", "sms", Reglages.sms(this)))
        choix.addView(interrupteur("Cacher le texte (seulement qui écrit)", "masquer", Reglages.masquerTexte(this)))
        contenu.addView(choix, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        val note = Ui.texte(
            this,
            "L'écran du scooter se voit de l'extérieur : « Cacher le texte » évite d'y montrer vos messages.",
            12f, Palette.discret, false,
        )
        note.setPadding(Ui.dpi(4f), Ui.dpi(6f), 0, 0)
        contenu.addView(note)

        // --- essais
        contenu.addView(Ui.legende(this, "Essais (scooter connecté)"))
        contenu.addView(
            Ui.rangee(
                this, 72f,
                Ui.touche(this, "Essai SMS", Icons.BELL, Palette.cyan, true) { essaiSms() },
                Ui.touche(this, "Essai appel", Icons.PLAY, Palette.orange, true) { essaiAppel() },
            ),
        )

        // --- applis
        contenu.addView(Ui.legende(this, "Applis dont les notifications partent"))
        listeApplis = LinearLayout(this)
        listeApplis.orientation = LinearLayout.VERTICAL
        contenu.addView(listeApplis, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        chargerApplis()

        Ui.entree(page)
    }

    override fun onResume() {
        super.onResume()
        majEtats()
    }

    private fun accesDonne(): Boolean {
        val liste = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val moi = ComponentName(this, NotifService::class.java).flattenToString()
        return liste.split(':').any { it == moi }
    }

    private fun permissionsAppels(): List<String> {
        val l = arrayListOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
        return l
    }

    private fun manquantes(): List<String> =
        permissionsAppels().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    private fun majEtats() {
        val acces = accesDonne()
        etatAcces.text = if (acces) "Donné : les SMS et les applis peuvent s'afficher." else "Pas encore donné : sans lui, ni SMS ni applis."
        etatAcces.setTextColor(if (acces) Palette.vert else Palette.ambre)
        aideAcces.visibility = if (acces) android.view.View.GONE else android.view.View.VISIBLE
        val m = manquantes()
        etatAppels.text = if (m.isEmpty()) "Donné : les appels et les noms peuvent s'afficher." else "Pas encore donné (téléphone, journal d'appels, contacts)."
        etatAppels.setTextColor(if (m.isEmpty()) Palette.vert else Palette.ambre)
    }

    private fun demanderAutorisations() {
        val m = manquantes()
        if (m.isEmpty()) {
            Toast.makeText(this, "Déjà autorisé.", Toast.LENGTH_SHORT).show()
            return
        }
        requestPermissions(m.toTypedArray(), 21)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        majEtats()
    }

    private fun interrupteur(texte: String, cle: String, actif: Boolean): Switch {
        val s = Switch(this)
        s.text = texte
        s.textSize = 15f
        s.setTextColor(Palette.texte)
        s.isChecked = actif
        s.setPadding(0, Ui.dpi(8f), 0, Ui.dpi(8f))
        s.setOnCheckedChangeListener { _, c -> Reglages.regler(this, cle, c) }
        return s
    }

    private fun essaiSms() {
        if (!Liaison.connecte()) {
            Toast.makeText(this, "Connectez d'abord le scooter (écran principal).", Toast.LENGTH_LONG).show()
            return
        }
        Liaison.envoyerSms("Essai", "Bonjour, ceci est un SMS d'essai de Kymco CV3", true)
        Toast.makeText(this, "SMS d'essai envoyé : regardez le tableau de bord.", Toast.LENGTH_SHORT).show()
    }

    private fun essaiAppel() {
        if (!Liaison.connecte()) {
            Toast.makeText(this, "Connectez d'abord le scooter (écran principal).", Toast.LENGTH_LONG).show()
            return
        }
        Liaison.envoyerEtatAppel(Protocol.APPEL_ENTRANT, "Essai Kymco", true)
        Toast.makeText(this, "Appel d'essai envoyé : il s'arrête tout seul dans 8 secondes.", Toast.LENGTH_SHORT).show()
        ui.postDelayed({ Liaison.envoyerEtatAppel(Protocol.APPEL_FIN_SONNERIE, "", true) }, 8000L)
    }

    /** Liste des applis du téléphone (celles qu'on peut ouvrir), cochées si leurs notifications partent. */
    private fun chargerApplis() {
        val attente = Ui.texte(this, "Chargement…", 13f, Palette.discret, false)
        listeApplis.addView(attente)
        Thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val actives = Reglages.applis(this)
            val applis = pm.queryIntentActivities(intent, 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .filter { it.first != packageName }
                .distinctBy { it.first }
                .sortedWith(compareBy<Pair<String, String>>({ it.first !in actives }, { it.second.lowercase(Locale.ROOT) }))
            ui.post {
                if (isDestroyed) return@post
                listeApplis.removeAllViews()
                if (applis.isEmpty()) {
                    listeApplis.addView(Ui.texte(this, "Aucune appli trouvée.", 13f, Palette.discret, false))
                }
                for ((paquet, nom) in applis) {
                    val s = Switch(this)
                    s.text = nom
                    s.textSize = 14f
                    s.setTextColor(Palette.texte)
                    s.isChecked = paquet in actives
                    s.setPadding(Ui.dpi(4f), Ui.dpi(6f), 0, Ui.dpi(6f))
                    s.setOnCheckedChangeListener { _, c -> Reglages.reglerAppli(this, paquet, c) }
                    listeApplis.addView(s, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
                }
            }
        }.start()
    }
}
