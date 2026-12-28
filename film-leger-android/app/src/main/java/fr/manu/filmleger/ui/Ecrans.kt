package fr.manu.filmleger.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.manu.filmleger.Etat
import fr.manu.filmleger.Partage
import fr.manu.filmleger.Travail
import fr.manu.filmleger.VersionInstallee
import fr.manu.filmleger.logique.Calcul
import fr.manu.filmleger.logique.Mode
import fr.manu.filmleger.logique.Textes
import fr.manu.filmleger.moteur.Dossier
import fr.manu.filmleger.moteur.FilmChoisi
import fr.manu.filmleger.moteur.Paquet
import fr.manu.filmleger.moteur.PlusDePlace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.sqrt

@Composable
fun Appli(modele: Modele) {
    val etat by Travail.etat.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.systemBarsPadding()) {
            when (val e = etat) {
                is Etat.EnCours -> EcranTravail(e)
                is Etat.Fini -> EcranEnvoi(e.titre, e.resultat.fichiers, e.resultat.tailleAvant, e.resultat.avertissement, "Un autre film") { Travail.effacer() }
                is Etat.Echec -> EcranEchec(e.message, e.detail) { Travail.effacer() }
                Etat.Repos -> when (val p = modele.page) {
                    Page.Accueil -> EcranAccueil(modele)
                    Page.Lecture -> EcranLecture(modele)
                    is Page.Reglages -> EcranReglages(modele, p.choisi)
                    is Page.Envoi -> EcranEnvoi(p.fichier.name.removeSuffix(".mp4"), listOf(p.fichier), 0L, null, "Retour") { modele.retour() }
                    is Page.Illisible -> EcranEchec(p.message, p.detail) { modele.retour() }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Accueil

@Composable
private fun EcranAccueil(modele: Modele) {
    val context = LocalContext.current
    val choix = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let(modele::choisir)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp)) {
        Faisceau(1f, 0.16f, Modifier.fillMaxWidth().height(150.dp).padding(vertical = 8.dp))
        Spacer(Modifier.height(20.dp))
        Text("Film Léger", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "Réduit vos films pour qu'ils passent dans WhatsApp, en gardant la meilleure image possible.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        GrandBouton("Choisir un film") {
            choix.launch(arrayOf("video/*", "application/x-matroska", "application/octet-stream"))
        }
        val prets by produceState(emptyList<File>()) { value = withContext(Dispatchers.IO) { runCatching { Dossier.prets() }.getOrDefault(emptyList()) } }
        if (prets.isNotEmpty()) {
            Titre("Films prêts à envoyer")
            prets.take(8).forEach { f -> FilmPret(f) { modele.renvoyer(f) } }
        }
        Spacer(Modifier.height(28.dp))
        Explication("WhatsApp réduit les vidéos, mais pas les fichiers. L'appli envoie donc votre film comme un fichier, jusqu'à 2 Go : votre contact reçoit exactement la même image.")
        Explication("Tout se passe sur le téléphone. Vos films ne vont sur aucun serveur, et l'original n'est jamais modifié.")
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Version ${remember { VersionInstallee.nom(context) }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = {
                val apk = modele.apk
                if (apk == null) modele.chercherMiseAJour()
                else runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apk))) }
            }) { Text(modele.miseAJour ?: "Chercher une mise à jour", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun FilmPret(f: File, action: () -> Unit) = Surface(
    color = MaterialTheme.colorScheme.surfaceVariant,
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
) {
    Row(
        Modifier.clickable(role = Role.Button, onClick = action).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(f.name.removeSuffix(".mp4"), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(Textes.taille(f.length()), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Explication(texte: String) = Text(
    texte,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(vertical = 6.dp),
)

@Composable
private fun EcranLecture(modele: Modele) {
    BackHandler { modele.retour() }
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Spacer(Modifier.height(20.dp))
        Text("Lecture de la fiche du film…", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = modele::retour) { Text("Annuler") }
    }
}

// ---------------------------------------------------------------- Réglages

@Composable
private fun EcranReglages(modele: Modele, choisi: FilmChoisi) {
    BackHandler { modele.retour() }
    val context = LocalContext.current
    val film = choisi.film
    val devis = modele.devis(choisi)

    val autorisation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { accord ->
        if (Build.VERSION.SDK_INT > 29 || accord) modele.compresser(choisi)
        else Toast.makeText(context, "Sans cette autorisation, le film ne peut pas être enregistré.", Toast.LENGTH_LONG).show()
    }

    fun demarrer() {
        val permission = when {
            Build.VERSION.SDK_INT >= 33 -> Manifest.permission.POST_NOTIFICATIONS
            Build.VERSION.SDK_INT <= 29 -> Manifest.permission.WRITE_EXTERNAL_STORAGE
            else -> null
        }
        if (permission != null && ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED) {
            autorisation.launch(permission)
        } else {
            modele.compresser(choisi)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            TextButton(onClick = modele::retour, modifier = Modifier.padding(top = 4.dp)) { Text("‹ Autre film") }
            Text(
                Textes.titre(film.nom),
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Text(
                listOf(Textes.duree(film.dureeMs), "${film.largeur} × ${film.hauteur}", Textes.taille(film.taille)).joinToString("  ·  "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp),
            )

            if (Calcul.dejaAssezLeger(film)) {
                val enMp4 = film.nom.endsWith(".mp4", ignoreCase = true)
                val copiable = Mode.ORIGINALE in modele.modes(choisi)
                if (enMp4 || copiable) {
                    Spacer(Modifier.height(16.dp))
                    Encadre {
                        if (enMp4) {
                            Text("Inutile de le réduire", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(10.dp))
                            EnvoiDocument(film.nom, film.taille, "Choisissez « ${film.nom} ».")
                        } else {
                            Text("Inutile de le réduire", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Il pèse moins de 2 Go. L'appli peut juste le mettre en MP4, sans toucher à l'image, pour que tout le monde puisse le lire.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                            )
                            GrandBouton("Préparer sans perte") { modele.choisirMode(choisi, Mode.ORIGINALE); demarrer() }
                        }
                    }
                }
            }

            if (film.taille > Calcul.LIMITE_WHATSAPP) {
                Spacer(Modifier.height(16.dp))
                Encadre {
                    Text("Trop gros pour WhatsApp : 2 Go maximum", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Cette vidéo fait ${Textes.taille(film.taille)}. Coupez-la sans perte, ou réduisez-la : chaque fichier obtenu fera moins de 2 Go.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            Titre("Image")
            for (m in modele.modes(choisi)) {
                val d = modele.devisConseille(choisi, m)
                Choix(
                    titre = nomMode(m),
                    detail = detailMode(m, d.parties),
                    valeur = Textes.taille(d.tailleTotale),
                    choisi = m == modele.mode,
                ) { modele.choisirMode(choisi, m) }
            }

            val utiles = modele.partiesUtiles(choisi)
            if (modele.mode != Mode.ORIGINALE && utiles > 1) {
                Titre("Nombre de fichiers")
                Text(
                    "Couper le film laisse plus de place à l'image : chaque partie a droit à ses 2 Go.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                )
                for (n in 1..utiles) {
                    val d = modele.devis(choisi, n = n)
                    Choix(
                        titre = if (n == 1) "1 fichier" else "$n parties",
                        detail = "Image : ${Textes.note(d.note).replaceFirstChar { it.lowercase() }}",
                        valeur = Textes.taille(d.tailleTotale),
                        choisi = n == modele.parties,
                    ) { modele.parties = n }
                }
            }

            if (film.sons.size > 1) {
                Titre("Son")
                film.sons.forEachIndexed { i, piste ->
                    Choix(Textes.son(piste, i), null, null, piste == modele.son) { modele.son = piste }
                }
            }

            if (modele.mode != Mode.ORIGINALE && modele.hevcPossible(choisi)) {
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(modele.vieilAppareil, role = Role.Switch) { modele.changerCompatibilite(choisi, it) }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Pour un vieil appareil", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Lisible partout (H.264), mais image un peu moins fine à taille égale.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(modele.vieilAppareil, onCheckedChange = null)
                }
            }

            if (film.sousTitres > 0) {
                Text(
                    "Les sous-titres de ce film ne seront pas gardés.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp, top = 14.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
        }

        // Résumé toujours visible, avec le bouton.
        Column(Modifier.background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 24.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${Textes.taille(film.taille)} → ${Textes.taille(devis.tailleTotale)}" +
                            if (devis.parties > 1) " en ${devis.parties} fichiers" else "",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        if (devis.mode == Mode.ORIGINALE) "Image d'origine, intacte" else Textes.note(devis.note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Pastilles(devis.note)
            }
            Spacer(Modifier.height(12.dp))
            GrandBouton(if (devis.mode == Mode.ORIGINALE) (if (devis.parties > 1) "Couper le film" else "Préparer le film") else "Compresser") { demarrer() }
        }
    }
}

private fun nomMode(m: Mode) = when (m) {
    Mode.ORIGINALE -> "Sans aucune perte"
    Mode.MAXIMALE -> "Qualité maximale"
    Mode.EQUILIBREE -> "Équilibrée"
    Mode.LEGERE -> "Légère"
}

private fun detailMode(m: Mode, parties: Int) = when (m) {
    Mode.ORIGINALE -> if (parties > 1) "Image d'origine, coupée en $parties fichiers" else "Image d'origine, sans compression"
    Mode.MAXIMALE -> "Le mieux possible pour WhatsApp"
    Mode.EQUILIBREE -> "Belle image, envoi plus rapide"
    Mode.LEGERE -> "En 720p, pour regarder sur un téléphone"
}

// ---------------------------------------------------------------- Pendant

@Composable
private fun EcranTravail(e: Etat.EnCours) {
    val context = LocalContext.current
    var confirmer by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 28.dp),
    ) {
        Text(e.titre, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        e.etape?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
        Spacer(Modifier.height(36.dp))
        Text("${(e.fraction * 100).toInt()} %", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Faisceau(1f, 0.16f, Modifier.fillMaxWidth().height(110.dp), e.fraction)
        Spacer(Modifier.height(20.dp))
        Text(resteEnviron(e), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        Text(
            "Vous pouvez éteindre l'écran ou ouvrir une autre appli : une notification vous préviendra. Pour un film entier, branchez le téléphone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(32.dp))
        OutlinedButton(onClick = { confirmer = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Arrêter") }
    }
    if (confirmer) {
        AlertDialog(
            onDismissRequest = { confirmer = false },
            title = { Text("Arrêter la compression ?") },
            text = { Text("Le travail déjà fait sera perdu. Votre film d'origine n'est pas touché.") },
            confirmButton = { TextButton(onClick = { confirmer = false; Travail.annuler(context) }) { Text("Arrêter") } },
            dismissButton = { TextButton(onClick = { confirmer = false }) { Text("Continuer") } },
        )
    }
}

private fun resteEnviron(e: Etat.EnCours): String {
    val passe = System.currentTimeMillis() - e.debut
    if (e.fraction < 0.02f || passe < 8_000) return "Calcul du temps restant…"
    val reste = (passe * (1 - e.fraction) / e.fraction).toLong()
    return if (reste < 60_000) "Reste moins d'une minute" else "Reste environ ${Textes.duree(reste)}"
}

// ---------------------------------------------------------------- Après

@Composable
private fun EcranEnvoi(titre: String, fichiers: List<File>, avant: Long, avertissement: String?, sortie: String, quitter: () -> Unit) {
    BackHandler(onBack = quitter)
    val context = LocalContext.current
    val total = remember(fichiers) { fichiers.sumOf { it.length() } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp)) {
        Text("Prêt à envoyer", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(horizontal = 4.dp))
        Text(titre, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
        if (avant > 0) {
            Spacer(Modifier.height(8.dp))
            Faisceau(1f, (total.toFloat() / avant).coerceIn(0.05f, 1f), Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 4.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), Arrangement.SpaceBetween) {
                Text(Textes.taille(avant), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Textes.taille(total), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        avertissement?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
        }

        Spacer(Modifier.height(12.dp))
        Encadre {
            EnvoiDocument(
                nom = fichiers.first().name,
                taille = fichiers.maxOf { it.length() },
                choisir = if (fichiers.size > 1) "Choisissez les ${fichiers.size} parties du film. Elles sont dans Téléchargements, dossier ${Dossier.NOM}."
                else "Choisissez le film. Il est dans Téléchargements, dossier ${Dossier.NOM}.",
            )
        }

        Spacer(Modifier.height(12.dp))
        Encadre {
            Text("Ou dans un zip", style = MaterialTheme.typography.titleMedium)
            Text(
                "Sans perte aussi, et rien à chercher dans WhatsApp. Mais votre contact devra toucher le zip et choisir Extraire avant de regarder le film.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            fichiers.forEachIndexed { i, f ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                EnvoiZip(if (fichiers.size > 1) "Envoyer la partie ${i + 1} en zip" else "Envoyer en zip", Uri.fromFile(f), f.name, f.length())
            }
            TextButton(onClick = { copierModeDEmploi(context) }) { Text("Copier l'explication pour lui") }
        }

        fichiers.forEachIndexed { i, f ->
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (fichiers.size > 1) "Partie ${i + 1} · ${Textes.taille(f.length())}" else Textes.taille(f.length()),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { if (!Partage.regarder(context, f)) rate(context, "Aucun lecteur vidéo trouvé.") }) { Text("Regarder") }
                TextButton(onClick = { Partage.autreAppli(context, f) }) { Text("Autre appli") }
            }
        }
        Spacer(Modifier.height(20.dp))
        OutlinedButton(onClick = quitter, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(sortie) }
    }
}

@Composable
private fun Etape(numero: Int, texte: String) = Row(Modifier.padding(vertical = 5.dp)) {
    Box(Modifier.size(26.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
        Text("$numero", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
    }
    Spacer(Modifier.width(12.dp))
    Text(texte, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
}

@Composable
private fun EcranEchec(message: String, detail: String, retour: () -> Unit) {
    BackHandler(onBack = retour)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Spacer(Modifier.height(24.dp))
        Text("Ça n'a pas marché", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(12.dp))
        Text(message, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(20.dp))
        GrandBouton("Revenir", retour)
        Spacer(Modifier.height(28.dp))
        Text("Détail technique (à copier pour demander de l'aide)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        SelectionContainer { Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

// ---------------------------------------------------------------- Éléments communs

private fun rate(context: android.content.Context, texte: String) = Toast.makeText(context, texte, Toast.LENGTH_LONG).show()

private fun copierModeDEmploi(context: android.content.Context) {
    val texte = "Pour voir le film : touche le fichier .zip, choisis « Extraire », puis ouvre la vidéo. " +
        "Sur iPhone : touche le .zip, Partager, « Enregistrer dans Fichiers », puis touche-le dans l'appli Fichiers."
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Mode d'emploi", texte))
    rate(context, "Copié : collez-le dans la conversation.")
}

/** Un bouton par WhatsApp installé : met le film dans un zip, puis ouvre WhatsApp sur le choix du contact. */
@Composable
private fun EnvoiZip(texte: String, source: Uri, nom: String, taille: Long) {
    val context = LocalContext.current
    val portee = rememberCoroutineScope()
    val installes = remember { Partage.installes(context) }
    var avance by remember { mutableStateOf<Float?>(null) }
    if (installes.isEmpty()) {
        Text("WhatsApp n'est pas installé sur ce téléphone.", color = MaterialTheme.colorScheme.error)
        return
    }
    installes.forEachIndexed { i, (paquet, appli) ->
        if (i > 0) Spacer(Modifier.height(8.dp))
        val libelle = if (installes.size > 1) "$texte ($appli)" else texte
        SecondBouton(avance?.let { "Préparation… ${(it * 100).toInt()} %" } ?: libelle) {
            if (avance != null) return@SecondBouton
            avance = 0f
            portee.launch {
                try {
                    val zip = Paquet.preparer(context, source, nom, taille) { avance = it }
                    if (!Partage.zip(context, paquet, zip)) rate(context, "WhatsApp n'a pas pu s'ouvrir.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: PlusDePlace) {
                    rate(context, "Il manque ${Textes.taille(e.manque)} de place sur le téléphone pour préparer l'envoi.")
                } catch (_: Exception) {
                    rate(context, "Le film n'a pas pu être préparé.")
                } finally {
                    avance = null
                }
            }
        }
    }
}

/**
 * Envoi conseillé : par « Document », la vidéo part entière et intacte, et le contact la regarde d'un geste.
 * WhatsApp ne permet pas à une autre appli de joindre un document vidéo à sa place : on l'ouvre et on guide.
 */
@Composable
private fun EnvoiDocument(nom: String, taille: Long, choisir: String) {
    val context = LocalContext.current
    val installes = remember { Partage.installes(context) }
    Text("Vidéo entière, sans perte de qualité", style = MaterialTheme.typography.titleMedium)
    Text(
        "Limite de WhatsApp : 2 Go par fichier",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp),
    )
    Text(
        "Cette vidéo fait ${Textes.taille(taille)} : elle passe.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
    )
    Etape(1, "Touchez le bouton, puis choisissez la conversation.")
    Etape(2, "Touchez le trombone, puis l'icône Document. Pas les vidéos affichées en dessous : WhatsApp les réduit.")
    Etape(3, choisir)
    Spacer(Modifier.height(12.dp))
    if (installes.isEmpty()) {
        Text("WhatsApp n'est pas installé sur ce téléphone.", color = MaterialTheme.colorScheme.error)
        return
    }
    installes.forEachIndexed { i, (paquet, appli) ->
        if (i > 0) Spacer(Modifier.height(8.dp))
        GrandBouton("Envoyer en Document, sans perte" + if (installes.size > 1) " ($appli)" else "") {
            if (!Partage.ouvrir(context, paquet, nom)) rate(context, "WhatsApp n'a pas pu s'ouvrir.")
        }
    }
}

@Composable
private fun SecondBouton(texte: String, action: () -> Unit) = OutlinedButton(
    onClick = action,
    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
) { Text(texte, textAlign = TextAlign.Center) }

@Composable
private fun GrandBouton(texte: String, action: () -> Unit) = Button(
    onClick = action,
    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
    shape = MaterialTheme.shapes.medium,
) { Text(texte, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }

@Composable
private fun Titre(texte: String) = Text(
    texte,
    style = MaterialTheme.typography.headlineSmall,
    modifier = Modifier.padding(start = 4.dp, top = 26.dp, bottom = 10.dp),
)

@Composable
private fun Encadre(contenu: @Composable ColumnScope.() -> Unit) = Surface(
    color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = MaterialTheme.shapes.large,
    modifier = Modifier.fillMaxWidth(),
) { Column(Modifier.padding(16.dp), content = contenu) }

@Composable
private fun Choix(titre: String, detail: String?, valeur: String?, choisi: Boolean, action: () -> Unit) {
    Surface(
        color = if (choisi) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, if (choisi) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Row(
            Modifier.selectable(choisi, role = Role.RadioButton, onClick = action).padding(start = 6.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(choisi, onClick = null, modifier = Modifier.padding(10.dp))
            Column(Modifier.weight(1f)) {
                Text(titre, style = MaterialTheme.typography.titleMedium)
                detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            valeur?.let {
                Spacer(Modifier.width(8.dp))
                Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (choisi) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Qualité estimée, de 1 à 5. */
@Composable
private fun Pastilles(note: Int) = Row(
    Modifier.clearAndSetSemantics { },
    horizontalArrangement = Arrangement.spacedBy(5.dp),
) {
    for (i in 1..5) {
        Box(Modifier.size(10.dp).background(if (i <= note) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape))
    }
}

/**
 * Le faisceau du projecteur : large à gauche (le film d'origine), resserré à droite (le film léger).
 * `avance` éclaire le faisceau au fil de la compression.
 */
@Composable
private fun Faisceau(avant: Float, apres: Float, modifier: Modifier, avance: Float = 1f) {
    val lumiere = MaterialTheme.colorScheme.primary
    val ombre = MaterialTheme.colorScheme.surfaceVariant
    val ecran = MaterialTheme.colorScheme.onBackground
    Canvas(modifier.clearAndSetSemantics { }) {
        // Racine carrée : ce sont des surfaces qu'on compare, pas des hauteurs.
        val hg = size.height * sqrt(avant)
        val hd = size.height * sqrt(apres)
        val largeurFilm = (hd * 1.5f).coerceIn(14.dp.toPx(), size.width * 0.3f)
        val fin = size.width - largeurFilm - 6.dp.toPx()
        val milieu = size.height / 2
        val forme = Path().apply {
            moveTo(0f, milieu - hg / 2)
            lineTo(fin, milieu - hd / 2)
            lineTo(fin, milieu + hd / 2)
            lineTo(0f, milieu + hg / 2)
            close()
        }
        drawPath(forme, ombre)
        clipRect(right = fin * avance.coerceIn(0f, 1f)) {
            drawPath(forme, Brush.horizontalGradient(listOf(lumiere.copy(alpha = 0.25f), lumiere), endX = fin))
        }
        drawRoundRect(
            if (avance >= 1f) ecran else ombre,
            topLeft = Offset(size.width - largeurFilm, milieu - hd / 2),
            size = Size(largeurFilm, hd),
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
    }
}
