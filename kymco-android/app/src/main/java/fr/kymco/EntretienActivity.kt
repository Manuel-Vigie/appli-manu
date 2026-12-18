package fr.kymco

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File
import java.io.IOException
import java.time.LocalDate

/**
 * Carnet d'entretien : pièces à surveiller, rappels selon les km et le temps, historique.
 * Tout reste sur le téléphone, dans un petit fichier texte.
 */
class EntretienActivity : Activity() {

    private lateinit var carnet: Carnet
    private lateinit var lectureKm: Lecture
    private lateinit var zone: LinearLayout

    private fun fichier(): File = File(filesDir, "entretien.txt")

    private fun charger() {
        val f = fichier()
        carnet = if (f.isFile) {
            try {
                Carnet.depuisTexte(f.readText(Charsets.UTF_8))
            } catch (e: IOException) {
                Carnet.parDefaut()
            }
        } else {
            Carnet.parDefaut()
        }
    }

    private fun sauver() {
        try {
            fichier().writeText(carnet.enTexte(), Charsets.UTF_8)
        } catch (e: IOException) {
            Toast.makeText(this, "Impossible d'enregistrer le carnet.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        charger()
        val page = Ui.page(this, "ENTRETIEN", "Carnet de votre scooter", Palette.orange)
        val contenu = page.contenu

        contenu.addView(Ui.legende(this, "Compteur"))
        lectureKm = Lecture(this, "Kilomètres du scooter", Palette.orange)
        lectureKm.unite = "km"
        lectureKm.setOnClickListener { demanderKm() }
        contenu.addView(lectureKm, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        val aide = Ui.texte(this, "Touchez le compteur pour le mettre à jour (recopiez celui du tableau de bord).", 12f, Palette.discret, false)
        aide.setPadding(Ui.dpi(4f), Ui.dpi(6f), 0, 0)
        contenu.addView(aide, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        zone = LinearLayout(this)
        zone.orientation = LinearLayout.VERTICAL
        zone.clipChildren = false
        contenu.addView(zone, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        afficher()
        Ui.entree(page)
    }

    private fun aujourdhui(): LocalDate = LocalDate.now()

    /** Reconstruit la liste des pièces et l'historique. */
    private fun afficher() {
        lectureKm.valeur = Fmt.entier(carnet.kmActuel)
        zone.removeAllViews()
        val auj = aujourdhui()

        zone.addView(Ui.legende(this, "Pièces à surveiller"))
        for (p in carnet.triees(auj)) {
            zone.addView(carte(p, auj), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.bottomMargin = Ui.dpi(8f) })
        }
        val ajouter = Ui.touche(this, "Ajouter une pièce", Icons.PLUS, Palette.ardoise, false) { modifierPiece(null) }
        zone.addView(Ui.rangee(this, 60f, ajouter), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(6f) })

        zone.addView(Ui.legende(this, "Ce qui a été fait"))
        val histo = Ui.panneau(this)
        if (carnet.historique.isEmpty()) {
            histo.addView(Ui.texte(this, "Rien pour l'instant. Touchez une pièce, puis « Fait aujourd'hui ».", 13f, Palette.discret, false))
        } else {
            for (e in carnet.historique.take(15)) {
                val l = Ui.texte(this, Fmt.jour(e.jour) + "  ·  " + Fmt.entier(e.km) + " km  ·  " + e.nom, 13f, Palette.texte, false)
                l.setPadding(0, Ui.dpi(3f), 0, Ui.dpi(3f))
                histo.addView(l)
            }
        }
        zone.addView(histo, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        val note = Ui.texte(
            this,
            "Les intervalles sont à régler d'après le carnet d'entretien de votre scooter. Rien n'est envoyé : tout reste sur ce téléphone.",
            11f, Palette.discret, false,
        )
        note.gravity = Gravity.CENTER
        note.setPadding(0, Ui.dpi(14f), 0, 0)
        zone.addView(note, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
    }

    private fun couleurNiveau(n: Niveau): Int = when (n) {
        Niveau.RETARD -> Palette.rouge
        Niveau.BIENTOT -> Palette.ambre
        Niveau.OK -> Palette.vert
        Niveau.A_REGLER -> Palette.ardoise
    }

    private fun motNiveau(n: Niveau): String = when (n) {
        Niveau.RETARD -> "EN RETARD"
        Niveau.BIENTOT -> "BIENTÔT"
        Niveau.OK -> "OK"
        Niveau.A_REGLER -> "À RÉGLER"
    }

    private fun pluriel(n: Long, mot: String): String = n.toString() + " " + mot + (if (n > 1) "s" else "")

    /** « Dans 3 200 km · 5 mois » ou « Retard de 200 km ». */
    private fun detail(p: Piece, e: EtatPiece): String {
        if (e.niveau == Niveau.A_REGLER) return "Touchez pour régler l'intervalle et le dernier entretien."
        val parts = ArrayList<String>()
        val km = e.resteKm
        if (km != null) {
            parts.add(if (km >= 0) "Dans " + Fmt.entier(km) + " km" else "Retard de " + Fmt.entier(-km) + " km")
        }
        val j = e.resteJours
        if (j != null) {
            if (j >= 0) {
                parts.add(if (j >= 60) "Dans " + (j / 30) + " mois" else "Dans " + pluriel(j, "jour"))
            } else {
                parts.add("Retard de " + pluriel(-j, "jour"))
            }
        }
        return parts.joinToString("  ·  ")
    }

    private fun carte(p: Piece, auj: LocalDate): View {
        val e = carnet.etat(p, auj)
        val couleur = couleurNiveau(e.niveau)
        val c = Ui.panneau(this)
        c.background = Ui.fond(Palette.panneau, 16f, if (e.niveau == Niveau.RETARD || e.niveau == Niveau.BIENTOT) avecAlpha(couleur, 150) else Palette.trait)

        val haut = LinearLayout(this)
        haut.orientation = LinearLayout.HORIZONTAL
        haut.gravity = Gravity.CENTER_VERTICAL
        val nom = Ui.texte(this, p.nom, 16f, Palette.texte, true)
        haut.addView(nom, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        val mot = Ui.texte(this, motNiveau(e.niveau), 10.5f, couleur, true)
        mot.letterSpacing = 0.12f
        haut.addView(mot, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
        c.addView(haut, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        if (e.niveau != Niveau.A_REGLER) {
            val barre = Barre(this)
            barre.couleur = couleur
            barre.progression = e.avancement
            c.addView(barre, LinearLayout.LayoutParams(Ui.MATCH, Ui.dpi(8f)).also { it.topMargin = Ui.dpi(8f) })
        }
        val d = Ui.texte(this, detail(p, e), 12.5f, Palette.discret, false)
        d.setPadding(0, Ui.dpi(7f), 0, 0)
        c.addView(d, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        c.isClickable = true
        c.setOnClickListener { modifierPiece(p) }
        return c
    }

    // ------------------------------------------------------------ Fenêtres

    private fun demanderKm() {
        val champ = Ui.champ(this, "Kilomètres", if (carnet.kmActuel > 0) carnet.kmActuel.toString() else "", true)
        val boite = LinearLayout(this)
        boite.orientation = LinearLayout.VERTICAL
        boite.setPadding(Ui.dpi(20f), Ui.dpi(8f), Ui.dpi(20f), 0)
        boite.addView(Ui.champEtiquete(this, "Compteur du tableau de bord (km)", champ))
        Ui.dialogue(this)
            .setTitle("Kilomètres du scooter")
            .setView(boite)
            .setPositiveButton("Enregistrer") { _, _ ->
                val v = champ.text.toString().trim().toIntOrNull()
                if (v == null || v < 0) {
                    Toast.makeText(this, "Nombre non valide.", Toast.LENGTH_SHORT).show()
                } else {
                    carnet.kmActuel = v
                    sauver()
                    afficher()
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun versInt(s: String): Int = s.trim().toIntOrNull() ?: 0

    /** Fenêtre pour régler une pièce (p == null : nouvelle pièce). */
    private fun modifierPiece(p: Piece?) {
        val nouvelle = p == null
        val piece = p ?: Piece("")
        val nom = Ui.champ(this, "Nom", piece.nom, false)
        val km = Ui.champ(this, "ex. 6000", if (piece.intervalleKm > 0) piece.intervalleKm.toString() else "", true)
        val mois = Ui.champ(this, "ex. 12", if (piece.intervalleMois > 0) piece.intervalleMois.toString() else "", true)
        val dernierKm = Ui.champ(this, "ex. 10000", if (piece.dernierKm >= 0) piece.dernierKm.toString() else "", true)
        val jour = Ui.champ(this, "jj/mm/aaaa", piece.dernierJour?.let { Fmt.jour(it) } ?: "", false)

        val boite = LinearLayout(this)
        boite.orientation = LinearLayout.VERTICAL
        boite.setPadding(Ui.dpi(20f), Ui.dpi(4f), Ui.dpi(20f), 0)
        boite.addView(Ui.champEtiquete(this, "Nom de la pièce", nom))
        boite.addView(Ui.champEtiquete(this, "À refaire tous les … km (vide = pas de rappel km)", km))
        boite.addView(Ui.champEtiquete(this, "À refaire tous les … mois (vide = pas de rappel date)", mois))
        boite.addView(Ui.champEtiquete(this, "Dernier entretien : kilométrage", dernierKm))
        boite.addView(Ui.champEtiquete(this, "Dernier entretien : date", jour))

        var boiteDialogue: AlertDialog? = null
        if (!nouvelle) {
            val suppr = Ui.texte(this, "Supprimer cette pièce", 13f, Palette.rouge, true)
            suppr.setPadding(Ui.dpi(2f), Ui.dpi(16f), 0, Ui.dpi(6f))
            suppr.setOnClickListener {
                boiteDialogue?.dismiss()
                confirmerSuppression(piece)
            }
            boite.addView(suppr)
        }

        val scroll = android.widget.ScrollView(this)
        scroll.addView(boite)

        val b = Ui.dialogue(this)
            .setTitle(if (nouvelle) "Nouvelle pièce" else piece.nom)
            .setView(scroll)
            .setPositiveButton("Enregistrer", null)
            .setNegativeButton("Annuler", null)
        if (!nouvelle) b.setNeutralButton("Fait aujourd'hui", null)
        val d = b.create()
        boiteDialogue = d
        d.show()

        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val n = nom.text.toString().trim()
            if (n.isEmpty()) {
                Toast.makeText(this, "Donnez un nom à la pièce.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val texteJour = jour.text.toString().trim()
            val date = if (texteJour.isEmpty()) null else Fmt.lireJour(texteJour)
            if (texteJour.isNotEmpty() && date == null) {
                Toast.makeText(this, "Date à écrire comme 05/01/2026.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            piece.nom = n
            piece.intervalleKm = versInt(km.text.toString())
            piece.intervalleMois = versInt(mois.text.toString())
            val dk = dernierKm.text.toString().trim()
            piece.dernierKm = if (dk.isEmpty()) -1 else versInt(dk)
            piece.dernierJour = date
            if (nouvelle) carnet.pieces.add(piece)
            sauver()
            afficher()
            d.dismiss()
        }
        if (!nouvelle) {
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                if (carnet.kmActuel <= 0) {
                    Toast.makeText(this, "Réglez d'abord les kilomètres du scooter (en haut).", Toast.LENGTH_LONG).show()
                } else {
                    carnet.marquerFait(piece, aujourdhui(), carnet.kmActuel)
                    sauver()
                    afficher()
                    d.dismiss()
                    Toast.makeText(this, piece.nom + " : noté, bravo !", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun confirmerSuppression(p: Piece) {
        Ui.dialogue(this)
            .setTitle("Supprimer ?")
            .setMessage("« " + p.nom + " » sera retirée du carnet. L'historique reste.")
            .setPositiveButton("Supprimer") { _, _ ->
                carnet.pieces.remove(p)
                sauver()
                afficher()
            }
            .setNegativeButton("Garder", null)
            .show()
    }
}
