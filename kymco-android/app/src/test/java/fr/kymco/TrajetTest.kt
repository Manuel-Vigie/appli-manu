package fr.kymco

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Les valeurs attendues ont été calculées à part (Python, formule de haversine, rayon 6 371 000 m). */
class TrajetTest {

    private fun ligneEquateur(n: Int, pasMs: Long): List<Point> =
        (0 until n).map { Point(it * pasMs, 0.0, it * 0.001, 0.0, -1f, 5f) }

    @Test
    fun distanceParisLyon() {
        val d = Trajet.distance(48.8566, 2.3522, 45.7640, 4.8357)
        assertEquals(391498.93, d, 1.0)
    }

    @Test
    fun distanceNulle() {
        assertEquals(0.0, Trajet.distance(10.0, 20.0, 10.0, 20.0), 0.0001)
    }

    @Test
    fun statsTrajetRegulier() {
        val s = Trajet.stats(ligneEquateur(5, 10000))
        assertEquals(444.78, s.distanceM, 0.05)
        assertEquals(40000L, s.dureeMs)
        assertEquals(40000L, s.mouvementMs)
        assertEquals(40.03, s.moyenneKmh, 0.05)
        assertEquals(40.03, s.maxKmh, 0.05)
    }

    @Test
    fun lesArretsNeComptentPasDansLaVitesseMoyenne() {
        val pts = ArrayList(ligneEquateur(5, 10000))
        pts.add(Point(100000, 0.0, 0.004, 0.0, -1f, 5f))
        pts.add(Point(160000, 0.0, 0.004, 0.0, -1f, 5f))
        val s = Trajet.stats(pts)
        assertEquals(160000L, s.dureeMs)
        assertEquals(40000L, s.mouvementMs)
        assertEquals(40.03, s.moyenneKmh, 0.05)
    }

    @Test
    fun vitesseDuGpsUtiliseeSiConnue() {
        val pts = listOf(Point(0, 0.0, 0.0, 0.0, 20f, 5f), Point(10000, 0.0, 0.001, 0.0, 20f, 5f))
        assertEquals(72.0, Trajet.stats(pts).maxKmh, 0.01)
    }

    @Test
    fun vitessesAbsurdesIgnorees() {
        val pts = listOf(Point(0, 0.0, 0.0, 0.0, -1f, 5f), Point(1000, 0.0, 0.5, 0.0, -1f, 5f))
        assertEquals(0.0, Trajet.stats(pts).maxKmh, 0.0)
    }

    @Test
    fun peuDePoints() {
        assertEquals(0.0, Trajet.stats(emptyList()).distanceM, 0.0)
        assertEquals(0.0, Trajet.stats(listOf(Point(0, 1.0, 1.0, 0.0, 0f, 1f))).distanceM, 0.0)
    }

    @Test
    fun ecritureEtLecture() {
        val p = Point(1000, 48.856614, 2.352222, 35.5, 3.25f, 8.0f)
        val l = Trajet.ligne(p)
        assertEquals("1000;48.856614;2.352222;35.5;3.25;8.0", l)
        val r = Trajet.lire(l + "\n" + "ligne cassée\n")
        assertEquals(1, r.size)
        assertEquals(48.856614, r[0].lat, 0.0)
        assertEquals(2.352222, r[0].lon, 0.0)
        assertEquals(3.25f, r[0].vitesse, 0f)
        assertEquals(1000L, r[0].t)
    }

    @Test
    fun fichierGpx() {
        val g = Trajet.gpx("Essai <1>", ligneEquateur(2, 10000))
        assertTrue(g.contains("<name>Essai &lt;1&gt;</name>"))
        assertTrue(g.contains("<trkpt lat=\"0.000000\" lon=\"0.001000\">"))
        assertTrue(g.contains("<time>1970-01-01T00:00:10Z</time>"))
        assertEquals(2, g.split("<trkpt").size - 1)
    }

    @Test
    fun coordonneesAvecUnPoint() {
        assertEquals("48.856600,2.352200", Trajet.coord(48.8566, 2.3522))
        assertEquals("-0.000100,0.000000", Trajet.coord(-0.0001, 0.0))
    }

    @Test
    fun directions() {
        assertEquals("nord", Trajet.cardinal(0f))
        assertEquals("nord", Trajet.cardinal(359f))
        assertEquals("est", Trajet.cardinal(90f))
        assertEquals("sud-ouest", Trajet.cardinal(225f))
        assertEquals("nord-ouest", Trajet.cardinal(-45f))
    }

    @Test
    fun formats() {
        assertEquals("12\u00A0345", Fmt.entier(12345))
        assertEquals("999", Fmt.entier(999))
        assertEquals("1\u00A0000", Fmt.entier(1000))
        assertEquals("850 m", Fmt.distance(850.4))
        assertEquals("12,4 km", Fmt.distance(12400.0))
        assertEquals("1 h 05 min", Fmt.duree(3900000))
        assertEquals("2 min 05 s", Fmt.duree(125000))
        assertEquals("40 km/h", Fmt.vitesse(40.03))
        assertEquals("à l'instant", Fmt.ecoule(30000))
        assertEquals("12 min", Fmt.ecoule(12 * 60000L))
        assertEquals("2 h 14", Fmt.ecoule(134 * 60000L))
        assertEquals("1 j 3 h", Fmt.ecoule((24 * 60 + 190) * 60000L))
        assertEquals("18/12/2026", Fmt.jour(LocalDate.of(2026, 12, 18)))
        assertEquals(LocalDate.of(2026, 1, 5), Fmt.lireJour("05/01/2026"))
        assertNull(Fmt.lireJour("pas une date"))
    }
}
