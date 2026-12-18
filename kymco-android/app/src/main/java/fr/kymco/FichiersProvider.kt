package fr.kymco

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Permet de partager un fichier (le GPX d'un trajet) avec une autre appli, sans bibliothèque :
 * seuls les fichiers du dossier « partage » du cache de l'appli sont accessibles, en lecture.
 */
class FichiersProvider : ContentProvider() {

    companion object {
        const val AUTORITE = "fr.kymco.cv3.fichiers"
    }

    private fun fichier(uri: Uri): File? {
        val nom = uri.lastPathSegment ?: return null
        val ctx = context ?: return null
        val f = File(File(ctx.cacheDir, "partage"), nom)
        return if (f.isFile) f else null
    }

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val f = fichier(uri) ?: return null
        val c = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
        c.addRow(arrayOf<Any>(f.name, f.length()))
        return c
    }

    override fun getType(uri: Uri): String? = "application/gpx+xml"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val f = fichier(uri) ?: throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
