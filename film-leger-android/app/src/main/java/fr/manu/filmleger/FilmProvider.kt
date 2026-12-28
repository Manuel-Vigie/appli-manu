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

/** Donne aux autres applis le droit de lire un film du dossier de l'appli, et lui seul. */
class FilmProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = TYPE

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Lecture seule")
        return ParcelFileDescriptor.open(fichier(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val taille = fichier(uri).length()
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

    companion object {
        const val TYPE = "video/mp4"

        fun pourFichier(f: File): Uri =
            Uri.Builder().scheme("content").authority("fr.manu.filmleger.films").appendPath("film").appendPath(f.name).build()
    }
}
