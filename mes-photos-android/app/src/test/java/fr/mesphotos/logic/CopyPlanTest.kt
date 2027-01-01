package fr.mesphotos.logic

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CopyPlanTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(path: String) = File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText("x") }

    @Test
    fun aFolderKeepsItsSubfoldersAndEveryKindOfFile() {
        file("Vacances/photo.jpg")
        file("Vacances/Lac/film.mp4")
        file("Vacances/Lac/billet.pdf")
        file("Vacances/.cache/mini.jpg")
        file("Vacances/.nomedia")
        val alone = file("seule.jpg")
        val plan = CopyPlan.of(listOf(File(tmp.root, "Vacances"), alone))
        assertEquals(
            listOf("Vacances/Lac/billet.pdf", "Vacances/Lac/film.mp4", "Vacances/photo.jpg", "seule.jpg"),
            plan.map { (it.dirs + it.file.name).joinToString("/") },
        )
    }
}
