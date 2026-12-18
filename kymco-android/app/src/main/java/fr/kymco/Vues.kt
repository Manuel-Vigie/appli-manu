package fr.kymco

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Couleur d'un tronçon selon la vitesse : bleu (lent) → vert → orange → rouge (rapide). */
object EchelleVitesse {
    const val VMAX_KMH = 110f
    val couleurs: IntArray = intArrayOf(Palette.bleu, Palette.cyan, Palette.vert, Palette.ambre, Palette.rouge)

    fun couleur(kmh: Float): Int {
        val t = (kmh / VMAX_KMH).coerceIn(0f, 1f) * (couleurs.size - 1)
        val i = min(floor(t).toInt(), couleurs.size - 2)
        return melanger(couleurs[i], couleurs[i + 1], t - i)
    }
}

/**
 * Dessine la trace d'un trajet (sans fond de carte : tout est dessiné ici, rien n'est téléchargé).
 * Le nord est en haut. La couleur dit la vitesse.
 */
class TraceView(context: Context) : View(context) {

    var message: String = "Pas encore de trace"

    private var xs = DoubleArray(0)
    private var ys = DoubleArray(0)
    private var vit = FloatArray(0)
    private var nb = 0

    private val pinceau = Paint(Paint.ANTI_ALIAS_FLAG)
    private val zone = RectF()

    fun maj(liste: List<Point>) {
        // au plus ~1500 points à dessiner
        val pas = max(1, liste.size / 1500)
        val n = if (liste.isEmpty()) 0 else (liste.size - 1) / pas + 1
        val nx = DoubleArray(n)
        val ny = DoubleArray(n)
        val nv = FloatArray(n)
        var latMoy = 0.0
        for (p in liste) latMoy += p.lat
        if (liste.isNotEmpty()) latMoy /= liste.size
        val k = cos(Math.toRadians(latMoy))
        for (i in 0 until n) {
            val idx = i * pas
            val p = liste[idx]
            nx[i] = p.lon * k
            ny[i] = -p.lat
            nv[i] = if (p.vitesse >= 0f) {
                p.vitesse * 3.6f
            } else if (idx > 0) {
                val a = liste[idx - 1]
                val dt = (p.t - a.t) / 1000.0
                if (dt > 0.0) (Trajet.distance(a.lat, a.lon, p.lat, p.lon) / dt * 3.6).toFloat() else 0f
            } else {
                0f
            }
        }
        xs = nx
        ys = ny
        vit = nv
        nb = n
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val m = dpf(1.5f)

        zone.set(m, m, w - m, h - m)
        pinceau.reset()
        pinceau.isAntiAlias = true
        pinceau.style = Paint.Style.FILL
        pinceau.color = Palette.ecran
        c.drawRoundRect(zone, dpf(16f), dpf(16f), pinceau)

        // quadrillage discret
        c.save()
        c.clipRect(dpf(8f), dpf(8f), w - dpf(8f), h - dpf(8f))
        pinceau.style = Paint.Style.STROKE
        pinceau.strokeWidth = 1f
        pinceau.color = avecAlpha(Palette.trait, 140)
        val pasGrille = dpf(36f)
        var gx = pasGrille
        while (gx < w) {
            c.drawLine(gx, 0f, gx, h, pinceau)
            gx += pasGrille
        }
        var gy = pasGrille
        while (gy < h) {
            c.drawLine(0f, gy, w, gy, pinceau)
            gy += pasGrille
        }
        c.restore()

        pinceau.style = Paint.Style.STROKE
        pinceau.strokeWidth = m
        pinceau.color = Palette.trait
        c.drawRoundRect(zone, dpf(16f), dpf(16f), pinceau)

        if (nb < 2) {
            pinceau.style = Paint.Style.FILL
            pinceau.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            pinceau.textAlign = Paint.Align.CENTER
            pinceau.textSize = spf(13f)
            pinceau.color = Palette.discret
            c.drawText(message, w / 2f, h / 2f, pinceau)
            return
        }

        var minX = xs[0]
        var maxX = xs[0]
        var minY = ys[0]
        var maxY = ys[0]
        for (i in 1 until nb) {
            if (xs[i] < minX) minX = xs[i]
            if (xs[i] > maxX) maxX = xs[i]
            if (ys[i] < minY) minY = ys[i]
            if (ys[i] > maxY) maxY = ys[i]
        }
        // au moins ~20 m de large pour ne pas agrandir un tout petit trajet à l'infini
        val spanX = max(maxX - minX, 0.0002)
        val spanY = max(maxY - minY, 0.0002)
        val bord = dpf(26f)
        val echelle = min((w - 2 * bord) / spanX, (h - 2 * bord) / spanY)
        val ox = (w - spanX * echelle) / 2.0 - minX * echelle
        val oy = (h - spanY * echelle) / 2.0 - minY * echelle

        pinceau.strokeCap = Paint.Cap.ROUND
        pinceau.strokeJoin = Paint.Join.ROUND
        // halo large et transparent, puis trait net par-dessus
        for (passe in 0..1) {
            pinceau.strokeWidth = if (passe == 0) dpf(11f) else dpf(4f)
            for (i in 1 until nb) {
                val col = EchelleVitesse.couleur((vit[i] + vit[i - 1]) / 2f)
                pinceau.color = if (passe == 0) avecAlpha(col, 55) else col
                c.drawLine(
                    (xs[i - 1] * echelle + ox).toFloat(), (ys[i - 1] * echelle + oy).toFloat(),
                    (xs[i] * echelle + ox).toFloat(), (ys[i] * echelle + oy).toFloat(), pinceau,
                )
            }
        }

        // départ (vert) et arrivée (rose)
        pinceau.style = Paint.Style.FILL
        val dx = (xs[0] * echelle + ox).toFloat()
        val dy = (ys[0] * echelle + oy).toFloat()
        val ax = (xs[nb - 1] * echelle + ox).toFloat()
        val ay = (ys[nb - 1] * echelle + oy).toFloat()
        pinceau.color = avecAlpha(Palette.vert, 90)
        c.drawCircle(dx, dy, dpf(10f), pinceau)
        pinceau.color = Palette.vert
        c.drawCircle(dx, dy, dpf(5.5f), pinceau)
        pinceau.color = avecAlpha(Palette.rose, 90)
        c.drawCircle(ax, ay, dpf(10f), pinceau)
        pinceau.color = Palette.rose
        c.drawCircle(ax, ay, dpf(5.5f), pinceau)
        pinceau.color = Color.WHITE
        c.drawCircle(ax, ay, dpf(2f), pinceau)

        // petit « N » en haut à droite
        pinceau.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        pinceau.textAlign = Paint.Align.CENTER
        pinceau.textSize = spf(12f)
        pinceau.color = Palette.discret
        c.drawText("N", w - dpf(20f), dpf(30f), pinceau)
        val fleche = Path()
        fleche.moveTo(w - dpf(20f), dpf(12f))
        fleche.lineTo(w - dpf(25f), dpf(21f))
        fleche.lineTo(w - dpf(15f), dpf(21f))
        fleche.close()
        c.drawPath(fleche, pinceau)
    }
}

/**
 * Boussole « où est mon scooter » : le cadran tourne avec le téléphone, la flèche rose montre la direction du scooter.
 * `cap` = direction où pointe le haut du téléphone (0° = nord) ; `relevement` = direction du scooter vue d'ici.
 */
class Boussole(context: Context) : View(context) {

    var cap: Float = 0f
        set(v) {
            field = v
            invalidate()
        }
    var relevement: Float? = null
        set(v) {
            field = v
            invalidate()
        }

    /** true : on est à côté du scooter. */
    var proche: Boolean = false
        set(v) {
            field = v
            invalidate()
        }

    private val pinceau = Paint(Paint.ANTI_ALIAS_FLAG)
    private val chemin = Path()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val r = min(w, h) / 2f - dpf(14f)

        // plateau
        pinceau.reset()
        pinceau.isAntiAlias = true
        pinceau.style = Paint.Style.FILL
        pinceau.shader = RadialGradient(cx, cy - r * 0.2f, r * 1.3f, Palette.faceCentre, Palette.faceBord, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, pinceau)
        pinceau.shader = null
        pinceau.style = Paint.Style.STROKE
        pinceau.strokeWidth = dpf(3f)
        pinceau.color = Palette.trait
        c.drawCircle(cx, cy, r, pinceau)

        // cadran qui tourne : graduations et lettres
        c.save()
        c.rotate(-cap, cx, cy)
        pinceau.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 36) {
            val grand = i % 3 == 0
            pinceau.strokeWidth = if (grand) dpf(2.5f) else dpf(1.5f)
            pinceau.color = if (grand) Palette.discret else Palette.graduationEteinte
            val long = if (grand) dpf(11f) else dpf(6f)
            c.drawLine(cx, cy - r + dpf(6f), cx, cy - r + dpf(6f) + long, pinceau)
            c.rotate(10f, cx, cy)
        }
        pinceau.style = Paint.Style.FILL
        pinceau.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        pinceau.textAlign = Paint.Align.CENTER
        pinceau.textSize = spf(17f)
        val lettres = arrayOf("N", "E", "S", "O")
        for (i in 0 until 4) {
            pinceau.color = if (i == 0) Palette.rouge else Palette.texte
            c.drawText(lettres[i], cx, cy - r * 0.68f + spf(6f), pinceau)
            c.rotate(90f, cx, cy)
        }
        c.restore()

        // repère fixe en haut : là où pointe le téléphone
        chemin.reset()
        chemin.moveTo(cx, cy - r + dpf(2f))
        chemin.lineTo(cx - dpf(7f), cy - r - dpf(9f))
        chemin.lineTo(cx + dpf(7f), cy - r - dpf(9f))
        chemin.close()
        pinceau.style = Paint.Style.FILL
        pinceau.color = Palette.cyan
        c.drawPath(chemin, pinceau)

        val b = relevement
        val couleur = if (proche) Palette.vert else Palette.rose
        if (b != null) {
            c.save()
            c.rotate(b - cap, cx, cy)
            val longueur = r * 0.62f
            val large = r * 0.17f
            chemin.reset()
            chemin.moveTo(cx, cy - longueur)
            chemin.lineTo(cx + large, cy + longueur * 0.1f)
            chemin.lineTo(cx, cy - longueur * 0.05f)
            chemin.lineTo(cx - large, cy + longueur * 0.1f)
            chemin.close()
            pinceau.style = Paint.Style.FILL
            pinceau.color = avecAlpha(couleur, 70)
            pinceau.setShadowLayer(dpf(14f), 0f, 0f, couleur)
            c.drawPath(chemin, pinceau)
            pinceau.clearShadowLayer()
            pinceau.color = couleur
            c.drawPath(chemin, pinceau)
            pinceau.style = Paint.Style.STROKE
            pinceau.strokeWidth = dpf(1.5f)
            pinceau.color = eclaircir(couleur, 0.5f)
            c.drawPath(chemin, pinceau)
            c.restore()
        }

        // moyeu au centre (qui pulse quand on est arrivé)
        pinceau.style = Paint.Style.FILL
        pinceau.color = Palette.faceBord
        c.drawCircle(cx, cy, dpf(11f), pinceau)
        pinceau.style = Paint.Style.STROKE
        pinceau.strokeWidth = dpf(3f)
        pinceau.color = couleur
        c.drawCircle(cx, cy, dpf(11f), pinceau)
        if (proche) {
            val phase = (System.currentTimeMillis() % 1400L) / 1400f
            pinceau.strokeWidth = dpf(2f)
            pinceau.color = avecAlpha(Palette.vert, ((1f - phase) * 200f).toInt())
            c.drawCircle(cx, cy, dpf(14f) + phase * r * 0.5f, pinceau)
            postInvalidateOnAnimation()
        }
    }
}
