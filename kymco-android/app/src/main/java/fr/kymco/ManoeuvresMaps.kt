package fr.kymco

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Build

/**
 * V46 : reconnaît le dessin de manœuvre de la notification de Google Maps (flèche, rond-point…) en le comparant aux
 * dessins « maneuver_… » de l'appli Google Maps elle-même, lus dans ses ressources. On sait alors quelle manœuvre il
 * montre : le scooter reçoit le bon symbole, et le journal et l'écran de l'appli disent « rond-point, sortie à droite ».
 * Les dessins de référence sont préparés une fois par version de Google Maps. Si rien n'est reconnu, rien ne change :
 * le scooter montre toujours le dessin de Google Maps lui-même.
 */
object ManoeuvresMaps {
    @Volatile private var references: List<Pair<String, ByteArray>>? = null
    @Volatile private var versionMaps = Long.MIN_VALUE

    /** Nombre de dessins de référence trouvés dans Google Maps (0 : impossible de les lire). */
    fun nombreReferences(ctx: Context): Int = references(ctx).size

    private fun versionDeMaps(ctx: Context): Long? = try {
        val info = ctx.packageManager.getPackageInfo(Guidage.PAQUET_GOOGLE_MAPS, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    } catch (e: Exception) {
        null
    }

    @Synchronized
    @SuppressLint("DiscouragedApi")
    private fun references(ctx: Context): List<Pair<String, ByteArray>> {
        val v = versionDeMaps(ctx) ?: return emptyList()
        references?.let { if (v == versionMaps) return it }
        val liste = try {
            val maps = ctx.createPackageContext(Guidage.PAQUET_GOOGLE_MAPS, 0)
            Guidage.NOMS_MANOEUVRES.mapNotNull { nom ->
                try {
                    val id = maps.resources.getIdentifier(nom, "drawable", Guidage.PAQUET_GOOGLE_MAPS)
                    if (id == 0) return@mapNotNull null
                    // Avec le thème de Google Maps si possible, sinon sans thème.
                    val d = (try { maps.getDrawable(id) } catch (t: Throwable) { null })
                        ?: (try { maps.resources.getDrawable(id, null) } catch (t: Throwable) { null })
                        ?: return@mapNotNull null
                    val (px, largeur) = GuidageDessin.alpha(d) ?: return@mapNotNull null
                    Guidage.formeNormalisee(px, largeur)?.let { nom to it }
                } catch (t: Throwable) {
                    null
                }
            }
        } catch (t: Throwable) {
            emptyList()
        }
        references = liste
        versionMaps = v
        return liste
    }

    /** Le nom du dessin de Google Maps que montre `dessin`, ou null s'il n'est pas reconnu. */
    fun reconnaitre(ctx: Context, dessin: Drawable): String? {
        val refs = references(ctx)
        if (refs.isEmpty()) return null
        return try {
            val (px, largeur) = GuidageDessin.alpha(dessin) ?: return null
            val forme = Guidage.formeNormalisee(px, largeur) ?: return null
            Guidage.reconnaitre(forme, refs)
        } catch (t: Throwable) {
            null
        }
    }
}
