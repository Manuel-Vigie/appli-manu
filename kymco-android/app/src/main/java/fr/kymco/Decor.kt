package fr.kymco

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// Tout le décor de l'appli est dessiné ici, à la main (aucune image, aucune bibliothèque).

/** Pixels pour une taille en dp. */
fun dpf(v: Float): Float = v * Resources.getSystem().displayMetrics.density

/** Pixels pour une taille en sp (taille de texte). */
fun spf(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, Resources.getSystem().displayMetrics)

fun avecAlpha(c: Int, a: Int): Int = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

fun assombrir(c: Int, f: Float): Int =
    Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

fun eclaircir(c: Int, f: Float): Int {
    val r = Color.red(c)
    val g = Color.green(c)
    val b = Color.blue(c)
    return Color.rgb(r + ((255 - r) * f).toInt(), g + ((255 - g) * f).toInt(), b + ((255 - b) * f).toInt())
}

/** Couleur entre a et b (t de 0 à 1). */
fun melanger(a: Int, b: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    return Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt(),
    )
}

object Palette {
    val fondHaut: Int = Color.parseColor("#0E1830")
    val fondBas: Int = Color.parseColor("#04060C")
    val panneau: Int = Color.parseColor("#0F1828")
    val ecran: Int = Color.parseColor("#050912")
    val trait: Int = Color.parseColor("#22324D")
    val texte: Int = Color.parseColor("#E8F0FF")
    val discret: Int = Color.parseColor("#7F90AD")
    val cyan: Int = Color.parseColor("#22D3EE")
    val vert: Int = Color.parseColor("#34D399")
    val ambre: Int = Color.parseColor("#FBBF24")
    val orange: Int = Color.parseColor("#FB923C")
    val rouge: Int = Color.parseColor("#F43F5E")
    val violet: Int = Color.parseColor("#8B5CF6")
    val bleu: Int = Color.parseColor("#3B82F6")
    val rose: Int = Color.parseColor("#EC4899")
    val ardoise: Int = Color.parseColor("#64748B")
    val pisteCompteur: Int = Color.parseColor("#16233A")
    val graduationEteinte: Int = Color.parseColor("#2A3A58")
    val faceCentre: Int = Color.parseColor("#16264A")
    val faceBord: Int = Color.parseColor("#0A1222")
}

/**
 * Fond de l'appli : dégradé bleu nuit, halo cyan en haut, fine trame en diagonale (comme un carbone).
 */
class CockpitBackground : Drawable() {
    private val pinceau = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trame = Paint()

    init {
        val cote = dpf(7f).toInt().coerceAtLeast(6)
        val bm = Bitmap.createBitmap(cote, cote, Bitmap.Config.ARGB_8888)
        val c = Canvas(bm)
        val l = Paint(Paint.ANTI_ALIAS_FLAG)
        l.color = Color.argb(16, 255, 255, 255)
        l.strokeWidth = 1f
        c.drawLine(0f, cote.toFloat(), cote.toFloat(), 0f, l)
        trame.shader = BitmapShader(bm, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    private var degrade: Shader? = null
    private var halo: Shader? = null

    override fun onBoundsChange(bounds: Rect) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        degrade = LinearGradient(0f, 0f, 0f, h, Palette.fondHaut, Palette.fondBas, Shader.TileMode.CLAMP)
        halo = RadialGradient(
            w / 2f, 0f, w * 0.95f,
            intArrayOf(avecAlpha(Palette.cyan, 60), Color.TRANSPARENT), null, Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        pinceau.shader = degrade
        canvas.drawRect(b, pinceau)
        pinceau.shader = halo
        canvas.drawRect(b, pinceau)
        canvas.drawRect(b, trame)
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/** Petites icônes dessinées au trait (unité de dessin : 1 = la moitié de la taille de l'icône). */
object Icons {
    const val BLUETOOTH = 0
    const val POWER = 1
    const val INFO = 2
    const val CLOCK = 3
    const val BELL = 4
    const val PLAY = 5
    const val CHECK = 6
    const val REFRESH = 7
    const val COPY = 8
    const val SHARE = 9
    const val CHEVRON = 10
    const val BACK = 11
    const val PIN = 12
    const val WRENCH = 13
    const val ROUTE = 14
    const val STOP = 15
    const val REC = 16
    const val PLUS = 17
    const val MAP = 18
    const val TRASH = 19
    const val SUN = 20

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Dessine l'icône centrée en (cx, cy), dans un carré de côté `taille` (pixels). */
    fun dessiner(c: Canvas, type: Int, cx: Float, cy: Float, taille: Float, couleur: Int) {
        p.reset()
        p.isAntiAlias = true
        p.color = couleur
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = 0.17f
        c.save()
        c.translate(cx, cy)
        c.scale(taille / 2f, taille / 2f)
        val path = Path()
        when (type) {
            BLUETOOTH -> {
                path.moveTo(-0.55f, -0.5f)
                path.lineTo(0.5f, 0.5f)
                path.lineTo(0f, 1f)
                path.lineTo(0f, -1f)
                path.lineTo(0.5f, -0.5f)
                path.lineTo(-0.55f, 0.5f)
                c.drawPath(path, p)
            }
            POWER -> {
                c.drawArc(RectF(-0.75f, -0.65f, 0.75f, 0.85f), -50f, 280f, false, p)
                c.drawLine(0f, -0.95f, 0f, -0.1f, p)
            }
            INFO -> {
                c.drawCircle(0f, 0f, 0.9f, p)
                c.drawLine(0f, -0.02f, 0f, 0.5f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(0f, -0.4f, 0.11f, p)
            }
            CLOCK -> {
                c.drawCircle(0f, 0f, 0.9f, p)
                path.moveTo(0f, -0.5f)
                path.lineTo(0f, 0f)
                path.lineTo(0.4f, 0.25f)
                c.drawPath(path, p)
            }
            BELL -> {
                path.moveTo(-0.7f, 0.5f)
                path.quadTo(-0.5f, 0.4f, -0.5f, 0.1f)
                path.lineTo(-0.5f, -0.15f)
                path.cubicTo(-0.5f, -0.6f, -0.25f, -0.75f, 0f, -0.75f)
                path.cubicTo(0.25f, -0.75f, 0.5f, -0.6f, 0.5f, -0.15f)
                path.lineTo(0.5f, 0.1f)
                path.quadTo(0.5f, 0.4f, 0.7f, 0.5f)
                path.close()
                c.drawPath(path, p)
                c.drawArc(RectF(-0.22f, 0.4f, 0.22f, 0.84f), 0f, 180f, false, p)
                c.drawLine(0f, -0.95f, 0f, -0.75f, p)
            }
            PLAY -> {
                p.style = Paint.Style.FILL_AND_STROKE
                path.moveTo(-0.5f, -0.75f)
                path.lineTo(0.8f, 0f)
                path.lineTo(-0.5f, 0.75f)
                path.close()
                c.drawPath(path, p)
            }
            CHECK -> {
                p.strokeWidth = 0.23f
                path.moveTo(-0.8f, 0.05f)
                path.lineTo(-0.25f, 0.6f)
                path.lineTo(0.85f, -0.6f)
                c.drawPath(path, p)
            }
            REFRESH -> {
                c.drawArc(RectF(-0.7f, -0.7f, 0.7f, 0.7f), 40f, 280f, false, p)
                val fin = Math.toRadians(320.0)
                val ex = (0.7 * cos(fin)).toFloat()
                val ey = (0.7 * sin(fin)).toFloat()
                val tangente = fin + Math.PI / 2.0
                for (s in intArrayOf(-1, 1)) {
                    val a = tangente + Math.PI + s * 0.62
                    c.drawLine(ex, ey, ex + (0.46 * cos(a)).toFloat(), ey + (0.46 * sin(a)).toFloat(), p)
                }
            }
            COPY -> {
                c.drawRoundRect(RectF(-0.75f, -0.35f, 0.35f, 0.85f), 0.2f, 0.2f, p)
                path.moveTo(-0.35f, -0.35f)
                path.lineTo(-0.35f, -0.85f)
                path.lineTo(0.75f, -0.85f)
                path.lineTo(0.75f, 0.35f)
                path.lineTo(0.35f, 0.35f)
                c.drawPath(path, p)
            }
            SHARE -> {
                c.drawLine(-0.65f, 0f, 0.6f, -0.65f, p)
                c.drawLine(-0.65f, 0f, 0.6f, 0.65f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(0.6f, -0.65f, 0.27f, p)
                c.drawCircle(-0.65f, 0f, 0.27f, p)
                c.drawCircle(0.6f, 0.65f, 0.27f, p)
            }
            CHEVRON -> {
                path.moveTo(-0.6f, -0.25f)
                path.lineTo(0f, 0.35f)
                path.lineTo(0.6f, -0.25f)
                c.drawPath(path, p)
            }
            BACK -> {
                path.moveTo(0.35f, -0.8f)
                path.lineTo(-0.45f, 0f)
                path.lineTo(0.35f, 0.8f)
                c.drawPath(path, p)
            }
            PIN -> {
                path.moveTo(0f, 0.95f)
                path.cubicTo(-0.2f, 0.6f, -0.7f, 0.1f, -0.7f, -0.3f)
                path.cubicTo(-0.7f, -0.7f, -0.38f, -0.95f, 0f, -0.95f)
                path.cubicTo(0.38f, -0.95f, 0.7f, -0.7f, 0.7f, -0.3f)
                path.cubicTo(0.7f, 0.1f, 0.2f, 0.6f, 0f, 0.95f)
                path.close()
                c.drawPath(path, p)
                c.drawCircle(0f, -0.3f, 0.22f, p)
            }
            WRENCH -> {
                // clé à molette : un manche en diagonale et une tête ouverte en haut à droite
                c.drawLine(-0.75f, 0.75f, 0.12f, -0.12f, p)
                c.drawArc(RectF(0.05f, -0.95f, 0.95f, -0.05f), 70f, 270f, false, p)
            }
            ROUTE -> {
                path.moveTo(-0.55f, 0.6f)
                path.cubicTo(0.2f, 0.6f, -0.6f, -0.1f, 0.1f, -0.1f)
                path.cubicTo(0.8f, -0.1f, 0.2f, -0.6f, 0.55f, -0.6f)
                c.drawPath(path, p)
                p.style = Paint.Style.FILL
                c.drawCircle(-0.6f, 0.6f, 0.2f, p)
                c.drawCircle(0.6f, -0.6f, 0.2f, p)
            }
            STOP -> {
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(-0.6f, -0.6f, 0.6f, 0.6f), 0.18f, 0.18f, p)
            }
            REC -> {
                c.drawCircle(0f, 0f, 0.9f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(0f, 0f, 0.42f, p)
            }
            PLUS -> {
                c.drawLine(-0.7f, 0f, 0.7f, 0f, p)
                c.drawLine(0f, -0.7f, 0f, 0.7f, p)
            }
            MAP -> {
                path.moveTo(-0.85f, -0.6f)
                path.lineTo(-0.3f, -0.8f)
                path.lineTo(0.3f, -0.6f)
                path.lineTo(0.85f, -0.8f)
                path.lineTo(0.85f, 0.6f)
                path.lineTo(0.3f, 0.8f)
                path.lineTo(-0.3f, 0.6f)
                path.lineTo(-0.85f, 0.8f)
                path.close()
                c.drawPath(path, p)
                c.drawLine(-0.3f, -0.8f, -0.3f, 0.6f, p)
                c.drawLine(0.3f, -0.6f, 0.3f, 0.8f, p)
            }
            TRASH -> {
                c.drawLine(-0.8f, -0.55f, 0.8f, -0.55f, p)
                c.drawLine(-0.25f, -0.55f, -0.25f, -0.8f, p)
                c.drawLine(0.25f, -0.55f, 0.25f, -0.8f, p)
                c.drawLine(-0.25f, -0.8f, 0.25f, -0.8f, p)
                path.moveTo(-0.6f, -0.55f)
                path.lineTo(-0.5f, 0.85f)
                path.lineTo(0.5f, 0.85f)
                path.lineTo(0.6f, -0.55f)
                c.drawPath(path, p)
            }
            SUN -> {
                c.drawCircle(0f, 0f, 0.42f, p)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val x = Math.cos(a).toFloat()
                    val y = Math.sin(a).toFloat()
                    c.drawLine(x * 0.68f, y * 0.68f, x * 0.95f, y * 0.95f, p)
                }
            }
        }
        c.restore()
    }
}

/** Une icône seule, comme petite vue. */
class IconView(context: Context, private val type: Int, private val couleur: Int) : View(context) {
    override fun onDraw(canvas: Canvas) {
        val t = min(width, height) * 0.78f
        Icons.dessiner(canvas, type, width / 2f, height / 2f, t, couleur)
    }
}
