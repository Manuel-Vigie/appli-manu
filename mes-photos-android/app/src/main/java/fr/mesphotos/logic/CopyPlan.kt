package fr.mesphotos.logic

import java.io.File

/** Ce qu'il faut copier sur la clé USB : chaque fichier, avec les dossiers à recréer au-dessus de lui. */
object CopyPlan {

    class Item(val dirs: List<String>, val file: File)

    /**
     * Les fichiers choisis vont à la racine ; un dossier choisi est recopié tel quel, avec ses sous-dossiers et
     * tout ce qu'il contient (photos, vidéos et autres fichiers). Les fichiers et dossiers cachés sont laissés.
     */
    fun of(chosen: List<File>): List<Item> {
        val result = ArrayList<Item>()
        fun walk(dir: File, dirs: List<String>) {
            if (dirs.size > 12) return
            for (child in (dir.listFiles() ?: return).sortedBy { it.name.lowercase() }) {
                if (child.name.startsWith(".")) continue
                if (child.isDirectory) walk(child, dirs + child.name)
                else if (child.isFile) result += Item(dirs, child)
            }
        }
        for (entry in chosen) {
            if (entry.isDirectory) walk(entry, listOf(entry.name))
            else if (entry.isFile) result += Item(emptyList(), entry)
        }
        return result
    }
}
