package fr.kymco

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.LocalDate

/**
 * Carnet d'entretien : pièces à surveiller, rappels selon les km et le temps, historique.
 * Tout reste sur le téléphone, dans un petit fichier texte.
 */
class EntretienActivity : Activity() {

    private companion object {
        const val CODE_IMPORT = 4201
        const val TAILLE_MAX_IMPORT = 1_000_000
        const val VISITES_VUES = 4
    }

    private lateinit var carnet: Carnet
    private lateinit var lectureKm: Lecture
    private lateinit var zone: LinearLayout
    private var toutVoir = false

    private fun fichier(): File = File(filesDir, "entretien.txt")

    private fun charger() {
        carnet = CarnetStore.charger(this)
    }

    /**
     * Enregistre le carnet. Le compteur peut avoir avancé tout seul pendant que l'écran était ouvert (connexion au scooter) :
     * on garde le plus grand, sauf si Manuel vient de le régler lui-même (`kmChoisi`).
     */
    private fun sauver(kmChoisi: Boolean = false) {
        if (!kmChoisi) {
            val surLeDisque = CarnetStore.charger(this).kmActuel
            if (surLeDisque > carnet.kmActuel) carnet.kmActuel = surLeDisque
        }
        if (!CarnetStore.ecrire(this, carnet)) {
            Toast.makeText(this, "Impossible d'enregistrer le carnet.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::carnet.isInitialized || !::lectureKm.isInitialized) return
        val k = CarnetStore.charger(this).kmActuel
        if (k != carnet.kmActuel) {
            carnet.kmActuel = k
            afficher()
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
        val aide = Ui.texte(this, "Le compteur avance tout seul à chaque connexion au scooter (d'après ses trajets A et B). Pour le corriger, touchez-le et recopiez celui du tableau de bord.", 12f, Palette.discret, false)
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

    /** Reconstruit la prochaine révision, la liste des pièces, les dépenses et l'historique. */
    private fun afficher() {
        lectureKm.valeur = Fmt.entier(carnet.kmActuel)
        zone.removeAllViews()
        val auj = aujourdhui()

        zone.addView(Ui.legende(this, "Prochaine révision"))
        zone.addView(boiteRevision(auj), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        val r = carnet.aPrevoir(auj)
        if (r.pieces.isNotEmpty() || r.aDemander.isNotEmpty()) {
            zone.addView(Ui.legende(this, "À prévoir à la prochaine révision"))
            zone.addView(boiteAPrevoir(r), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }

        zone.addView(Ui.legende(this, "Pneus changés"))
        val arriere = Ui.touche(this, "Pneu arrière changé", Icons.WRENCH, Palette.orange, false) { pneuChange(Carnet.PNEU_ARRIERE, Carnet.KM_PNEU_ARRIERE) }
        val avant = Ui.touche(this, "Pneus avant changés", Icons.WRENCH, Palette.orange, false) { pneuChange(Carnet.PNEUS_AVANT, Carnet.KM_PNEUS_AVANT) }
        zone.addView(Ui.rangee(this, 64f, arriere, avant), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        zone.addView(Ui.legende(this, "Pièces à surveiller"))
        for (p in carnet.triees(auj)) {
            zone.addView(carte(p, auj), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.bottomMargin = Ui.dpi(8f) })
        }
        val ajouter = Ui.touche(this, "Ajouter une pièce", Icons.PLUS, Palette.ardoise, false) { modifierPiece(null) }
        zone.addView(Ui.rangee(this, 60f, ajouter), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(6f) })
        val importer = Ui.touche(this, "Importer un fichier", Icons.COPY, Palette.ardoise, false) { choisirFichier() }
        zone.addView(Ui.rangee(this, 60f, importer), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).also { it.topMargin = Ui.dpi(8f) })

        zone.addView(Ui.legende(this, "Dépensé en entretien"))
        zone.addView(panneauDepenses(), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        zone.addView(Ui.legende(this, "Ce qui a été fait"))
        val histo = Ui.panneau(this)
        val visites = visites()
        if (visites.isEmpty()) {
            histo.addView(Ui.texte(this, "Rien pour l'instant. Touchez une pièce, puis « Fait aujourd'hui ».", 13f, Palette.discret, false))
        } else {
            val montrees = if (toutVoir) visites else visites.take(VISITES_VUES)
            for ((i, v) in montrees.withIndex()) {
                if (i > 0) histo.addView(filet())
                histo.addView(blocVisite(v))
            }
            if (visites.size > VISITES_VUES) {
                val plus = Ui.texte(
                    this,
                    if (toutVoir) "Voir moins" else "Voir tout (" + visites.size + " passages)",
                    13.5f, Palette.orange, true,
                )
                plus.setPadding(0, Ui.dpi(12f), 0, Ui.dpi(4f))
                plus.setOnClickListener {
                    toutVoir = !toutVoir
                    afficher()
                }
                histo.addView(plus)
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

    /** Les lignes de l'historique regroupées par passage au garage (même jour, même kilométrage). */
    private fun visites(): List<List<Evenement>> {
        val res = ArrayList<ArrayList<Evenement>>()
        for (e in carnet.historique) {
            val der = res.lastOrNull()
            if (der != null && der[0].jour == e.jour && der[0].km == e.km) der.add(e) else res.add(arrayListOf(e))
        }
        return res
    }

    private fun filet(): View {
        val v = View(this)
        v.setBackgroundColor(Palette.trait)
        v.layoutParams = LinearLayout.LayoutParams(Ui.MATCH, Ui.dpi(1f)).also {
            it.topMargin = Ui.dpi(2f)
            it.bottomMargin = Ui.dpi(2f)
        }
        return v
    }

    private fun blocVisite(v: List<Evenement>): View {
        val b = LinearLayout(this)
        b.orientation = LinearLayout.VERTICAL
        b.setPadding(0, Ui.dpi(8f), 0, Ui.dpi(8f))
        var total = 0L
        var aPrix = false
        for (e in v) {
            if (e.prixCents >= 0) {
                total += e.prixCents
                aPrix = true
            }
        }
        val haut = LinearLayout(this)
        haut.orientation = LinearLayout.HORIZONTAL
        haut.gravity = Gravity.CENTER_VERTICAL
        haut.addView(
            Ui.texte(this, Fmt.jour(v[0].jour) + "  ·  " + Fmt.entier(v[0].km) + " km", 14f, Palette.texte, true),
            LinearLayout.LayoutParams(0, Ui.WRAP, 1f),
        )
        if (aPrix) haut.addView(Ui.texte(this, Fmt.euros(total), 14f, Palette.orange, true), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
        b.addView(haut, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        for (e in v) {
            val l = LinearLayout(this)
            l.orientation = LinearLayout.HORIZONTAL
            l.setPadding(0, Ui.dpi(4f), 0, 0)
            val gauche = LinearLayout(this)
            gauche.orientation = LinearLayout.VERTICAL
            gauche.addView(Ui.texte(this, e.nom, 12.5f, Palette.texte, false))
            if (e.note.isNotEmpty()) gauche.addView(Ui.texte(this, e.note, 11f, Palette.discret, false))
            l.addView(gauche, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            if (e.prixCents >= 0) {
                val prix = Ui.texte(this, Fmt.euros(e.prixCents.toLong()), 12.5f, Palette.discret, false)
                prix.setPadding(Ui.dpi(10f), 0, 0, 0)
                l.addView(prix, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
            }
            b.addView(l, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        return b
    }

    private fun panneauDepenses(): View {
        val c = Ui.panneau(this)
        val total = carnet.depenseTotale()
        if (total <= 0L) {
            c.addView(
                Ui.texte(this, "Aucun prix noté pour l'instant. Quand vous touchez « Fait aujourd'hui », vous pouvez écrire ce que ça a coûté.", 13f, Palette.discret, false),
            )
            return c
        }
        c.addView(Ui.texte(this, Fmt.euros(total), 26f, Palette.orange, true))
        c.addView(Ui.texte(this, "en tout (pièces, main d'œuvre, fournitures)", 12f, Palette.discret, false))
        for ((annee, cents) in carnet.depensesParAnnee()) {
            val l = LinearLayout(this)
            l.orientation = LinearLayout.HORIZONTAL
            l.setPadding(0, Ui.dpi(8f), 0, 0)
            l.addView(Ui.texte(this, annee.toString(), 13.5f, Palette.texte, false), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            l.addView(Ui.texte(this, Fmt.euros(cents), 13.5f, Palette.texte, true), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
            c.addView(l, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        return c
    }

    /** Le cadre « Prochaine révision » : la vidange, avec le kilométrage et la date limite (le premier atteint compte). */
    private fun boiteRevision(auj: LocalDate): View {
        val c = Ui.panneau(this)
        val ech = carnet.prochaineRevision(auj)
        if (ech == null) {
            c.addView(Ui.texte(this, "Pas encore réglée", 16f, Palette.texte, true))
            val d = Ui.texte(
                this,
                "Touchez « Huile moteur » plus bas et notez : tous les 5 000 km, avec le kilométrage du dernier entretien.",
                12.5f, Palette.discret, false,
            )
            d.setPadding(0, Ui.dpi(6f), 0, 0)
            c.addView(d)
            return c
        }
        val p = ech.piece
        val couleur = couleurNiveau(ech.etat.niveau)
        c.background = Ui.fond(
            Palette.panneau, 16f,
            if (ech.etat.niveau == Niveau.RETARD || ech.etat.niveau == Niveau.BIENTOT) avecAlpha(couleur, 150) else Palette.trait,
        )
        val haut = LinearLayout(this)
        haut.orientation = LinearLayout.HORIZONTAL
        haut.gravity = Gravity.CENTER_VERTICAL
        haut.addView(Ui.texte(this, p.nom, 16f, Palette.texte, true), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        val mot = Ui.texte(this, motNiveau(ech.etat.niveau), 10.5f, couleur, true)
        mot.letterSpacing = 0.12f
        haut.addView(mot, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
        c.addView(haut, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        val grand = Ui.texte(this, detail(p, ech.etat), 18f, couleur, true)
        grand.setPadding(0, Ui.dpi(8f), 0, 0)
        c.addView(grand, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

        val km = ech.kmLimite
        val jour = ech.jourLimite
        val limite = when {
            km != null && jour != null -> "À faire avant " + Fmt.entier(km) + " km ou avant le " + Fmt.jour(jour) + " (le premier des deux)."
            km != null -> "À faire avant " + Fmt.entier(km) + " km."
            jour != null -> "À faire avant le " + Fmt.jour(jour) + "."
            else -> ""
        }
        if (limite.isNotEmpty()) {
            val l = Ui.texte(this, limite, 12.5f, Palette.texte, false)
            l.setPadding(0, Ui.dpi(6f), 0, 0)
            c.addView(l, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        val dernier = p.dernierJour
        if (p.dernierKm >= 0 || dernier != null) {
            val dernierTexte = if (p.dernierKm >= 0) "à " + Fmt.entier(p.dernierKm) + " km" else "le " + (dernier?.let { Fmt.jour(it) } ?: "")
            val l = Ui.texte(this, "Dernière fois : " + dernierTexte + ".", 12f, Palette.discret, false)
            l.setPadding(0, Ui.dpi(4f), 0, 0)
            c.addView(l, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        val calcul = if (carnet.kmActuel < p.dernierKm) {
            "Le compteur (" + Fmt.entier(carnet.kmActuel) + " km) est plus bas que le dernier entretien : touchez-le en haut pour le mettre à jour."
        } else {
            "Calculé avec le compteur : " + Fmt.entier(carnet.kmActuel) + " km. Mettez-le à jour pour que ce soit juste."
        }
        val l = Ui.texte(this, calcul, 11.5f, if (carnet.kmActuel < p.dernierKm) Palette.rouge else Palette.discret, false)
        l.setPadding(0, Ui.dpi(6f), 0, 0)
        c.addView(l, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        return c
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

    /** « à 25 211 km ou avant le 11/09/2027 ». */
    private fun phraseCible(km: Int?, jour: LocalDate?): String = when {
        km != null && jour != null -> "à " + Fmt.entier(km) + " km ou avant le " + Fmt.jour(jour)
        km != null -> "à " + Fmt.entier(km) + " km"
        jour != null -> "avant le " + Fmt.jour(jour)
        else -> ""
    }

    /** La liste de ce qu'il faut remplacer à la prochaine révision, avec le kilométrage de chaque pièce. */
    private fun boiteAPrevoir(r: ResumeAPrevoir): View {
        val c = Ui.panneau(this)
        c.background = Ui.fond(Palette.panneau, 16f, Palette.trait)
        for ((i, a) in r.pieces.withIndex()) {
            val couleur = when (a.niveau) {
                Niveau.RETARD -> Palette.rouge
                Niveau.BIENTOT -> Palette.ambre
                else -> Palette.texte
            }
            var texte = a.piece.nom + "  :  " + phraseCible(a.kmEcheance, a.jourEcheance)
            if (a.niveau == Niveau.RETARD) texte += "  (en retard)"
            val t = Ui.texte(this, texte, 14f, couleur, a.niveau != Niveau.OK)
            if (i > 0) t.setPadding(0, Ui.dpi(8f), 0, 0)
            c.addView(t, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        if (r.aDemander.isNotEmpty()) {
            val noms = r.aDemander.joinToString(", ") { it.nom }
            val t = Ui.texte(this, "À demander au garage (dernier changement inconnu) : " + noms + ".", 12.5f, Palette.discret, false)
            if (r.pieces.isNotEmpty()) t.setPadding(0, Ui.dpi(10f), 0, 0)
            c.addView(t, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        return c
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
        val kmCible = carnet.kmEcheance(p)
        val cible = phraseCible(kmCible, if (kmCible == null) carnet.jourEcheance(p) else null)
        if (e.niveau != Niveau.A_REGLER && cible.isNotEmpty()) {
            val t = Ui.texte(this, "À faire " + cible, 13f, Palette.texte, true)
            t.setPadding(0, Ui.dpi(7f), 0, 0)
            c.addView(t, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        val d = Ui.texte(this, detail(p, e), 12.5f, Palette.discret, false)
        d.setPadding(0, Ui.dpi(5f), 0, 0)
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
                    sauver(kmChoisi = true)
                    Liaison.recalerKm(this)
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
        boite.addView(Ui.champEtiquete(this, "À refaire tous les … mois (seulement si pas de km)", mois))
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
                    demanderPrixEtNoter(piece, d)
                }
            }
        }
    }

    /** Bouton « pneu changé » : remet la pièce à zéro (aujourd'hui, au compteur actuel) après confirmation. */
    private fun pneuChange(nom: String, kmParDefaut: Int) {
        if (carnet.kmActuel <= 0) {
            Toast.makeText(this, "Réglez d'abord les kilomètres du scooter (en haut).", Toast.LENGTH_LONG).show()
            return
        }
        demanderPrixEtNoter(carnet.pieceNommee(nom, kmParDefaut), null)
    }

    /** « Fait aujourd'hui » : demande le prix (facultatif), puis note l'entretien. */
    private fun demanderPrixEtNoter(piece: Piece, fenetre: AlertDialog?) {
        val prix = Ui.champ(this, "ex. 66,50 (vide = je ne sais pas)", "", false)
        prix.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        val boite = LinearLayout(this)
        boite.orientation = LinearLayout.VERTICAL
        boite.setPadding(Ui.dpi(20f), Ui.dpi(8f), Ui.dpi(20f), 0)
        boite.addView(Ui.texte(this, "Noté à " + Fmt.entier(carnet.kmActuel) + " km (le compteur de l'appli), aujourd'hui.", 13f, Palette.texte, false))
        boite.addView(Ui.champEtiquete(this, "Prix payé, en euros (facultatif)", prix))
        val d = Ui.dialogue(this)
            .setTitle(piece.nom + " : fait aujourd'hui")
            .setView(boite)
            .setPositiveButton("Noter", null)
            .setNegativeButton("Annuler", null)
            .create()
        d.show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val t = prix.text.toString().trim()
            var cents = -1
            if (t.isNotEmpty()) {
                val v = Fmt.lireEuros(t)
                if (v == null) {
                    Toast.makeText(this, "Prix à écrire comme 66,50.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                cents = v
            }
            carnet.marquerFait(piece, aujourdhui(), carnet.kmActuel, cents)
            sauver()
            afficher()
            d.dismiss()
            fenetre?.dismiss()
            Toast.makeText(this, piece.nom + " : noté, bravo !", Toast.LENGTH_SHORT).show()
        }
    }

    // ------------------------------------------------------------ Importer un fichier

    /** Ouvre la liste des fichiers du téléphone (aucune autorisation à donner). */
    private fun choisirFichier() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        try {
            startActivityForResult(i, CODE_IMPORT)
        } catch (e: Exception) {
            Toast.makeText(this, "Impossible d'ouvrir la liste des fichiers.", Toast.LENGTH_LONG).show()
        }
    }

    private fun lireFichier(uri: Uri): String? {
        return try {
            val flux = contentResolver.openInputStream(uri) ?: return null
            flux.use {
                val sortie = ByteArrayOutputStream()
                val tampon = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = it.read(tampon)
                    if (n < 0) break
                    total += n
                    if (total > TAILLE_MAX_IMPORT) return null
                    sortie.write(tampon, 0, n)
                }
                String(sortie.toByteArray(), Charsets.UTF_8)
            }
        } catch (e: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != CODE_IMPORT || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val texte = lireFichier(uri)
        if (texte == null) {
            Toast.makeText(this, "Impossible de lire ce fichier.", Toast.LENGTH_LONG).show()
            return
        }
        val autre = Carnet.depuisTexte(texte)
        if (autre.pieces.isEmpty() && autre.historique.isEmpty()) {
            Toast.makeText(this, "Ce fichier n'est pas un carnet d'entretien.", Toast.LENGTH_LONG).show()
            return
        }
        val prix = autre.depenseTotale()
        val msg = "Ce fichier contient " + pluriel(autre.pieces.size.toLong(), "pièce") + " et " +
            pluriel(autre.historique.size.toLong(), "ligne") + " d'historique" +
            (if (prix > 0) " (" + Fmt.euros(prix) + " au total)" else "") + ".\n\n" +
            "Ils seront ajoutés à votre carnet. Rien n'est effacé, et rien n'est compté deux fois si vous importez le même fichier encore."
        Ui.dialogue(this)
            .setTitle("Importer ce fichier ?")
            .setMessage(msg)
            .setPositiveButton("Ajouter") { _, _ -> importer(autre) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun importer(autre: Carnet) {
        try {
            val f = fichier()
            if (f.isFile) f.copyTo(File(filesDir, "entretien-avant-import.txt"), overwrite = true)
        } catch (e: IOException) {
            // Pas de copie de secours : l'import ne supprime rien de toute façon.
        }
        val r = carnet.fusionner(autre)
        sauver()
        afficher()
        val parts = ArrayList<String>()
        if (r.piecesAjoutees > 0) parts.add(pluriel(r.piecesAjoutees.toLong(), "pièce") + " ajoutée" + (if (r.piecesAjoutees > 1) "s" else ""))
        if (r.piecesMisesAJour > 0) parts.add(pluriel(r.piecesMisesAJour.toLong(), "pièce") + " mise" + (if (r.piecesMisesAJour > 1) "s" else "") + " à jour")
        if (r.piecesRetirees > 0) parts.add(pluriel(r.piecesRetirees.toLong(), "pièce vide") + " retirée" + (if (r.piecesRetirees > 1) "s" else ""))
        if (r.lignesAjoutees > 0) parts.add(pluriel(r.lignesAjoutees.toLong(), "ligne") + " d'historique ajoutée" + (if (r.lignesAjoutees > 1) "s" else ""))
        if (r.lignesDejaLa > 0) parts.add(pluriel(r.lignesDejaLa.toLong(), "ligne") + " déjà présente" + (if (r.lignesDejaLa > 1) "s" else ""))
        Toast.makeText(this, if (parts.isEmpty()) "Rien de nouveau dans ce fichier." else "Fait : " + parts.joinToString(", ") + ".", Toast.LENGTH_LONG).show()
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
