package fr.manu.filmleger

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import fr.manu.filmleger.moteur.Dossier
import java.io.File
import java.io.FileNotFoundException

/**
 * Présente les films à WhatsApp comme de simples fichiers, et non comme des vidéos :
 * WhatsApp doit les envoyer en « document », sans les recompresser.
 */
class FilmProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = TYPE_DOCUMENT

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Lecture seule")
        if (uri.pathSegments.firstOrNull() == ORIGINAL) {
            val source = original ?: throw FileNotFoundException()
            return context!!.contentResolver.openFileDescriptor(source.uri, "r") ?: throw FileNotFoundException()
        }
        return ParcelFileDescriptor.open(fichier(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val taille = if (uri.pathSegments.firstOrNull() == ORIGINAL) original?.taille ?: 0L else fichier(uri).length()
        val colonnes = (projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
            .filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
        return MatrixCursor(colonnes.toTypedArray(), 1).apply {
            addRow(colonnes.map { if (it == OpenableColumns.SIZE) taille else uri.lastPathSegment })
        }
    }

    /** Uniquement les fichiers directement dans le dossier de l'appli. */
    private fun fichier(uri: Uri): File {
        val nom = uri.lastPathSegment ?: throw FileNotFoundException()
        val f = File(Dossier.films(), nom)
        if (nom.contains('/') || nom == ".." || !f.isFile) throw FileNotFoundException(nom)
        return f
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = throw UnsupportedOperationException()

    class Original(val uri: Uri, val nom: String, val taille: Long)

    companion object {
        const val TYPE_DOCUMENT = "application/octet-stream"
        private const val ORIGINAL = "original"
        private const val FILM = "film"

        /** Film d'origine envoyé tel quel (un seul à la fois). */
        @Volatile
        private var original: Original? = null

        private fun base(genre: String, nom: String): Uri =
            Uri.Builder().scheme("content").authority("fr.manu.filmleger.films").appendPath(genre).appendPath(nom).build()

        fun pourFichier(f: File): Uri = base(FILM, f.name)

        fun pourOriginal(uri: Uri, nom: String, taille: Long): Uri {
            original = Original(uri, nom, taille)
            return base(ORIGINAL, nom)
        }
    }
}
