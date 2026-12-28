package fr.manu.filmleger

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.media3.transformer.ExportException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import fr.manu.filmleger.logique.Calcul
import fr.manu.filmleger.logique.Mode
import fr.manu.filmleger.moteur.Capacites
import fr.manu.filmleger.moteur.Compresseur
import fr.manu.filmleger.moteur.Demande
import fr.manu.filmleger.moteur.Dossier
import fr.manu.filmleger.moteur.Paquet
import fr.manu.filmleger.moteur.Resultat
import fr.manu.filmleger.moteur.Sonde
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import java.io.File

/** Vraies compressions sur un téléphone simulé ; les fichiers obtenus sont ensuite comparés aux originaux par essais/verifier.py. */
@RunWith(AndroidJUnit4::class)
class EssaiReel {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val telephone = UiDevice.getInstance(instrumentation)

    /** Photo de l'écran quand un essai rate. */
    @get:Rule
    val temoin = object : TestWatcher() {
        override fun failed(e: Throwable?, description: Description) = photo("echec-${description.methodName}")
    }

    private fun film(nom: String): Uri {
        val f = File(context.cacheDir, nom)
        if (!f.exists()) instrumentation.context.assets.open(nom).use { e -> f.outputStream().use { e.copyTo(it) } }
        return Uri.fromFile(f)
    }

    private fun compresser(nom: String, mode: Mode, parties: Int = 1, langue: String? = null, vers: String, h265: Boolean? = null): Resultat = runBlocking {
        val lu = Sonde.lire(context, film(nom))
        Log.i("Essai", "$nom → ${lu.film}")
        val son = lu.film.sons.firstOrNull { langue == null || it.langue == langue } ?: Calcul.sonPropose(lu.film.sons)
        val (l, h) = Calcul.dimensions(lu.film, mode)
        val hevc = h265 ?: Capacites.hevc(l, h)
        val devis = Calcul.devis(lu.film, mode, parties, son, hevc).let { if (mode == Mode.ORIGINALE) it.copy(parties = parties) else it }
        val r = Compresseur(context).executer(Demande(lu, devis, son, hevc)) { _, _ -> }
        r.fichiers.forEachIndexed { i, f -> f.renameTo(File(f.parentFile, "$vers-${i + 1}.mp4")) }
        Log.i("Essai", "$vers : ${r.fichiers.size} fichier(s), devis $devis")
        assertEquals(null, r.avertissement)
        r
    }

    @Test
    fun mkvDolbyFrancais() {
        compresser("dolby_dts.mkv", Mode.MAXIMALE, langue = "fr", vers = "dolby-fr")
    }

    @Test
    fun mkvDtsAnglais() {
        compresser("dolby_dts.mkv", Mode.LEGERE, langue = "en", vers = "dts-en")
    }

    @Test
    fun mkvTrueHd() {
        compresser("truehd.mkv", Mode.EQUILIBREE, vers = "truehd")
    }

    @Test
    fun mkvHevc8Bits() {
        compresser("hevc8_eac3.mkv", Mode.MAXIMALE, vers = "hevc8")
    }

    /** Le téléphone simulé ne sait pas toujours afficher du 10 bits (les vrais, si) : l'échec doit au moins être bien expliqué. */
    @Test
    fun mkvHevc10Bits() {
        try {
            compresser("hevc10_eac3.mkv", Mode.MAXIMALE, vers = "hevc10")
        } catch (e: ExportException) {
            Log.w("Essai", "10 bits refusé", e)
            assertTrue(Compresseur.expliquer(e), Compresseur.expliquer(e).startsWith("La puce vidéo"))
        }
    }

    @Test
    fun fabriqueDuH265() {
        compresser("petit.mp4", Mode.MAXIMALE, vers = "petit", h265 = true)
    }

    @Test
    fun copieSansPerteEnDeux() {
        val r = compresser("stereo.mp4", Mode.ORIGINALE, parties = 2, vers = "copie")
        assertEquals(2, r.fichiers.size)
    }

    @Test
    fun compressionEnDeuxParties() {
        val r = compresser("dolby_dts.mkv", Mode.EQUILIBREE, parties = 2, langue = "fr", vers = "deux")
        assertEquals(2, r.fichiers.size)
    }

    @Test
    fun ficheDuFilm() = runBlocking {
        val f = Sonde.lire(context, film("dolby_dts.mkv")).film
        assertEquals(1920 to 1080, f.largeur to f.hauteur)
        assertEquals(24f, f.imagesParSeconde, 0.5f)
        assertEquals(listOf("fr", "en"), f.sons.map { it.langue })
        assertEquals(listOf(6, 6), f.sons.map { it.canaux })
        assertEquals(1, f.sousTitres)
    }

    @Test
    fun fichierQuiNEstPasUnFilm() = runBlocking {
        val faux = File(context.cacheDir, "faux.mkv").apply { writeText("pas un film") }
        try {
            Sonde.lire(context, Uri.fromFile(faux))
            fail("aurait dû refuser")
        } catch (e: Exception) {
            assertTrue(Compresseur.expliquer(e), Compresseur.expliquer(e).startsWith("Ce fichier"))
        }
    }

    @Test
    fun arreterEffaceLeFichierPartiel() = runBlocking {
        val lu = Sonde.lire(context, film("dolby_dts.mkv"))
        val son = Calcul.sonPropose(lu.film.sons)
        val tache = async(Dispatchers.Default) {
            Compresseur(context).executer(Demande(lu, Calcul.devis(lu.film, Mode.MAXIMALE, 1, son, false), son, false)) { _, _ -> }
        }
        delay(4000)
        assertTrue("déjà fini ?", tache.isActive)
        tache.cancel()
        try {
            tache.await()
        } catch (_: CancellationException) {
        }
        delay(500)
        assertEquals(emptyList<String>(), Dossier.films().list { _, n -> n.endsWith(".partiel") }.orEmpty().toList())
    }

    /** Attend un texte à l'écran, en fermant au passage les alertes du téléphone simulé (trop lent au démarrage). */
    private fun attendre(choix: BySelector, ms: Long): UiObject2 {
        val fin = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < fin) {
            telephone.wait(Until.findObject(choix), 2_000)?.let { return it }
            telephone.findObject(By.res("android:id/aerr_wait"))?.click()
        }
        throw AssertionError("Introuvable à l'écran : $choix")
    }

    private fun photo(nom: String) {
        Thread.sleep(700)
        val dossier = File(context.getExternalFilesDir(null), "captures").apply { mkdirs() }
        telephone.takeScreenshot(File(dossier, "$nom.png"))
    }

    /** Parcours complet, comme avec le doigt. */
    @Test
    fun parcoursComplet() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val destinataire = instrumentation.context.packageName
        Partage.paquets = listOf(destinataire)
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        attendre(By.text("Choisir un film"), 20_000)
        photo("1-accueil")

        context.startActivity(
            Intent(context, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("video/x-matroska")
                .putExtra(Intent.EXTRA_STREAM, film("dolby_dts.mkv")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        attendre(By.text("Qualité maximale"), 30_000)
        photo("2-reglages")
        telephone.findObject(By.scrollable(true)).scroll(Direction.DOWN, 3f)
        photo("3-reglages-bas")
        telephone.findObject(By.text("Compresser")).click()
        attendre(By.text("Arrêter"), 10_000)
        Thread.sleep(9_000)
        photo("4-compression")
        attendre(By.text("Prêt à envoyer"), 300_000)
        photo("5-pret")
        val f = (Travail.etat.value as Etat.Fini).resultat.fichiers.single()
        val attendu = "RECU ${f.length()} video/mp4 ${f.name}"

        // Le chemin conseillé : trombone, Document, choisir le film dans la liste d'Android.
        // Dès « Prêt à envoyer », le film doit être connu d'Android, avec le bon type.
        context.contentResolver.query(
            MediaStore.Files.getContentUri("external"), arrayOf(MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE),
            "${MediaStore.MediaColumns.DATA}=?", arrayOf(f.path), null,
        )!!.use {
            assertTrue("film inconnu d'Android", it.moveToFirst())
            assertEquals("video/mp4", it.getString(0))
            assertEquals(f.length(), it.getLong(1))
        }
        // Le sélecteur du téléphone simulé abandonne parfois sa première recherche : on le rouvre alors, comme on le ferait à la main.
        for (essai in 1..4) {
            if (!telephone.hasObject(By.text("Envoyer en Document, sans perte"))) telephone.wait(Until.findObject(By.scrollable(true)), 5_000)?.scroll(Direction.DOWN, 1f)
            attendre(By.text("Envoyer en Document, sans perte"), 10_000).click()
            if (telephone.wait(Until.hasObject(By.text(f.name)), 12_000) || essai == 4) break
            Log.w("Essai", "liste vide à l'ouverture $essai")
            telephone.pressBack()
            attendre(By.textStartsWith("ECHEC"), 5_000)
            telephone.pressBack()
        }
        attendre(By.text(f.name), 5_000)
        photo("6-choix-du-document")
        telephone.findObject(By.text(f.name)).click()
        assertEquals(attendu, attendre(By.textStartsWith("RECU"), 15_000).text)
        telephone.pressBack()

        // L'envoi direct dans un zip : le contact retrouve exactement le film en l'ouvrant.
        telephone.wait(Until.findObject(By.scrollable(true)), 10_000)?.scroll(Direction.DOWN, 3f)
        attendre(By.text("Envoyer en zip"), 10_000).click()
        val titre = f.name.removeSuffix(".mp4")
        assertEquals(
            "RECU ${f.length() + Paquet.surplus(f.name)} application/zip $titre.zip contient ${f.name} ${f.length()}",
            attendre(By.textStartsWith("RECU"), 30_000).text,
        )
        telephone.pressBack()

        // Plus tard : le film est dans la liste de l'accueil, sans recompresser.
        telephone.wait(Until.findObject(By.scrollable(true)), 10_000).scroll(Direction.DOWN, 3f)
        attendre(By.text("Un autre film"), 5_000).click()
        attendre(By.text("Films prêts à envoyer"), 10_000)
        photo("7-accueil-films-prets")
        telephone.findObject(By.text(f.name.removeSuffix(".mp4"))).click()
        attendre(By.text("Envoyer en Document, sans perte"), 10_000)
        photo("8-renvoyer")
        telephone.findObject(By.scrollable(true)).scroll(Direction.DOWN, 3f)
        photo("8b-renvoyer-bas")
    }

    /** Un long film, pour voir les vrais choix proposés (sans le compresser). */
    @Test
    fun ecranPourUnFilmEntier() {
        Travail.effacer()
        Partage.paquets = listOf(instrumentation.context.packageName)
        // Vidéo du téléphone, déjà sous 2 Go : proposée telle quelle.
        context.startActivity(
            Intent(context, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("video/mp4")
                .putExtra(Intent.EXTRA_STREAM, film("stereo.mp4")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        attendre(By.text("Envoyer en Document, sans perte"), 60_000)
        photo("9-deja-sous-2-go")
        // Image fixe, gonflée à 8,4 Go avec du vide : la fiche est celle d'un vrai film.
        val long = File(context.cacheDir, "Le Grand Voyage (2019) 1080p VF VO.mkv")
        File(film("long.mkv").path!!).renameTo(long)
        java.io.RandomAccessFile(long, "rw").use { it.setLength(8_400_000_000L) }
        context.startActivity(
            Intent(context, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("video/x-matroska")
                .putExtra(Intent.EXTRA_STREAM, Uri.fromFile(long)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        attendre(By.text("Qualité maximale"), 60_000)
        photo("9a-film-entier")
        telephone.findObject(By.scrollable(true)).scroll(Direction.DOWN, 1f)
        photo("9b-film-entier-suite")
    }
}
