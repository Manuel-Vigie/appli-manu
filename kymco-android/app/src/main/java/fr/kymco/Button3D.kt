package fr.kymco

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/**
 * Bouton « touche de clavier » en relief : une face colorée et brillante posée sur un socle plus sombre.
 * Quand on appuie, la face s'enfonce dans le socle ; au relâchement elle remonte avec un petit rebond.
 *
 * @param compact true : icône au-dessus du texte (petites touches) ; false : icône à gauche (grandes touches)
 */
class Button3D(
    context: Context,
    libelleInitial: String,
    private val icone: Int,
    private val accent: Int,
    private val compact: Boolean,
) : View(context) {

    /** Le texte de la touche ; on peut le changer (« Mettre à jour » → « Installer la version 0.9.0 »). */
    var libelle: String = libelleInitial
        set(v) {
            field = v
            contentDescription = v
            if (width > 0) ajusterTexte(width, height)
            invalidate()
        }

    private val epaisseur = dpf(5f)
    private val marge = dpf(2f)
    private val ombre = dpf(5f)
    private val rayon = dpf(16f)

    private var appui = 0f
    private var anim: ValueAnimator? = null
    private var enfonce = false

    private val pinceau = Paint(Paint.ANTI_ALIAS_FLAG)
    private val texte = Paint(Paint.ANTI_ALIAS_FLAG)
    private var tailleTexte = spf(if (compact) 11.5f else 15f)
    private val faceForme = Path()

    /** true : touche grisée (action pas possible pour l'instant) ; elle reste touchable. */
    var estompe: Boolean = false
        set(v) {
            field = v
            invalidate()
        }

    init {
        isClickable = true
        isFocusable = true
        contentDescription = libelle
        texte.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        texte.textAlign = Paint.Align.CENTER
    }

    private fun hauteurFace(h: Float): Float = h - marge - epaisseur - ombre

    private fun tailleIcone(h: Float): Float = hauteurFace(h) * (if (compact) 0.34f else 0.42f)

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        ajusterTexte(w, h)
    }

    /** Réduit un peu le texte s'il est trop long pour la touche. */
    private fun ajusterTexte(w: Int, h: Int) {
        var s = spf(if (compact) 11.5f else 15f)
        texte.textSize = s
        val ic = tailleIcone(h.toFloat())
        val dispo = if (compact) w - dpf(16f) else w - dpf(18f) - ic - dpf(8f)
        while (texte.measureText(libelle) > dispo && s > spf(8f)) {
            s -= dpf(0.4f)
            texte.textSize = s
        }
        tailleTexte = s
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }

    // ------------------------------------------------------------------ Toucher

    private fun animer(cible: Float, ms: Long) {
        anim?.cancel()
        val a = ValueAnimator.ofFloat(appui, cible)
        a.duration = ms
        a.interpolator = if (cible == 0f) OvershootInterpolator(3f) else DecelerateInterpolator()
        a.addUpdateListener {
            appui = it.animatedValue as Float
            invalidate()
        }
        a.start()
        anim = a
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                enfonce = true
                animer(1f, 70)
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
            MotionEvent.ACTION_MOVE -> {
                val dedans = e.x >= 0f && e.x <= width && e.y >= 0f && e.y <= height
                if (!dedans && enfonce) {
                    enfonce = false
                    animer(0f, 160)
                }
            }
            MotionEvent.ACTION_UP -> {
                val etait = enfonce
                enfonce = false
                animer(0f, 200)
                if (etait) performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                enfonce = false
                animer(0f, 160)
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    // ------------------------------------------------------------------ Dessin

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val faceH = hauteurFace(h)
        val gauche = dpf(3f)
        val droite = w - dpf(3f)
        val haut = marge + appui * epaisseur
        val baseHaut = marge + epaisseur
        val baseBas = baseHaut + faceH

        val calque = if (estompe) c.saveLayerAlpha(0f, 0f, w, h, 105) else -1

        pinceau.style = Paint.Style.FILL
        pinceau.shader = null

        // halo de couleur sous la touche
        if (!estompe) {
            for (k in 3 downTo 1) {
                val e = dpf(k * 2.2f)
                pinceau.color = avecAlpha(accent, 15)
                c.drawRoundRect(RectF(gauche - e, baseHaut - e * 0.3f, droite + e, baseBas + e * 1.2f), rayon + e, rayon + e, pinceau)
            }
        }
        // ombre portée
        for (k in 3 downTo 1) {
            val e = dpf(k * 1.7f)
            pinceau.color = Color.argb(46, 0, 0, 0)
            c.drawRoundRect(RectF(gauche - e * 0.6f, baseHaut + e * 0.7f, droite + e * 0.6f, baseBas + e * 1.2f), rayon + e, rayon + e, pinceau)
        }

        // socle (l'épaisseur de la touche)
        pinceau.shader = LinearGradient(0f, baseHaut, 0f, baseBas, assombrir(accent, 0.5f), assombrir(accent, 0.26f), Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(gauche, baseHaut, droite, baseBas), rayon, rayon, pinceau)

        // face
        val face = RectF(gauche, haut, droite, haut + faceH)
        pinceau.shader = LinearGradient(0f, haut, 0f, haut + faceH, eclaircir(accent, 0.3f), assombrir(accent, 0.82f), Shader.TileMode.CLAMP)
        c.drawRoundRect(face, rayon, rayon, pinceau)

        // reflet brillant sur la moitié haute
        faceForme.reset()
        faceForme.addRoundRect(face, rayon, rayon, Path.Direction.CW)
        c.save()
        c.clipPath(faceForme)
        pinceau.shader = LinearGradient(0f, haut, 0f, haut + faceH * 0.55f, Color.argb(100, 255, 255, 255), Color.argb(6, 255, 255, 255), Shader.TileMode.CLAMP)
        c.drawRect(gauche, haut, droite, haut + faceH * 0.55f, pinceau)
        c.restore()

        // liseré clair sur le bord
        pinceau.style = Paint.Style.STROKE
        pinceau.strokeWidth = dpf(1.2f)
        pinceau.shader = LinearGradient(0f, haut, 0f, haut + faceH, Color.argb(200, 255, 255, 255), Color.argb(10, 255, 255, 255), Shader.TileMode.CLAMP)
        val d = dpf(0.6f)
        c.drawRoundRect(RectF(face.left + d, face.top + d, face.right - d, face.bottom - d), rayon, rayon, pinceau)
        pinceau.shader = null
        pinceau.style = Paint.Style.FILL

        // icône et texte
        val ic = tailleIcone(h)
        texte.textSize = tailleTexte
        val tw = texte.measureText(libelle)
        val fm = texte.fontMetrics
        val th = fm.descent - fm.ascent
        val creux = dpf(1.3f)
        if (compact) {
            val ecart = dpf(4f)
            val total = ic + ecart + th
            val y0 = haut + (faceH - total) / 2f
            Icons.dessiner(c, icone, w / 2f, y0 + ic / 2f + creux, ic, Color.argb(120, 0, 0, 0))
            Icons.dessiner(c, icone, w / 2f, y0 + ic / 2f, ic, Color.WHITE)
            val ligne = y0 + ic + ecart - fm.ascent
            texte.color = Color.argb(120, 0, 0, 0)
            c.drawText(libelle, w / 2f, ligne + creux, texte)
            texte.color = Color.WHITE
            c.drawText(libelle, w / 2f, ligne, texte)
        } else {
            val ecart = dpf(8f)
            val total = ic + ecart + tw
            val x0 = (w - total) / 2f
            val cy = haut + faceH / 2f
            Icons.dessiner(c, icone, x0 + ic / 2f, cy + creux, ic, Color.argb(120, 0, 0, 0))
            Icons.dessiner(c, icone, x0 + ic / 2f, cy, ic, Color.WHITE)
            val ligne = cy - (fm.ascent + fm.descent) / 2f
            val cx = x0 + ic + ecart + tw / 2f
            texte.color = Color.argb(120, 0, 0, 0)
            c.drawText(libelle, cx, ligne + creux, texte)
            texte.color = Color.WHITE
            c.drawText(libelle, cx, ligne, texte)
        }

        if (calque >= 0) c.restoreToCount(calque)
    }
}
