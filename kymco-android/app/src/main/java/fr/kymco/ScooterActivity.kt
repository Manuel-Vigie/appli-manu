package fr.kymco

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * « Où est mon scooter ? » : la dernière place connue, la distance, et une boussole qui montre la direction.
 * La place est notée toute seule à la fin d'un trajet GPS ou quand le Bluetooth se coupe, ou à la main.
 */
class ScooterActivity : Activity(), SensorEventListener {

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var boussole: Boussole
    private lateinit var texteDistance: TextView
    private lateinit var texteDepuis: TextView
    private lateinit var texteAide: TextView

    private var garage: Garage? = null
    private var position: Location? = null
    private var dernierGps = 0L
    private var declinaison = 0f
    private var sensorManager: SensorManager? = null
    private var gestionnairePosition: LocationManager? = null
    private var boussolePresente = true
    private var visible = false

    private var lissageSin = 0f
    private var lissageCos = 1f
    private var premiereMesure = true
    private val rot = FloatArray(9)
    private val rot2 = FloatArray(9)
    private val orient = FloatArray(3)

    private val ecouteurPosition = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            nouvellePosition(loc)
        }

        @Deprecated("Ancienne méthode, gardée pour les vieux Android")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
        }

        override fun onProviderEnabled(provider: String) {
        }

        override fun onProviderDisabled(provider: String) {
        }
    }

    private val boucle = object : Runnable {
        override fun run() {
            majTextes()
            if (visible) ui.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this, "MON SCOOTER", "Où est-il garé ?", Palette.rose)
        val contenu = page.contenu

        boussole = Boussole(this)
        contenu.addView(boussole, LinearLayout.LayoutParams(Ui.MATCH, Ui.dpi(300f)).also { it.topMargin = Ui.dpi(10f) })

        texteDistance = Ui.texte(this, "", 24f, Palette.texte, true)
        texteDistance.gravity = Gravity.CENTER
        contenu.addView(texteDistance, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(6f) })

        texteDepuis = Ui.texte(this, "", 13f, Palette.discret, false)
        texteDepuis.gravity = Gravity.CENTER
        contenu.addView(texteDepuis, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(4f) })

        texteAide = Ui.texte(this, "", 12.5f, Palette.ambre, false)
        texteAide.gravity = Gravity.CENTER
        texteAide.setPadding(0, Ui.dpi(8f), 0, 0)
        contenu.addView(texteAide, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        contenu.addView(Ui.legende(this, "Actions"))
        val garer = Ui.touche(this, "Je me gare ici", Icons.PIN, Palette.vert, false) { garerIci() }
        val maps = Ui.touche(this, "Ouvrir dans Maps", Icons.MAP, Palette.bleu, false) { ouvrirMaps() }
        contenu.addView(Ui.rangee(this, 64f, garer, maps))
        val pied = Ui.touche(this, "Y aller à pied", Icons.ROUTE, Palette.cyan, false) { yAllerAPied() }
        val effacer = Ui.touche(this, "Effacer", Icons.TRASH, Palette.rouge, false) { confirmerEffacer() }
        contenu.addView(Ui.rangee(this, 64f, pied, effacer), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(6f) })
        val partager = Ui.touche(this, "Envoyer la dernière place", Icons.SHARE, Palette.violet, false) { partagerPosition() }
        contenu.addView(Ui.rangee(this, 64f, partager), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(6f) })

        val note = Ui.texte(
            this,
            "La place est notée à la fin d'un trajet GPS, ou quand le Bluetooth du scooter se coupe. Elle reste sur ce téléphone. Le scooter n'a pas de GPS : en cas de vol, c'est la dernière place connue (à envoyer à la police ou à un proche).",
            11f, Palette.discret, false,
        )
        note.gravity = Gravity.CENTER
        note.setPadding(0, Ui.dpi(14f), 0, 0)
        contenu.addView(note, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        Ui.entree(page)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        gestionnairePosition = getSystemService(Context.LOCATION_SERVICE) as LocationManager
    }

    override fun onResume() {
        super.onResume()
        visible = true
        garage = ParkingStore.lire(this)
        demarrerPosition()
        demarrerBoussole()
        ui.removeCallbacks(boucle)
        ui.post(boucle)
    }

    override fun onPause() {
        visible = false
        ui.removeCallbacks(boucle)
        try {
            gestionnairePosition?.removeUpdates(ecouteurPosition)
        } catch (e: Exception) {
            // rien à retirer
        }
        sensorManager?.unregisterListener(this)
        super.onPause()
    }

    // ------------------------------------------------------------ Position du téléphone

    @SuppressLint("MissingPermission")
    private fun demarrerPosition() {
        if (!ParkingStore.aPermissionPosition(this)) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 8)
            return
        }
        val dernier = ParkingStore.derniereConnue(this, 10L * 60L * 1000L)
        if (dernier != null && position == null) nouvellePosition(dernier)
        val lm = gestionnairePosition ?: return
        for (nom in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                lm.requestLocationUpdates(nom, 2000L, 0f, ecouteurPosition, Looper.getMainLooper())
            } catch (e: SecurityException) {
                // ce fournisseur demande une autorisation qu'on n'a pas
            } catch (e: IllegalArgumentException) {
                // ce fournisseur n'existe pas sur ce téléphone
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 8 && ParkingStore.aPermissionPosition(this)) {
            demarrerPosition()
        }
        majTextes()
    }

    private fun nouvellePosition(loc: Location) {
        val maintenant = System.currentTimeMillis()
        if (loc.provider == LocationManager.GPS_PROVIDER) {
            dernierGps = maintenant
        } else if (maintenant - dernierGps < 15000L && position != null) {
            // un point GPS récent est meilleur qu'un point « réseau »
            return
        }
        position = loc
        declinaison = try {
            GeomagneticField(loc.latitude.toFloat(), loc.longitude.toFloat(), loc.altitude.toFloat(), maintenant).declination
        } catch (e: Exception) {
            0f
        }
        majTextes()
    }

    // ------------------------------------------------------------ Boussole du téléphone

    private fun demarrerBoussole() {
        val sm = sensorManager ?: return
        val capteur = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (capteur == null) {
            boussolePresente = false
        } else {
            premiereMesure = true
            sm.registerListener(this, capteur, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rot, event.values)
        // téléphone à plat : on lit directement ; téléphone debout (cas courant) : on change d'axe
        val aPlat = abs(rot[8]) > 0.75f
        if (aPlat) {
            System.arraycopy(rot, 0, rot2, 0, 9)
        } else {
            SensorManager.remapCoordinateSystem(rot, SensorManager.AXIS_X, SensorManager.AXIS_Z, rot2)
        }
        SensorManager.getOrientation(rot2, orient)
        val vrai = Math.toRadians(Math.toDegrees(orient[0].toDouble()) + declinaison)
        val s = sin(vrai).toFloat()
        val c = cos(vrai).toFloat()
        if (premiereMesure) {
            lissageSin = s
            lissageCos = c
            premiereMesure = false
        } else {
            lissageSin += (s - lissageSin) * 0.18f
            lissageCos += (c - lissageCos) * 0.18f
        }
        var cap = Math.toDegrees(atan2(lissageSin.toDouble(), lissageCos.toDouble())).toFloat()
        if (cap < 0f) cap += 360f
        boussole.cap = cap
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
    }

    // ------------------------------------------------------------ Textes

    private fun majTextes() {
        val g = garage
        val p = position
        texteAide.text = ""
        if (g == null) {
            boussole.relevement = null
            boussole.proche = false
            texteDistance.text = "Aucune place notée"
            texteDepuis.text = "Garez-vous, puis touchez « Je me gare ici »."
            return
        }
        var depuis = "Garé depuis " + Fmt.ecoule(System.currentTimeMillis() - g.t)
        if (g.source.isNotEmpty()) depuis += "  ·  " + g.source.lowercase(java.util.Locale.ROOT)
        if (g.prec >= 1f) depuis += "  ·  ±" + g.prec.toInt() + " m"
        texteDepuis.text = depuis

        if (p == null) {
            boussole.relevement = null
            boussole.proche = false
            texteDistance.text = "Je cherche où vous êtes…"
            texteAide.text = if (ParkingStore.aPermissionPosition(this)) {
                "Allumez la localisation du téléphone et patientez quelques secondes."
            } else {
                "Autorisez la position pour voir la direction du scooter."
            }
            return
        }
        val dist = Trajet.distance(p.latitude, p.longitude, g.lat, g.lon)
        var relevement = p.bearingTo(g.commeLocation())
        if (relevement < 0f) relevement += 360f
        boussole.relevement = relevement
        boussole.proche = dist < 15.0
        texteDistance.text = if (dist < 15.0) "Vous y êtes !" else Fmt.distance(dist) + "  ·  " + Trajet.cardinal(relevement)
        if (!boussolePresente) texteAide.text = "Pas de boussole sur ce téléphone : tournez-vous vers le " + Trajet.cardinal(relevement) + "."
    }

    // ------------------------------------------------------------ Actions

    private fun garerIci() {
        val l = position ?: ParkingStore.derniereConnue(this, 10L * 60L * 1000L)
        if (l == null) {
            Toast.makeText(this, "Position introuvable : attendez le signal GPS, puis réessayez.", Toast.LENGTH_LONG).show()
            return
        }
        ParkingStore.ecrire(this, Garage(l.latitude, l.longitude, System.currentTimeMillis(), if (l.hasAccuracy()) l.accuracy else 0f, "Placé à la main"))
        garage = ParkingStore.lire(this)
        majTextes()
        Toast.makeText(this, "Place du scooter notée.", Toast.LENGTH_SHORT).show()
    }

    private fun ouvrir(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Aucune appli de cartes trouvée sur ce téléphone.", Toast.LENGTH_LONG).show()
        }
    }

    private fun ouvrirMaps() {
        val g = garage
        if (g == null) {
            Toast.makeText(this, "Aucune place notée.", Toast.LENGTH_SHORT).show()
            return
        }
        val c = Trajet.coord(g.lat, g.lon)
        ouvrir(Uri.parse("geo:" + c + "?q=" + c + "(" + Uri.encode("Mon scooter") + ")"))
    }

    /** Envoie la dernière place connue (texte + lien de carte) par la messagerie de votre choix. */
    private fun partagerPosition() {
        val g = garage
        if (g == null) {
            Toast.makeText(this, "Aucune place notée.", Toast.LENGTH_SHORT).show()
            return
        }
        val quand = SimpleDateFormat("dd/MM/yyyy 'à' HH:mm", Locale.FRANCE).format(Date(g.t))
        val texte = Messages.textePartagePosition(Trajet.coord(g.lat, g.lon), quand)
        val envoi = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texte)
        try {
            startActivity(Intent.createChooser(envoi, "Envoyer la dernière place"))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Aucune appli pour envoyer ce message.", Toast.LENGTH_LONG).show()
        }
    }

    private fun yAllerAPied() {
        val g = garage
        if (g == null) {
            Toast.makeText(this, "Aucune place notée.", Toast.LENGTH_SHORT).show()
            return
        }
        val c = Trajet.coord(g.lat, g.lon)
        ouvrir(Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + c + "&travelmode=walking"))
    }

    private fun confirmerEffacer() {
        if (garage == null) return
        Ui.dialogue(this)
            .setTitle("Effacer la place ?")
            .setMessage("Le téléphone oubliera où le scooter est garé.")
            .setPositiveButton("Effacer") { _, _ ->
                ParkingStore.effacer(this)
                garage = null
                majTextes()
            }
            .setNegativeButton("Garder", null)
            .show()
    }
}
