package fr.kymco

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

/**
 * Dessins du guidage fabriqués sur le téléphone (V40), aux tailles de l'appli d'origine :
 * - nom de la prochaine rue : 265 x 92, texte blanc gras centré, 2 lignes au plus, de 36 à 24 px,
 *   PNG sur fond transparent (en JPEG sur fond sombre si le scooter refuse les PNG) ;
 * - écran « Destination » : 480 x 480, JPEG, rien d'important hors du rond de l'écran.
 * Les fichiers restent sous 40 960 octets (`MAX_FILE_LIMIT` d'origine).
 */
object GuidageDessin {
    private const val RUE_L = 265
    private const val RUE_H = 92
    /** V46 : nom de la rue actuelle, en bas de l'écran 1 (taille de l'appli d'origine). */
    private const val RUE_ACTUELLE_L = 251
    private const val RUE_ACTUELLE_H = 77
    private const val ECRAN = 480
    private const val TAILLE_MAX = 40_960
    private const val FLECHE = 265
    private const val MARGE = 20
    private val BLEU = Color.rgb(45, 140, 255)

    private fun png(b: Bitmap): ByteArray {
        val o = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.PNG, 100, o)
        // Comme l'appli d'origine (`ImageUtils.pngRemoveEmptyIdatChunk`) : le scooter n'aime pas les blocs IDAT vides.
        return Guidage.pngSansIdatVide(o.toByteArray())
    }

    private fun jpeg(b: Bitmap, qualiteDepart: Int = 70): ByteArray {
        var qualite = qualiteDepart
        while (true) {
            val o = ByteArrayOutputStream()
            b.compress(Bitmap.CompressFormat.JPEG, qualite, o)
            val octets = o.toByteArray()
            if (octets.size <= TAILLE_MAX || qualite <= 30) return octets
            qualite -= 10
        }
    }

    /**
     * V46 : la transparence d'un dessin (0 à 255 par pixel) et sa largeur, dessiné à sa taille propre (512 px au plus),
     * pour le reconnaître ([Guidage.formeNormalisee]). Null s'il ne se dessine pas.
     */
    fun alpha(d: Drawable): Pair<IntArray, Int>? {
        val w = d.intrinsicWidth.let { if (it in 1..512) it else 128 }
        val h = d.intrinsicHeight.let { if (it in 1..512) it else 128 }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val ancien = d.copyBounds()
        d.setBounds(0, 0, w, h)
        d.draw(Canvas(b))
        d.bounds = ancien
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        b.recycle()
        for (i in px.indices) px[i] = px[i] ushr 24
        return px to w
    }

    private fun mise(texte: String, p: TextPaint, largeur: Int): StaticLayout =
        StaticLayout.Builder.obtain(texte, 0, texte.length, p, largeur)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build()

    private fun coupe(l: StaticLayout): Boolean = (0 until l.lineCount).any { l.getEllipsisCount(it) > 0 }

    /**
     * V44 : le dessin de manœuvre de la notification de Google Maps, à la taille de nos flèches (265 x 265).
     * S'il est sur fond transparent, il est repeint en bleu ; sinon il est gardé tel quel.
     */
    fun manoeuvre(source: Drawable, enJpeg: Boolean = false): ByteArray {
        val brut = Bitmap.createBitmap(FLECHE, FLECHE, Bitmap.Config.ARGB_8888)
        source.setBounds(MARGE, MARGE, FLECHE - MARGE, FLECHE - MARGE)
        source.draw(Canvas(brut))
        val fondTransparent = Color.alpha(brut.getPixel(MARGE + 1, MARGE + 1)) == 0 &&
            Color.alpha(brut.getPixel(FLECHE - MARGE - 2, MARGE + 1)) == 0
        val b = Bitmap.createBitmap(FLECHE, FLECHE, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        if (enJpeg) c.drawColor(Color.rgb(51, 54, 64))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (fondTransparent) p.colorFilter = PorterDuffColorFilter(BLEU, PorterDuff.Mode.SRC_IN)
        c.drawBitmap(brut, 0f, 0f, p)
        return if (enJpeg) jpeg(b) else png(b)
    }

    /** Le nom de la prochaine rue, pour le haut de l'écran principal du guidage. */
    fun rue(nom: String, enJpeg: Boolean = false): ByteArray = texte(nom, enJpeg, RUE_L, RUE_H, 36f)

    /** V46 : le nom de la rue où l'on roule, pour le bas de l'écran principal (251 x 77, texte de 30 à 24 px). */
    fun rueActuelle(nom: String, enJpeg: Boolean = false): ByteArray = texte(nom, enJpeg, RUE_ACTUELLE_L, RUE_ACTUELLE_H, 30f)

    /** Un nom en blanc gras centré, 2 lignes au plus, réduit jusqu'à 24 px s'il le faut. */
    private fun texte(nom: String, enJpeg: Boolean, largeur: Int, hauteur: Int, tailleMax: Float): ByteArray {
        val b = Bitmap.createBitmap(largeur, hauteur, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        if (enJpeg) c.drawColor(Color.rgb(51, 54, 64))
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.WHITE
        p.typeface = Typeface.DEFAULT_BOLD
        p.setShadowLayer(3f, 0f, 1f, Color.argb(160, 0, 0, 0))
        var taille = tailleMax
        var l: StaticLayout
        while (true) {
            p.textSize = taille
            l = mise(nom, p, largeur - 8)
            if ((l.height <= hauteur && !coupe(l)) || taille <= 24f) break
            taille -= 2f
        }
        c.save()
        c.translate(4f, ((hauteur - l.height) / 2f).coerceAtLeast(0f))
        l.draw(c)
        c.restore()
        return if (enJpeg) jpeg(b) else png(b)
    }

    /** Demi-largeur visible de l'écran rond à la hauteur y. */
    private fun demiCorde(y: Float): Float {
        val dy = y - ECRAN / 2f
        val r = ECRAN / 2f - 8f
        return if (dy * dy >= r * r) 0f else sqrt(r * r - dy * dy)
    }

    /** L'écran « Destination » : titre puis lignes « libellé  valeur », alignées sur une colonne centrale. */
    fun resume(lignes: List<Pair<String, String>>): ByteArray {
        val b = Bitmap.createBitmap(ECRAN, ECRAN, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        // Comme l'appli d'origine : un disque (l'écran du scooter est rond), noir autour.
        c.drawColor(Color.BLACK)
        val rond = Path()
        rond.addCircle(ECRAN / 2f, ECRAN / 2f, ECRAN / 2f, Path.Direction.CW)
        c.clipPath(rond)
        val fond = Paint()
        fond.shader = RadialGradient(240f, 190f, 320f, Color.rgb(72, 78, 96), Color.rgb(30, 33, 42), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, ECRAN.toFloat(), ECRAN.toFloat(), fond)
        val titre = Paint(Paint.ANTI_ALIAS_FLAG)
        titre.color = Color.WHITE
        titre.typeface = Typeface.DEFAULT_BOLD
        titre.textSize = 44f
        titre.textAlign = Paint.Align.CENTER
        c.drawText("Destination", 240f, 118f, titre)
        val libelle = Paint(Paint.ANTI_ALIAS_FLAG)
        libelle.color = Color.rgb(196, 202, 214)
        libelle.textAlign = Paint.Align.RIGHT
        val valeur = Paint(Paint.ANTI_ALIAS_FLAG)
        valeur.color = Color.WHITE
        valeur.typeface = Typeface.DEFAULT_BOLD
        valeur.textAlign = Paint.Align.LEFT
        val colonne = 236f
        var y = 172f
        for ((k, v) in lignes) {
            val demi = demiCorde(y - 10f)
            // Libellé à gauche de la colonne, valeur à droite, chacun réduit s'il dépasse du rond.
            libelle.textSize = 24f
            while (libelle.measureText(k) > colonne - (240f - demi) - 10f && libelle.textSize > 14f) libelle.textSize -= 1f
            valeur.textSize = 30f
            while (valeur.measureText(v) > (240f + demi) - colonne - 26f && valeur.textSize > 14f) valeur.textSize -= 1f
            c.drawText(k, colonne - 8f, y, libelle)
            c.drawText(v, colonne + 12f, y, valeur)
            y += 49f
        }
        // V46 : compressé presque comme l'appli d'origine (qualité 35) : plus léger, il passe plus vite.
        return jpeg(b, 40)
    }
}
