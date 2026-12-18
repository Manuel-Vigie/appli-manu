package fr.kymco

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Numéros de version et choix de la dernière publication de l'appli (le dépôt en contient d'autres). */
class VersionsTest {

    @Test
    fun lectureDesNumeros() {
        assertArrayEquals(intArrayOf(0, 7, 0), Versions.lire("kymco-v0.7.0"))
        assertArrayEquals(intArrayOf(0, 7, 0), Versions.lire("v0.7.0"))
        assertArrayEquals(intArrayOf(0, 10, 2), Versions.lire("0.10.2"))
        assertArrayEquals(intArrayOf(1), Versions.lire("1"))
        assertNull(Versions.lire(""))
        assertNull(Versions.lire("kymco-v"))
        assertNull(Versions.lire("carnet-v1.2.3"))
        assertNull(Versions.lire("0.7.x"))
        assertNull(Versions.lire("0..7"))
        assertNull(Versions.lire("1.2.3.4.5"))
        assertNull(Versions.lire("0.7.0-beta"))
    }

    @Test
    fun comparaison() {
        assertTrue(Versions.plusRecente("kymco-v0.8.0", "0.7.0"))
        assertTrue(Versions.plusRecente("kymco-v0.10.0", "0.9.0"))
        assertTrue(Versions.plusRecente("0.7.1", "0.7.0"))
        assertTrue(Versions.plusRecente("1.0.0", "0.99.9"))
        assertFalse(Versions.plusRecente("0.7.0", "0.7.0"))
        assertFalse(Versions.plusRecente("0.7", "0.7.0"))
        assertFalse(Versions.plusRecente("0.6.0", "0.7.0"))
        // Illisible : jamais « plus récente » (on n'installe pas dans le doute).
        assertFalse(Versions.plusRecente("n'importe quoi", "0.7.0"))
        assertFalse(Versions.plusRecente("0.8.0", "?"))
    }

    @Test
    fun derniereDesPublicationsKymcoSeulement() {
        val liste = listOf(
            Versions.Publication("kymco-v0.6.0", "https://exemple/6", 1),
            Versions.Publication("carnet-v9.0.0", "https://exemple/carnet", 1),
            Versions.Publication("kymco-v0.10.0", "https://exemple/10", 1),
            Versions.Publication("kymco-v0.9.0", "https://exemple/9", 1),
            Versions.Publication("kymco-vABC", "https://exemple/abc", 1),
        )
        assertEquals("https://exemple/10", Versions.derniere(liste, "kymco-v")?.urlApk)
        assertNull(Versions.derniere(emptyList(), "kymco-v"))
        assertNull(Versions.derniere(listOf(Versions.Publication("carnet-v1.0.0", "x", 1)), "kymco-v"))
    }

    @Test
    fun versionAAfficher() {
        assertEquals("0.8.0", Versions.affichable("kymco-v0.8.0"))
        assertEquals("0.8.0", Versions.affichable("v0.8.0"))
        assertEquals("0.8.0", Versions.affichable("0.8.0"))
    }
}
