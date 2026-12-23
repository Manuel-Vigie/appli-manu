package fr.kymco

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/**
 * Petite icône de météo dessinée à la main (soleil, lune, nuages, pluie, orage, neige, brouillard).
 * Tout est dessiné dans un carré de 100 unités, puis mis à l'échelle : la même icône sert en grand et en petit.
 * Le dessin lui-même est dans [DessinCiel] (V49 : il sert aussi à l'écran « Destination » du scooter).
 */
class IconeCiel(ctx: Context) : View(ctx) {
    private var ciel = Meteo.CIEL_INCONNU
    private var jour = true
    private val pinceau = Paint(Paint.ANTI_ALIAS_FLAG)

    fun regler(ciel: Int, jour: Boolean) {
        this.ciel = ciel
        this.jour = jour
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val cote = minOf(width, height).toFloat()
        if (cote <= 0f) return
        c.save()
        c.translate((width - cote) / 2f, (height - cote) / 2f)
        c.scale(cote / 100f, cote / 100f)
        DessinCiel.dessiner(c, ciel, jour, pinceau)
        c.restore()
    }
}

/** Le dessin des icônes de météo, dans un carré de 100 unités (le canevas est mis à l'échelle avant). */
object DessinCiel {
    fun dessiner(c: Canvas, ciel: Int, jour: Boolean, pinceau: Paint) {
        val p = pinceau
        when (ciel) {
            Meteo.CIEL_CLAIR -> astre(c, p, jour, 50f, 50f, 1.1f)
            Meteo.CIEL_PEU_NUAGEUX -> {
                astre(c, p, jour, 62f, 36f, 0.9f)
                nuage(c, p, 44f, 66f, 0.8f, NUAGE_CLAIR)
            }
            Meteo.CIEL_NUAGEUX -> {
                astre(c, p, jour, 66f, 32f, 0.7f)
                nuage(c, p, 46f, 62f, 0.95f, NUAGE_CLAIR)
            }
            Meteo.CIEL_TRES_NUAGEUX -> {
                nuage(c, p, 60f, 42f, 0.7f, NUAGE_MOYEN)
                nuage(c, p, 44f, 62f, 0.95f, NUAGE_CLAIR)
            }
            Meteo.CIEL_PLUIE_LEGERE -> {
                nuage(c, p, 50f, 38f, 1f, NUAGE_MOYEN)
                goutte(c, p, 38f, 62f, 12f)
                goutte(c, p, 58f, 62f, 12f)
            }
            Meteo.CIEL_PLUIE -> {
                nuage(c, p, 50f, 36f, 1f, NUAGE_SOMBRE)
                goutte(c, p, 33f, 60f, 18f)
                goutte(c, p, 50f, 60f, 18f)
                goutte(c, p, 67f, 60f, 18f)
            }
            Meteo.CIEL_ORAGE -> {
                nuage(c, p, 50f, 34f, 1f, NUAGE_SOMBRE)
                eclair(c, p)
            }
            Meteo.CIEL_NEIGE -> {
                nuage(c, p, 50f, 38f, 1f, NUAGE_MOYEN)
                flocon(c, p, 36f, 66f)
                flocon(c, p, 54f, 74f)
                flocon(c, p, 70f, 64f)
            }
            Meteo.CIEL_BROUILLARD -> {
                nuage(c, p, 50f, 34f, 0.9f, NUAGE_MOYEN)
                trait(c, p, 22f, 78f, 62f)
                trait(c, p, 30f, 70f, 74f)
                trait(c, p, 22f, 78f, 86f)
            }
            else -> nuage(c, p, 50f, 52f, 1f, NUAGE_SOMBRE)
        }
    }

    /** Soleil (rond et rayons) le jour, croissant de lune la nuit ; centre (x, y), taille k (1 = rayon 20). */
    private fun astre(c: Canvas, pinceau: Paint, jour: Boolean, x: Float, y: Float, k: Float) {
        if (jour) {
            pinceau.style = Paint.Style.FILL
            pinceau.color = SOLEIL
            c.drawCircle(x, y, 20f * k, pinceau)
            pinceau.style = Paint.Style.STROKE
            pinceau.strokeWidth = 5f * k
            pinceau.strokeCap = Paint.Cap.ROUND
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                val ca = Math.cos(a).toFloat()
                val sa = Math.sin(a).toFloat()
                c.drawLine(x + ca * 28f * k, y + sa * 28f * k, x + ca * 37f * k, y + sa * 37f * k, pinceau)
            }
        } else {
            val disque = Path()
            disque.addCircle(x, y, 22f * k, Path.Direction.CW)
            val creux = Path()
            creux.addCircle(x + 11f * k, y - 8f * k, 19f * k, Path.Direction.CW)
            disque.op(creux, Path.Op.DIFFERENCE)
            pinceau.style = Paint.Style.FILL
            pinceau.color = LUNE
            c.drawPath(disque, pinceau)
        }
    }

    /** Nuage posé sur le centre (x, y) de sa base ; k = taille (1 = 74 unités de large). */
    private fun nuage(c: Canvas, pinceau: Paint, x: Float, y: Float, k: Float, couleur: Int) {
        pinceau.style = Paint.Style.FILL
        pinceau.color = couleur
        c.drawCircle(x - 16f * k, y - 2f * k, 16f * k, pinceau)
        c.drawCircle(x + 6f * k, y - 8f * k, 20f * k, pinceau)
        c.drawCircle(x + 26f * k, y + 1f * k, 13f * k, pinceau)
        c.drawRoundRect(RectF(x - 36f * k, y - 4f * k, x + 38f * k, y + 14f * k), 9f * k, 9f * k, pinceau)
    }

    private fun goutte(c: Canvas, pinceau: Paint, x: Float, y: Float, longueur: Float) {
        pinceau.style = Paint.Style.STROKE
        pinceau.strokeWidth = 5f
        pinceau.strokeCap = Paint.Cap.ROUND
        pinceau.color = PLUIE
        c.drawLine(x, y, x - 5f, y + longueur, pinceau)
    }

    private fun flocon(c: Canvas, pinceau: Paint, x: Float, y: Float) {
        pinceau.style = Paint.Style.FILL
        pinceau.color = NEIGE
        c.drawCircle(x, y, 4.5f, pinceau)
    }

    private fun trait(c: Canvas, pinceau: Paint, x1: Float, x2: Float, y: Float) {
        pinceau.style = Paint.Style.STROKE
        pinceau.strokeWidth = 5f
        pinceau.strokeCap = Paint.Cap.ROUND
        pinceau.color = BRUME
        c.drawLine(x1, y, x2, y, pinceau)
    }

    private fun eclair(c: Canvas, pinceau: Paint) {
        val e = Path()
        e.moveTo(54f, 54f)
        e.lineTo(40f, 76f)
        e.lineTo(50f, 76f)
        e.lineTo(44f, 95f)
        e.lineTo(64f, 68f)
        e.lineTo(53f, 68f)
        e.lineTo(60f, 54f)
        e.close()
        pinceau.style = Paint.Style.FILL
        pinceau.color = ECLAIR
        c.drawPath(e, pinceau)
    }

    private const val SOLEIL = 0xFFFFC53D.toInt()
    private const val LUNE = 0xFFE8ECF8.toInt()
    private const val NUAGE_CLAIR = 0xFFE3EAF5.toInt()
    private const val NUAGE_MOYEN = 0xFFA9B6CC.toInt()
    private const val NUAGE_SOMBRE = 0xFF7A879E.toInt()
    private const val PLUIE = 0xFF38BDF8.toInt()
    private const val NEIGE = 0xFFFFFFFF.toInt()
    private const val BRUME = 0xFFB8C4D8.toInt()
    private const val ECLAIR = 0xFFFFD43B.toInt()
}
