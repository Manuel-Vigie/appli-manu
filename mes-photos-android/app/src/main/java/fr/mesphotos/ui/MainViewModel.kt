package fr.mesphotos.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaScannerConnection
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.mesphotos.gallery.FolderItem
import fr.mesphotos.detect.AnimalKind
import fr.mesphotos.gallery.Gallery
import fr.mesphotos.gallery.Thumbs
import fr.mesphotos.logic.CopyPlan
import fr.mesphotos.logic.DupGroup
import fr.mesphotos.logic.FileHealth
import fr.mesphotos.logic.Health
import fr.mesphotos.logic.Verdict
import fr.mesphotos.logic.DuplicateReview
import fr.mesphotos.logic.Duplicates
import fr.mesphotos.logic.PhotoTags
import fr.mesphotos.logic.PlaceNamer
import fr.mesphotos.logic.CaptureNames
import fr.mesphotos.logic.RenameNames
import fr.mesphotos.logic.PlannedMove
import fr.mesphotos.logic.Planner
import fr.mesphotos.logic.Shortcut
import fr.mesphotos.logic.Shortcuts
import fr.mesphotos.logic.Tags
import fr.mesphotos.model.PhotoInfo
import fr.mesphotos.organize.FolderCleanup
import fr.mesphotos.organize.Organizer
import fr.mesphotos.organize.Trash
import fr.mesphotos.organize.TrashEntry
import fr.mesphotos.organize.Vault
import fr.mesphotos.organize.VaultEntry
import fr.mesphotos.organize.Verifier
import fr.mesphotos.scan.DateChoice
import fr.mesphotos.scan.PhotoScanner
import fr.mesphotos.storage.Access
import fr.mesphotos.storage.PhotoFiles
import fr.mesphotos.storage.Place
import fr.mesphotos.storage.Places
import fr.mesphotos.update.UpdateChecker
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

/** Où vont les photos choisies : la corbeille (on peut effacer pour de bon) ou « À l'écart » (rangées à part, jamais effacées). */
enum class MoveKind { TRASH, ASIDE, VAULT }

/** Ordres possibles pour la liste « Toutes les photos ». */
enum class AllOrder(val label: String) {
    NEWEST("Plus récentes"),
    OLDEST("Plus anciennes"),
    NAME("Nom"),
    BIGGEST("Plus grosses"),
}

/** Recherche spéciale : « toutes les photos et vidéos », sans mot à taper. */
/** Recherche spéciale : les photos d'une personne (« ★visage:3 »). */
const val FACE_PREFIX = "\u2605visage:"

/** Une personne pour l'écran des visages : son plus beau visage (photo + cadre) et son nombre de photos. */
class PersonCard(val id: Int, val photoCount: Int, val cover: File, val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Recherche spéciale : les photos intimes repérées, à mettre au coffre-fort. */
const val SENSITIVE_QUERY = "\u2605intimes"

/** Recherche spéciale : les photos d'animaux (« ★animaux:0 » = tous, puis 1, 2… = les familles de AnimalKind). */
const val ANIMAL_PREFIX = "\u2605animaux:"

/** Note minimale pour montrer une photo : les plus sûres, plus large, très large. */
private val SENSITIVE_LEVELS = floatArrayOf(0.4f, 0.2f, 0.08f)

const val ALL_QUERY = "\u2605toutes"

/** Recherche spéciale : toutes les vidéos, à la suite (l'album « Vidéos » ; rien n'est déplacé). */
const val VIDEOS_QUERY = "\u2605videos"

/** Un raccourci et le nombre de photos qu'il montre en ce moment. */
class ShortcutItem(val shortcut: Shortcut, val count: Int)

/** Une photo prête pour la recherche : le fichier et son chemin sans accents ni majuscules. */
class SearchEntry(val file: File, val text: String)

/** Résultat de la vérification des fichiers : combien sont sains, abîmés, brouillés… et où. */
class HealthReport(
    val total: Int,
    val counts: Map<Verdict, Int>,
    /** Fichiers à problème par date de modification (« 30/01/2026 », nombre), les plus nombreux d'abord. */
    val byDate: List<Pair<String, Int>>,
    /** Fichiers à problème par dossier de la carte. */
    val byFolder: List<Pair<String, Int>>,
    /** Quelques noms de fichiers à problème, avec leur diagnostic. */
    val samples: List<String>,
    val repairable: List<Pair<File, Health>>,
    /** Pour les fichiers « contenu inconnu » : les débuts de fichier les plus fréquents (4 premiers octets) et l'état de la fin. */
    val unknownKinds: List<Pair<String, Int>> = emptyList(),
    /** Analyse poussée des « contenu inconnu » : début / milieu / fin brouillés ou non, trace de JPEG ailleurs dans le fichier. */
    val deepKinds: List<Pair<String, Int>> = emptyList(),
    /** Les fichiers définitivement inutilisables (inconnus, brouillés, vides) : ceux qu'on propose de mettre à la corbeille. */
    val unusable: List<File> = emptyList(),
    val message: String? = null,
)

sealed interface UiState {
    data class Home(
        val access: Boolean,
        val hasCard: Boolean,
        /** Vrai quand l'appli travaille dans la mémoire du téléphone (téléphone sans carte SD). */
        val internal: Boolean = false,
        /** Photos et vidéos à ranger / déjà rangées (null tant que le comptage n'est pas fini). */
        val toSort: Int?,
        val sorted: Int?,
        val hasUndo: Boolean,
        val notice: String? = null,
        val noticeIsError: Boolean = false,
        /** Nombre de photos et vidéos à la corbeille. */
        val trashCount: Int = 0,
        /** Nombre de photos et vidéos mises à l'écart. */
        val asideCount: Int = 0,
    ) : UiState

    /** [total] = 0 : durée inconnue. */
    /** L'écran des visages : une vignette par personne. */
    data class Faces(
        val people: List<PersonCard>,
        /** Photos pas encore regardées par l'analyse. */
        val pending: Int,
        val analysed: Int,
        val message: String? = null,
    ) : UiState

    data class Working(val label: String, val done: Int, val total: Int, val onStop: (() -> Unit)? = null) : UiState

    data class Preview(
        val toMove: Int,
        val alreadyOk: Int,
        val undated: Int,
        /** Sans date fiable ET sans lieu : tous dans « Sans date ni lieu ». */
        val nothing: Int,
        /** Copies exactes à ranger dans « Doublons ». */
        val duplicates: Int = 0,
        val townsUnavailable: Boolean,
        /** Années et nombre de fichiers. */
        val years: List<Pair<String, Int>>,
    ) : UiState

    /** Fin du lot test : on regarde, puis on décide. */
    data class StepDone(val moved: Int, val remaining: Int, val folders: List<String>, val problems: List<String>) : UiState

    data class Done(
        val title: String,
        val details: String,
        val failures: List<String>,
        val hasUndo: Boolean,
        val success: Boolean,
        val cleanable: Int = 0,
    ) : UiState

    data class CleanConfirm(val folders: List<String>) : UiState

    /** Galerie : un dossier de « Photos rangées ». */
    data class Browse(
        val path: List<String>,
        val folders: List<FolderItem>,
        val files: List<File>,
        val message: String? = null,
        /** Nombre de fichiers qu'on vient de mettre à la corbeille et qu'on peut remettre d'un geste (0 = rien). */
        val undoTrash: Int = 0,
        /** Les raccourcis, montrés en haut de la page d'accueil des photos (à la racine seulement). */
        val shortcuts: List<ShortcutItem> = emptyList(),
        /** L'album « Vidéos » (à la racine) : combien de vidéos et la plus récente en couverture. */
        val videos: FolderItem? = null,
        /** Vrai pour l'album « Vidéos » : un classement qui ne correspond pas à de vrais dossiers (on ne choisit que des vidéos, pas des dossiers). */
        val virtual: Boolean = false,
        /** À la racine : nombre d'albums (dossiers) qu'il y a dans « Album photos » (0 = ne pas afficher). */
        val albumTotal: Int = 0,
    ) : UiState

    /** Résultat de « Vérifier les photos ». */
    data class HealthView(val report: HealthReport) : UiState
    /** Le coffre-fort ouvert : ce qu'il contient (jamais montré ailleurs dans l'appli). */
    data class VaultView(val entries: List<VaultEntry>, val message: String? = null) : UiState
    /** Tri rapide : les photos une par une ; un appui sur un nom (Manu, Famille, Ex…) la range dans le dossier de ce nom. */
    data class QuickSort(val files: List<File>, val index: Int, val targets: List<String>, val canUndo: Boolean, val message: String? = null) : UiState

    /** La corbeille (ou « À l'écart ») : ce qui a été mis de côté, à remettre (ou, pour la corbeille, à supprimer pour de bon). */
    data class TrashView(val entries: List<TrashEntry>, val message: String? = null, val kind: MoveKind = MoveKind.TRASH) : UiState

    /** Recherche par mots : les photos dont le chemin (album, nom du fichier…) contient tous les mots de [query]. */
    data class Search(
        val query: String,
        val results: List<File>,
        val message: String? = null,
        val undoTrash: Int = 0,
        /** Les raccourcis : tous quand rien n'est tapé, sinon ceux dont le nom ou le classement correspond. */
        val shortcuts: List<ShortcutItem> = emptyList(),
        /** Seulement pour « Toutes les photos » : l'ordre choisi. */
        val order: AllOrder? = null,
        val hideRenamed: Boolean = false,
        val renamedCount: Int = 0,
        /** Seulement pour « Photos intimes » : 0 = les plus sûres, 1 = plus large, 2 = très large. */
        val wideness: Int = 0,
        /** Seulement pour « Animaux » : nombre de photos pour « Tous » puis pour chaque famille (ordre de AnimalKind). */
        val animalCounts: List<Int> = emptyList(),
    ) : UiState

    /** Les doublons exacts, par groupes : la personne vérifie lequel garder avant que les autres aillent à la corbeille. */
    data class DupReview(val groups: List<DupGroup>, val message: String? = null, val undoTrash: Int = 0) : UiState

    /** Visionneuse plein écran. */
    data class Viewer(
        val path: List<String>,
        val files: List<File>,
        val index: Int,
        val backToDups: Boolean = false,
        val backToSearch: String? = null,
        /** Petit message affiché en bas (ex. « Renommée : … »). */
        val message: String? = null,
        /** Vrai quand on regarde une photo du coffre-fort. */
        val fromVault: Boolean = false,
        /** Augmente quand une photo est tournée : force le rechargement de l'image. */
        val rev: Int = 0,
    ) : UiState

}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private class RunState(
        var totalBefore: Int = 0,
        val executed: MutableList<PlannedMove> = ArrayList(),
        var moved: Int = 0,
        var failed: Int = 0,
        val failures: MutableList<String> = ArrayList(),
        var batches: Int = 0,
    )

    private val scanner = PhotoScanner()
    private val organizer = Organizer { paths ->
        // Prévient la galerie du téléphone : les photos apparaissent à leur nouvelle place.
        MediaScannerConnection.scanFile(app, paths.toTypedArray(), null, null)
    }
    private val journal = File(app.filesDir, "journal.tsv")

    private var place: Place? = null
    private var counts: Pair<Int, Int>? = null
    private var notice: String? = null
    private var noticeIsError = false

    private var plan: List<PlannedMove> = emptyList()
    private var pendingMoves: List<PlannedMove> = emptyList()
    private var remainingMoves: List<PlannedMove> = emptyList()
    private var run = RunState()
    private var browsePath: List<String> = emptyList()
    /** Non nul quand on parcourt l'album « Vidéos » (un classement par date virtuel : rien n'est déplacé) ; sinon null. */
    private var videoPath: List<String>? = null
    private var trashCount = 0
    private var asideCount = 0
    private var lastMoved: List<TrashEntry> = emptyList()
    private var lastKind = MoveKind.TRASH
    private var searchIndex: List<SearchEntry>? = null
    private var searchQuery = ""
    private var dupGroups: List<DupGroup> = emptyList()
    private val tags by lazy { Tags(File(getApplication<Application>().filesDir, "etiquettes.txt")).also { it.load() } }
    private val shortcuts by lazy { Shortcuts(File(getApplication<Application>().filesDir, "raccourcis.tsv")).also { it.load() } }

    private val photoTags by lazy { PhotoTags(File(getApplication<Application>().filesDir, "mots-photos.tsv")) }
    private val vault by lazy { Vault(File(getApplication<Application>().filesDir, "coffre")) }
    private var vaultOpen = false

    // Mise à jour
    var updateMessage: String? = null
        private set
    var updateUrl: String? = null
        private set

    private val _state = MutableStateFlow<UiState>(UiState.Working("Démarrage…", 0, 0))
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        resetOnce()
        refresh()
        // Comme une appli photo : on arrive directement sur le fil du temps (toutes les photos, par jour).
        if (place != null) openAllPhotos()
    }

    /**
     * Remise à zéro demandée par Manuel (V41), une seule fois : les raccourcis créés, la liste des mots et les mémoires de
     * recherche (visages, détection, reconnaissance) sont effacés. Les photos, le coffre-fort, la corbeille et « À l'écart » ne sont pas touchés.
     */
    private fun resetOnce() {
        val prefs = getApplication<Application>().getSharedPreferences("mesphotos", android.content.Context.MODE_PRIVATE)
        if (prefs.getBoolean("reinit_v41", false)) return
        val dir = getApplication<Application>().filesDir
        listOf("raccourcis.tsv", "etiquettes.txt", "etiquettes.tsv", "portraits.tsv", "visages.tsv", "nudite.tsv").forEach { runCatching { File(dir, it).delete() } }
        prefs.edit().putBoolean("reinit_v41", true).apply()
    }

    private fun hasUndo() = journal.exists() && journal.length() > 0

    private fun stashOf(p: Place, kind: MoveKind): Trash {
        // Prévient la galerie du téléphone : les photos disparaissent (ou reviennent) à leur place.
        val onChanged = { paths: List<String> -> MediaScannerConnection.scanFile(getApplication(), paths.toTypedArray(), null, null); Unit }
        return when (kind) {
            MoveKind.TRASH -> Trash(p.outputDir, onChanged)
            MoveKind.ASIDE -> Trash(p.outputDir, onChanged, dirName = Place.ASIDE_DIR, batched = false, indexName = ".index-mes-photos.tsv")
            MoveKind.VAULT -> throw IllegalStateException("Le coffre-fort n'est pas une corbeille.")
        }
    }

    private fun trashOf(p: Place) = stashOf(p, MoveKind.TRASH)

    /** Où revenir après un déplacement : à la recherche par mots si on en venait. */
    private fun returnQuery(): String? = when (val s = _state.value) {
        is UiState.Search -> s.query
        is UiState.Viewer -> s.backToSearch
        else -> null
    }

    private fun returnsToDups(): Boolean = when (val s = _state.value) {
        is UiState.DupReview -> true
        is UiState.Viewer -> s.backToDups
        else -> false
    }

    // ---- Accueil -------------------------------------------------------------------------------

    fun refresh(newNotice: String? = null, isError: Boolean = false) {
        searchIndex = null // les photos ont peut-être changé de place
        notice = newNotice
        noticeIsError = isError
        counts = null
        val access = Access.granted(getApplication())
        place = if (access) Places.detect(getApplication()).firstOrNull() else null
        publishHome(access)
        val current = place ?: return
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                trashCount = runCatching { trashOf(current).count() }.getOrDefault(0)
                asideCount = runCatching { stashOf(current, MoveKind.ASIDE).count() }.getOrDefault(0)
                runCatching { moveOldShots(current) }
                runCatching { scanner.counts(current) }.getOrDefault(0 to 0)
            }
            counts = found
            if (_state.value is UiState.Home) publishHome(true)
        }
    }

    private fun publishHome(access: Boolean) {
        _state.value = UiState.Home(
            access = access,
            hasCard = place != null,
            internal = place?.internal == true,
            toSort = counts?.first,
            sorted = counts?.second,
            hasUndo = hasUndo(),
            notice = notice,
            noticeIsError = noticeIsError,
            trashCount = trashCount,
            asideCount = asideCount,
        )
    }

    // ---- Où ranger : carte SD ou mémoire du téléphone ---------------------------------------------------

    fun storageChoice(): String = Places.choice(getApplication())

    fun hasSdCard(): Boolean = Places.hasCard(getApplication())

    /** Change l'endroit de travail. Rien n'est déplacé : les photos de l'autre endroit y restent telles quelles. */
    fun chooseStorage(value: String) {
        if (value == Places.choice(getApplication())) return
        Places.choose(getApplication(), value)
        videoPath = null
        browsePath = emptyList()
        refresh(if (value == Places.INTERNAL) "L'appli travaille maintenant dans la mémoire du téléphone. Rien n'a été déplacé." else "L'appli travaille maintenant sur la carte SD. Rien n'a été déplacé.")
    }

    // ---- Tri rapide -----------------------------------------------------------------------------

    private var quickOwn: List<String> = emptyList()
    /** Dernière photo classée : où elle était, où elle est maintenant, et à quel rang on était. */
    private var quickLast: Triple<File, File, Int>? = null

    private fun quickTargets(): List<String> =
        (quickOwn + shortcuts.all().map { it.name }).distinctBy { Gallery.normalize(it) }.sortedBy { Gallery.normalize(it) }

    /** Ouvre le tri rapide : les photos déjà datées mais pas encore dans un dossier à vous, les plus récentes d'abord. */
    fun openQuickSort() {
        val current = place ?: return
        viewModelScope.launch {
            _state.value = UiState.Working("Préparation du tri rapide…", 0, 0)
            val (files, own) = withContext(Dispatchers.IO) {
                val found = PhotoFiles.list(current, includeSorted = true)
                val candidates = found.filter { it.relative?.firstOrNull() == Planner.PHOTOS && !Planner.isOwnFolder(it.relative) && !PhotoFiles.isVideo(it.file) }
                    .map { it.file }.sortedByDescending { it.lastModified() }
                val journees = File(current.outputDir, Planner.PHOTOS)
                val folders = journees.listFiles { f -> f.isDirectory && Planner.isOwnFolder(listOf(Planner.PHOTOS, f.name)) }?.map { it.name } ?: emptyList()
                candidates to folders
            }
            quickOwn = own
            quickLast = null
            if (files.isEmpty()) { refresh("Aucune photo à trier : toutes sont déjà dans vos dossiers."); return@launch }
            _state.value = UiState.QuickSort(files, 0, quickTargets(), canUndo = false)
        }
    }

    private fun quickNext(s: UiState.QuickSort, index: Int, message: String?) {
        if (index >= s.files.size) {
            quickLast = null
            refresh("Tri rapide terminé.")
            return
        }
        _state.value = s.copy(index = index, targets = quickTargets(), canUndo = quickLast != null, message = message)
    }

    fun quickSkip() {
        val s = _state.value as? UiState.QuickSort ?: return
        quickNext(s, s.index + 1, null)
    }

    /** Range la photo en cours dans « Journées / [label] » et ajoute le mot devant son nom ; [isNew] : mot nouveau, qui devient aussi un raccourci. */
    fun quickAssign(label: String, isNew: Boolean) {
        val s = _state.value as? UiState.QuickSort ?: return
        val file = s.files.getOrNull(s.index) ?: return
        val current = place ?: return
        val clean = label.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val target = withContext(Dispatchers.IO) {
                val dir = File(File(current.outputDir, Planner.PHOTOS), Planner.sanitize(clean))
                if (!file.isFile || (!dir.isDirectory && !dir.mkdirs())) return@withContext null
                val hasWord = Gallery.matches(Gallery.normalize(file.name), Gallery.terms(clean))
                val name = (if (hasWord) file.name else RenameNames.build(clean, file.name, keepOriginal = true)) ?: return@withContext null
                val moved = RenameNames.unique(dir, name)
                if (file.renameTo(moved) && moved.isFile && !file.exists()) {
                    MediaScannerConnection.scanFile(getApplication(), arrayOf(file.absolutePath, moved.absolutePath), null, null)
                    updateJournalPath(file, moved)
                    moved
                } else null
            }
            if (target == null) {
                _state.value = s.copy(message = "Impossible de ranger cette photo : elle reste où elle est.")
                return@launch
            }
            searchIndex = null
            if (isNew && !hasShortcutNamed(clean)) shortcuts.put(clean, "", clean)
            if (quickOwn.none { Gallery.normalize(it) == Gallery.normalize(clean) }) quickOwn = quickOwn + Planner.sanitize(clean)
            quickLast = Triple(file, target, s.index)
            quickNext(s, s.index + 1, "Rangée dans « ${Planner.sanitize(clean)} ».")
        }
    }

    /** Remet la dernière photo classée à sa place d'avant (et son ancien nom) et la remontre. */
    fun quickUndo() {
        val s = _state.value as? UiState.QuickSort ?: return
        val (orig, moved, index) = quickLast ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                if (moved.isFile && !orig.exists() && orig.parentFile?.isDirectory == true && moved.renameTo(orig)) {
                    MediaScannerConnection.scanFile(getApplication(), arrayOf(moved.absolutePath, orig.absolutePath), null, null)
                    updateJournalPath(moved, orig)
                    true
                } else false
            }
            searchIndex = null
            if (ok) {
                quickLast = null
                quickNext(s, index, "Remise comme avant.")
            } else _state.value = s.copy(message = "Impossible de remettre cette photo.")
        }
    }

    fun onResume() {
        if (_state.value is UiState.Home) refresh(notice, noticeIsError)
    }

    fun showNotice(message: String, isError: Boolean = false) {
        notice = message
        noticeIsError = isError
        if (_state.value is UiState.Home) publishHome(Access.granted(getApplication()))
    }

    // ---- Appareil photo ------------------------------------------------------------------------
    // L'appareil photo du téléphone fait la photo ; l'appli lui indique où l'enregistrer : sur la carte SD,
    // dans « Photos à trier » (hors de « Photos rangées »), d'où le prochain « Ranger » la classe par date.

    /** Un fichier vide, prêt à recevoir la photo, dans « Photos à trier » ; null s'il n'y a pas de carte ou si on ne peut pas y écrire. */
    fun newShotFile(label: String = ""): File? {
        val current = place ?: return null
        val dir = current.captureDir
        return try {
            if (!dir.isDirectory && !dir.mkdirs()) return null
            val target = RenameNames.unique(dir, CaptureNames.fileName(System.currentTimeMillis(), label = label))
            if (target.createNewFile()) target else null
        } catch (e: Exception) {
            null
        }
    }

    /** Les mots proposés avant la photo (« Immatriculation », « Véhicule », « Montagne »…), à compléter. */
    fun tagChoices(): List<String> = (tags.all() + shortcuts.all().map { it.name }).distinctBy { Gallery.normalize(it) }

    /** Ajoute un mot à la liste ; retourne le mot gardé (null si vide). */
    fun addTag(typed: String): String? = tags.add(typed)

    fun removeTag(tag: String) = tags.remove(tag)

    /** Ramène dans « Photos rangées / Photos à trier » les photos prises avant la V17 (elles étaient à la racine de la carte, hors de la galerie). */
    private fun moveOldShots(current: Place) {
        val old = current.legacyCaptureDir
        val files = old.listFiles { f -> f.isFile && PhotoFiles.mimeOf(f) != null && f.length() > 0 } ?: return
        if (files.isEmpty()) return
        val dir = current.captureDir
        if (!dir.isDirectory && !dir.mkdirs()) return
        val touched = ArrayList<String>()
        for (f in files) {
            val target = RenameNames.unique(dir, f.name)
            if (f.renameTo(target) && target.isFile && !f.exists()) {
                touched += f.absolutePath
                touched += target.absolutePath
            }
        }
        if (touched.isNotEmpty()) MediaScannerConnection.scanFile(getApplication(), touched.toTypedArray(), null, null)
        old.delete() // ne réussit que si le dossier est vide
    }

    /** Retour de l'appareil photo : [ok] vrai si la photo a été prise. On montre tout de suite la photo enregistrée. */
    fun photoTaken(file: File, ok: Boolean) {
        if (ok && file.isFile && file.length() > 0) {
            MediaScannerConnection.scanFile(getApplication(), arrayOf(file.absolutePath), null, null)
            val current = place
            viewModelScope.launch {
                searchIndex = null
                val folder = file.parentFile
                val siblings = withContext(Dispatchers.IO) { if (folder != null) Gallery.media(folder) else listOf(file) }
                val files = if (siblings.any { it.absolutePath == file.absolutePath }) siblings else siblings + file
                val path = if (current != null && folder != null) folder.toRelativeString(current.outputDir).split('/').filter { it.isNotEmpty() } else emptyList()
                browsePath = path
                _state.value = UiState.Viewer(
                    path, files, files.indexOfFirst { it.absolutePath == file.absolutePath }.coerceAtLeast(0),
                    message = "Photo enregistrée dans « Photos rangées / ${Place.CAPTURE_DIR} » : ${file.name}.\nTouchez l'étoile pour en faire un raccourci.",
                )
            }
            return
        }
        // Photo annulée, ou appareil photo qui n'a pas écrit au bon endroit : on ne laisse pas de fichier vide.
        if (file.isFile && file.length() == 0L) file.delete()
        if (ok) {
            refresh(
                "L'appareil photo du téléphone n'a pas enregistré la photo à l'endroit prévu (« ${Place.CAPTURE_DIR} » sur la carte). Rien n'a été perdu ni déplacé. Si la photo a été prise, regardez dans la galerie du téléphone.",
                isError = true,
            )
        } else {
            refresh("Aucune photo enregistrée : l'appareil photo a été fermé sans prendre de photo. Si elle a été prise quand même, regardez dans la galerie du téléphone.")
        }
    }

    fun backToStart() {
        videoPath = null
        plan = emptyList()
        pendingMoves = emptyList()
        remainingMoves = emptyList()
        refresh()
    }

    // ---- Ranger --------------------------------------------------------------------------------

    /** Analyse TOUTE la carte (même ce qui est déjà rangé) pour tout remettre à sa vraie date, puis montre l'aperçu. */
    /**
     * Avec la carte SD : avant de ranger, les photos et vidéos de la mémoire du téléphone (DCIM, Pictures, Movies, Download et
     * WhatsApp) sont COPIÉES sur la carte, dans « Depuis le téléphone », puis l'original n'est effacé qu'une fois la copie
     * vérifiée (même taille, même date). Elles sont ensuite rangées par date avec les autres. Retourne (copiées, échecs).
     */
    private suspend fun importFromPhone(current: Place): Pair<Int, Int> {
        if (current.internal) return 0 to 0
        return withContext(Dispatchers.IO) {
            val phone = android.os.Environment.getExternalStorageDirectory() ?: return@withContext 0 to 0
            if (!phone.isDirectory || phone.absolutePath == current.root.absolutePath) return@withContext 0 to 0
            val sources = listOf(
                "Appareil photo" to File(phone, "DCIM"),
                "Images" to File(phone, "Pictures"),
                "Vidéos" to File(phone, "Movies"),
                "Téléchargements" to File(phone, "Download"),
                "WhatsApp" to File(phone, "Android/media/com.whatsapp/WhatsApp/Media"),
                "WhatsApp" to File(phone, "WhatsApp/Media"),
                "WhatsApp Business" to File(phone, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media"),
            )
            val skipDirs = setOf("WhatsApp Stickers", "WhatsApp Profile Photos", "thumbnails")
            val todo = ArrayList<Pair<String, File>>()
            fun walk(group: String, dir: File, depth: Int) {
                if (depth > 12) return
                for (child in dir.listFiles() ?: return) {
                    if (child.name.startsWith(".")) continue
                    if (child.isDirectory) { if (child.name !in skipDirs) walk(group, child, depth + 1) }
                    else if (PhotoFiles.mimeOf(child) != null && child.length() > 0) todo += group to child
                }
            }
            sources.forEach { (group, dir) -> if (dir.isDirectory) walk(group, dir, 0) }
            if (todo.isEmpty()) return@withContext 0 to 0
            val total = todo.sumOf { it.second.length() }
            if (current.root.usableSpace < total + 200L * 1024 * 1024) return@withContext 0 to todo.size // pas assez de place : rien n'est touché
            val base = File(current.root, "Depuis le téléphone")
            val touched = ArrayList<String>()
            var done = 0
            var failed = 0
            for ((i, item) in todo.withIndex()) {
                val (group, src) = item
                if (i % 5 == 0) _state.value = UiState.Working("Copie depuis le téléphone vers la carte…", i, todo.size)
                try {
                    val dir = File(base, group)
                    if (!dir.isDirectory && !dir.mkdirs()) { failed++; continue }
                    val target = RenameNames.unique(dir, src.name)
                    val size = src.length()
                    val date = src.lastModified()
                    src.copyTo(target, overwrite = false)
                    target.setLastModified(date)
                    if (target.length() == size && src.length() == size) {
                        if (src.delete()) { touched += src.absolutePath; touched += target.absolutePath; done++ } else failed++
                    } else {
                        target.delete(); failed++
                    }
                } catch (e: Exception) { failed++ }
            }
            if (touched.isNotEmpty()) MediaScannerConnection.scanFile(getApplication(), touched.toTypedArray(), null, null)
            done to failed
        }
    }

    fun analyze() {
        val current = place ?: return
        viewModelScope.launch {
            try {
                val fromPhone = importFromPhone(current)
                if (fromPhone.first == 0 && fromPhone.second > 0) {
                    refresh("Les photos de la mémoire du téléphone n'ont pas pu être copiées sur la carte (place insuffisante ou fichiers bloqués). Rien n'a été effacé du téléphone.", isError = true)
                    return@launch
                }
                _state.value = UiState.Working("Recherche des photos et vidéos…", 0, 0)
                val scanned = withContext(Dispatchers.IO) {
                    scanner.scan(current, includeSorted = true) { found ->
                        _state.value = UiState.Working("Recherche… $found trouvés", 0, 0)
                    }
                }
                if (scanned.isEmpty()) {
                    refresh("Aucune photo ni vidéo trouvée sur la carte SD.")
                    return@launch
                }
                _state.value = UiState.Working("Recherche des doublons…", 0, 0)
                val split = withContext(Dispatchers.IO) {
                    Duplicates.split(scanned, onProgress = { done, total ->
                        if (done % 20 == 0) _state.value = UiState.Working("Recherche des doublons…", done, total)
                    })
                }
                val (dayPlaces, townsUnavailable) = findDayPlaces(split.originals)
                plan = Planner.plan(split.originals, dayPlaces = dayPlaces) +
                    split.duplicates.map { PlannedMove(it, Planner.duplicateFolder(it)) }
                // Ce qui est déjà au bon endroit ne bouge pas.
                pendingMoves = plan.filter { it.photo.currentFolder != it.folder }
                val dated = plan.filter { it.folder.firstOrNull() == Planner.PHOTOS }
                val years = dated.groupingBy { it.folder.getOrNull(1) ?: "" }.eachCount()
                    .filterKeys { it != Planner.UNDATED && it != Planner.NOTHING }
                    .toList().sortedByDescending { it.first }
                _state.value = UiState.Preview(
                    toMove = pendingMoves.size,
                    alreadyOk = plan.size - pendingMoves.size,
                    undated = dated.count { it.photo.dateGuessed && it.photo.hasGps },
                    nothing = dated.count { it.photo.dateGuessed && !it.photo.hasGps },
                    duplicates = pendingMoves.count { it.folder.firstOrNull() == Planner.DUPLICATES },
                    townsUnavailable = townsUnavailable,
                    years = years,
                )
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    /** Ville où l'on était chaque jour, d'après le GPS (nécessite internet). */
    private suspend fun findDayPlaces(list: List<PhotoInfo>): Pair<Map<LocalDate, String>, Boolean> {
        val zone = ZoneId.systemDefault()
        val byDay = list.filter { it.hasGps && !it.dateGuessed }
            .groupBy { Instant.ofEpochMilli(it.takenAt).atZone(zone).toLocalDate() }
        val namer = PlaceNamer(getApplication())
        val result = LinkedHashMap<LocalDate, String>()
        var n = 0
        for ((date, photos) in byDay) {
            val main = photos.groupBy { "${(it.lat!! * 50).roundToInt()}:${(it.lon!! * 50).roundToInt()}" }
                .maxByOrNull { it.value.size }?.value?.firstOrNull()
            val town = main?.let { namer.nameFor(it.lat!!, it.lon!!) }
            if (town != null) result[date] = town
            n++
            if (n % 10 == 0) _state.value = UiState.Working("Recherche des villes…", n, byDay.size)
        }
        return result to (byDay.isNotEmpty() && result.isEmpty())
    }

    private fun cleanupFor(p: Place) = FolderCleanup(p.root, setOf(p.root, p.outputDir))

    /** « Ranger » : toujours par petits lots, un lot test de 10 fichiers d'abord. */
    fun confirm() {
        val current = place ?: return
        val all = pendingMoves
        if (all.isEmpty()) {
            refresh("Tout est déjà bien rangé.")
            return
        }
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Comptage avant rangement…", 0, 0)
                val before = withContext(Dispatchers.IO) { PhotoFiles.list(current, includeSorted = true).size }
                run = RunState(totalBefore = before)
                val first = all.take(FIRST_BATCH)
                remainingMoves = all.drop(first.size)
                runBatch(current, first, all.size)
                if (remainingMoves.isEmpty()) finish(current, stopped = false) else showStep(first)
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    private suspend fun runBatch(current: Place, batch: List<PlannedMove>, grandTotal: Int) {
        val offset = run.executed.size
        _state.value = UiState.Working("Rangement en cours…", offset, grandTotal)
        val r = withContext(Dispatchers.IO) {
            organizer.execute(current.outputDir, batch, journal, null, append = run.batches > 0) { done, _ ->
                if (done % 5 == 0 || done == batch.size) _state.value = UiState.Working("Rangement en cours…", offset + done, grandTotal)
            }
        }
        run.batches++
        run.executed += batch
        run.moved += r.moved
        run.failed += r.failed
        r.failures.forEach { if (run.failures.size < 8) run.failures += it }
    }

    private suspend fun showStep(batch: List<PlannedMove>) {
        val problems = withContext(Dispatchers.IO) { Verifier.checkMoves(batch, journal).third }
        pendingMoves = emptyList()
        _state.value = UiState.StepDone(
            moved = run.moved,
            remaining = remainingMoves.size,
            folders = batch.map { it.folder.joinToString(" / ") }.distinct().take(5),
            problems = problems.take(5) + run.failures.take(3),
        )
    }

    fun continueSteps() {
        val current = place ?: return
        val rest = remainingMoves
        viewModelScope.launch {
            try {
                remainingMoves = emptyList()
                runBatch(current, rest, run.executed.size + rest.size)
                finish(current, stopped = false)
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    fun stopSteps() {
        val current = place ?: return
        val left = remainingMoves.size
        remainingMoves = emptyList()
        viewModelScope.launch {
            try {
                finish(current, stopped = true, notDone = left)
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    fun cancelSteps() {
        remainingMoves = emptyList()
        undo()
    }

    /** Vérification complète puis écran de résultat. */
    private suspend fun finish(current: Place, stopped: Boolean, notDone: Int = 0) {
        _state.value = UiState.Working("Vérification complète…", 0, 0)
        val (report, cleanable) = withContext(Dispatchers.IO) {
            val leftNames = if (stopped) emptyList() else PhotoFiles.list(current, includeSorted = false).map { it.file.name }
            val after = PhotoFiles.list(current, includeSorted = true).size
            val rep = Verifier.report(Verifier.checkMoves(run.executed, journal), leftNames, run.totalBefore, after, 0)
            rep to organizer.foldersThatWouldBeRemoved(organizer.oldFoldersFromJournal(journal), cleanupFor(current)).size
        }
        pendingMoves = emptyList()
        val lines = ArrayList<String>()
        lines += "${run.moved} photo(s) et vidéo(s) rangées par date dans « ${Place.OUTPUT_DIR} »."
        if (stopped && notDone > 0) lines += "Rangement arrêté : $notDone fichier(s) n'ont pas été touchés."
        if (run.failed > 0) lines += "${run.failed} fichier(s) n'ont pas pu être déplacés et sont restés en place."
        lines += report.lines()
        if (cleanable > 0) lines += "$cleanable ancien(s) dossier(s) sont maintenant vides. Rien n'est supprimé pour l'instant."
        val success = run.failed == 0 && report.allGood
        _state.value = UiState.Done(
            title = when {
                run.moved == 0 && run.failed > 0 -> "Le rangement a échoué"
                success -> "Rangement terminé et vérifié"
                else -> "Rangement terminé, à vérifier"
            },
            details = lines.joinToString("\n"),
            failures = run.failures,
            hasUndo = hasUndo(),
            success = success,
            cleanable = cleanable,
        )
    }

    fun undo() {
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Annulation en cours…", 0, 0)
                val result = withContext(Dispatchers.IO) {
                    organizer.undo(journal) { done, total ->
                        if (done % 5 == 0 || done == total) _state.value = UiState.Working("Annulation en cours…", done, total)
                    }
                }
                _state.value = UiState.Done(
                    title = "Rangement annulé",
                    details = "${result.moved} fichier(s) remis à leur place d'origine." +
                        if (result.failed > 0) "\n${result.failed} élément(s) n'ont pas pu être annulés." else "",
                    failures = result.failures,
                    hasUndo = hasUndo(),
                    success = result.failed == 0,
                )
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    // ---- Suppression des anciens dossiers vides (étape séparée, avec liste) --------------------

    fun askClean() {
        val current = place ?: return
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                organizer.foldersThatWouldBeRemoved(organizer.oldFoldersFromJournal(journal), cleanupFor(current))
            }
            if (list.isEmpty()) refresh("Aucun ancien dossier vide à supprimer.")
            else _state.value = UiState.CleanConfirm(list.map { it.toRelativeString(current.root) })
        }
    }

    fun confirmClean() {
        val current = place ?: return
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Suppression des dossiers vides…", 0, 0)
                val (removed, kept) = withContext(Dispatchers.IO) {
                    organizer.removeEmptyFolders(organizer.oldFoldersFromJournal(journal), cleanupFor(current))
                }
                val lines = ArrayList<String>()
                lines += "$removed ancien(s) dossier(s) vide(s) supprimé(s). Aucune photo ni vidéo n'a été touchée."
                if (kept.isNotEmpty()) lines += "Gardé(s) car il reste des fichiers dedans : ${kept.joinToString(", ") { "« $it »" }}."
                _state.value = UiState.Done(
                    title = "Anciens dossiers supprimés",
                    details = lines.joinToString("\n"),
                    failures = emptyList(),
                    hasUndo = hasUndo(),
                    success = true,
                )
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    // ---- Galerie -------------------------------------------------------------------------------

    fun openGallery() = browse(emptyList())

    fun browse(path: List<String>) {
        if (place == null) return
        videoPath = null
        viewModelScope.launch {
            _state.value = UiState.Working("Ouverture…", 0, 0)
            showBrowse(path)
        }
    }

    /**
     * Affiche un dossier de la galerie. Si le dossier est (devenu) vide, on remonte au premier dossier qui contient
     * encore quelque chose. [undoCount] : combien de fichiers on peut remettre d'un geste (bouton « Annuler »).
     */
    private suspend fun showBrowse(startPath: List<String>, message: String? = null, undoCount: Int = 0) {
        val current = place ?: return
        videoPath?.let { return showVideoBrowse(it, message, undoCount) }
        var path = startPath
        var listing = withContext(Dispatchers.IO) { Gallery.list(current.outputDir, path) }
        while (path.isNotEmpty() && listing.folders.isEmpty() && listing.files.isEmpty()) {
            path = path.dropLast(1)
            listing = withContext(Dispatchers.IO) { Gallery.list(current.outputDir, path) }
        }
        browsePath = path
        val empty = listing.folders.isEmpty() && listing.files.isEmpty()
        val items = if (path.isEmpty()) withContext(Dispatchers.IO) { shortcutItems(allShortcuts(), searchIndex ?: buildSearchIndex(current)) } else emptyList()
        val videos = if (path.isEmpty()) withContext(Dispatchers.IO) {
            val all = (searchIndex ?: buildSearchIndex(current)).map { it.file }.filter { PhotoFiles.isVideo(it) }
            if (all.isEmpty()) null else FolderItem("Vidéos", all.size, all.first())
        } else null
        val albumTotal = if (path.isEmpty()) withContext(Dispatchers.IO) { Gallery.list(current.outputDir, listOf(Planner.PHOTOS)).folders.size } else 0
        _state.value = UiState.Browse(
            path, listing.folders, listing.files, videos = videos, albumTotal = albumTotal,
            message = message ?: if (empty && path.isEmpty() && items.isEmpty()) "Rien à voir pour l'instant : rangez d'abord vos photos." else null,
            undoTrash = undoCount,
            shortcuts = items,
        )
    }

    fun browseInto(name: String) {
        val inVideos = videoPath
        if (inVideos != null) { viewModelScope.launch { showVideoBrowse(inVideos + name) }; return }
        browse(browsePath + name)
    }

    /** Remonte d'un dossier ; depuis la racine, retourne à l'accueil. */
    fun browseUp() {
        val inVideos = videoPath
        if (inVideos != null) {
            if (inVideos.isEmpty()) openGallery() else viewModelScope.launch { showVideoBrowse(inVideos.dropLast(1)) }
            return
        }
        if (browsePath.isEmpty()) backToStart() else browse(browsePath.dropLast(1))
    }

    /** L'album « Vidéos » : l'ouvre comme un album (année, mois, jour…), avec seulement les vidéos. Rien n'est déplacé. */
    fun openVideos() {
        if (place == null) return
        viewModelScope.launch {
            _state.value = UiState.Working("Ouverture…", 0, 0)
            showVideoBrowse(emptyList())
        }
    }

    /** Les vidéos classées comme les albums par date : les mêmes dossiers (année, mois, jour…), sans les photos. [path] : dossiers déjà ouverts. */
    private suspend fun showVideoBrowse(path: List<String>, message: String? = null, undoCount: Int = 0) {
        val current = place ?: return
        videoPath = path
        browsePath = emptyList()
        val (folders, files) = withContext(Dispatchers.IO) {
            val root = current.outputDir
            val under = (searchIndex ?: buildSearchIndex(current)).map { it.file }.filter { PhotoFiles.isVideo(it) }.mapNotNull { f ->
                val rel = (f.parentFile ?: root).toRelativeString(root).split('/').filter { it.isNotEmpty() }
                if (rel.size >= path.size && rel.take(path.size) == path) f to rel else null
            }
            val direct = under.filter { it.second.size == path.size }.map { it.first }.sortedBy { it.name.lowercase() }
            val groups = under.filter { it.second.size > path.size }.groupBy { it.second[path.size] }
            val folders = groups.map { (name, list) -> FolderItem(name, list.size, list.first().first, list.mapNotNull { it.second.getOrNull(path.size + 1) }.distinct().size) }
                .sortedWith(Comparator { a, b -> Gallery.compareFolders(a.name, b.name) })
            folders to direct
        }
        val empty = folders.isEmpty() && files.isEmpty()
        _state.value = UiState.Browse(
            listOf("Vidéos") + path, folders, files,
            message = message ?: if (empty) "Aucune vidéo pour l'instant." else null,
            undoTrash = undoCount,
            virtual = true,
        )
    }

    fun openViewer(files: List<File>, index: Int) {
        _state.value = UiState.Viewer(browsePath, files, index, backToDups = returnsToDups(), backToSearch = returnQuery())
    }

    fun closeViewer() {
        val viewer = _state.value as? UiState.Viewer
        val query = viewer?.backToSearch
        when {
            viewer?.fromVault == true -> if (vaultOpen) openVault() else backToStart()
            viewer?.backToDups == true -> viewModelScope.launch { showDupReview() }
            query != null -> search(query)
            videoPath != null -> viewModelScope.launch { showVideoBrowse(videoPath ?: emptyList()) }
            else -> browse(browsePath)
        }
    }

    // ---- Corbeille et « À l'écart » -------------------------------------------------------------

    private fun countText(n: Int) = if (n > 1) "$n fichiers" else "$n fichier"

    private fun refreshStashCounts(current: Place) {
        trashCount = runCatching { trashOf(current).count() }.getOrDefault(trashCount)
        asideCount = runCatching { stashOf(current, MoveKind.ASIDE).count() }.getOrDefault(asideCount)
    }

    /**
     * Met de côté les photos [files] et tout le contenu des dossiers [folderNames] (du dossier qu'on regarde) :
     * à la corbeille, ou « À l'écart ». Rien n'est effacé : c'est un déplacement vérifié, qu'on peut annuler.
     */
    fun moveSelection(kind: MoveKind, folderNames: Set<String>, files: List<File>) {
        if (kind == MoveKind.VAULT) {
            moveToVault(folderNames, files)
            return
        }
        val current = place ?: return
        val base = browsePath
        val toDups = returnsToDups()
        val toSearch = returnQuery()
        val label = if (kind == MoveKind.TRASH) "Mise à la corbeille…" else "Mise à l'écart…"
        viewModelScope.launch {
            try {
                _state.value = UiState.Working(label, 0, 0)
                val result = withContext(Dispatchers.IO) {
                    val parent = base.fold(current.outputDir) { acc, name -> File(acc, name) }
                    val all = LinkedHashSet<File>(files)
                    folderNames.forEach { name -> all += Gallery.media(File(parent, name)) }
                    stashOf(current, kind).moveToTrash(all.toList()) { done, total ->
                        if (done % 10 == 0 || done == total) _state.value = UiState.Working(label, done, total)
                    }
                }
                lastMoved = result.entries
                lastKind = kind
                searchIndex = null
                withContext(Dispatchers.IO) { refreshStashCounts(current) }
                val lines = ArrayList<String>()
                lines += when {
                    result.done == 0 -> "Rien n'a été déplacé."
                    kind == MoveKind.TRASH -> "${countText(result.done)} à la corbeille. Rien n'est effacé : vous pouvez les remettre."
                    else -> "${countText(result.done)} mis à l'écart, hors de la galerie. Dossier sur la carte : « ${Place.OUTPUT_DIR} / ${Place.ASIDE_DIR} »."
                }
                if (result.failed > 0) lines += "${result.failed} fichier(s) n'ont pas pu être déplacés et sont restés en place."
                result.failures.take(2).forEach { lines += it }
                val message = lines.joinToString("\n")
                when {
                    toDups -> showDupReview(message, result.done)
                    toSearch != null -> showSearch(toSearch, message, result.done)
                    else -> showBrowse(base, message = message, undoCount = result.done)
                }
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    // ---- Vérification des fichiers -----------------------------------------------------------------
    // Lit le début (et la fin) de chaque photo et vidéo de la carte pour repérer celles qui sont vides, coupées,
    // brouillées (chiffrées) ou réparables. Rien n'est modifié ; la réparation fait des COPIES à côté des originaux.

    fun startHealthCheck() {
        val current = place ?: return
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Recherche des fichiers…", 0, 0)
                val report = withContext(Dispatchers.IO) {
                    val all = PhotoFiles.list(current, includeSorted = true).map { it.file }
                    val total = all.size
                    val counts = HashMap<Verdict, Int>()
                    val dates = HashMap<String, Int>()
                    val folders = HashMap<String, Int>()
                    val samples = ArrayList<String>()
                    val repairable = ArrayList<Pair<File, Health>>()
                    val unknown = HashMap<String, Int>()
                    val deep = HashMap<String, Int>()
                    val unusable = ArrayList<File>()
                    val dateFormat = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.FRANCE)
                    for ((i, file) in all.withIndex()) {
                        val checked = healthOf(file)
                        val health = checked.first
                        if (health.verdict == Verdict.UNKNOWN) {
                            unknown[checked.second] = (unknown[checked.second] ?: 0) + 1
                            val d = deepKind(file)
                            deep[d] = (deep[d] ?: 0) + 1
                        }
                        counts[health.verdict] = (counts[health.verdict] ?: 0) + 1
                        if (health.verdict != Verdict.OK) {
                            val day = dateFormat.format(java.util.Date(file.lastModified()))
                            dates[day] = (dates[day] ?: 0) + 1
                            val folder = (file.parentFile ?: current.root).toRelativeString(current.root).ifEmpty { "(racine de la carte)" }
                            folders[folder] = (folders[folder] ?: 0) + 1
                            if (samples.size < 25) samples += "${file.name} : ${verdictText(health.verdict)}"
                            if (health.verdict == Verdict.REPAIRABLE) repairable += file to health
                            if (health.verdict in UNUSABLE) unusable += file
                        }
                        if (i % 40 == 0 || i == total - 1) _state.value = UiState.Working("Vérification des fichiers…", i + 1, total)
                    }
                    HealthReport(
                        total, counts,
                        dates.entries.sortedByDescending { it.value }.take(6).map { it.key to it.value },
                        folders.entries.sortedByDescending { it.value }.take(8).map { it.key to it.value },
                        samples, repairable,
                        unknownKinds = unknown.entries.sortedByDescending { it.value }.take(8).map { it.key to it.value },
                        deepKinds = deep.entries.sortedByDescending { it.value }.map { it.key to it.value },
                        unusable = unusable,
                    )
                }
                _state.value = UiState.HealthView(report)
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    /** Le diagnostic d'un fichier, et une « étiquette » (début du fichier + état de la fin) pour regrouper les cas inconnus. */
    private fun healthOf(file: File): Pair<Health, String> = try {
        java.io.RandomAccessFile(file, "r").use { raf ->
            val length = raf.length()
            val head = ByteArray(minOf(length, FileHealth.HEAD.toLong()).toInt())
            raf.readFully(head)
            val tail = ByteArray(minOf(length, FileHealth.TAIL.toLong()).toInt())
            raf.seek(length - tail.size)
            raf.readFully(tail)
            var health = FileHealth.classify(file.extension, head, tail, length)
            // « Coupé » n'est confirmé qu'en suivant tout le JPEG : beaucoup de photos ont des données en plus après leur fin.
            if (health.verdict == Verdict.TRUNCATED) {
                val complete = java.io.FileInputStream(file).use { FileHealth.jpegReachesEnd(it) }
                if (complete) health = Health(Verdict.OK)
            }
            val firstBytes = head.take(4).joinToString(" ") { "%02X".format(it) }
            val ends = tail.size >= 2 && tail[tail.size - 2] == 0xFF.toByte() && tail[tail.size - 1] == 0xD9.toByte()
            health to (firstBytes + (if (ends) " · fin JPEG présente" else " · fin JPEG absente"))
        }
    } catch (e: Exception) {
        Health(Verdict.UNKNOWN) to "illisible (erreur de la carte)"
    }

    /** Décrit en une ligne l'état d'un fichier au contenu inconnu : quelles zones ressemblent à du hasard, et reste-t-il une trace de JPEG ? */
    private fun deepKind(file: File): String = try {
        java.io.RandomAccessFile(file, "r").use { raf ->
            val length = raf.length()
            val head = ByteArray(minOf(length, FileHealth.HEAD.toLong()).toInt())
            raf.readFully(head)
            val tail = ByteArray(minOf(length, 4096L).toInt())
            raf.seek(length - tail.size)
            raf.readFully(tail)
            fun zone(random: Boolean?) = when (random) { true -> "hasard"; false -> "structuré"; null -> "trop court" }
            val start = if (head.size >= 2000) FileHealth.blockLooksRandom(head, 0, 4096) else null
            val middle = if (head.size >= 4096 + 2000) FileHealth.blockLooksRandom(head, 4096, FileHealth.HEAD) else null
            val end = if (tail.size >= 2000) FileHealth.blockLooksRandom(tail, 0, tail.size) else null
            val trace = java.io.FileInputStream(file).use { FileHealth.firstJpegTrace(it) }
            "début ${zone(start)} · milieu ${zone(middle)} · fin ${zone(end)} · trace JPEG : " +
                (if (trace == null) "aucune" else "oui, à l'octet $trace")
        }
    } catch (e: Exception) {
        "illisible (erreur de la carte)"
    }

    /**
     * Nettoyage : met à la CORBEILLE les fichiers inutilisables trouvés par la vérification (jamais d'effacement direct).
     * Ils peuvent être remis d'un geste (bouton « Annuler » ou Outils, « Corbeille »), et ne sont supprimés pour de bon que
     * si on le demande depuis la corbeille.
     */
    fun trashUnusable() {
        val current = place ?: return
        val state = _state.value as? UiState.HealthView ?: return
        val files = state.report.unusable
        if (files.isEmpty()) return
        viewModelScope.launch {
            try {
                val label = "Mise à la corbeille…"
                _state.value = UiState.Working(label, 0, files.size)
                val result = withContext(Dispatchers.IO) {
                    trashOf(current).moveToTrash(files) { done, total ->
                        if (done % 10 == 0 || done == total) _state.value = UiState.Working(label, done, total)
                    }
                }
                lastMoved = result.entries
                lastKind = MoveKind.TRASH
                searchIndex = null
                withContext(Dispatchers.IO) { refreshStashCounts(current) }
                val lines = ArrayList<String>()
                lines += if (result.done == 0) "Rien n'a été déplacé."
                else "${countText(result.done)} abîmé(s) mis à la corbeille. Rien n'est effacé : pour les supprimer pour de bon, choisissez-les ici puis « Supprimer pour de bon »."
                if (result.failed > 0) lines += "${result.failed} fichier(s) n'ont pas pu être déplacés et sont restés en place (probablement hors de « ${Place.OUTPUT_DIR} »)."
                result.failures.take(2).forEach { lines += it }
                openTrash(MoveKind.TRASH, lines.joinToString("\n"))
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    private fun verdictText(v: Verdict) = when (v) {
        Verdict.OK -> "sain"
        Verdict.EMPTY -> "vide"
        Verdict.ZEROS -> "rempli de zéros (copie ratée)"
        Verdict.TRUNCATED -> "coupé à la fin"
        Verdict.REPAIRABLE -> "début abîmé, réparable"
        Verdict.SCRAMBLED -> "brouillé (chiffré)"
        Verdict.UNKNOWN -> "contenu inconnu"
    }

    /**
     * Répare les JPEG « début abîmé » : crée à côté de chacun une COPIE « nom (réparée).jpg » (l'original n'est jamais touché),
     * puis la contrôle en la faisant ouvrir ; si elle ne s'ouvre pas, elle est effacée.
     */
    fun repairHealth() {
        val current = place ?: return
        val state = _state.value as? UiState.HealthView ?: return
        val todo = state.report.repairable
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Réparation (copies)…", 0, todo.size)
                val made = withContext(Dispatchers.IO) {
                    val newPaths = ArrayList<String>()
                    var ok = 0
                    for ((i, item) in todo.withIndex()) {
                        val (file, health) = item
                        val target = RenameNames.unique(file.parentFile ?: current.root, file.nameWithoutExtension + " (réparée)." + file.extension)
                        try {
                            java.io.RandomAccessFile(file, "r").use { raf ->
                                java.io.FileOutputStream(target).use { out ->
                                    if (health.addSoi) out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
                                    raf.seek(health.offset.toLong())
                                    val buffer = ByteArray(256 * 1024)
                                    while (true) {
                                        val r = raf.read(buffer)
                                        if (r < 0) break
                                        out.write(buffer, 0, r)
                                    }
                                }
                            }
                            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            android.graphics.BitmapFactory.decodeFile(target.absolutePath, bounds)
                            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                                target.setLastModified(file.lastModified())
                                newPaths += target.absolutePath
                                ok++
                            } else {
                                target.delete()
                            }
                        } catch (e: Exception) {
                            target.delete()
                        }
                        if (i % 5 == 0) _state.value = UiState.Working("Réparation (copies)…", i + 1, todo.size)
                    }
                    if (newPaths.isNotEmpty()) MediaScannerConnection.scanFile(getApplication(), newPaths.toTypedArray(), null, null)
                    ok
                }
                searchIndex = null
                val text = if (made > 0) "$made photo(s) réparée(s) : une copie « (réparée) » a été créée à côté de chaque original, qui n'a pas été touché."
                else "Aucune photo n'a pu être réparée : leur contenu n'est pas exploitable."
                _state.value = UiState.HealthView(
                    HealthReport(
                        state.report.total, state.report.counts, state.report.byDate, state.report.byFolder,
                        state.report.samples, emptyList(), unknownKinds = state.report.unknownKinds, deepKinds = state.report.deepKinds, unusable = state.report.unusable, message = text + if (made < todo.size) "\n${todo.size - made} n'ont pas pu l'être." else "",
                    ),
                )
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    // ---- Coffre-fort ------------------------------------------------------------------------------
    // Les photos y sont copiées (copie contrôlée) dans la mémoire privée de l'appli, puis retirées de la carte.
    // L'accès demande le verrouillage du téléphone (voir MainScreen) ; il se referme dès qu'on quitte l'appli.

    /**
     * Prépare l'envoi au carnet de rando : photos [files] + contenu des dossiers [folderNames], filtrés selon [kind]
     * ("photos", "videos" ou "tout"), classés par heure de prise de vue. Rien n'est déplacé ni modifié.
     */
    fun prepareCarnet(folderNames: Set<String>, files: List<File>, kind: String, onReady: (List<File>) -> Unit) {
        val current = place ?: return
        val base = browsePath
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                val parent = base.fold(current.outputDir) { acc, name -> File(acc, name) }
                val all = LinkedHashSet<File>(files)
                folderNames.forEach { name -> all += Gallery.media(File(parent, name)) }
                all.filter { f ->
                    when (kind) {
                        "photos" -> !PhotoFiles.isVideo(f)
                        "videos" -> PhotoFiles.isVideo(f)
                        else -> true
                    }
                }.sortedWith(compareBy<File>({ Gallery.takenKey(it) }, { it.name.lowercase() }))
            }
            onReady(list)
        }
    }

    /** Met les photos [files] et le contenu des dossiers [folderNames] au coffre-fort. */
    private fun moveToVault(folderNames: Set<String>, files: List<File>) {
        val current = place ?: return
        val base = browsePath
        val toDups = returnsToDups()
        val toSearch = returnQuery()
        val label = "Mise au coffre-fort…"
        viewModelScope.launch {
            try {
                _state.value = UiState.Working(label, 0, 0)
                val result = withContext(Dispatchers.IO) {
                    val parent = base.fold(current.outputDir) { acc, name -> File(acc, name) }
                    val all = LinkedHashSet<File>(files)
                    folderNames.forEach { name -> all += Gallery.media(File(parent, name)) }
                    val r = vault.add(all.toList(), onProgress = { done, total ->
                        if (done % 5 == 0 || done == total) _state.value = UiState.Working(label, done, total)
                    })
                    // Prévient la galerie du téléphone : ces photos n'y sont plus.
                    if (r.removedPaths.isNotEmpty()) MediaScannerConnection.scanFile(getApplication(), r.removedPaths.toTypedArray(), null, null)
                    r
                }
                searchIndex = null
                val lines = ArrayList<String>()
                lines += if (result.done == 0) "Rien n'a été mis au coffre-fort." else
                    "${countText(result.done)} au coffre-fort. Ils ont quitté la carte et ne se voient plus nulle part ailleurs. Pour les revoir : Outils, « Coffre-fort »."
                if (result.failed > 0) lines += "${result.failed} fichier(s) n'ont pas pu être mis au coffre et sont restés en place."
                result.failures.take(2).forEach { lines += it }
                val message = lines.joinToString("\n")
                when {
                    toDups -> showDupReview(message)
                    toSearch != null -> showSearch(toSearch, message, 0)
                    else -> showBrowse(base, message = message)
                }
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    /**
     * Met au coffre-fort des fichiers qui sont à la corbeille ou « À l'écart ». Le coffre garde leur vraie place d'origine :
     * quand on les sort du coffre, ils retournent là, pas dans le dossier de la corbeille.
     */
    fun moveStashToVault(kind: MoveKind, items: List<TrashEntry>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            try {
                val label = "Mise au coffre-fort…"
                _state.value = UiState.Working(label, 0, items.size)
                val byFile = items.associateBy { it.trashed.absolutePath }
                val result = withContext(Dispatchers.IO) {
                    val r = vault.add(items.map { it.trashed }, { done, total ->
                        if (done % 5 == 0 || done == total) _state.value = UiState.Working(label, done, total)
                    }, originalOf = { f -> byFile[f.absolutePath]?.original?.absolutePath ?: f.absolutePath })
                    if (r.removedPaths.isNotEmpty()) MediaScannerConnection.scanFile(getApplication(), r.removedPaths.toTypedArray(), null, null)
                    r
                }
                searchIndex = null
                lastMoved = emptyList()
                val where = if (kind == MoveKind.ASIDE) "« À l'écart »" else "la corbeille"
                val lines = ArrayList<String>()
                lines += if (result.done == 0) "Rien n'a été mis au coffre-fort."
                else "${countText(result.done)} sorti(s) de $where et mis au coffre-fort. Pour les revoir : Outils, « Coffre-fort »."
                if (result.failed > 0) lines += "${result.failed} fichier(s) n'ont pas pu être mis au coffre et sont restés en place."
                result.failures.take(2).forEach { lines += it }
                openTrash(kind, lines.joinToString("\n"))
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    /** À appeler une fois le verrouillage du téléphone vérifié. */
    fun unlockVault() {
        vaultOpen = true
        openVault()
    }

    /** Referme le coffre-fort (quand on quitte l'appli) : si on était dedans, retour aux outils. */
    fun lockVault() {
        vaultOpen = false
        val s = _state.value
        if (s is UiState.VaultView || (s is UiState.Viewer && s.fromVault)) refresh()
    }

    fun isVaultOpen() = vaultOpen

    fun openVault(message: String? = null) {
        if (!vaultOpen) return
        viewModelScope.launch {
            _state.value = UiState.Working("Ouverture du coffre-fort…", 0, 0)
            val entries = withContext(Dispatchers.IO) { vault.entries() }
            _state.value = UiState.VaultView(entries, message)
        }
    }

    fun openVaultViewer(entries: List<VaultEntry>, index: Int) {
        if (!vaultOpen) return
        _state.value = UiState.Viewer(emptyList(), entries.map { it.file }, index, fromVault = true)
    }

    /** Remet des photos du coffre sur la carte, à leur ancienne place (sinon dans « Photos à trier »). */
    fun restoreFromVault(items: List<VaultEntry>) {
        val current = place ?: return
        if (!vaultOpen) return
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Remise sur la carte…", 0, 0)
                val result = withContext(Dispatchers.IO) {
                    val r = vault.restore(items, current.captureDir) { done, total ->
                        if (done % 5 == 0 || done == total) _state.value = UiState.Working("Remise sur la carte…", done, total)
                    }
                    if (r.arrivedPaths.isNotEmpty()) MediaScannerConnection.scanFile(getApplication(), r.arrivedPaths.toTypedArray(), null, null)
                    r
                }
                searchIndex = null
                var text = "${countText(result.done)} sorti(s) du coffre-fort et remis sur la carte."
                if (result.failed > 0) text += "\n${result.failed} fichier(s) n'ont pas pu être remis (ils sont toujours au coffre) : ${result.failures.take(2).joinToString(" ; ")}"
                openVault(text)
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    /** Depuis la visionneuse du coffre : sort la photo regardée. */
    fun restoreFromVaultFile(file: File) {
        val entry = vault.entries().firstOrNull { it.file.absolutePath == file.absolutePath } ?: return
        restoreFromVault(listOf(entry))
    }

    fun deleteFromVault(items: List<VaultEntry>) {
        if (!vaultOpen) return
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Suppression…", 0, 0)
                val result = withContext(Dispatchers.IO) { vault.deleteForever(items) }
                var text = "${countText(result.done)} supprimé(s) pour de bon."
                if (result.failed > 0) text += "\n" + result.failures.joinToString(" ")
                openVault(text)
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    /** Remet ce qu'on vient de déplacer (bouton « Annuler » de la galerie ou de la recherche). */
    fun undoMove() {
        val current = place ?: return
        val items = lastMoved
        val kind = lastKind
        val base = browsePath
        val toDups = returnsToDups()
        val toSearch = returnQuery()
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Remise en place…", 0, 0)
                val result = withContext(Dispatchers.IO) { stashOf(current, kind).restore(items) }
                lastMoved = emptyList()
                searchIndex = null
                withContext(Dispatchers.IO) { refreshStashCounts(current) }
                var text = "${countText(result.done)} remis à leur place."
                if (result.failed > 0) text += "\n${result.failed} fichier(s) n'ont pas pu être remis (ils sont toujours mis de côté)."
                when {
                    toDups -> showDupReview(text)
                    toSearch != null -> showSearch(toSearch, text, 0)
                    else -> showBrowse(base, message = text)
                }
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    fun openTrash(kind: MoveKind = MoveKind.TRASH, message: String? = null) {
        val current = place ?: return
        viewModelScope.launch {
            _state.value = UiState.Working(if (kind == MoveKind.TRASH) "Ouverture de la corbeille…" else "Ouverture de « À l'écart »…", 0, 0)
            val entries = withContext(Dispatchers.IO) { stashOf(current, kind).entries() }
            if (kind == MoveKind.TRASH) trashCount = entries.size else asideCount = entries.size
            _state.value = UiState.TrashView(entries, message, kind)
        }
    }

    fun restoreFromTrash(kind: MoveKind, items: List<TrashEntry>) {
        val current = place ?: return
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Remise en place…", 0, 0)
                val result = withContext(Dispatchers.IO) {
                    stashOf(current, kind).restore(items) { done, total ->
                        if (done % 10 == 0 || done == total) _state.value = UiState.Working("Remise en place…", done, total)
                    }
                }
                lastMoved = emptyList()
                searchIndex = null
                var text = "${countText(result.done)} remis à leur place dans « ${Place.OUTPUT_DIR} »."
                if (result.failed > 0) text += "\n${result.failed} fichier(s) n'ont pas pu être remis : ${result.failures.take(2).joinToString(" ; ")}"
                openTrash(kind, text)
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    /** Efface pour de bon ce qui est choisi dans la corbeille (jamais dans « À l'écart »). L'écran demande toujours une confirmation avant. */
    fun deleteFromTrash(items: List<TrashEntry>) {
        val current = place ?: return
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Suppression définitive…", 0, 0)
                val result = withContext(Dispatchers.IO) {
                    trashOf(current).deleteForever(items) { done, total ->
                        if (done % 10 == 0 || done == total) _state.value = UiState.Working("Suppression définitive…", done, total)
                    }
                }
                lastMoved = emptyList()
                var text = "${countText(result.done)} supprimé(s) pour de bon."
                if (result.failed > 0) text += "\n${result.failed} fichier(s) n'ont pas pu être supprimés."
                openTrash(MoveKind.TRASH, text)
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    // ---- Recherche par mots --------------------------------------------------------------------

    fun openSearch() = search(searchQuery)

    fun search(query: String) {
        if (place == null) return
        viewModelScope.launch { showSearch(query) }
    }

    private var allOrder = AllOrder.NEWEST
    /** Vrai d'office : « Toutes les photos » ne montre que celles qui n'ont pas encore été renommées (nom du type « Mot - IMG_… »). */
    private var hideRenamed = true

    private fun isRenamed(name: String) = name.contains(" - ")

    /** Autocollants WhatsApp (STK-….webp) et autres images .webp de ce genre : cachés de « Mes photos », jamais effacés. */
    private fun isSticker(file: File) = file.name.startsWith("STK-", ignoreCase = true) || file.extension.equals("webp", ignoreCase = true)

    fun setHideRenamed(hide: Boolean) {
        hideRenamed = hide
        search(ALL_QUERY)
    }


    /** « Toutes les photos » : toutes les photos et vidéos de « Photos rangées » à la suite, à choisir et à mettre au coffre-fort. */
    fun openAllPhotos() = search(ALL_QUERY)

    fun setAllOrder(order: AllOrder) {
        allOrder = order
        search(if (searchQuery == VIDEOS_QUERY) VIDEOS_QUERY else ALL_QUERY)
    }

    /** Cherche [query] dans le chemin de chaque photo (dossiers année, mois, jour, ville + nom du fichier). */
    private suspend fun showSearch(query: String, message: String? = null, undoCount: Int = 0) {
        val current = place ?: return
        searchQuery = query
        videoPath = null
        val index = searchIndex ?: run {
            _state.value = UiState.Working("Préparation de la recherche…", 0, 0)
            withContext(Dispatchers.IO) { buildSearchIndex(current) }
        }
        if (query.startsWith(ANIMAL_PREFIX)) {
            val wanted = query.removePrefix(ANIMAL_PREFIX).toIntOrNull() ?: 0
            val (files, counts) = withContext(Dispatchers.IO) {
                val found = animalIndex.found()
                val all = found.values.flatten().distinct()
                val shown = if (wanted == 0) all else found[AnimalKind.values()[wanted - 1]].orEmpty()
                shown.sortedByDescending { Gallery.takenKey(it) } to (listOf(all.size) + AnimalKind.values().map { found[it].orEmpty().size })
            }
            _state.value = UiState.Search(query, files, message, undoCount, emptyList(), AllOrder.NEWEST, false, 0, animalCounts = counts)
            return
        }
        if (query == SENSITIVE_QUERY) {
            // Les plus probables en premier (pas de classement par date).
            val files = withContext(Dispatchers.IO) { sensitiveIndex.flagged(SENSITIVE_LEVELS[sensitiveWideness]) }
            _state.value = UiState.Search(query, files, message, undoCount, emptyList(), AllOrder.NAME, false, 0, sensitiveWideness)
            return
        }
        if (query.startsWith(FACE_PREFIX)) {
            val id = query.removePrefix(FACE_PREFIX).toIntOrNull() ?: -1
            val files = withContext(Dispatchers.IO) {
                people.firstOrNull { it.id == id }?.photos.orEmpty().map { File(it) }.filter { it.exists() }
                    .sortedByDescending { Gallery.takenKey(it) }
            }
            _state.value = UiState.Search(query, files, message, undoCount, emptyList(), AllOrder.NEWEST, false, 0)
            return
        }
        if (query == ALL_QUERY || query == VIDEOS_QUERY) {
            val videosOnly = query == VIDEOS_QUERY
            val order = allOrder
            val hide = hideRenamed && !videosOnly
            val renamedCount = if (videosOnly) 0 else index.count { isRenamed(it.file.name) && !isSticker(it.file) }
            if (order == AllOrder.NEWEST || order == AllOrder.OLDEST) _state.value = UiState.Working("Classement par date de prise de vue…", 0, 0)
            val all = withContext(Dispatchers.IO) {
                val everything = index.map { it.file }.filterNot { isSticker(it) }.let { all -> if (videosOnly) all.filter { PhotoFiles.isVideo(it) } else all } // déjà de la plus récente à la plus ancienne; autocollants WhatsApp cachés
                val files = if (hide) everything.filterNot { isRenamed(it.name) } else everything
                when (order) {
                    // Vraie date de prise de vue (écrite dans la photo), pas la date du fichier.
                    AllOrder.NEWEST -> files.sortedByDescending { Gallery.takenKey(it) }
                    AllOrder.OLDEST -> files.sortedBy { Gallery.takenKey(it) }
                    AllOrder.NAME -> files.sortedBy { Gallery.normalize(it.name) }
                    AllOrder.BIGGEST -> files.sortedByDescending { it.length() }
                }
            }
            _state.value = UiState.Search(query, all, message, undoCount, emptyList(), order, hide, renamedCount)
            return
        }
        val terms = Gallery.terms(query)
        val results = if (terms.isEmpty()) emptyList() else withContext(Dispatchers.Default) {
            index.filter { Gallery.matches(it.text, terms) }.map { it.file }
        }
        val matchingShortcuts = withContext(Dispatchers.Default) { shortcutItems(if (terms.isEmpty()) allShortcuts() else allShortcuts().filter { Gallery.matches(Gallery.normalize(it.name + " " + it.category), terms) }, index) }
        _state.value = UiState.Search(query, results, message, undoCount, matchingShortcuts)
    }

    // ---- Raccourcis ----------------------------------------------------------------------------
    // Un raccourci = un nom + un classement (« Immatriculation » dans « Véhicule ») qui mène droit à une photo.
    // Rien n'est copié ni déplacé : la photo reste là où elle est.

    /**
     * Raccourcis fournis d'office : « Vidéos » montre toutes les vidéos là où elles sont (rien n'est déplacé ni copié).
     * Si la personne en crée un du même nom et du même classement, le sien remplace celui d'office.
     */
    // Plus de raccourci d'office : l'album « Vidéos » de la page d'accueil le remplace.
    private val builtInShortcuts = emptyList<Shortcut>()

    private fun allShortcuts(): List<Shortcut> {
        val own = shortcuts.all()
        val extra = builtInShortcuts.filter { b ->
            own.none { Gallery.normalize(it.name) == Gallery.normalize(b.name) && Gallery.normalize(it.category) == Gallery.normalize(b.category) }
        }
        return (own + extra).sortedWith(compareBy({ Gallery.normalize(it.category) }, { Gallery.normalize(it.name) }))
    }

    /** Les classements déjà utilisés, puis quelques idées. */
    fun shortcutCategories(): List<String> =
        (shortcuts.categories() + Shortcuts.SUGGESTIONS).distinctBy { Gallery.normalize(it) }

    /** Crée un raccourci (ou, avec [replacing], modifie celui-là). [words] vide : il cherche son nom. */
    fun saveShortcut(name: String, category: String, words: String, replacing: Shortcut? = null) {
        replacing?.let { shortcuts.remove(it) }
        val made = shortcuts.put(name, category, words)
        if (made == null) {
            // Nom vide : on remet l'ancien raccourci tel qu'il était.
            replacing?.let { shortcuts.put(it.name, it.category, it.words) }
            announce("Le nom est vide : rien n'a changé.")
        } else {
            announce("Raccourci « ${made.name} » enregistré : il montre les photos qui contiennent « ${made.words} ».")
        }
    }

    fun removeShortcut(shortcut: Shortcut) {
        val own = shortcuts.all().any { Gallery.normalize(it.name) == Gallery.normalize(shortcut.name) && Gallery.normalize(it.category) == Gallery.normalize(shortcut.category) }
        if (!own) {
            announce("Le raccourci « ${shortcut.name} » est fourni d'office : il ne peut pas être retiré.")
            return
        }
        shortcuts.remove(shortcut)
        announce("Raccourci « ${shortcut.name} » retiré. Aucune photo n'a bougé.")
    }

    /** Un appui sur un raccourci : la recherche s'ouvre avec ses mots. */
    fun openShortcut(words: String) = search(words)

    /** Dit ce qui vient de se passer, sur l'écran où l'on est (et le remet à jour : les compteurs changent). */
    private fun announce(message: String) {
        when (val st = _state.value) {
            is UiState.Viewer -> _state.value = st.copy(message = message)
            is UiState.Browse -> viewModelScope.launch { showBrowse(st.path, message) }
            is UiState.Search -> viewModelScope.launch { showSearch(st.query, message) }
            else -> Unit
        }
    }

    /** Le chemin de chaque photo (sans accents ni majuscules), gardé en mémoire : sert à la loupe et au compteur des raccourcis. */
    private fun buildSearchIndex(current: Place): List<SearchEntry> =
        Gallery.allMedia(current.outputDir)
            // Les vidéos portent en plus le mot « videos » : c'est ce qui permet le raccourci « Vidéos » (et de taper « videos » dans la loupe).
            .map { it to Gallery.normalize(it.toRelativeString(current.outputDir).replace('/', ' ')) + if (PhotoFiles.isVideo(it)) " videos" else "" }
            .sortedByDescending { it.second } // les plus récentes d'abord
            // Les mots que Manuel a associés à la photo (noms de personnes…) comptent comme le reste, sans que la photo bouge ni change de nom.
            .map { (file, text) -> SearchEntry(file, text + photoTags.of(file).let { w -> if (w.isEmpty()) "" else " " + Gallery.normalize(w) }) }
            .also { searchIndex = it }

    /** Les raccourcis avec le nombre de photos qu'ils montrent. */
    private fun shortcutItems(list: List<Shortcut>, index: List<SearchEntry>): List<ShortcutItem> =
        list.map { shortcut ->
            val terms = Gallery.terms(shortcut.words)
            ShortcutItem(shortcut, if (terms.isEmpty()) 0 else index.count { Gallery.matches(it.text, terms) })
        }

    // ---- Photos partagées depuis la galerie du téléphone -------------------------------------------

    /** Photos reçues par « Partager » et retrouvées sur la carte, en attente du mot à ajouter. */
    class SharedBatch(val files: List<File>, val received: Int)

    private val _shared = MutableStateFlow<SharedBatch?>(null)
    val shared: StateFlow<SharedBatch?> = _shared

    fun clearShared() { _shared.value = null }

    /**
     * Retrouve, sur la carte, les photos que la galerie du téléphone vient de partager : par leur nom de fichier (et leur taille quand elle
     * est connue). Rien n'est changé ici : on demande d'abord le mot à ajouter.
     */
    fun receiveShared(uris: List<Uri>) {
        viewModelScope.launch {
            try {
                // Au démarrage à froid, la carte n'est pas encore connue : on attend un peu.
                var waited = 0
                while (place == null && waited < 40) { kotlinx.coroutines.delay(250); waited++ }
                val current = place
                if (current == null) {
                    refresh("Les photos partagées n'ont pas pu être cherchées : la carte n'est pas accessible.", isError = true)
                    return@launch
                }
                val resolver = getApplication<Application>().contentResolver
                val batch = withContext(Dispatchers.IO) {
                    val byName = PhotoFiles.list(current, includeSorted = true).map { it.file }.groupBy { it.name.lowercase() }
                    val found = LinkedHashSet<File>()
                    for (uri in uris) {
                        var name: String? = null
                        var size = -1L
                        runCatching {
                            resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
                                if (c.moveToFirst()) {
                                    name = c.getString(0)
                                    size = if (c.isNull(1)) -1L else c.getLong(1)
                                }
                            }
                        }
                        val candidates = name?.let { byName[it.lowercase()] }.orEmpty()
                        val pick = when {
                            candidates.isEmpty() -> null
                            size > 0 -> candidates.firstOrNull { it.length() == size }
                            candidates.size == 1 -> candidates[0]
                            else -> null
                        }
                        if (pick != null) found += pick
                    }
                    SharedBatch(found.toList(), uris.size)
                }
                if (batch.files.isEmpty()) {
                    refresh("Aucune des ${batch.received} photo(s) partagée(s) n'a été retrouvée sur la carte SD (elles sont peut-être dans la mémoire du téléphone).", isError = true)
                } else {
                    _shared.value = batch
                }
            } catch (e: Exception) {
                refresh("Les photos partagées n'ont pas pu être cherchées : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    // ---- Associer un nom à des photos sans les toucher ------------------------------------------------

    /**
     * Retient que [label] (un nom de personne, par exemple) est sur ces photos : elles ne sont ni renommées ni déplacées. La loupe et les
     * raccourcis les retrouvent ensuite. Puis on montre tout de suite les photos qui portent ce nom.
     */
    /** Vrai si un raccourci porte déjà ce nom : on n'en crée pas un second (ex. « Famille » en double dans « Divers »). */
    private fun hasShortcutNamed(name: String): Boolean =
        shortcuts.all().any { Gallery.normalize(it.name) == Gallery.normalize(name) }

    fun tagFiles(files: List<File>, label: String, makeShortcut: Boolean) {
        val words = label.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (words.isEmpty() || files.isEmpty()) { refresh("Aucun mot choisi : rien n'a été retenu."); return }
        viewModelScope.launch {
            try {
                val touched = withContext(Dispatchers.IO) { photoTags.add(files, words) }
                searchIndex = null
                val lines = ArrayList<String>()
                lines += "« ${words.joinToString(" ")} » retenu pour ${countText(files.size)} (rien n'a été renommé ni déplacé)."
                if (touched < files.size) lines += "${countText(files.size - touched)} l'avaient déjà."
                if (makeShortcut && !hasShortcutNamed(words[0])) {
                    shortcuts.put(words[0], words.getOrNull(1) ?: "Personnes", words[0])
                    lines += "Raccourci « ${words[0]} » créé (menu Raccourcis, en haut de l'onglet Photos)."
                }
                showSearch(words.joinToString(" "), lines.joinToString("\n"), 0)
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    // ---- Renommer une photo --------------------------------------------------------------------

    /**
     * Ajoute le mot [label] devant le nom de chaque photo choisie (et de celles des dossiers choisis) : « Mot - IMG_….jpg ».
     * Le reste du nom est gardé, donc la date aussi ; les photos qui portent déjà ce mot sont laissées telles quelles.
     * Elles ne changent pas de dossier : un raccourci du même mot les retrouve là où elles sont.
     */
    fun renameMany(folderNames: Set<String>, files: List<File>, label: String, makeShortcut: Boolean = false) {
        val current = place ?: return
        val base = browsePath
        val workingLabel = "Renommage…"
        viewModelScope.launch {
            try {
                if (label.isBlank()) {
                    val msg = "Aucun mot choisi : rien n'a été renommé."
                    showBrowse(base, message = msg)
                    return@launch
                }
                _state.value = UiState.Working(workingLabel, 0, 0)
                val stats = withContext(Dispatchers.IO) {
                    val parent = base.fold(current.outputDir) { acc, name -> File(acc, name) }
                    val all = LinkedHashSet<File>(files)
                    folderNames.forEach { name -> all += Gallery.media(File(parent, name)) }
                    val wanted = Gallery.normalize(label)
                    val touched = ArrayList<String>()
                    var done = 0
                    var already = 0
                    var failed = 0
                    for ((i, file) in all.withIndex()) {
                        if (!file.isFile) { failed++; continue }
                        val hasWord = Gallery.matches(Gallery.normalize(file.name), Gallery.terms(label.replace(",", " ")))
                        var dir = file.parentFile
                        if (dir == null) { failed++; continue }
                        // Photos rangées : elles vont dans un dossier au nom du mot donné (ex. Journées / Ex), même si elles étaient dans un mois.
                        val folderName = Planner.sanitize(label.split(",").first().trim())
                        if (folderName.isNotEmpty() && file.absolutePath.startsWith(current.outputDir.absolutePath + File.separator)) {
                            val named = File(File(current.outputDir, Planner.PHOTOS), folderName)
                            if (named.isDirectory || named.mkdirs()) dir = named
                        }
                        if (hasWord && dir == file.parentFile) { already++; continue }
                        val name = if (hasWord) file.name else RenameNames.build(label, file.name, keepOriginal = true)
                        if (name == null) { failed++; continue }
                        val target = RenameNames.unique(dir!!, name)
                        if (file.renameTo(target) && target.isFile && !file.exists()) {
                            touched += file.absolutePath
                            touched += target.absolutePath
                            updateJournalPath(file, target)
                            done++
                        } else failed++
                        if (i % 10 == 0 || i == all.size - 1) _state.value = UiState.Working(workingLabel, i + 1, all.size)
                    }
                    if (touched.isNotEmpty()) MediaScannerConnection.scanFile(getApplication(), touched.toTypedArray(), null, null)
                    Triple(done, already, failed)
                }
                searchIndex = null
                val (done, already, failed) = stats
                val lines = ArrayList<String>()
                lines += if (done == 0) "Rien n'a été renommé." else "${countText(done)} renommé(s) : « ${label.trim()} - … ». Un raccourci « ${label.trim()} » les retrouve. Elles sont rangées dans le dossier « Journées / ${label.split(",").first().trim()} »."
                if (already > 0) lines += "${countText(already)} portaient déjà ce mot."
                if (failed > 0) lines += "$failed fichier(s) n'ont pas pu être renommés et sont restés tels quels."
                val words = label.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                if (makeShortcut && done > 0 && words.isNotEmpty() && !hasShortcutNamed(words[0])) {
                    shortcuts.put(words[0], words.getOrNull(1) ?: "", words[0])
                    lines += "Raccourci « ${words[0]} » créé (menu Raccourcis, en haut de l'onglet Photos)."
                }
                lines += "Voici les photos qui portent « ${words.joinToString(" ")} »."
                showSearch(words.joinToString(" "), lines.joinToString("\n"), 0)
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    /** Renomme [file] (dans la visionneuse). Le type du fichier est gardé ; rien d'autre ne change. */
    /** Tourne la photo d'un quart de tour vers la droite (JPEG : seulement l'orientation, sans perte ; PNG/WebP : l'image). La date du fichier est gardée. */
    fun rotateFile(file: File) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                try {
                    if (!file.isFile) return@withContext "Cette photo est introuvable."
                    val date = file.lastModified()
                    when (file.extension.lowercase()) {
                        "jpg", "jpeg", "jpe", "jfif" -> {
                            val before = ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                            var ok = false
                            try {
                                val exif = ExifInterface(file.absolutePath)
                                exif.rotate(90)
                                exif.saveAttributes()
                                val after = ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                                ok = after != before
                            } catch (e: Exception) { ok = false }
                            if (!ok) {
                                // L'orientation n'a pas pu être écrite : on tourne l'image elle-même (JPEG qualité 95).
                                val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return@withContext "Impossible de lire cette photo."
                                val upright = if (before == ExifInterface.ORIENTATION_NORMAL || before == ExifInterface.ORIENTATION_UNDEFINED) bmp else {
                                    val deg = when (before) { ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f }
                                    android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(deg) }, true)
                                }
                                val out = android.graphics.Bitmap.createBitmap(upright, 0, 0, upright.width, upright.height, android.graphics.Matrix().apply { postRotate(90f) }, true)
                                val tmp = File(file.parentFile, file.name + ".tourne")
                                tmp.outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it) }
                                if (tmp.length() > 0 && file.delete() && tmp.renameTo(file)) Unit else { tmp.delete(); return@withContext "Impossible de tourner cette photo." }
                            }
                        }
                        "png", "webp" -> {
                            val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return@withContext "Impossible de lire cette photo."
                            val matrix = android.graphics.Matrix().apply { postRotate(90f) }
                            val out = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
                            val tmp = File(file.parentFile, file.name + ".tourne")
                            tmp.outputStream().use { out.compress(if (file.extension.lowercase() == "png") android.graphics.Bitmap.CompressFormat.PNG else android.graphics.Bitmap.CompressFormat.WEBP_LOSSLESS, 100, it) }
                            if (tmp.length() > 0 && file.delete() && tmp.renameTo(file)) Unit else { tmp.delete(); return@withContext "Impossible de tourner cette photo." }
                        }
                        else -> return@withContext "On ne peut tourner que les photos JPEG, PNG et WebP."
                    }
                    file.setLastModified(date)
                    Thumbs.forget(file)
                    MediaScannerConnection.scanFile(getApplication(), arrayOf(file.absolutePath), null, null)
                    "Photo tournée."
                } catch (e: Throwable) {
                    "Impossible de tourner cette photo : ${e.message ?: e.javaClass.simpleName}"
                }
            }
            val viewer = _state.value as? UiState.Viewer ?: return@launch
            // Le message change à chaque fois (espace insécable en plus), pour qu'il s'affiche de nouveau.
            _state.value = viewer.copy(message = message + "\u200B".repeat(viewer.rev % 7 + 1), rev = viewer.rev + 1)
        }
    }

    /** Renomme un dossier à toi sous « Journées » (ex. « Famille » → « Famille et amis ») : les photos restent dedans, rien n'est déplacé ailleurs. */
    fun renameFolder(oldName: String, typed: String) {
        val current = place ?: return
        val base = browsePath
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                val parent = base.fold(current.outputDir) { acc, name -> File(acc, name) }
                val src = File(parent, oldName)
                val newName = Planner.sanitize(typed.trim())
                when {
                    typed.isBlank() -> "Le nom est vide : rien n'a changé."
                    !src.isDirectory -> "Ce dossier est introuvable."
                    newName == oldName -> "Le nom n'a pas changé."
                    !Planner.isOwnFolder(listOf(Planner.PHOTOS, oldName)) || base != listOf(Planner.PHOTOS) -> "Seuls vos propres dossiers (sous « Journées ») peuvent être renommés."
                    File(parent, newName).exists() -> "Un dossier « $newName » existe déjà : rien n'a changé. (Mettez-y les photos avec « Mettre dans un raccourci ».)"
                    src.renameTo(File(parent, newName)) -> {
                        MediaScannerConnection.scanFile(getApplication(), arrayOf(src.absolutePath, File(parent, newName).absolutePath), null, null)
                        "Dossier renommé : « $newName ». Les photos sont toujours dedans."
                    }
                    else -> "Impossible de renommer ce dossier."
                }
            }
            searchIndex = null
            showBrowse(base, message = message)
        }
    }

    /**
     * Met les photos/vidéos choisies à la date donnée : la date du fichier est changée et ils sont rangés dans le dossier de ce jour
     * (« Journées / année / mois / jour », celui qui existe déjà s'il y en a un, avec sa ville).
     */
    fun redate(folderNames: Set<String>, files: List<File>, date: java.time.LocalDate) {
        val current = place ?: return
        val base = browsePath
        val toDups = returnsToDups()
        val toSearch = returnQuery()
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Changement de date…", 0, 0)
                val (done, failed) = withContext(Dispatchers.IO) {
                    val parent = base.fold(current.outputDir) { acc, name -> File(acc, name) }
                    val all = LinkedHashSet<File>(files)
                    folderNames.forEach { name -> all += Gallery.media(File(parent, name)) }
                    val monthDir = File(File(File(current.outputDir, Planner.PHOTOS), date.year.toString()), Planner.monthFolder(date))
                    val dayDir = monthDir.listFiles { f -> f.isDirectory && f.name.startsWith(Planner.dayPrefix(date)) }?.minByOrNull { it.name }
                        ?: File(monthDir, Planner.dayFolder(date, null))
                    dayDir.mkdirs()
                    val stamp = date.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                    var ok = 0
                    var bad = 0
                    val touched = ArrayList<String>()
                    for ((i, f) in all.withIndex()) {
                        if (!f.isFile) { bad++; continue }
                        if (f.parentFile == dayDir) {
                            if (f.setLastModified(stamp)) ok++ else bad++
                        } else {
                            val target = RenameNames.unique(dayDir, f.name)
                            if (f.renameTo(target) && target.isFile && !f.exists()) {
                                target.setLastModified(stamp)
                                updateJournalPath(f, target)
                                touched += f.absolutePath
                                touched += target.absolutePath
                                ok++
                            } else bad++
                        }
                        if (i % 5 == 0) _state.value = UiState.Working("Changement de date…", i + 1, all.size)
                    }
                    if (touched.isNotEmpty()) MediaScannerConnection.scanFile(getApplication(), touched.toTypedArray(), null, null)
                    ok to bad
                }
                searchIndex = null
                val label = "%02d/%02d/%d".format(date.dayOfMonth, date.monthValue, date.year)
                val message = (if (done == 0) "Rien n'a changé." else "${countText(done)} remis au $label.") +
                    (if (failed > 0) "\n$failed fichier(s) n'ont pas pu être déplacés et sont restés en place." else "")
                when {
                    toDups -> showDupReview(message)
                    toSearch != null -> showSearch(toSearch, message, 0)
                    else -> showBrowse(base, message = message)
                }
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    /**
     * Cherche les photos et vidéos qui sont sur la carte (ou le téléphone) MAIS PAS dans la galerie : dossiers cachés,
     * « À l'écart », corbeille de l'appli ou d'Android, « Photos à trier », anciens dossiers… Lecture seule : rien n'est modifié.
     */
    fun findOutside(onDone: (String) -> Unit) {
        val current = place
        if (current == null) { onDone("Aucun stockage choisi."); return }
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                class Stat { var n = 0; var empty = 0; var min = Long.MAX_VALUE; var max = 0L }
                val stats = LinkedHashMap<String, Stat>()
                val out = current.outputDir
                fun visible(dir: File): Boolean {
                    val rel = runCatching { dir.toRelativeString(out) }.getOrNull() ?: return false
                    if (rel.startsWith("..")) return false
                    val parts = rel.split('/').filter { it.isNotEmpty() }
                    return parts.none { it.startsWith(".") } && parts.firstOrNull() != Place.ASIDE_DIR
                }
                fun walk(dir: File, depth: Int) {
                    if (depth > 12) return
                    val kids = dir.listFiles() ?: return
                    val vis = visible(dir)
                    for (c in kids) {
                        if (c.isDirectory) {
                            if (depth == 0 && c.name == "Android") continue
                            if (c.name == ".thumbnails") continue
                            walk(c, depth + 1)
                        } else if (PhotoFiles.mimeOf(c) != null && (!vis || c.name.startsWith("."))) {
                            val st = stats.getOrPut(dir.toRelativeString(current.root).ifEmpty { "(racine)" }) { Stat() }
                            st.n++
                            if (c.length() == 0L) st.empty++
                            val t = c.lastModified()
                            if (t < st.min) st.min = t
                            if (t > st.max) st.max = t
                        }
                    }
                }
                walk(current.root, 0)
                val fmt = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.FRANCE)
                if (stats.isEmpty()) "Aucune photo ni vidéo trouvée en dehors de la galerie sur ce stockage."
                else {
                    val total = stats.values.sumOf { it.n }
                    val lines = stats.entries.sortedByDescending { it.value.n }.take(40).map { (path, st) ->
                        "• $path\n   ${st.n} fichier(s), du ${fmt.format(st.min)} au ${fmt.format(st.max)}" + (if (st.empty > 0) " (${st.empty} vide(s))" else "")
                    }
                    "$total photo(s)/vidéo(s) se trouvent HORS de la galerie, dans ces dossiers (rien n'a été modifié) :\n\n" + lines.joinToString("\n\n")
                }
            }
            onDone(text)
        }
    }

    fun renameFile(file: File, typed: String) {
        viewModelScope.launch {
            val (target, message) = withContext(Dispatchers.IO) { doRename(file, typed) }
            val viewer = _state.value as? UiState.Viewer ?: return@launch
            searchIndex = null
            val files = if (target == null) viewer.files else viewer.files.map { if (it.absolutePath == file.absolutePath) target else it }
            _state.value = viewer.copy(files = files, message = message)
        }
    }

    private fun doRename(file: File, typed: String): Pair<File?, String> {
        if (!file.isFile) return null to "Cette photo est introuvable."
        // Si la date de la photo n'est que dans son nom (ex. WhatsApp), on la garde dans le nouveau nom.
        val keepDate = DateChoice.fromFileName(file.name) != null && !hasExifDate(file)
        val name = RenameNames.build(typed, file.name, keepDate) ?: return null to "Le nom est vide : rien n'a changé."
        if (name == file.name) return null to "Le nom n'a pas changé."
        val dir = file.parentFile ?: return null to "Dossier introuvable."
        val target = RenameNames.unique(dir, name)
        if (!file.renameTo(target) || !target.isFile || file.exists()) return null to "Impossible de renommer cette photo."
        MediaScannerConnection.scanFile(getApplication(), arrayOf(file.absolutePath, target.absolutePath), null, null)
        updateJournalPath(file, target)
        val note = if (keepDate && target.name.contains(file.nameWithoutExtension, ignoreCase = true)) {
            "\nL'ancien nom (avec la date) est gardé à la suite, pour que la photo reste classée au bon jour."
        } else ""
        return target to "Renommée : ${target.name}$note"
    }

    private fun hasExifDate(file: File): Boolean = try {
        val exif = ExifInterface(file.absolutePath)
        exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) != null || exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED) != null
    } catch (e: Exception) {
        false
    }

    /** Si la photo figure dans le journal du dernier rangement, on y met son nouveau chemin (pour que « Annuler » la retrouve). */
    private fun updateJournalPath(old: File, new: File) {
        if (!journal.exists()) return
        runCatching {
            val lines = journal.readLines().map { line ->
                val parts = line.split('\t')
                if (parts.size == 3 && parts[0] == "M" && parts[1] == old.absolutePath) "M\t${new.absolutePath}\t${parts[2]}" else line
            }
            journal.writeText(lines.joinToString("\n", postfix = "\n"))
        }
    }

    // ---- Doublons ------------------------------------------------------------------------------

    /** Compare le contenu des fichiers de « Photos rangées » et montre les copies exactes, groupe par groupe. */
    fun findDuplicates() = runDuplicates(loose = false)

    /** Comme « Doublons », mais aussi les photos prises à quelques secondes d'écart et presque pareilles (cadrage un peu différent). */
    fun findSimilarPhotos(paths: List<List<String>> = listOf(emptyList())) = runDuplicates(loose = true, paths = paths)

    private val lastDupFile get() = File(getApplication<Application>().filesDir, "doublons-resultat.tsv")

    /** Garde le résultat de la dernière recherche de doublons : on peut le revoir plus tard, même si on a quitté l'appli. */
    private fun saveLastDuplicates(groups: List<DupGroup>) {
        runCatching {
            lastDupFile.writeText(
                "T\t${System.currentTimeMillis()}\n" + groups.joinToString("\n") { g ->
                    "G\t${g.keep.absolutePath}\t" + g.files.joinToString("\t") { it.absolutePath }
                } + "\n"
            )
        }
    }

    /** Revoit le résultat de la dernière recherche de doublons, sans la relancer (les photos déjà supprimées en sont retirées). */
    fun showLastDuplicates() {
        viewModelScope.launch {
            val f = lastDupFile
            val saved = withContext(Dispatchers.IO) {
                if (!f.isFile) null else runCatching {
                    val lines = f.readLines().filter { it.isNotBlank() }
                    val whenMs = lines.firstOrNull { it.startsWith("T\t") }?.split('\t')?.getOrNull(1)?.toLongOrNull() ?: 0L
                    val groups = lines.filter { it.startsWith("G\t") }.map { line ->
                        val p = line.split('\t')
                        val files = p.drop(2).map { File(it) }
                        DupGroup(files, File(p[1]))
                    }
                    whenMs to groups
                }.getOrNull()
            }
            if (saved == null) {
                refresh("Aucune recherche de doublons enregistrée pour l'instant : lancez « Doublons » une première fois.", isError = false)
                return@launch
            }
            dupGroups = saved.second
            val day = java.text.SimpleDateFormat("d MMMM 'à' HH:mm", java.util.Locale.FRANCE).format(java.util.Date(saved.first))
            showDupReview("Dernière recherche : le $day. Les photos déjà supprimées ne sont plus dans la liste.")
        }
    }

    /** Les sous-dossiers de [path] (vide = toute la galerie), pour choisir le dossier à traiter. */
    suspend fun foldersAt(path: List<String>): List<fr.mesphotos.gallery.FolderItem> {
        val current = place ?: return emptyList()
        return withContext(Dispatchers.IO) { Gallery.list(current.outputDir, path).folders }
    }

    private fun runDuplicates(loose: Boolean, paths: List<List<String>> = listOf(emptyList())) {
        val current = place ?: return
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Recherche des doublons…", 0, 0)
                dupGroups = computeDuplicates(current, paths, loose)
                val where = current.outputDir.absolutePath
                showDupReview("$lastDupScanned photos et vidéos regardées dans « $where ». Les photos pas encore rangées (restées dans le dossier de l'appareil photo) ne sont pas regardées : touchez d'abord « Ranger les nouvelles ».")
            } catch (e: Exception) {
                refresh("La recherche des doublons a échoué : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    /** Cherche les groupes de doublons dans [paths] (vide = toute la galerie). Utilise et met à jour la mémoire des empreintes. */
    private var lastDupScanned = 0

    private suspend fun computeDuplicates(current: Place, paths: List<List<String>>, loose: Boolean): List<DupGroup> = withContext(Dispatchers.IO) {
        var computed = 0
        val everything = Gallery.allMedia(current.outputDir)
        val all = if (paths.any { it.isEmpty() }) everything else paths.flatMap { p -> Gallery.media(p.fold(current.outputDir) { acc, name -> File(acc, name) }) }.distinct()
        lastDupScanned = all.size
        val cache = fr.mesphotos.gallery.ImageHash.Cache(File(getApplication<Application>().filesDir, "empreintes.tsv"))
        val found = DuplicateReview.find(
            all, current.outputDir,
            onProgress = { done, total -> if (done % 20 == 0 || done == total) _state.value = UiState.Working("Comparaison des photos…", done, total) },
            similarity = { f -> cache.get(f).also { if (++computed % 100 == 0) cache.flush() } },
            loose = loose,
        )
        cache.save(everything)
        saveLastDuplicates(found)
        found
    }

    // ---- Tout nettoyer ----------------------------------------------------------------------------
    // Un seul bouton : cherche les fichiers inutilisables ET les doublons, montre le bilan, puis met le tout à la CORBEILLE
    // (jamais d'effacement direct). Pour chaque groupe de doublons, la meilleure photo est gardée. Les vidéos ne sont jamais
    // jugées sur leur image (un écran noir au début ne veut rien dire) : seules les vidéos vides ou brouillées comptent.

    class CleanOffer(val unusable: List<File>, val groups: List<DupGroup>) {
        val extras: Int get() = groups.sumOf { it.files.size - 1 }
    }

    val cleanOffer = MutableStateFlow<CleanOffer?>(null)

    // ---- Photos intimes -----------------------------------------------------------------------
    private val sensitiveIndex by lazy { fr.mesphotos.detect.SensitiveIndex(getApplication()) }
    private var sensitiveWideness = 0

    /** Montre plus ou moins de photos, sans refaire l'analyse. */
    fun setSensitiveWideness(level: Int) {
        sensitiveWideness = level.coerceIn(SENSITIVE_LEVELS.indices)
        search(SENSITIVE_QUERY)
    }

    /** Regarde les photos pas encore analysées (arrêtable, reprise possible), puis montre celles qui semblent intimes. */
    fun findSensitive() {
        val current = place ?: return
        viewModelScope.launch {
            var stop = false
            val label = "Recherche des photos intimes… (tout reste sur le téléphone)"
            _state.value = UiState.Working(label, 0, 0, onStop = { stop = true })
            val engine = fr.mesphotos.detect.SensitiveEngine(getApplication())
            try {
                val todo = withContext(Dispatchers.IO) { facePhotos(current).filter { !sensitiveIndex.isDone(it) } }
                var done = 0
                var unread = 0
                sensitiveWideness = 0
                withContext(Dispatchers.IO) {
                    for (file in todo) {
                        if (stop) break
                        val bitmap = Thumbs.loadUncached(file, 640)
                        if (bitmap != null) {
                            val score = runCatching { engine.score(bitmap) }.getOrNull()
                            if (score != null) sensitiveIndex.add(file, score) else unread++
                        } else unread++
                        done++
                        if (done % 5 == 0 || done == todo.size) _state.value = UiState.Working(label, done, todo.size, onStop = { stop = true })
                    }
                }
                showSearch(
                    SENSITIVE_QUERY,
                    (if (stop) "Analyse arrêtée : ce qui est déjà regardé est gardé. " else "") +
                        "Les plus probables en premier. S'il en manque, touchez « Plus large » en haut." +
                        (if (unread > 0) " $unread photo(s) n'ont pas pu être regardées." else ""),
                )
            } catch (e: Throwable) {
                refresh("La recherche s'est arrêtée : ${e.message}. Ce qui est déjà regardé est gardé.", isError = true)
            } finally {
                runCatching { engine.close() }
            }
        }
    }

    // ---- Animaux ------------------------------------------------------------------------------
    private val animalIndex by lazy { fr.mesphotos.detect.AnimalIndex(getApplication()) }

    /** Regarde les photos pas encore analysées (arrêtable, reprise possible), puis montre les animaux trouvés. */
    fun findAnimals() {
        val current = place ?: return
        viewModelScope.launch {
            var stop = false
            val label = "Recherche des animaux… (tout reste sur le téléphone)"
            _state.value = UiState.Working(label, 0, 0, onStop = { stop = true })
            var engine: fr.mesphotos.detect.AnimalEngine? = null
            try {
                val todo = withContext(Dispatchers.IO) { facePhotos(current).filter { !animalIndex.isDone(it) } }
                var done = 0
                var unread = 0
                if (todo.isNotEmpty()) withContext(Dispatchers.IO) {
                    val e = fr.mesphotos.detect.AnimalEngine(getApplication())
                    engine = e
                    for (file in todo) {
                        if (stop) break
                        val score = Thumbs.loadUncached(file, 640)?.let { bitmap -> runCatching { e.score(bitmap) }.getOrNull() }
                        if (score != null) animalIndex.add(file, score) else unread++
                        done++
                        if (done % 5 == 0 || done == todo.size) _state.value = UiState.Working(label, done, todo.size, onStop = { stop = true })
                    }
                }
                val message = when {
                    stop -> "Recherche arrêtée : ${done} photo(s) sur ${todo.size} regardées. Touchez encore « Animaux » dans le menu + pour continuer."
                    unread > 0 -> "$unread photo(s) n'ont pas pu être regardées."
                    else -> null
                }
                showSearch(ANIMAL_PREFIX + "0", message)
            } catch (e: Throwable) {
                refresh("La recherche s'est arrêtée : ${e.message}. Ce qui est déjà regardé est gardé.", isError = true)
            } finally {
                runCatching { engine?.close() }
            }
        }
    }

    /** [index] : 0 = tous les animaux, puis les familles de AnimalKind. */
    fun showAnimals(index: Int) = search(ANIMAL_PREFIX + index)

    /** « Ce n'est pas ça » : ces photos ne sont plus proposées dans la famille affichée (ou dans aucune, depuis « Tous »). */
    fun notThisAnimal(files: List<File>) {
        val query = searchQuery
        val index = query.removePrefix(ANIMAL_PREFIX).toIntOrNull() ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { animalIndex.refuse(files, if (index == 0) null else AnimalKind.values()[index - 1]) }
            showSearch(query, "${files.size} photo(s) retirée(s) de cette liste. Les photos n'ont pas bougé.")
        }
    }

    // ---- Visages ------------------------------------------------------------------------------
    private val faceIndex by lazy { fr.mesphotos.faces.FaceIndex(getApplication()) }
    private var people: List<fr.mesphotos.faces.Person> = emptyList()

    private fun facePhotos(current: Place): List<File> =
        PhotoFiles.list(current, includeSorted = true).map { it.file }.filter { !PhotoFiles.isVideo(it) && !isSticker(it) }

    /** L'écran des visages (les personnes déjà trouvées). */
    fun openFaces(message: String? = null) {
        val current = place ?: return
        viewModelScope.launch {
            _state.value = UiState.Working("Ouverture des visages…", 0, 0)
            val (list, pending, analysed) = withContext(Dispatchers.Default) {
                val all = facePhotos(current)
                val found = faceIndex.people()
                Triple(found, all.count { !faceIndex.isDone(it) }, all.size - all.count { !faceIndex.isDone(it) })
            }
            people = list
            _state.value = UiState.Faces(personCards(list), pending, analysed, message)
        }
    }

    /** Regarde les photos pas encore analysées (peut durer longtemps ; on peut arrêter et reprendre). */
    fun scanFaces() {
        val current = place ?: return
        viewModelScope.launch {
            var stop = false
            val label = "Recherche des visages… (vous pouvez laisser tourner)"
            _state.value = UiState.Working(label, 0, 0, onStop = { stop = true })
            val engine = fr.mesphotos.faces.FaceEngine(getApplication())
            try {
                val todo = withContext(Dispatchers.IO) { facePhotos(current).filter { !faceIndex.isDone(it) } }
                var done = 0
                withContext(Dispatchers.IO) {
                    for (file in todo) {
                        if (stop) break
                        val bitmap = Thumbs.loadUncached(file, 1100)
                        if (bitmap != null) {
                            val faces = runCatching { engine.faces(bitmap) }.getOrDefault(emptyList())
                            faceIndex.add(file, faces)
                        }
                        done++
                        if (done % 5 == 0 || done == todo.size) _state.value = UiState.Working(label, done, todo.size, onStop = { stop = true })
                    }
                }
                openFaces(if (stop) "Arrêté : ce qui est déjà analysé est gardé, vous pouvez reprendre." else "Analyse terminée.")
            } catch (e: Throwable) {
                openFaces("L'analyse s'est arrêtée : ${e.message}. Ce qui est déjà analysé est gardé.")
            } finally {
                runCatching { engine.close() }
            }
        }
    }

    fun openPerson(id: Int) = search(FACE_PREFIX + id)

    // Les personnes vues sur une seule photo sont trop incertaines : on montre celles qui ont au moins 2 photos.
    private fun personCards(list: List<fr.mesphotos.faces.Person>) = list.filter { it.photos.size >= 2 }.map { p ->
        val c = p.cover
        PersonCard(p.id, p.photos.size, File(c.path), c.left, c.top, c.right, c.bottom)
    }

    /** Photos choisies dans une personne, à ranger chez une autre : la liste des autres personnes à choisir. */
    class PersonPick(val files: List<File>, val others: List<PersonCard>)
    val personPicker = MutableStateFlow<PersonPick?>(null)

    fun askOtherPerson(files: List<File>) {
        if (files.isEmpty()) return
        val currentId = searchQuery.removePrefix(FACE_PREFIX).toIntOrNull() ?: return
        personPicker.value = PersonPick(files, personCards(people.filter { it.id != currentId }))
    }

    fun dismissPersonPick() { personPicker.value = null }

    /** [targetId] = la bonne personne ; nul = ce n'est personne de la liste (on retire ces photos de cette personne). */
    fun moveFacesTo(targetId: Int?) {
        val pick = personPicker.value ?: return
        personPicker.value = null
        val currentId = searchQuery.removePrefix(FACE_PREFIX).toIntOrNull() ?: return
        val current = people.firstOrNull { it.id == currentId } ?: return
        val target = targetId?.let { t -> people.firstOrNull { it.id == t } }
        val paths = pick.files.map { it.absolutePath }.toSet()
        viewModelScope.launch {
            withContext(Dispatchers.Default) { faceIndex.reassign(current.faces.filter { it.path in paths }, target?.cover?.path) }
            openFaces(if (target == null) "${pick.files.size} photo(s) retirée(s) de cette personne." else "${pick.files.size} photo(s) rangée(s) chez l'autre personne.")
        }
    }

    /** Les autocollants WhatsApp trouvés (noms STK-…), proposés à la corbeille. */
    val stickerOffer = MutableStateFlow<List<File>?>(null)

    fun offerStickers() {
        val current = place ?: return
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                PhotoFiles.list(current, includeSorted = true).map { it.file }.filter { it.name.startsWith("STK-", ignoreCase = true) }
            }
            if (found.isEmpty()) showNotice("Aucun autocollant WhatsApp trouvé.", isError = false)
            else stickerOffer.value = found
        }
    }

    // ---- Clé USB ------------------------------------------------------------------------------
    /** Le vrai dossier d'un album affiché dans « Mes albums » (pour le copier sur une clé USB). */
    fun albumDir(name: String): File? {
        val current = place ?: return null
        return File(browsePath.fold(current.outputDir) { acc, part -> File(acc, part) }, name)
    }

    /**
     * Copie (sans rien déplacer ni effacer) les fichiers et les dossiers choisis dans le dossier de la clé USB choisi
     * par Manuel. Un dossier est recréé sur la clé avec ses sous-dossiers et tout son contenu.
     */
    fun copyToUsb(tree: android.net.Uri, chosen: List<File>) {
        if (chosen.isEmpty()) return
        val before = _state.value
        viewModelScope.launch {
            var stop = false
            val label = "Copie sur la clé USB… (ne la débranchez pas)"
            _state.value = UiState.Working(label, 0, 0, onStop = { stop = true })
            val app = getApplication<Application>()
            var ok = 0
            var failed = 0
            var total = 0
            var firstError: String? = null
            withContext(Dispatchers.IO) {
                val resolver = app.contentResolver
                val plan = CopyPlan.of(chosen)
                total = plan.size
                try {
                    val top = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree))
                    // Chaque dossier n'est créé qu'une fois. S'il en existe déjà un du même nom, la clé en crée un second : rien n'est écrasé.
                    val created = HashMap<String, android.net.Uri>()
                    fun folder(dirs: List<String>): android.net.Uri {
                        if (dirs.isEmpty()) return top
                        return created.getOrPut(dirs.joinToString("/")) {
                            android.provider.DocumentsContract.createDocument(resolver, folder(dirs.dropLast(1)), android.provider.DocumentsContract.Document.MIME_TYPE_DIR, dirs.last())
                                ?: throw java.io.IOException("la clé a refusé de créer le dossier « ${dirs.last()} »")
                        }
                    }
                    for ((i, item) in plan.withIndex()) {
                        if (stop) break
                        val file = item.file
                        var target: android.net.Uri? = null
                        try {
                            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
                            val doc = android.provider.DocumentsContract.createDocument(resolver, folder(item.dirs), mime, file.name)
                                ?: throw java.io.IOException("la clé a refusé de créer « ${file.name} »")
                            target = doc
                            val out = resolver.openOutputStream(doc) ?: throw java.io.IOException("impossible d'écrire sur la clé")
                            out.use { o -> file.inputStream().use { it.copyTo(o, 256 * 1024) } }
                            ok++
                        } catch (e: Exception) {
                            failed++
                            if (firstError == null) firstError = e.message
                            // Une copie à moitié faite ne doit pas rester sur la clé.
                            target?.let { runCatching { android.provider.DocumentsContract.deleteDocument(resolver, it) } }
                        }
                        _state.value = UiState.Working(label, i + 1, total, onStop = { stop = true })
                    }
                } catch (e: Exception) {
                    failed = total - ok
                    firstError = e.message
                }
            }
            _state.value = before
            val msg = buildString {
                append("$ok fichier(s) sur $total copié(s) sur la clé USB. Rien n'a été déplacé ni effacé sur le téléphone.")
                if (stop) append(" Copie arrêtée.")
                if (failed > 0) append(" $failed fichier(s) non copiés" + (firstError?.let { " ($it)" } ?: "") + ".")
            }
            android.widget.Toast.makeText(app, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    fun dismissStickers() { stickerOffer.value = null }

    fun confirmStickers() {
        val files = stickerOffer.value ?: return
        stickerOffer.value = null
        val current = place ?: return
        viewModelScope.launch {
            try {
                val label = "Mise à la corbeille des autocollants…"
                _state.value = UiState.Working(label, 0, files.size)
                val result = withContext(Dispatchers.IO) {
                    trashOf(current).moveToTrash(files) { done, total ->
                        if (done % 10 == 0 || done == total) _state.value = UiState.Working(label, done, total)
                    }
                }
                lastMoved = result.entries
                lastKind = MoveKind.TRASH
                searchIndex = null
                withContext(Dispatchers.IO) { refreshStashCounts(current) }
                val msg = if (result.done == 0) "Rien n'a été déplacé."
                else "${result.done} autocollant(s) mis à la corbeille. Rien n'est effacé : vous pouvez les remettre."
                openTrash(MoveKind.TRASH, msg + if (result.failed > 0) "\n${result.failed} fichier(s) n'ont pas pu être déplacés." else "")
            } catch (e: Exception) {
                refresh("Impossible de mettre les autocollants à la corbeille : ${e.message}", true)
            }
        }
    }

    fun cleanAll() {
        val current = place ?: return
        viewModelScope.launch {
            try {
                _state.value = UiState.Working("Recherche des fichiers abîmés…", 0, 0)
                val unusable = withContext(Dispatchers.IO) {
                    val all = PhotoFiles.list(current, includeSorted = true).map { it.file }
                    val out = ArrayList<File>()
                    for ((i, f) in all.withIndex()) {
                        val v = healthOf(f).first.verdict
                        val bad = if (PhotoFiles.isVideo(f)) v == Verdict.EMPTY || v == Verdict.ZEROS || v == Verdict.SCRAMBLED else v in UNUSABLE
                        if (bad) out += f
                        if (i % 40 == 0 || i == all.size - 1) _state.value = UiState.Working("Vérification des fichiers…", i + 1, all.size)
                    }
                    out
                }
                _state.value = UiState.Working("Recherche des doublons…", 0, 0)
                val bad = unusable.toSet()
                val groups = computeDuplicates(current, listOf(emptyList()), false).mapNotNull { g ->
                    val files = g.files.filter { it !in bad && it.isFile }
                    if (files.size < 2) null else DupGroup(files, if (g.keep in files) g.keep else DuplicateReview.best(files, current.outputDir))
                }
                if (unusable.isEmpty() && groups.isEmpty()) {
                    refresh("Rien à nettoyer : aucun fichier abîmé et aucun doublon trouvé.")
                } else {
                    refresh()
                    cleanOffer.value = CleanOffer(unusable, groups)
                }
            } catch (e: Exception) {
                refresh("Le nettoyage a échoué : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    fun dismissClean() { cleanOffer.value = null }

    /** « Voir les doublons d'abord » : ouvre la liste habituelle pour les contrôler un par un. */
    fun reviewCleanDuplicates() {
        val offer = cleanOffer.value ?: return
        cleanOffer.value = null
        dupGroups = offer.groups
        viewModelScope.launch { showDupReview() }
    }

    fun confirmCleanAll() {
        val offer = cleanOffer.value ?: return
        cleanOffer.value = null
        val current = place ?: return
        val files = (offer.unusable + offer.groups.flatMap { g -> g.files.filter { it != g.keep } }).distinct()
        if (files.isEmpty()) return
        viewModelScope.launch {
            try {
                val label = "Mise à la corbeille…"
                _state.value = UiState.Working(label, 0, files.size)
                val result = withContext(Dispatchers.IO) {
                    trashOf(current).moveToTrash(files) { done, total ->
                        if (done % 10 == 0 || done == total) _state.value = UiState.Working(label, done, total)
                    }
                }
                lastMoved = result.entries
                lastKind = MoveKind.TRASH
                searchIndex = null
                withContext(Dispatchers.IO) { refreshStashCounts(current) }
                val lines = ArrayList<String>()
                lines += if (result.done == 0) "Rien n'a été déplacé."
                else "${countText(result.done)} mis à la corbeille (fichiers abîmés et doublons ; la meilleure photo de chaque groupe est gardée). Rien n'est effacé : vous pouvez les remettre."
                if (result.failed > 0) lines += "${result.failed} fichier(s) n'ont pas pu être déplacés et sont restés en place."
                result.failures.take(2).forEach { lines += it }
                openTrash(MoveKind.TRASH, lines.joinToString("\n"))
            } catch (e: Exception) {
                refresh("Une erreur est survenue : ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }

    /** Les groupes trouvés, sans les fichiers qui ont depuis été mis de côté (et remis, si on annule). */
    private suspend fun showDupReview(message: String? = null, undoCount: Int = 0) {
        val current = place ?: return
        val groups = withContext(Dispatchers.IO) {
            dupGroups.mapNotNull { g ->
                val files = g.files.filter { it.isFile }
                if (files.size < 2) null
                else DupGroup(files, if (g.keep in files) g.keep else DuplicateReview.best(files, current.outputDir))
            }
        }
        _state.value = UiState.DupReview(groups, message, undoCount)
    }

    // ---- Mise à jour ---------------------------------------------------------------------------

    fun checkUpdate(currentVersion: String, onResult: () -> Unit) {
        viewModelScope.launch {
            updateMessage = "Recherche en cours…"
            onResult()
            val latest = withContext(Dispatchers.IO) { runCatching { UpdateChecker.parseLatest(UpdateChecker.fetch()) }.getOrNull() }
            when {
                latest == null -> {
                    updateMessage = "Impossible de vérifier (pas d'internet ?)."
                    updateUrl = null
                }
                UpdateChecker.isNewer(latest.version, currentVersion) -> {
                    updateMessage = "Nouvelle version disponible : ${latest.version}."
                    updateUrl = latest.apkUrl
                }
                else -> {
                    updateMessage = "Vous avez la dernière version."
                    updateUrl = null
                }
            }
            onResult()
        }
    }

    private companion object {
        val UNUSABLE = setOf(Verdict.UNKNOWN, Verdict.SCRAMBLED, Verdict.ZEROS, Verdict.EMPTY)
        const val FIRST_BATCH = 10

        /** Ressemblance minimale (cosinus) selon le niveau : sûr, normal, large. */
    }
}
