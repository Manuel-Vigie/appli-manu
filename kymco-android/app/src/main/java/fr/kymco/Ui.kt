package fr.kymco

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/** Une page de l'appli : le fond, et la colonne où l'on empile les blocs. */
class Page(val racine: FrameLayout, val contenu: LinearLayout)

/** Les petits morceaux d'écran communs à toutes les pages (même style « cockpit »). */
object Ui {
    const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun dpi(v: Float): Int = dpf(v).toInt()

    /** Page sombre avec un bouton retour, un titre en dégradé et une ligne d'explication. */
    fun page(a: Activity, titre: String, sousTitre: String, accent: Int): Page {
        a.window.statusBarColor = Palette.fondHaut
        a.window.navigationBarColor = Palette.fondBas

        val contenu = LinearLayout(a)
        contenu.orientation = LinearLayout.VERTICAL
        contenu.clipChildren = false
        contenu.setPadding(dpi(14f), dpi(10f), dpi(14f), dpi(28f))

        val entete = LinearLayout(a)
        entete.orientation = LinearLayout.HORIZONTAL
        entete.gravity = Gravity.CENTER_VERTICAL

        val rond = GradientDrawable()
        rond.shape = GradientDrawable.OVAL
        rond.setColor(Palette.panneau)
        rond.setStroke(dpi(1.5f), Palette.trait)
        val retour = FrameLayout(a)
        retour.background = rond
        retour.isClickable = true
        retour.contentDescription = "Retour"
        retour.addView(IconView(a, Icons.BACK, Palette.texte), FrameLayout.LayoutParams(dpi(22f), dpi(22f), Gravity.CENTER))
        retour.setOnClickListener { a.finish() }
        entete.addView(retour, LinearLayout.LayoutParams(dpi(46f), dpi(46f)))

        val bloc = LinearLayout(a)
        bloc.orientation = LinearLayout.VERTICAL
        val t = TextView(a)
        t.text = titre
        t.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        t.textSize = 28f
        t.letterSpacing = 0.12f
        val largeur = t.paint.measureText(titre)
        t.paint.shader = LinearGradient(0f, 0f, largeur, 0f, accent, Palette.violet, Shader.TileMode.CLAMP)
        bloc.addView(t, LinearLayout.LayoutParams(MATCH, WRAP))
        val s = TextView(a)
        s.text = sousTitre
        s.textSize = 12f
        s.letterSpacing = 0.05f
        s.setTextColor(Palette.discret)
        bloc.addView(s, LinearLayout.LayoutParams(MATCH, WRAP))
        val lpBloc = LinearLayout.LayoutParams(0, WRAP, 1f)
        lpBloc.leftMargin = dpi(12f)
        entete.addView(bloc, lpBloc)
        contenu.addView(entete, LinearLayout.LayoutParams(MATCH, WRAP))

        val defilement = ScrollView(a)
        defilement.isVerticalScrollBarEnabled = false
        defilement.addView(contenu, ViewGroup.LayoutParams(MATCH, WRAP))
        val racine = FrameLayout(a)
        racine.background = CockpitBackground()
        racine.addView(defilement, FrameLayout.LayoutParams(MATCH, MATCH))
        a.setContentView(racine)
        return Page(racine, contenu)
    }

    /** Entrée en scène : les blocs montent l'un après l'autre. */
    fun entree(p: Page) {
        val c = p.contenu
        for (i in 0 until c.childCount) {
            val v = c.getChildAt(i)
            v.alpha = 0f
            v.translationY = dpf(30f)
        }
        p.racine.post {
            for (i in 0 until c.childCount) {
                c.getChildAt(i).animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(45L * minOf(i, 12))
                    .setDuration(420L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
        }
    }

    fun legende(ctx: Context, texte: String): TextView {
        val t = TextView(ctx)
        t.text = texte.uppercase(Locale.ROOT)
        t.textSize = 11f
        t.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        t.letterSpacing = 0.2f
        t.setTextColor(Palette.discret)
        t.setPadding(dpi(4f), dpi(16f), 0, dpi(6f))
        return t
    }

    fun touche(ctx: Context, libelle: String, icone: Int, couleur: Int, compacte: Boolean, action: () -> Unit): Button3D {
        val b = Button3D(ctx, libelle, icone, couleur, compacte)
        b.setOnClickListener { action() }
        return b
    }

    fun rangee(ctx: Context, hauteur: Float, vararg vues: View): LinearLayout {
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.clipChildren = false
        for (v in vues) {
            row.addView(v, LinearLayout.LayoutParams(0, dpi(hauteur), 1f))
        }
        return row
    }

    /** Rangée de blocs de même largeur, qui prennent la hauteur qu'il leur faut. */
    fun colonnes(ctx: Context, vararg vues: View): LinearLayout {
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.clipChildren = false
        for ((i, v) in vues.withIndex()) {
            val lp = LinearLayout.LayoutParams(0, WRAP, 1f)
            if (i > 0) lp.leftMargin = dpi(8f)
            row.addView(v, lp)
        }
        return row
    }

    fun fond(couleur: Int, rayon: Float, trait: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(couleur)
        g.cornerRadius = dpf(rayon)
        g.setStroke(dpi(1.5f), trait)
        return g
    }

    /** Cadre sombre pour regrouper des éléments. */
    fun panneau(ctx: Context): LinearLayout {
        val p = LinearLayout(ctx)
        p.orientation = LinearLayout.VERTICAL
        p.background = fond(Palette.panneau, 16f, Palette.trait)
        p.setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f))
        return p
    }

    fun texte(ctx: Context, txt: String, taille: Float, couleur: Int, gras: Boolean): TextView {
        val t = TextView(ctx)
        t.text = txt
        t.textSize = taille
        t.setTextColor(couleur)
        if (gras) t.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        return t
    }

    fun champ(ctx: Context, indice: String, valeur: String, numerique: Boolean): EditText {
        val e = EditText(ctx)
        e.hint = indice
        e.setText(valeur)
        e.setSingleLine()
        e.textSize = 16f
        e.setTextColor(Palette.texte)
        e.setHintTextColor(Palette.discret)
        e.inputType = if (numerique) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
        e.background = fond(Palette.ecran, 12f, Palette.trait)
        e.setPadding(dpi(12f), dpi(10f), dpi(12f), dpi(10f))
        return e
    }

    /** Un champ avec son titre au-dessus, prêt à poser dans une fenêtre. */
    fun champEtiquete(ctx: Context, etiquette: String, champ: EditText): LinearLayout {
        val l = LinearLayout(ctx)
        l.orientation = LinearLayout.VERTICAL
        val t = texte(ctx, etiquette, 12f, Palette.discret, false)
        t.setPadding(dpi(2f), dpi(10f), 0, dpi(4f))
        l.addView(t, LinearLayout.LayoutParams(MATCH, WRAP))
        l.addView(champ, LinearLayout.LayoutParams(MATCH, WRAP))
        return l
    }

    /** Fenêtre de dialogue sombre, comme le reste de l'appli. */
    fun dialogue(a: Activity): AlertDialog.Builder = AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
}

/** Afficheur façon écran à cristaux : une petite étiquette et un grand chiffre lumineux. */
class Lecture(context: Context, private val etiquette: String, private val couleur: Int) : View(context) {
    var valeur: String = "--"
        set(v) {
            if (v != field) {
                field = v
                invalidate()
            }
        }
    var unite: String = ""
        set(v) {
            if (v != field) {
                field = v
                invalidate()
            }
        }

    private val pinceau = Paint(Paint.ANTI_ALIAS_FLAG)
    private val zone = RectF()

    init {
        minimumHeight = Ui.dpi(76f)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = MeasureSpec.makeMeasureSpec(Ui.dpi(76f), MeasureSpec.EXACTLY)
        super.onMeasure(widthMeasureSpec, h)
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
        c.drawRoundRect(zone, dpf(14f), dpf(14f), pinceau)
        pinceau.style = Paint.Style.STROKE
        pinceau.strokeWidth = m
        pinceau.color = Palette.trait
        c.drawRoundRect(zone, dpf(14f), dpf(14f), pinceau)

        // liseré lumineux en haut
        pinceau.style = Paint.Style.FILL
        pinceau.shader = LinearGradient(
            0f, 0f, w, 0f,
            intArrayOf(avecAlpha(couleur, 0), avecAlpha(couleur, 200), avecAlpha(couleur, 0)), null, Shader.TileMode.CLAMP,
        )
        c.drawRect(dpf(18f), dpf(2.5f), w - dpf(18f), dpf(4f), pinceau)
        pinceau.shader = null

        pinceau.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        pinceau.textSize = spf(10f)
        pinceau.letterSpacing = 0.18f
        pinceau.color = Palette.discret
        c.drawText(etiquette.uppercase(Locale.ROOT), dpf(12f), dpf(22f), pinceau)
        pinceau.letterSpacing = 0f

        // unité (petite, à droite du chiffre) et chiffre (réduit s'il est trop large)
        pinceau.textSize = spf(12f)
        val largeurUnite = if (unite.isEmpty()) 0f else pinceau.measureText(unite) + dpf(4f)
        pinceau.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        var taille = spf(32f)
        pinceau.textSize = taille
        val dispo = w - dpf(24f) - largeurUnite
        while (pinceau.measureText(valeur) > dispo && taille > spf(14f)) {
            taille -= dpf(1f)
            pinceau.textSize = taille
        }
        val base = h - dpf(14f)
        pinceau.color = couleur
        pinceau.setShadowLayer(dpf(7f), 0f, 0f, avecAlpha(couleur, 150))
        c.drawText(valeur, dpf(12f), base, pinceau)
        val finChiffre = dpf(12f) + pinceau.measureText(valeur) + dpf(4f)
        pinceau.clearShadowLayer()
        if (unite.isNotEmpty()) {
            pinceau.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            pinceau.textSize = spf(12f)
            pinceau.color = Palette.discret
            c.drawText(unite, finChiffre, base, pinceau)
        }
    }
}

/** Barre de progression lumineuse. */
class Barre(context: Context) : View(context) {
    var progression: Float = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            invalidate()
        }
    var couleur: Int = Palette.cyan
        set(v) {
            field = v
            invalidate()
        }

    private val pinceau = Paint(Paint.ANTI_ALIAS_FLAG)
    private val zone = RectF()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2f
        pinceau.shader = null
        pinceau.style = Paint.Style.FILL
        pinceau.color = Palette.pisteCompteur
        zone.set(0f, 0f, w, h)
        c.drawRoundRect(zone, r, r, pinceau)
        val plein = w * progression
        if (plein > 0f) {
            val fin = maxOf(plein, h)
            pinceau.shader = LinearGradient(0f, 0f, fin, 0f, eclaircir(couleur, 0.3f), couleur, Shader.TileMode.CLAMP)
            zone.set(0f, 0f, fin, h)
            c.drawRoundRect(zone, r, r, pinceau)
            pinceau.shader = null
        }
    }
}
