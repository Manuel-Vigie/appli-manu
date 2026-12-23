package fr.kymco

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import java.io.ByteArrayOutputStream
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Dessins du guidage fabriqués sur le téléphone (V40), aux tailles de l'appli d'origine :
 * - flèche : 265 x 265 ; V49 : habillée (relief, contour blanc, ombre : [Habillage]), nos flèches comme celles de
 *   Google Maps ;
 * - nom de la prochaine rue : 265 x 92 ; nom de la rue actuelle : 251 x 77 ; V49 : sur une petite plaque bleu nuit ;
 * - écran « Destination » : 480 x 480, JPEG, rien d'important hors du rond de l'écran ; V49 : grande heure d'arrivée,
 *   pastilles (temps, distance, météo, batterie), anneau d'avancement, version de nuit.
 * Les PNG sont sur fond transparent (en JPEG sur fond sombre si le scooter refuse les PNG).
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
    /** V49 : marge autour d'un dessin de Google Maps (place pour le contour, la tranche et l'ombre). */
    private const val MARGE = 22
    /** Fond des copies JPEG (celui de la page navigation du scooter). */
    private val FOND_JPEG = Color.rgb(51, 54, 64)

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

    /** Des pixels ARGB en fichier : PNG transparent, ou JPEG posé sur le fond de la page navigation. */
    private fun encoder(pixels: IntArray, l: Int, h: Int, enJpeg: Boolean): ByteArray {
        val b = Bitmap.createBitmap(pixels, l, h, Bitmap.Config.ARGB_8888)
        if (!enJpeg) return png(b)
        val fond = Bitmap.createBitmap(l, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(fond)
        c.drawColor(FOND_JPEG)
        c.drawBitmap(b, 0f, 0f, null)
        return jpeg(fond)
    }

    /** La transparence (0 à 255) des pixels d'une image. */
    private fun transparence(b: Bitmap): IntArray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        for (i in px.indices) px[i] = px[i] ushr 24
        return px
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
        val px = transparence(b)
        b.recycle()
        return px to w
    }

    // ------------------------------------------------------------------ flèches (V49 : habillées)

    private val fleches = HashMap<String, ByteArray>()

    /**
     * V49 : notre flèche [nom], habillée sur le téléphone à partir de son masque (`assets/guidage/masques/<nom>.png`) ;
     * le drapeau d'arrivée est une image toute faite. Si l'habillage échoue : l'ancienne flèche plate
     * (`assets/guidage/<nom>.png` ou `.jpg`). Gardée en mémoire : fabriquée une seule fois.
     */
    @Synchronized
    fun fleche(ctx: Context, nom: String, enJpeg: Boolean): ByteArray {
        val fichier = nom + if (enJpeg) ".jpg" else ".png"
        fleches[fichier]?.let { return it }
        val octets = try {
            flecheHabillee(ctx, nom, enJpeg)
        } catch (t: Throwable) {
            Liaison.journal("Guidage : flèche « $nom » non habillée (" + t.javaClass.simpleName + "), ancienne flèche envoyée.")
            null
        } ?: ctx.assets.open("guidage/$fichier").use { it.readBytes() }
        fleches[fichier] = octets
        return octets
    }

    private fun flecheHabillee(ctx: Context, nom: String, enJpeg: Boolean): ByteArray? {
        val masque = try {
            ctx.assets.open("guidage/masques/$nom.png").use { BitmapFactory.decodeStream(it) }
        } catch (e: java.io.IOException) {
            null // pas de masque (le drapeau) : l'image toute faite
        } ?: return null
        val l = masque.width
        val h = masque.height
        val px = transparence(masque)
        masque.recycle()
        return encoder(Habillage.habiller(Habillage.separer(px, l, h), l, h), l, h, enJpeg)
    }

    /**
     * V44 : le dessin de manœuvre de la notification de Google Maps, à la taille de nos flèches (265 x 265).
     * V49 : s'il est sur fond transparent, il est habillé comme nos flèches ([Habillage]) ; sinon il est gardé tel quel.
     */
    fun manoeuvre(source: Drawable, enJpeg: Boolean = false): ByteArray {
        val brut = Bitmap.createBitmap(FLECHE, FLECHE, Bitmap.Config.ARGB_8888)
        // Un peu plus haut que le centre : la tranche et l'ombre dépassent vers le bas.
        source.setBounds(MARGE, MARGE - 4, FLECHE - MARGE, FLECHE - MARGE - 4)
        source.draw(Canvas(brut))
        val fondTransparent = Color.alpha(brut.getPixel(MARGE + 1, MARGE + 1)) == 0 &&
            Color.alpha(brut.getPixel(FLECHE - MARGE - 2, MARGE + 1)) == 0
        if (fondTransparent) {
            val px = transparence(brut)
            brut.recycle()
            return encoder(Habillage.habiller(Habillage.separer(px, FLECHE, FLECHE), FLECHE, FLECHE), FLECHE, FLECHE, enJpeg)
        }
        if (!enJpeg) return png(brut)
        val b = Bitmap.createBitmap(FLECHE, FLECHE, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(FOND_JPEG)
        c.drawBitmap(brut, 0f, 0f, null)
        return jpeg(b)
    }

    // ------------------------------------------------------------------ noms de rues (V49 : sur une plaque)

    private fun mise(texte: String, p: TextPaint, largeur: Int): StaticLayout =
        StaticLayout.Builder.obtain(texte, 0, texte.length, p, largeur)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build()

    private fun coupe(l: StaticLayout): Boolean = (0 until l.lineCount).any { l.getEllipsisCount(it) > 0 }

    /** Le nom de la prochaine rue, pour le haut de l'écran principal du guidage : plaque bleu nuit, texte blanc gras. */
    fun rue(nom: String, enJpeg: Boolean = false): ByteArray = plaque(nom, enJpeg, RUE_L, RUE_H, 32f, 22f, prochaine = true)

    /** V46 : le nom de la rue où l'on roule, pour le bas de l'écran principal ; V49 : plaque plus discrète. */
    fun rueActuelle(nom: String, enJpeg: Boolean = false): ByteArray =
        plaque(nom, enJpeg, RUE_ACTUELLE_L, RUE_ACTUELLE_H, 25f, 18f, prochaine = false)

    /**
     * V49 : un nom de rue sur une plaque arrondie bleu nuit (à la taille du texte, centrée), 2 lignes au plus, texte
     * réduit jusqu'à [tailleMin] s'il le faut. Lisible sur le fond clair du scooter comme sur son fond de nuit.
     */
    private fun plaque(
        nom: String,
        enJpeg: Boolean,
        largeur: Int,
        hauteur: Int,
        tailleMax: Float,
        tailleMin: Float,
        prochaine: Boolean,
    ): ByteArray {
        val b = Bitmap.createBitmap(largeur, hauteur, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        if (enJpeg) c.drawColor(FOND_JPEG)
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG)
        p.color = if (prochaine) Color.WHITE else Color.rgb(226, 232, 246)
        p.typeface = if (prochaine) Typeface.DEFAULT_BOLD else Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val largeurTexte = largeur - 34
        var taille = tailleMax
        var l: StaticLayout
        while (true) {
            p.textSize = taille
            l = mise(nom, p, largeurTexte)
            if ((l.height + 14 <= hauteur && !coupe(l)) || taille <= tailleMin) break
            taille -= 1f
        }
        var plusLongue = 0f
        for (i in 0 until l.lineCount) plusLongue = max(plusLongue, l.getLineWidth(i))
        val pw = min(largeur - 4f, plusLongue + 30f)
        val ph = min(hauteur - 4f, l.height + 14f)
        val x0 = (largeur - pw) / 2f
        val y0 = (hauteur - ph) / 2f
        val rayon = min(16f, ph / 2f)
        val cadre = RectF(x0, y0, x0 + pw, y0 + ph)
        val fond = Paint(Paint.ANTI_ALIAS_FLAG)
        fond.shader = if (prochaine) {
            LinearGradient(0f, y0, 0f, y0 + ph, Color.argb(240, 33, 56, 115), Color.argb(240, 18, 31, 71), Shader.TileMode.CLAMP)
        } else {
            LinearGradient(0f, y0, 0f, y0 + ph, Color.argb(158, 20, 28, 51), Color.argb(158, 13, 18, 36), Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(cadre, rayon, rayon, fond)
        val bord = Paint(Paint.ANTI_ALIAS_FLAG)
        bord.style = Paint.Style.STROKE
        bord.strokeWidth = 1.6f
        bord.color = Color.argb(if (prochaine) 89 else 46, 255, 255, 255)
        c.drawRoundRect(cadre, rayon, rayon, bord)
        c.save()
        c.translate((largeur - largeurTexte) / 2f, (hauteur - l.height) / 2f)
        l.draw(c)
        c.restore()
        return if (enJpeg) jpeg(b) else png(b)
    }

    // ------------------------------------------------------------------ écran « Destination » (V49)

    /** Les couleurs de l'écran Destination, de jour (clair, comme le scooter) et de nuit (sombre). */
    private class Teintes(
        val centre: Int,
        val bord: Int,
        val texte: Int,
        val doux: Int,
        val accent: Int,
        val piste: Int,
        val pastille: Int,
        val filet: Int,
    )

    private val JOUR = Teintes(
        centre = Color.rgb(247, 248, 253), bord = Color.rgb(200, 207, 229), texte = Color.rgb(20, 30, 62),
        doux = Color.rgb(92, 104, 138), accent = Color.rgb(28, 108, 240), piste = Color.argb(33, 28, 108, 240),
        pastille = Color.rgb(26, 42, 88), filet = Color.argb(41, 20, 30, 62),
    )
    private val NUIT = Teintes(
        centre = Color.rgb(36, 48, 84), bord = Color.rgb(9, 13, 27), texte = Color.WHITE,
        doux = Color.rgb(160, 174, 204), accent = Color.rgb(80, 205, 255), piste = Color.argb(26, 255, 255, 255),
        pastille = Color.argb(28, 255, 255, 255), filet = Color.argb(41, 255, 255, 255),
    )
    private val CYAN = Color.rgb(89, 224, 255)
    private val BLEU_VIF = Color.rgb(23, 107, 250)
    private val MOYENNE: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    /**
     * V49 : l'écran « Destination » : « DESTINATION » et un drapeau, la grande heure d'arrivée, puis quatre pastilles
     * (temps restant, distance, météo, batterie du téléphone) avec leur valeur ; autour, un anneau qui se remplit à
     * mesure que l'on approche. Clair le jour, sombre la nuit.
     */
    fun resume(r: Guidage.Resume): ByteArray {
        val t = if (r.nuit) NUIT else JOUR
        val b = Bitmap.createBitmap(ECRAN, ECRAN, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        // Comme l'appli d'origine : un disque (l'écran du scooter est rond), noir autour.
        c.drawColor(Color.BLACK)
        val rond = Path()
        rond.addCircle(ECRAN / 2f, ECRAN / 2f, ECRAN / 2f, Path.Direction.CW)
        c.clipPath(rond)
        val fond = Paint()
        fond.shader = RadialGradient(240f, 150f, 360f, t.centre, t.bord, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, ECRAN.toFloat(), ECRAN.toFloat(), fond)

        // Anneau d'avancement : part du haut, dans le sens des aiguilles d'une montre.
        val anneau = Paint(Paint.ANTI_ALIAS_FLAG)
        anneau.style = Paint.Style.STROKE
        anneau.strokeWidth = 10f
        anneau.strokeCap = Paint.Cap.ROUND
        anneau.color = t.piste
        c.drawCircle(240f, 240f, 222f, anneau)
        val avancement = r.avancement
        if (avancement != null) {
            if (avancement > 0) {
                anneau.color = Color.WHITE
                anneau.shader = LinearGradient(18f, 18f, 462f, 462f, CYAN, BLEU_VIF, Shader.TileMode.CLAMP)
                c.drawArc(RectF(18f, 18f, 462f, 462f), -90f, 360f * avancement / 100f, false, anneau)
            }
            val angle = Math.toRadians(-90.0 + 360.0 * avancement / 100.0)
            val kx = 240f + 222f * cos(angle).toFloat()
            val ky = 240f + 222f * sin(angle).toFloat()
            val bouton = Paint(Paint.ANTI_ALIAS_FLAG)
            bouton.color = Color.WHITE
            c.drawCircle(kx, ky, 10f, bouton)
            bouton.style = Paint.Style.STROKE
            bouton.strokeWidth = 4f
            bouton.color = BLEU_VIF
            c.drawCircle(kx, ky, 8f, bouton)
        }

        // En-tête : drapeau et « DESTINATION » en lettres espacées.
        val entete = Paint(Paint.ANTI_ALIAS_FLAG)
        entete.color = t.accent
        entete.textSize = 19f
        entete.typeface = MOYENNE
        entete.letterSpacing = 0.16f
        val mot = "DESTINATION"
        val xMot = 240f - entete.measureText(mot) / 2f + 13f
        c.drawText(mot, xMot, 118f, entete)
        drapeau(c, xMot - 31f, 111f, t.accent)

        // La grande heure d'arrivée.
        val heure = Paint(Paint.ANTI_ALIAS_FLAG)
        heure.typeface = Typeface.DEFAULT_BOLD
        heure.textAlign = Paint.Align.CENTER
        heure.textSize = 100f
        heure.color = if (r.arrivee != null) t.texte else t.doux
        val texteHeure = r.arrivee ?: "--:--"
        while (heure.measureText(texteHeure) > 330f && heure.textSize > 40f) heure.textSize -= 2f
        c.drawText(texteHeure, 240f, 216f, heure)
        val sous = Paint(Paint.ANTI_ALIAS_FLAG)
        sous.textAlign = Paint.Align.CENTER
        sous.textSize = 21f
        sous.color = t.doux
        c.drawText("arrivée prévue", 240f, 248f, sous)
        val filet = Paint(Paint.ANTI_ALIAS_FLAG)
        filet.color = t.filet
        filet.strokeWidth = 1.5f
        c.drawLine(170f, 262f, 310f, 262f, filet)

        // Quatre pastilles et leurs valeurs.
        val xs = floatArrayOf(98f, 192f, 288f, 382f)
        val yp = 304f
        val pastille = Paint(Paint.ANTI_ALIAS_FLAG)
        pastille.color = t.pastille
        for (x in xs) c.drawCircle(x, yp, 23f, pastille)
        horloge(c, xs[0], yp, 11f)
        route(c, xs[1], yp, 11f)
        c.save()
        c.translate(xs[2] - 18f, yp - 18f)
        c.scale(0.36f, 0.36f)
        DessinCiel.dessiner(c, r.ciel ?: Meteo.CIEL_INCONNU, !r.nuit, Paint(Paint.ANTI_ALIAS_FLAG))
        c.restore()
        batterie(c, xs[3], yp, r.batterie)
        val valeurs = listOf(r.duree, r.distance, r.temperature, r.batterie?.let { "$it %" })
        for (k in 0..3) valeur(c, valeurs[k] ?: "–", xs[k], 360f, 88f, t)

        // V46 : compressé presque comme l'appli d'origine (qualité 35) : plus léger, il passe plus vite.
        return jpeg(b, 40)
    }

    /** Une valeur centrée en x : chiffres en gras, unités plus petites (« 12 min », « 1 h 05 », « 6,4 km »). */
    private fun valeur(c: Canvas, texte: String, x: Float, y: Float, largeurMax: Float, t: Teintes) {
        val gras = Paint(Paint.ANTI_ALIAS_FLAG)
        gras.typeface = Typeface.DEFAULT_BOLD
        gras.color = t.texte
        val petit = Paint(Paint.ANTI_ALIAS_FLAG)
        petit.typeface = MOYENNE
        petit.color = t.doux
        val morceaux = Guidage.morceauxValeur(texte)
        var echelle = 1f
        var largeur = 0f
        while (true) {
            gras.textSize = 27f * echelle
            petit.textSize = 18f * echelle
            largeur = morceaux.sumOf { (m, chiffre) -> (if (chiffre) gras else petit).measureText(m).toDouble() }.toFloat()
            if (largeur <= largeurMax || echelle <= 0.6f) break
            echelle -= 0.05f
        }
        var xm = x - largeur / 2f
        for ((m, chiffre) in morceaux) {
            val p = if (chiffre) gras else petit
            c.drawText(m, xm, y, p)
            xm += p.measureText(m)
        }
    }

    /** Petit drapeau à damier : mât en (x, y ± 10), 4 x 3 cases. */
    private fun drapeau(c: Canvas, x: Float, y: Float, couleur: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = couleur
        p.strokeWidth = 2.6f
        c.drawLine(x, y + 10f, x, y - 10f, p)
        for (i in 0 until 4) for (j in 0 until 3) {
            p.alpha = if ((i + j) % 2 == 0) 255 else 64
            val gauche = x + 1.6f + i * 4.4f
            val haut = y - 10f + j * 4f
            c.drawRect(gauche, haut, gauche + 4.4f, haut + 4f, p)
        }
    }

    private fun trait(): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.6f
        p.strokeCap = Paint.Cap.ROUND
        p.color = Color.WHITE
        return p
    }

    /** Horloge (temps restant). */
    private fun horloge(c: Canvas, x: Float, y: Float, r: Float) {
        val p = trait()
        c.drawCircle(x, y, r, p)
        c.drawLine(x, y, x, y - r * 0.6f, p)
        c.drawLine(x, y, x + r * 0.45f, y + r * 0.2f, p)
    }

    /** Route qui file vers l'horizon (distance restante). */
    private fun route(c: Canvas, x: Float, y: Float, r: Float) {
        val p = trait()
        c.drawLine(x - r * 0.95f, y + r, x - r * 0.25f, y - r, p)
        c.drawLine(x + r * 0.95f, y + r, x + r * 0.25f, y - r, p)
        p.strokeWidth = 2.2f
        c.drawLine(x, y - r + 2 * r * 0.15f, x, y - r + 2 * r * 0.45f, p)
        c.drawLine(x, y - r + 2 * r * 0.62f, x, y - r + 2 * r * 0.92f, p)
    }

    /** Pile (batterie du téléphone), remplie selon le niveau : verte, orange sous 40 %, rouge sous 20 %. */
    private fun batterie(c: Canvas, x: Float, y: Float, niveau: Int?) {
        val w = 26f
        val h = 14f
        val x0 = x - w / 2f - 1.5f
        val y0 = y - h / 2f
        val p = trait()
        p.strokeWidth = 2.2f
        c.drawRoundRect(RectF(x0, y0, x0 + w, y0 + h), 3f, 3f, p)
        p.style = Paint.Style.FILL
        c.drawRect(x0 + w + 1f, y - 3.5f, x0 + w + 4f, y + 3.5f, p)
        if (niveau != null) {
            p.color = when {
                niveau >= 40 -> Color.rgb(52, 211, 153)
                niveau >= 20 -> Color.rgb(251, 191, 36)
                else -> Color.rgb(244, 63, 94)
            }
            c.drawRect(x0 + 3f, y0 + 3f, x0 + 3f + (w - 6f) * niveau.coerceIn(0, 100) / 100f, y0 + h - 3f, p)
        }
    }
}
