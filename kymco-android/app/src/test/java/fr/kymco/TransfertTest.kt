package fr.kymco

import java.io.File
import java.security.MessageDigest
import java.util.zip.CRC32
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Teste l'envoi d'une page : formats des messages, garde-fous (météo seulement), déroulement étape par étape. */
class TransfertTest {

    // ------------------------------------------------------------------------------ Outils

    private fun md5(b: ByteArray): String {
        val d = MessageDigest.getInstance("MD5").digest(b)
        val sb = StringBuilder()
        for (x in d) sb.append(String.format("%02x", x.toInt() and 0xFF))
        return sb.toString()
    }

    private fun fichier(contenu: ByteArray, ext: String): FichierCreation = FichierCreation(md5(contenu) + "." + ext, contenu)

    private fun octets(n: Int, graine: Int): ByteArray {
        val b = ByteArray(n)
        for (i in 0 until n) b[i] = ((i * 31 + graine) and 0xFF).toByte()
        return b
    }

    private fun cfg(images: List<FichierCreation>, widget: String = "BackgroundWidget"): FichierCreation {
        val liste = images.joinToString(",") { "\"" + it.nom + "\"" }
        val texte = "{\"files\":[" + liste + "],\"configuration\":{\"widgets\":[{\"name\":\"" + widget + "\",\"images\":[" + liste + "]}]}}"
        return fichier(texte.toByteArray(Charsets.UTF_8), "cfg")
    }

    /** Petite création : deux images (une de 30 000 octets, donc 3 morceaux) et la configuration. */
    private fun petiteCreation(): Creation {
        val a = fichier(octets(30_000, 1), "png")
        val b = fichier(octets(500, 2), "jpg")
        return Creation.creer(listOf(cfg(listOf(a, b)), a, b))!!
    }

    private fun u16(b: ByteArray, i: Int) = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
    private fun s32(b: ByteArray, i: Int) = u16(b, i) or (u16(b, i + 2) shl 16)

    // ------------------------------------------------------------------------------ Messages

    @Test
    fun negociationDebutALeBonFormat() {
        val id = "0123456789abcdef0123456789abcdef"
        val m = Transfert.negociation(7, Transfert.Attribut.DEBUT, 0x12345, id)
        assertEquals(27, m.size)
        assertEquals(7, u16(m, 0))
        assertEquals(2, u16(m, 2))          // type : fichier
        assertEquals(0x0300, u16(m, 4))     // emplacement : météo, toujours
        assertEquals(0x12345, s32(m, 6))
        assertEquals(1, m[10].toInt())      // attribut : début
        assertEquals("0123456789abcdef0123456789abcdef", Protocol.hex(m.copyOfRange(11, 27)).replace(" ", "").lowercase())
    }

    @Test
    fun negociationSupprimerAVideEtTailleZero() {
        val m = Transfert.negociation(3, Transfert.Attribut.SUPPRIMER, 0, "")
        assertEquals(27, m.size)
        assertEquals(0x0300, u16(m, 4))
        assertEquals(0, s32(m, 6))
        assertEquals(4, m[10].toInt())
        for (i in 11 until 27) assertEquals(0, m[i].toInt())
    }

    @Test
    fun empreinteIncorrecteEstRefusee() {
        for (mauvais in listOf("abc", "zz23456789abcdef0123456789abcdef", "0123456789abcdef0123456789abcdef00")) {
            try {
                Transfert.negociation(1, Transfert.Attribut.DEBUT, 1, mauvais)
                fail("devait refuser : " + mauvais)
            } catch (e: IllegalArgumentException) {
                // attendu
            }
        }
    }

    @Test
    fun gardeFousEmplacementEtAttributs() {
        assertEquals(0x0300, Transfert.EMPLACEMENT_METEO)
        // Jamais de remise à zéro (5) : seuls 1, 2, 3, 4 et 6 existent.
        assertEquals(listOf(1, 2, 3, 4, 6), Transfert.Attribut.values().map { it.code })
        assertEquals(listOf(1, 2), Transfert.Operation.values().map { it.code })
        // Quelle que soit la négociation, l'emplacement envoyé est celui de la météo (jamais 0x0800 « firmware »).
        for (a in Transfert.Attribut.values()) {
            val m = Transfert.negociation(1, a, 10, "")
            assertEquals(0x0300, u16(m, 4))
        }
    }

    @Test
    fun controleALeBonFormat() {
        val f = fichier(octets(100, 5), "png")
        val m = Transfert.controle(9, Transfert.Operation.ENVOYER, 4, f)
        assertEquals(32 + f.nom.length, m.size)
        assertEquals(9, u16(m, 0))
        assertEquals(1, u16(m, 2))
        assertEquals(4, u16(m, 4))
        assertEquals(f.md5, Protocol.hex(m.copyOfRange(6, 22)).replace(" ", "").lowercase())
        val crc = CRC32()
        crc.update(f.octets, 0, f.octets.size)
        assertEquals(crc.value.toInt(), s32(m, 22))
        assertEquals(100, s32(m, 26))
        assertEquals(f.nom.length, u16(m, 30))
        assertEquals(f.nom, String(m, 32, f.nom.length, Charsets.US_ASCII))
        assertEquals(2, Transfert.controle(9, Transfert.Operation.TERMINER, 4, f)[2].toInt())
    }

    @Test
    fun laSommeDeControleDesPagesEstCelleDuScooter() {
        // Taille non multiple de 4 : CRC32 du fichier complété par des zéros (comme les flèches du guidage, V38).
        val f = fichier(octets(101, 3), "png")
        val m = Transfert.controle(9, Transfert.Operation.TERMINER, 4, f)
        val crc = CRC32()
        crc.update(f.octets + ByteArray(3))
        assertEquals(crc.value.toInt(), s32(m, 22))
        assertEquals(101, s32(m, 26))
        assertEquals(Guidage.crcScooter(f.octets), f.crc32)
    }

    @Test
    fun donneesALeBonFormatEtTientDansUnPaquet() {
        val f = fichier(octets(20_000, 7), "png")
        val m = Transfert.donnees(5, 2, f, 100, 400)
        assertEquals(306, m.size)
        assertEquals(5, u16(m, 0))
        assertEquals(2, u16(m, 2))
        assertEquals(1, u16(m, 4))
        assertEquals(f.octets[100], m[6])
        assertEquals(f.octets[399], m[305])
        assertEquals(0, Transfert.MORCEAU % 4)
        assertTrue(Protocol.COMMAND_HEADER_LEN + 6 + Transfert.MORCEAU <= Protocol.MAX_PAYLOAD)
    }

    @Test
    fun reponsesSontLuesEtCourtesIgnorees() {
        // La vraie réponse du CV3 à « début » de la tâche 2 (journal du 21/12/2026) : 0000 0200 01
        val vraie = byteArrayOf(0, 0, 2, 0, 1)
        val n = Transfert.lireNegociation(vraie)!!
        assertEquals(2, n.tache)
        assertEquals(1, n.attribut)
        assertNull(Transfert.lireNegociation(byteArrayOf(0, 0, 2, 0)))
        val c = Transfert.lireControle(byteArrayOf(0, 0, 5, 0, 3, 0, 0x10, 0x27, 0, 0))!!
        assertEquals(5, c.tache)
        assertEquals(3, c.idFichier)
        assertEquals(10_000, c.recu)
        assertNull(Transfert.lireControle(ByteArray(9)))
    }

    @Test
    fun codeDeReponseVientDeLEnteteOuDesDonnees() {
        assertEquals(0, Transfert.codeReponse(Protocol.Command(0x0A, 0x08, byteArrayOf(0, 0, 2, 0, 1), 0)))
        assertEquals(25, Transfert.codeReponse(Protocol.Command(0x0A, 0x08, byteArrayOf(0, 0, 2, 0, 1), 25)))
        assertEquals(21, Transfert.codeReponse(Protocol.Command(0x0A, 0x08, byteArrayOf(21, 0, 2, 0, 1), 0)))
        assertEquals(0, Transfert.codeReponse(Protocol.Command(0x0A, 0x08, ByteArray(1), 0)))
    }

    @Test
    fun laVraieReponseDuScooterFaitAvancerLEnvoi() {
        val b = Banc(petiteCreation(), EnvoiCreation.Mode.INSTALLER)
        b.demarrer(0)
        // même octets que le journal réel : réponse à « début » = 0000 0200 01 (tâche 2)
        val d = byteArrayOf(0, 0, (b.tache and 0xFF).toByte(), ((b.tache shr 8) and 0xFF).toByte(), 1)
        b.envoi.surReponse(Protocol.Command(Transfert.CMD_NEGOCIATION, 0x0A, d, 0), 100)
        assertTrue(b.envoi.enCours())
        assertEquals(Transfert.CMD_CONTROLE, b.messages.last().id)
    }

    // ------------------------------------------------------------------------------ Création

    @Test
    fun creationValideEstAccepteeEtConfigEnDernier() {
        val c = petiteCreation()
        assertEquals(3, c.fichiers.size)
        assertTrue(c.fichiers.last().estConfig)
        assertEquals(30_000 + 500 + c.config.octets.size, c.tailleTotale)
    }

    @Test
    fun creationRefuseCeQuiNEstPasConforme() {
        val a = fichier(octets(1000, 1), "png")
        val b = fichier(octets(800, 2), "png")
        val bon = cfg(listOf(a))
        assertNull(Creation.verifier(listOf(bon, a)))
        // vide
        assertNotNull(Creation.verifier(emptyList()))
        // le nom ne correspond pas au contenu
        assertNotNull(Creation.verifier(listOf(bon, FichierCreation(a.nom, octets(1000, 9)))))
        // nom qui n'est pas une empreinte
        assertNotNull(Creation.verifier(listOf(bon, FichierCreation("fond.png", a.octets))))
        // extension non prévue (par exemple le fichier du son)
        val rom = fichier(octets(900, 3), "ROM")
        assertNotNull(Creation.verifier(listOf(bon, a, rom)))
        val bin = fichier(octets(900, 4), "bin")
        assertNotNull(Creation.verifier(listOf(bon, a, bin)))
        // image présente mais pas citée, ou citée mais absente
        assertNotNull(Creation.verifier(listOf(bon, a, b)))
        assertNotNull(Creation.verifier(listOf(cfg(listOf(a, b)), a)))
        // aucune configuration, ou deux
        assertNotNull(Creation.verifier(listOf(a)))
        assertNotNull(Creation.verifier(listOf(bon, cfg(listOf(a), "ForecastWidget"), a)))
        // élément de page non prévu
        assertNotNull(Creation.verifier(listOf(cfg(listOf(a), "FirmwareWidget"), a)))
        // trop gros
        val gros = fichier(octets(1_600_000, 6), "png")
        assertNotNull(Creation.verifier(listOf(cfg(listOf(gros)), gros)))
        assertNull(Creation.creer(listOf(bon)))
    }

    @Test
    fun laVraiePageDeLAppliEstConforme() {
        var dossier = File("src/main/assets/creation_meteo")
        if (!dossier.isDirectory) dossier = File("app/src/main/assets/creation_meteo")
        assertTrue("dossier de la page introuvable : " + dossier.absolutePath, dossier.isDirectory)
        val liste = (dossier.listFiles() ?: emptyArray()).sortedBy { it.name }.map { FichierCreation(it.name, it.readBytes()) }
        assertNull(Creation.verifier(liste))
        val c = Creation.creer(liste)!!
        assertEquals(22, c.fichiers.size)
        assertTrue(c.fichiers.last().estConfig)
        // la page riche (464 Ko) a été refusée par le scooter (« plus de mémoire ») ; la page d'origine de Kymco pèse environ 97 Ko
        assertTrue("page trop lourde : " + c.tailleTotale, c.tailleTotale < 130_000)
        assertTrue(c.fichiers.none { it.octets.size > 40_000 })
    }

    // ------------------------------------------------------------------------------ Déroulement

    private class Banc(creation: Creation?, mode: EnvoiCreation.Mode) {
        class Message(val id: Int, val session: Int, val data: ByteArray, val etiquette: String)

        val messages = ArrayList<Message>()
        val textes = ArrayList<String>()
        var libre = true
        var resultat: EnvoiCreation.Resultat? = null
        var phrase = ""
        var nbFini = 0
        val envoi = EnvoiCreation(
            { id, session, data, etiquette -> messages.add(Message(id, session, data, etiquette)) },
            { libre },
            { t -> textes.add(t) },
            { r, p ->
                resultat = r
                phrase = p
                nbFini += 1
            },
        )
        val modeDemande = mode
        val creationDemandee = creation
        var tache = 0

        fun demarrer(t: Long): String? {
            val e = envoi.demarrer(modeDemande, creationDemandee, t)
            if (messages.isNotEmpty()) tache = u16s(messages[0].data, 0)
            return e
        }

        fun derniers(n: Int): List<Message> = messages.takeLast(n)

        /** Réponse comme celle d'un vrai CV3 : 2 octets de code, la tâche (2 octets), l'attribut (1 octet). */
        fun repondreNegociation(attribut: Int, statut: Int, t: Long, tacheRep: Int = tache) {
            val d = byteArrayOf(
                (statut and 0xFF).toByte(), 0,
                (tacheRep and 0xFF).toByte(), ((tacheRep shr 8) and 0xFF).toByte(), attribut.toByte(),
            )
            envoi.surReponse(Protocol.Command(Transfert.CMD_NEGOCIATION, 0x08, d, statut), t)
        }

        fun repondreControle(id: Int, recu: Int, statut: Int, t: Long) {
            val d = ByteArray(10)
            d[0] = (statut and 0xFF).toByte()
            d[2] = (tache and 0xFF).toByte()
            d[3] = ((tache shr 8) and 0xFF).toByte()
            d[4] = (id and 0xFF).toByte()
            d[5] = ((id shr 8) and 0xFF).toByte()
            d[6] = (recu and 0xFF).toByte()
            d[7] = ((recu shr 8) and 0xFF).toByte()
            d[8] = ((recu shr 16) and 0xFF).toByte()
            d[9] = ((recu shr 24) and 0xFF).toByte()
            envoi.surReponse(Protocol.Command(Transfert.CMD_CONTROLE, 0x08, d, statut), t)
        }

        private fun u16s(b: ByteArray, i: Int) = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
    }

    private fun idsEnvoyes(b: Banc): List<Int> = b.messages.map { it.id }

    private fun toutEstPermis(b: Banc) {
        for (m in b.messages) {
            when (m.id) {
                Transfert.CMD_NEGOCIATION -> {
                    assertEquals(Protocol.SESSION_CONTROL, m.session)
                    assertEquals(27, m.data.size)
                    assertEquals(0x0300, u16(m.data, 4))
                    assertTrue(m.data[10].toInt() in listOf(1, 2, 3, 4, 6))
                }
                Transfert.CMD_CONTROLE, Transfert.CMD_DONNEES -> assertEquals(Protocol.SESSION_FILE, m.session)
                else -> fail("message non prévu : " + m.id)
            }
        }
    }

    @Test
    fun envoiCompletEtapeParEtape() {
        val c = petiteCreation()
        val b = Banc(c, EnvoiCreation.Mode.INSTALLER)
        var t = 1000L
        assertNull(b.demarrer(t))
        // 1) négociation « début » avec l'empreinte du fichier de configuration et la taille totale
        assertEquals(1, b.messages.size)
        val debut = b.messages[0]
        assertEquals(Transfert.CMD_NEGOCIATION, debut.id)
        assertEquals(1, debut.data[10].toInt())
        assertEquals(c.tailleTotale, s32(debut.data, 6))
        assertEquals(c.config.md5, Protocol.hex(debut.data.copyOfRange(11, 27)).replace(" ", "").lowercase())

        // 2) pour chaque fichier : contrôle, données, contrôle « terminé »
        b.repondreNegociation(1, 0, t)
        for (i in 0 until c.fichiers.size) {
            val f = c.fichiers[i]
            val ctl = b.messages.last()
            assertEquals(Transfert.CMD_CONTROLE, ctl.id)
            assertEquals(1, u16(ctl.data, 2))   // opération : envoyer
            assertEquals(f.nom, String(ctl.data, 32, u16(ctl.data, 30), Charsets.US_ASCII))
            val avant = b.messages.size
            t += 100
            b.repondreControle(i + 1, 0, 0, t)
            // les morceaux partent un par un (le lien doit être libre à chaque fois)
            var morceaux = 0
            var recus = 0
            while (recus < f.octets.size) {
                val nouveaux = b.messages.subList(avant, b.messages.size).filter { it.id == Transfert.CMD_DONNEES }
                assertEquals(morceaux + 1, nouveaux.size)
                recus += nouveaux.last().data.size - 6
                morceaux += 1
                if (recus < f.octets.size) {
                    b.libre = false
                    t += 50
                    b.envoi.pomper(t)
                    assertEquals(morceaux, b.messages.subList(avant, b.messages.size).count { it.id == Transfert.CMD_DONNEES })
                    b.libre = true
                    t += 50
                    b.envoi.pomper(t)
                }
            }
            assertEquals(f.octets.size, recus)
            if (f.octets.size > Transfert.MORCEAU) assertEquals(Transfert.MORCEAU, b.messages.subList(avant, b.messages.size).first { it.id == Transfert.CMD_DONNEES }.data.size - 6)
            // dernier message : contrôle « terminé »
            val fin = b.messages.last()
            assertEquals(Transfert.CMD_CONTROLE, fin.id)
            assertEquals(2, u16(fin.data, 2))
            t += 100
            b.repondreControle(i + 1, f.octets.size, 0, t)
        }
        // 3) négociation « fin »
        val fin = b.messages.last()
        assertEquals(Transfert.CMD_NEGOCIATION, fin.id)
        assertEquals(3, fin.data[10].toInt())
        assertNull(b.resultat)
        b.repondreNegociation(3, 0, t + 100)
        assertEquals(EnvoiCreation.Resultat.REUSSI, b.resultat)
        assertEquals(1, b.nbFini)
        assertFalse(b.envoi.enCours())
        toutEstPermis(b)
        assertTrue(idsEnvoyes(b).none { it != 0x0A && it != 0x0B && it != 0x0D })
    }

    @Test
    fun refusDuScooterAuDebutArreteSansAnnuler() {
        val b = Banc(petiteCreation(), EnvoiCreation.Mode.INSTALLER)
        b.demarrer(0)
        b.repondreNegociation(1, 25, 100)
        assertEquals(EnvoiCreation.Resultat.ECHEC, b.resultat)
        assertEquals(1, b.messages.size)
        assertTrue(b.phrase.contains("roule"))
    }

    @Test
    fun fichierDejaPresentEstSignaleSansRienSupprimer() {
        val b = Banc(petiteCreation(), EnvoiCreation.Mode.INSTALLER)
        b.demarrer(0)
        b.repondreNegociation(1, 0, 100)
        b.repondreControle(1, 0, 21, 200)
        assertEquals(EnvoiCreation.Resultat.ECHEC, b.resultat)
        assertTrue(b.phrase.contains("déjà"))
        assertTrue(b.phrase.contains("Rien n'a été supprimé"))
        assertFalse(b.phrase.contains("Remettre"))
        // une annulation est envoyée au scooter
        val dernier = b.messages.last()
        assertEquals(Transfert.CMD_NEGOCIATION, dernier.id)
        assertEquals(6, dernier.data[10].toInt())
        toutEstPermis(b)
    }

    @Test
    fun fichierDejaRecuEstSauteSansDonnees() {
        val c = petiteCreation()
        val b = Banc(c, EnvoiCreation.Mode.INSTALLER)
        b.demarrer(0)
        b.repondreNegociation(1, 0, 100)
        b.repondreControle(1, c.fichiers[0].octets.size, 0, 200)
        assertTrue(b.messages.none { it.id == Transfert.CMD_DONNEES })
        val ctl = b.messages.last()
        assertEquals(Transfert.CMD_CONTROLE, ctl.id)
        assertEquals(c.fichiers[1].nom, String(ctl.data, 32, u16(ctl.data, 30), Charsets.US_ASCII))
    }

    @Test
    fun uneReponseAbsurdeOuDUneAutreTacheEstIgnoreeOuRefusee() {
        val c = petiteCreation()
        val b = Banc(c, EnvoiCreation.Mode.INSTALLER)
        b.demarrer(0)
        b.repondreNegociation(1, 0, 100, 999)         // autre tâche : ignorée
        assertEquals(1, b.messages.size)
        assertTrue(b.envoi.enCours())
        b.repondreNegociation(1, 0, 150)
        b.repondreControle(1, c.fichiers[0].octets.size + 10, 0, 200)   // plus d'octets reçus que le fichier : refus
        assertEquals(EnvoiCreation.Resultat.ECHEC, b.resultat)
    }

    @Test
    fun messageSuiteToutesLes10Secondes() {
        val c = petiteCreation()
        val b = Banc(c, EnvoiCreation.Mode.INSTALLER)
        b.demarrer(0)
        b.repondreNegociation(1, 0, 1000)      // prochaine « suite » à 11 000
        val avant = b.messages.size
        b.envoi.pomper(5000)
        assertEquals(avant, b.messages.size)
        b.envoi.pomper(11_500)
        val m = b.messages.last()
        assertEquals(Transfert.CMD_NEGOCIATION, m.id)
        assertEquals(2, m.data[10].toInt())
        assertTrue(b.envoi.enCours())
        // une erreur en réponse à la « suite » arrête tout
        b.repondreNegociation(2, 4, 11_600)
        assertEquals(EnvoiCreation.Resultat.ECHEC, b.resultat)
    }

    @Test
    fun delaiDepasseArreteLEnvoi() {
        val b = Banc(petiteCreation(), EnvoiCreation.Mode.INSTALLER)
        b.demarrer(0)
        b.envoi.pomper(19_000)
        assertTrue(b.envoi.enCours())
        b.envoi.pomper(20_500)
        assertEquals(EnvoiCreation.Resultat.ECHEC, b.resultat)
        // le scooter a peut-être accepté sans qu'on l'ait compris : on lui dit d'annuler
        assertEquals(2, b.messages.size)
        assertEquals(Transfert.CMD_NEGOCIATION, b.messages.last().id)
        assertEquals(6, b.messages.last().data[10].toInt())
    }

    @Test
    fun envoiBloquePendantLesDonneesArreteLEnvoi() {
        val c = petiteCreation()
        val b = Banc(c, EnvoiCreation.Mode.INSTALLER)
        b.demarrer(0)
        b.repondreNegociation(1, 0, 100)
        b.libre = true
        b.repondreControle(1, 0, 0, 200)       // premier morceau parti
        b.libre = false
        b.envoi.pomper(30_000)
        assertTrue(b.envoi.enCours())
        b.envoi.pomper(41_000)
        assertEquals(EnvoiCreation.Resultat.ECHEC, b.resultat)
    }

    @Test
    fun arretDemandeParManuel() {
        val b = Banc(petiteCreation(), EnvoiCreation.Mode.INSTALLER)
        b.demarrer(0)
        b.repondreNegociation(1, 0, 100)
        b.envoi.annuler(500)
        val m = b.messages.last()
        assertEquals(Transfert.CMD_NEGOCIATION, m.id)
        assertEquals(6, m.data[10].toInt())
        b.repondreNegociation(6, 0, 600)
        assertEquals(EnvoiCreation.Resultat.ANNULE, b.resultat)
        // et sans réponse du scooter, l'arrêt se fait tout de même
        val b2 = Banc(petiteCreation(), EnvoiCreation.Mode.INSTALLER)
        b2.demarrer(0)
        b2.repondreNegociation(1, 0, 100)
        b2.envoi.annuler(500)
        b2.envoi.pomper(6000)
        assertEquals(EnvoiCreation.Resultat.ANNULE, b2.resultat)
    }

    @Test
    fun retourALEcranDOrigine() {
        val b = Banc(null, EnvoiCreation.Mode.SUPPRIMER)
        assertNull(b.demarrer(0))
        assertEquals(1, b.messages.size)
        val m = b.messages[0]
        assertEquals(Transfert.CMD_NEGOCIATION, m.id)
        assertEquals(4, m.data[10].toInt())
        assertEquals(0x0300, u16(m.data, 4))
        assertEquals(0, s32(m.data, 6))
        b.repondreNegociation(4, 0, 100)
        assertEquals(EnvoiCreation.Resultat.REUSSI, b.resultat)

        val b2 = Banc(null, EnvoiCreation.Mode.SUPPRIMER)
        b2.demarrer(0)
        b2.repondreNegociation(4, 2, 100)
        assertEquals(EnvoiCreation.Resultat.RIEN_A_SUPPRIMER, b2.resultat)

        val b3 = Banc(null, EnvoiCreation.Mode.SUPPRIMER)
        b3.demarrer(0)
        b3.repondreControle(1, 0, 0, 100)      // réponse sans rapport : sans effet
        assertTrue(b3.envoi.enCours())
        b3.repondreNegociation(4, 3, 200)
        assertEquals(EnvoiCreation.Resultat.ECHEC, b3.resultat)
    }

    @Test
    fun unSecondEnvoiPendantLePremierEstRefuse() {
        val b = Banc(petiteCreation(), EnvoiCreation.Mode.INSTALLER)
        b.demarrer(0)
        assertNotNull(b.envoi.demarrer(EnvoiCreation.Mode.SUPPRIMER, null, 10))
        assertEquals(1, b.messages.size)
        // installer sans création : refusé
        val b2 = Banc(null, EnvoiCreation.Mode.INSTALLER)
        assertNotNull(b2.demarrer(0))
        assertTrue(b2.messages.isEmpty())
    }

    @Test
    fun liaisonCoupeeTermineSansRienEnvoyer() {
        val b = Banc(petiteCreation(), EnvoiCreation.Mode.INSTALLER)
        b.demarrer(0)
        val avant = b.messages.size
        b.envoi.perdreLiaison("coupée")
        assertEquals(EnvoiCreation.Resultat.ECHEC, b.resultat)
        assertEquals(avant, b.messages.size)
        // une seule fin, même si d'autres événements arrivent ensuite
        b.envoi.pomper(100_000)
        b.repondreNegociation(1, 0, 100_001)
        assertEquals(1, b.nbFini)
    }
}
