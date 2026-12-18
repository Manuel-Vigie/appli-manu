package fr.kymco

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class EtatCockpit { HORS_LIGNE, CONNEXION, EN_LIGNE }

/**
 * Le grand compteur en haut de l'écran, façon tableau de bord de scooter :
 *  - hors ligne : aiguille au repos, anneau éteint ;
 *  - connexion : l'aiguille cherche (elle oscille), l'anneau est orange ;
 *  - en ligne : anneau cyan, l'aiguille monte à chaque message échangé avec le scooter, avec une onde.
 * Au démarrage et à la connexion, l'aiguille balaie tout le cadran, comme un vrai tableau de bord qui s'allume.
 */
class Cockpit(context: Context) : View(context) {

    private var etat = EtatCockpit.HORS_LIGNE
    private var valeur = 0f
    private var trafic = 0f
    private var balayage = -1L
    private val ondes = ArrayList<Long>()
    private var envoyes = 0
    private var recus = 0
    private var derniere = 0L

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG)
    private val aiguille = Path()
    private val ovale = RectF()
    private val matrice = Matrix()

    private var faceShader: Shader? = null
    private var moyeuShader: Shader? = null
    private var arcShader: Shader? = null

    fun setEtat(e: EtatCockpit) {
        if (e == etat) return
        etat = e
        reconstruireArc()
        invalidate()
    }

    /** Un message vient de passer : l'aiguille bondit et une onde part du centre. */
    fun pulse(fort: Boolean) {
        trafic = min(1f, trafic + (if (fort) 0.5f else 0.28f))
        if (fort || ondes.isEmpty()) {
            ondes.add(SystemClock.uptimeMillis())
            if (ondes.size > 4) ondes.removeAt(0)
        }
        invalidate()
    }

    /** L'aiguille balaie tout le cadran puis revient. */
    fun balayage() {
        balayage = SystemClock.uptimeMillis()
        invalidate()
    }

    fun setCompteurs(envoyes: Int, recus: Int) {
        this.envoyes = envoyes
        this.recus = recus
        invalidate()
    }

    // ------------------------------------------------------------------ Calculs

    private fun base(now: Long): Float = when (etat) {
        EtatCockpit.HORS_LIGNE -> 0f
        EtatCockpit.CONNEXION -> 0.5f + 0.42f * sin(now / 260.0).toFloat()
        EtatCockpit.EN_LIGNE -> 0.14f + trafic * 0.86f
    }

    private fun cible(now: Long): Float {
        if (balayage >= 0) {
            val t = now - balayage
            if (t < 560) return 1f
            if (t < 1150) return base(now)
            balayage = -1
        }
        return base(now)
    }

    private fun couleur(): Int = when {
        etat == EtatCockpit.CONNEXION -> Palette.ambre
        etat == EtatCockpit.EN_LIGNE -> Palette.cyan
        balayage >= 0 -> Palette.cyan
        else -> Palette.rouge
    }

    private fun reconstruireArc() {
        if (width == 0) return
        val cx = width / 2f
        val cy = height * 0.51f
        val deb = if (etat == EtatCockpit.CONNEXION) Palette.ambre else Palette.cyan
        val fin = if (etat == EtatCockpit.CONNEXION) Palette.orange else Palette.vert
        val s = SweepGradient(cx, cy, intArrayOf(deb, fin, fin), floatArrayOf(0f, 0.75f, 1f))
        matrice.reset()
        matrice.postRotate(135f, cx, cy)
        s.setLocalMatrix(matrice)
        arcShader = s
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val cx = w / 2f
        val cy = h * 0.51f
        val r = min(w * 0.46f, h * 0.50f) - dpf(4f)
        faceShader = RadialGradient(
            cx, cy, r + dpf(6f),
            intArrayOf(Palette.faceCentre, Palette.faceBord, Color.TRANSPARENT),
            floatArrayOf(0f, 0.86f, 1f), Shader.TileMode.CLAMP,
        )
        moyeuShader = RadialGradient(
            cx - dpf(4f), cy - dpf(4f), dpf(18f),
            intArrayOf(Color.parseColor("#6B7B99"), Color.parseColor("#1B2438")), null, Shader.TileMode.CLAMP,
        )
        reconstruireArc()
    }

    // ------------------------------------------------------------------ Dessin

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (derniere == 0L) 0.016f else min(0.05f, (now - derniere) / 1000f)
        derniere = now

        trafic = max(0f, trafic - dt * 0.9f)
        val visee = cible(now)
        val vitesse = if (balayage >= 0) 9f else 7f
        valeur += (visee - valeur) * (1f - exp(-dt * vitesse))

        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h * 0.51f
        val r = min(w * 0.46f, h * 0.50f) - dpf(4f)
        val epais = dpf(12f)
        val anneau = r - epais / 2f - dpf(3f)
        val col = couleur()
        val respire = if (etat == EtatCockpit.EN_LIGNE) 0.85f + 0.15f * sin(now / 450.0).toFloat() else 1f

        // face du cadran
        p.style = Paint.Style.FILL
        p.shader = faceShader
        c.drawCircle(cx, cy, r + dpf(6f), p)
        p.shader = null

        // fin cercle décoratif
        p.style = Paint.Style.STROKE
        p.strokeWidth = dpf(1f)
        p.color = Palette.trait
        ovale.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(ovale, 135f, 270f, false, p)

        // piste du compteur
        ovale.set(cx - anneau, cy - anneau, cx + anneau, cy + anneau)
        p.strokeWidth = epais
        p.strokeCap = Paint.Cap.BUTT
        p.color = Palette.pisteCompteur
        c.drawArc(ovale, 135f, 270f, false, p)

        // arc allumé, avec halo
        val balai = 270f * valeur.coerceIn(0f, 1f)
        if (balai > 1f) {
            p.strokeCap = Paint.Cap.ROUND
            p.shader = arcShader
            for (k in 4 downTo 1) {
                p.strokeWidth = epais + dpf(3.5f) * k
                p.alpha = (20 * respire).toInt()
                c.drawArc(ovale, 135f, balai, false, p)
            }
            p.strokeWidth = epais
            p.alpha = (255 * respire).toInt()
            c.drawArc(ovale, 135f, balai, false, p)
            p.shader = null
        }

        // scintillement qui tourne pendant la connexion
        if (etat == EtatCockpit.CONNEXION) {
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = dpf(3f)
            p.color = Color.WHITE
            p.alpha = 190
            val tete = (now % 1100L) / 1100f * 270f
            c.drawArc(ovale, 135f + tete, 14f, false, p)
        }

        // graduations
        val rt1 = anneau - epais / 2f - dpf(7f)
        p.strokeCap = Paint.Cap.ROUND
        for (i in 0..27) {
            val f = i / 27f
            val ang = Math.toRadians((135f + 270f * f).toDouble())
            val majeure = i % 3 == 0
            val rt2 = rt1 - dpf(if (majeure) 11f else 6f)
            val allumee = f < valeur
            p.strokeWidth = dpf(if (majeure) 2.2f else 1.3f)
            p.color = if (allumee) col else Palette.graduationEteinte
            c.drawLine(
                cx + rt1 * cos(ang).toFloat(), cy + rt1 * sin(ang).toFloat(),
                cx + rt2 * cos(ang).toFloat(), cy + rt2 * sin(ang).toFloat(), p,
            )
        }

        // ondes
        var i = ondes.size - 1
        while (i >= 0) {
            val age = (now - ondes[i]) / 900f
            if (age >= 1f) {
                ondes.removeAt(i)
            } else {
                p.strokeWidth = dpf(2f)
                p.color = col
                p.alpha = ((1f - age) * 150f).toInt()
                c.drawCircle(cx, cy, dpf(14f) + (anneau - epais - dpf(14f)) * age, p)
            }
            i--
        }

        // aiguille
        val longueur = rt1 - dpf(2f)
        aiguille.reset()
        aiguille.moveTo(-dpf(12f), -dpf(2.4f))
        aiguille.lineTo(0f, -dpf(3.6f))
        aiguille.lineTo(longueur, -dpf(0.7f))
        aiguille.lineTo(longueur, dpf(0.7f))
        aiguille.lineTo(0f, dpf(3.6f))
        aiguille.lineTo(-dpf(12f), dpf(2.4f))
        aiguille.close()
        c.save()
        c.translate(cx, cy)
        c.rotate(135f + 270f * valeur.coerceIn(0f, 1f))
        p.style = Paint.Style.FILL_AND_STROKE
        p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = dpf(6f)
        p.color = col
        p.alpha = 40
        c.drawPath(aiguille, p)
        p.style = Paint.Style.FILL
        p.color = if (etat == EtatCockpit.HORS_LIGNE && balayage < 0) Palette.rouge else Color.WHITE
        c.drawPath(aiguille, p)
        c.restore()

        // moyeu
        p.style = Paint.Style.FILL
        p.shader = moyeuShader
        c.drawCircle(cx, cy, dpf(13f), p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = dpf(2f)
        p.color = col
        c.drawCircle(cx, cy, dpf(13f), p)
        p.style = Paint.Style.FILL
        c.drawCircle(cx, cy, dpf(4f), p)

        // texte d'état et compteurs, dans l'ouverture du bas du cadran
        val libelle = when (etat) {
            EtatCockpit.HORS_LIGNE -> "HORS LIGNE"
            EtatCockpit.CONNEXION -> "CONNEXION…"
            EtatCockpit.EN_LIGNE -> "EN LIGNE"
        }
        val yTexte = cy + r * 0.82f
        txt.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        txt.textAlign = Paint.Align.CENTER
        txt.textSize = spf(15f)
        txt.letterSpacing = 0.14f
        txt.color = col
        c.drawText(libelle, cx, yTexte, txt)
        val largeur = txt.measureText(libelle)
        p.style = Paint.Style.FILL
        p.color = col
        p.alpha = (150 + 105 * (0.5 + 0.5 * sin(now / 280.0))).toInt()
        c.drawCircle(cx - largeur / 2f - dpf(10f), yTexte - spf(5f), dpf(3.5f), p)

        txt.typeface = Typeface.MONOSPACE
        txt.textSize = spf(10f)
        txt.letterSpacing = 0.04f
        txt.color = Palette.discret
        c.drawText(String.format(Locale.ROOT, "ENVOYÉS %03d  ·  REÇUS %03d", envoyes, recus), cx, yTexte + spf(16f), txt)

        val continuer = etat != EtatCockpit.HORS_LIGNE || balayage >= 0 || ondes.isNotEmpty() ||
            abs(valeur - visee) > 0.004f || trafic > 0.01f
        if (continuer) postInvalidateOnAnimation()
    }
}
