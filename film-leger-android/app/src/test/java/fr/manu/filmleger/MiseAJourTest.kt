package fr.manu.filmleger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiseAJourTest {
    @Test
    fun ignoreLesAutresApplis() {
        val json = """[
          {"tag_name":"mes-photos-v9.0.0","assets":[{"name":"MesPhotos.apk","browser_download_url":"x"}]},
          {"tag_name":"film-leger-v1.2.0","assets":[{"name":"FilmLeger.apk","browser_download_url":"b"}]},
          {"tag_name":"film-leger-v1.10.0","assets":[{"name":"FilmLeger.apk","browser_download_url":"c"}]}]"""
        assertEquals(MiseAJour.Version("1.10.0", "c"), MiseAJour.lire(json))
        assertEquals(null, MiseAJour.lire("[]"))
    }

    @Test
    fun comparaison() {
        assertTrue(MiseAJour.plusRecente("1.10.0", "1.9.0"))
        assertFalse(MiseAJour.plusRecente("1.0.0", "1.0.0"))
    }
}
