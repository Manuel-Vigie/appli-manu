package fr.manu.filmleger

import fr.manu.filmleger.moteur.Paquet
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlin.random.Random

class PaquetTest {
    @Test
    fun leFilmRessortIdentique() {
        for (taille in listOf(0, 1, 1 shl 20, 3_500_123)) {
            val film = Random(taille).nextBytes(taille)
            val nom = "Été à la montagne (partie 1 sur 2).mp4"
            val zip = File.createTempFile("essai", ".zip")
            try {
                var suivi = 0L
                Paquet.ecrire(film.inputStream(), nom, zip) { suivi = it }
                assertEquals(taille.toLong(), suivi)
                assertEquals(taille + Paquet.surplus(nom), zip.length())
                // Lu par le sommaire (comme un gestionnaire de fichiers)…
                ZipFile(zip).use { z ->
                    val e = z.entries().toList().single()
                    assertEquals(nom, e.name)
                    assertArrayEquals(film, z.getInputStream(e).readBytes())
                }
                // … et au fil de l'eau ; le contrôle d'intégrité est vérifié dans les deux cas.
                ZipInputStream(zip.inputStream()).use { z ->
                    assertEquals(nom, z.nextEntry!!.name)
                    assertArrayEquals(film, z.readBytes())
                    assertEquals(null, z.nextEntry)
                }
            } finally {
                zip.delete()
            }
        }
    }
}
