package fr.manu.filmleger.moteur

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

/**
 * Met un film dans un .zip, sans le compresser : WhatsApp l'envoie alors directement et n'y touche pas.
 * Le film est rangé tel quel dans le zip, donc c'est aussi rapide qu'une copie.
 */
object Paquet {
    private const val GARDER_MS = 6 * 3600_000L

    fun dossier(context: Context): File = File(context.externalCacheDir ?: context.cacheDir, "envois")

    /** Zip prêt à envoyer. Celui du même film est réutilisé s'il est encore là (envoi à plusieurs contacts). */
    suspend fun preparer(context: Context, source: Uri, nom: String, taille: Long, avance: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dossier = dossier(context).apply { mkdirs() }
            val zip = File(dossier, nom.substringBeforeLast('.') + ".zip")
            if (zip.isFile && taille > 0 && zip.length() == taille + surplus(nom)) {
                zip.setLastModified(System.currentTimeMillis())
                return@withContext zip
            }
            // WhatsApp peut encore lire les zips récents : seuls les vieux sont effacés.
            dossier.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - GARDER_MS }?.forEach { it.delete() }
            val libre = dossier.usableSpace
            if (libre < taille + 100_000_000L) throw PlusDePlace(taille + 100_000_000L - libre)

            val partiel = File(dossier, "${System.nanoTime()}.partiel")
            try {
                val flux = context.contentResolver.openInputStream(source) ?: error("Film inaccessible")
                flux.use { ecrire(it, nom, partiel) { lus -> ensureActive(); if (taille > 0) avance((lus.toFloat() / taille).coerceAtMost(1f)) } }
                zip.delete()
                if (!partiel.renameTo(zip)) error("Impossible de nommer le zip")
                zip
            } finally {
                partiel.delete()
            }
        }

    /** Octets ajoutés autour du film. */
    fun surplus(nom: String): Long = 30L + 46 + 22 + 2 * nom.toByteArray().size

    /** Écrit un zip d'un seul fichier, non compressé. Taille et contrôle sont complétés à la fin : une seule lecture suffit. */
    fun ecrire(source: InputStream, nom: String, sortie: File, suivi: (Long) -> Unit) {
        val nomOctets = nom.toByteArray()
        RandomAccessFile(sortie, "rw").use { f ->
            f.setLength(0)
            f.write(entete(nomOctets, 0, 0))
            val crc = CRC32()
            val tampon = ByteArray(1 shl 20)
            var lus = 0L
            while (true) {
                val n = source.read(tampon)
                if (n < 0) break
                f.write(tampon, 0, n)
                crc.update(tampon, 0, n)
                lus += n
                suivi(lus)
            }
            require(lus < 0xFFFFFFFFL) { "Film trop gros pour un zip simple" }
            val debutSommaire = 30L + nomOctets.size + lus
            f.write(sommaire(nomOctets, crc.value, lus, debutSommaire))
            f.seek(0)
            f.write(entete(nomOctets, crc.value, lus))
        }
    }

    private const val VERSION: Short = 20
    private const val NOM_UTF8: Short = 0x0800
    private const val DATE: Short = 0x5D9C // 28/12/2026 : sans importance, mais un zip doit en porter une.

    private fun tampon(taille: Int) = ByteBuffer.allocate(taille).order(ByteOrder.LITTLE_ENDIAN)

    private fun ByteBuffer.fiche(nom: ByteArray, crc: Long, taille: Long) = putShort(VERSION).putShort(NOM_UTF8)
        .putShort(0).putShort(0).putShort(DATE)
        .putInt(crc.toInt()).putInt(taille.toInt()).putInt(taille.toInt())
        .putShort(nom.size.toShort()).putShort(0)

    private fun entete(nom: ByteArray, crc: Long, taille: Long): ByteArray =
        tampon(30 + nom.size).putInt(0x04034b50).fiche(nom, crc, taille).put(nom).array()

    private fun sommaire(nom: ByteArray, crc: Long, taille: Long, debut: Long): ByteArray =
        tampon(46 + nom.size + 22)
            .putInt(0x02014b50).putShort(VERSION).fiche(nom, crc, taille)
            .putShort(0).putShort(0).putShort(0).putInt(0).putInt(0).put(nom)
            .putInt(0x06054b50).putShort(0).putShort(0).putShort(1).putShort(1)
            .putInt(46 + nom.size).putInt(debut.toInt()).putShort(0)
            .array()
}
