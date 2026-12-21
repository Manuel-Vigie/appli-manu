package fr.kymco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SMS, appels, notifications d'applis : octets envoyés (calculés à part en Python), textes coupés, doublons, suivi d'un appel. */
class MessagesTest {

    // ---------------------------------------------------------------- Octets

    @Test
    fun smsExpediteurPuisMessage() {
        assertEquals("050045737361690700426F6E6A6F7572", Protocol.hex(Protocol.sms("Essai", "Bonjour")))
        assertEquals(
            "A55A1402000010000000050045737361690700426F6E6A6F7572",
            Protocol.hex(Protocol.buildCommand(Protocol.CMD_SMS, Protocol.ATTR_WRITE, Protocol.sms("Essai", "Bonjour"))),
        )
    }

    @Test
    fun etatAppelUnOctetPuisLeNom() {
        assertEquals("0105004D61726965", Protocol.hex(Protocol.etatAppel(Protocol.APPEL_ENTRANT, "Marie")))
        // La longueur compte les octets, pas les lettres : « Hélène » = 8 octets.
        assertEquals("03080048C3A96CC3A86E65", Protocol.hex(Protocol.etatAppel(Protocol.APPEL_MANQUE, "Hélène")))
        assertEquals("020000", Protocol.hex(Protocol.etatAppel(Protocol.APPEL_FIN_SONNERIE, "")))
    }

    @Test
    fun lectureDeLEtatSansDonnees() {
        assertEquals(
            "A55A2201000000000000",
            Protocol.hex(Protocol.buildCommand(Protocol.CMD_GET_LATEST_STATUS, Protocol.ATTR_READ)),
        )
    }

    // ---------------------------------------------------------------- Textes

    @Test
    fun coupeSansCasserUnCaractere() {
        assertEquals("abc", Messages.couper("  abc \n", 10))
        assertEquals("abcd…", Messages.couper("abcdefghij", 5))
        assertEquals("a b", Messages.couper("a\nb", 10))
        // les lignes sont gardées, les lignes vides et les espaces autour sont retirés
        assertEquals("a\nb", Messages.couperLignes(" a \r\n\n b ", 10))
        assertEquals("ab\ncd…", Messages.couperLignes("ab\ncdefgh", 6))
        // Un caractère « double » (émoji) n'est pas coupé en deux.
        val coupe = Messages.couper("ab\uD83D\uDE00cd", 4)
        assertTrue(coupe.endsWith("…"))
        assertFalse(Character.isHighSurrogate(coupe[coupe.length - 2]))
    }

    @Test
    fun texteDeNotificationCommeLAppliDOrigine() {
        assertEquals("Marie: Salut", Messages.texteNotification("Marie", "Salut", null))
        assertEquals("Salut", Messages.texteNotification(null, "Salut", null))
        assertEquals("Marie: un deux", Messages.texteNotification("Marie", "", listOf("un", "", "deux")))
        assertEquals("", Messages.texteNotification("Marie", null, null))
        assertEquals(Messages.MAX_TEXTE, Messages.texteNotification("A", "x".repeat(500), null).length)
    }

    @Test
    fun identifiantDAppli() {
        assertEquals("com.whatsapp", Messages.identifiantAppli("com.whatsapp", "msg"))
        assertEquals("chat", Messages.identifiantAppli("org.autre.messagerie", "msg"))
        assertEquals("chat", Messages.identifiantAppli("org.autre.reseau", "social"))
        assertEquals("email", Messages.identifiantAppli("com.google.android.gm", "email"))
        assertEquals("org.exemple.appli", Messages.identifiantAppli("org.exemple.appli", null))
    }

    @Test
    fun smsPrepare() {
        val s = Messages.sms("Marie", "Coucou", false)
        assertEquals("Marie", s.expediteur)
        assertEquals("Coucou", s.message)
        assertEquals("SMS", Messages.sms(null, "x", false).expediteur)
        assertEquals("Nouveau message", Messages.sms("Marie", "Secret", true).message)
        assertEquals("Marie", Messages.sms("Marie", "Secret", true).expediteur)
    }

    @Test
    fun appelantNomPuisNumeroPuisInconnu() {
        assertEquals("Marie", Messages.appelant("Marie", "0612345678"))
        assertEquals("0612345678", Messages.appelant(null, "0612345678"))
        assertEquals("0612345678", Messages.appelant("  ", "0612345678"))
        assertEquals("Numéro inconnu", Messages.appelant(null, null))
    }

    @Test
    fun doublonsDansLaFenetre() {
        val d = Messages.Doublons(8000)
        assertFalse(d.deja("a", 1000))
        assertTrue(d.deja("a", 5000))
        assertFalse(d.deja("b", 6000))
        assertFalse(d.deja("a", 7000))
        assertTrue(d.deja("a", 14000))
        assertFalse(d.deja("a", 23000))
    }

    // ---------------------------------------------------------------- Suivi d'un appel

    @Test
    fun appelAvecNumeroPuisDecroche() {
        val s = SuiviAppels()
        val a = s.etat(SuiviAppels.Etat.SONNE, "0612345678")
        assertEquals(1, a.size)
        assertEquals(Protocol.APPEL_ENTRANT, a[0].statut)
        assertEquals("0612345678", a[0].numero)
        // Le même message répété ne ré-annonce pas.
        assertTrue(s.etat(SuiviAppels.Etat.SONNE, "0612345678").isEmpty())
        val b = s.etat(SuiviAppels.Etat.DECROCHE, null)
        assertEquals(listOf(Protocol.APPEL_FIN_SONNERIE), b.map { it.statut })
        // Fin de la conversation : rien de plus.
        assertTrue(s.etat(SuiviAppels.Etat.LIBRE, null).isEmpty())
    }

    @Test
    fun appelManque() {
        val s = SuiviAppels()
        s.etat(SuiviAppels.Etat.SONNE, "0612345678")
        val fin = s.etat(SuiviAppels.Etat.LIBRE, null)
        assertEquals(listOf(Protocol.APPEL_MANQUE), fin.map { it.statut })
        assertEquals("0612345678", fin[0].numero)
        // Après la fin, tout repart de zéro.
        assertEquals(1, s.etat(SuiviAppels.Etat.SONNE, "0700000000").size)
    }

    @Test
    fun numeroQuiArriveEnRetard() {
        val s = SuiviAppels()
        assertTrue(s.etat(SuiviAppels.Etat.SONNE, null).isEmpty())
        val a = s.etat(SuiviAppels.Etat.SONNE, "0612345678")
        assertEquals(1, a.size)
        assertEquals("0612345678", a[0].numero)
        assertNull(s.numeroManquant())
    }

    @Test
    fun numeroJamaisFourni() {
        val s = SuiviAppels()
        assertTrue(s.etat(SuiviAppels.Etat.SONNE, null).isEmpty())
        val a = s.numeroManquant()
        assertEquals(Protocol.APPEL_ENTRANT, a?.statut)
        assertNull(a?.numero)
        assertNull(s.numeroManquant())
        assertEquals(listOf(Protocol.APPEL_MANQUE), s.etat(SuiviAppels.Etat.LIBRE, null).map { it.statut })
    }

    @Test
    fun appelSortantNeDitRien() {
        val s = SuiviAppels()
        assertTrue(s.etat(SuiviAppels.Etat.DECROCHE, null).isEmpty())
        assertTrue(s.etat(SuiviAppels.Etat.LIBRE, null).isEmpty())
    }

    @Test
    fun decrocheAvantLeNumeroNeDitRienDeTravers() {
        val s = SuiviAppels()
        assertTrue(s.etat(SuiviAppels.Etat.SONNE, null).isEmpty())
        assertTrue(s.etat(SuiviAppels.Etat.DECROCHE, null).isEmpty())
        assertNull(s.numeroManquant())
        assertTrue(s.etat(SuiviAppels.Etat.LIBRE, null).isEmpty())
    }

    @Test
    fun leTexteEssaiContientSixLignesEtCinqSeparateursDifferents() {
        val texte = Messages.texteEssaiLignes()
        for (lettre in "ABCDEF") assertTrue(texte.contains("Ligne " + lettre))
        assertEquals(5, Messages.SEPARATEURS_ESSAI.toSet().size)
        assertTrue(texte.contains("Ligne A\nLigne B\r\nLigne C\rLigne D\u2028Ligne E\u2029Ligne F"))
    }

    @Test
    fun lePartageDeLaDernierePlaceDonneUnLienDeCarte() {
        assertEquals(
            "Dernière place connue de mon scooter (21/12/2026 à 12:30) : https://maps.google.com/?q=43.529700,5.447400",
            Messages.textePartagePosition("43.529700,5.447400", "21/12/2026 à 12:30"),
        )
    }
}
