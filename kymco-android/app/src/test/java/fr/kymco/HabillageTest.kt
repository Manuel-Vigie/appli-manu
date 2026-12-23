package fr.kymco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** V49 : l'habillage des flèches (Kotlin pur), sur un dessin inventé : une route à suivre verticale, une route voisine. */
class HabillageTest {
    private val l = 120
    private val h = 120

    /** Route à suivre (opaque) : x 50 à 69, y 20 à 99 ; route voisine (à 45 %) : y 55 à 64, x 10 à 109. */
    private fun dessin(avecVoisine: Boolean = true): IntArray = IntArray(l * h) { i ->
        val x = i % l
        val y = i / l
        when {
            x in 50..69 && y in 20..99 -> 255
            avecVoisine && y in 55..64 && x in 10..109 -> 115
            else -> 0
        }
    }

    private fun a(p: Int) = p ushr 24
    private fun r(p: Int) = (p shr 16) and 0xFF
    private fun g(p: Int) = (p shr 8) and 0xFF
    private fun b(p: Int) = p and 0xFF

    @Test
    fun deuxNiveauxRouteEtVoisines() {
        val m = Habillage.separer(dessin(), l, h)
        assertEquals(1f, m.route[40 * l + 60], 0.01f)
        assertEquals(0f, m.route[60 * l + 30], 0.01f)
        assertEquals(1f, m.voisines[60 * l + 30], 0.01f)
        assertEquals(0f, m.voisines[5 * l + 5], 0.01f)
    }

    @Test
    fun unSeulNiveauToutEstRoute() {
        val m = Habillage.separer(dessin(avecVoisine = false), l, h)
        assertEquals(1f, m.route[40 * l + 60], 0.01f)
        assertTrue(m.voisines.all { it == 0f })
        // Un dessin vide ne casse rien.
        val vide = Habillage.separer(IntArray(l * h), l, h)
        assertTrue(vide.route.all { it == 0f } && vide.voisines.all { it == 0f })
        assertTrue(Habillage.habiller(vide, l, h).all { it == 0 })
    }

    @Test
    fun niveauxDuDessin() {
        val histo = IntArray(256)
        histo[255] = 500
        histo[115] = 300
        histo[180] = 3 // quelques pixels de bord : pas un niveau
        assertEquals(255 to 115, Habillage.niveaux(histo, 803))
        val seul = IntArray(256).also { it[250] = 400 }
        assertEquals(250 to -1, Habillage.niveaux(seul, 400))
        assertEquals(-1 to -1, Habillage.niveaux(IntArray(256), 0))
    }

    @Test
    fun flecheHabillee() {
        val px = Habillage.habiller(Habillage.separer(dessin(), l, h), l, h)
        assertEquals(l * h, px.size)
        // Loin du dessin : transparent.
        assertEquals(0, px[2 * l + 2])
        // Le milieu de la route à suivre : bleu, opaque.
        val milieu = px[40 * l + 60]
        assertEquals(255, a(milieu))
        assertTrue("bleu : $milieu", b(milieu) > r(milieu) + 100)
        // Juste à côté : le contour blanc.
        val bord = px[30 * l + 47]
        assertTrue("contour opaque", a(bord) >= 240)
        assertTrue("contour blanc", r(bord) >= 230 && g(bord) >= 230 && b(bord) >= 230)
        // Sous la flèche : sa tranche bleu foncé.
        val tranche = px[103 * l + 60]
        assertTrue("tranche bleu foncé : ${Integer.toHexString(tranche)}", a(tranche) >= 240 && b(tranche) > 120 && r(tranche) < 60)
        // La route voisine : gris asphalte, opaque.
        val asphalte = px[60 * l + 30]
        assertEquals(255, a(asphalte))
        assertTrue("gris", abs(r(asphalte) - g(asphalte)) < 30 && b(asphalte) - r(asphalte) in 0..50 && r(asphalte) < 140)
        // À droite et en dessous : l'ombre, sombre et à moitié transparente.
        val ombre = px[45 * l + 78]
        assertTrue("ombre : ${Integer.toHexString(ombre)}", a(ombre) in 16..200 && r(ombre) < 80 && g(ombre) < 80)
    }

    @Test
    fun couleursArrondiesPourDesFichiersLegers() {
        val px = Habillage.habiller(Habillage.separer(dessin(), l, h), l, h)
        for (p in px) {
            val al = a(p)
            assertTrue("transparence $al", al == 255 || al % 16 == 0)
            if (al == 0) assertEquals(0, p)
            else assertTrue(r(p) == 255 || r(p) % 8 == 0)
        }
    }

    @Test
    fun loiNormale() {
        assertEquals(0.5f, Habillage.queueGauss(0f), 0.001f)
        assertEquals(0.025f, Habillage.queueGauss(1.96f), 0.001f)
        assertEquals(0.975f, Habillage.queueGauss(-1.96f), 0.001f)
    }
}
