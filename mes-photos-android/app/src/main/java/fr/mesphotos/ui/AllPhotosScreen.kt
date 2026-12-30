package fr.mesphotos.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.mesphotos.detect.AnimalKind
import fr.mesphotos.gallery.Gallery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * « Toutes les photos » : toutes les photos et vidéos de « Photos rangées » à la suite, en petites vignettes, dans l'ordre choisi
 * (plus récentes, plus anciennes, nom, plus grosses). Un appui ouvre la photo ; « Choisir » (ou un appui long) permet d'en
 * sélectionner autant qu'on veut, puis de les mettre au coffre-fort, à l'écart ou à la corbeille. Rien n'est déplacé tant
 * qu'on ne l'a pas demandé.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllPhotosScreen(
    state: UiState.Search,
    onBack: () -> Unit,
    onOrder: (AllOrder) -> Unit,
    onHideRenamed: (Boolean) -> Unit,
    onOpen: (List<File>, Int) -> Unit,
    onMove: (MoveKind, Set<String>, List<File>) -> Unit,
    onUndoMove: () -> Unit,
    onRename: (Set<String>, List<File>) -> Unit,
    onDate: (Set<String>, List<File>) -> Unit = { _, _ -> },
    onShare: (List<File>) -> Unit = {},
    onOtherPerson: ((List<File>) -> Unit)? = null,
    onWideness: (Int) -> Unit = {},
    onAnimal: (Int) -> Unit = {},
    onNotThat: ((List<File>) -> Unit)? = null,
    tabs: @Composable () -> Unit,
) {
    val usbCopy = LocalUsbCopy.current
    val animals = state.query.startsWith(ANIMAL_PREFIX)
    var selecting by remember(state) { mutableStateOf(false) }
    var selected by remember(state) { mutableStateOf(emptySet<String>()) }
    var confirm by remember(state) { mutableStateOf<MoveKind?>(null) }

    fun stopSelecting() {
        selecting = false
        selected = emptySet()
    }

    fun toggle(path: String) {
        selecting = true
        selected = if (path in selected) selected - path else selected + path
    }

    BackHandler { if (selecting) stopSelecting() else onBack() }

    Column(Modifier.fillMaxSize()) {
        if (selecting) {
            val allSelected = selected.isNotEmpty() && selected.size == state.results.size
            SelectionHeader(
                selectedCount = selected.size,
                allSelected = allSelected,
                onCancel = { stopSelecting() },
                onToggleAll = { selected = if (allSelected) emptySet() else state.results.map { it.absolutePath }.toSet() },
            )
        } else {
            TopBar(
                title = if (state.query == VIDEOS_QUERY) "Vidéos" else if (state.query == SENSITIVE_QUERY) "Photos intimes" else if (state.query.startsWith(FACE_PREFIX)) "Personne" else if (animals) "Animaux" else "Mes photos",
                subtitle = if (state.query == VIDEOS_QUERY) "${spaced(state.results.size)} vidéo(s), classées par date" else "${spaced(state.results.size)} photos et vidéos",
                onBack = if (state.query == VIDEOS_QUERY || state.query == SENSITIVE_QUERY || state.query.startsWith(FACE_PREFIX) || animals) onBack else null,
                actions = { if (state.results.isNotEmpty()) TopAction("Choisir") { selecting = true } },
            )
        }

        // L'ordre : un appui sur une puce change tout de suite la liste.
        if (!selecting && !state.query.startsWith(FACE_PREFIX) && state.query != SENSITIVE_QUERY && !animals) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.query != VIDEOS_QUERY) FilterChip(
                selected = state.hideRenamed,
                onClick = { onHideRenamed(!state.hideRenamed) },
                label = { Text(if (state.hideRenamed) "Renommées cachées (${state.renamedCount})" else "Cacher les renommées (${state.renamedCount})") },
            )
            AllOrder.values().forEach { order ->
                FilterChip(selected = state.order == order, onClick = { onOrder(order) }, label = { Text(order.label) })
            }
        }

        // Animaux : un bouton par famille, avec le nombre de photos (les familles vides ne sont pas montrées).
        if (!selecting && animals) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val labels = listOf("Tous") + AnimalKind.values().map { it.label }
            val chosen = state.query.removePrefix(ANIMAL_PREFIX).toIntOrNull() ?: 0
            labels.forEachIndexed { index, label ->
                val count = state.animalCounts.getOrElse(index) { 0 }
                // Chats et chiens restent toujours visibles, même à zéro.
                if (count > 0 || index <= 2 || index == chosen) FilterChip(
                    selected = index == chosen,
                    onClick = { onAnimal(index) },
                    label = { Text("$label ($count)", fontSize = 16.sp) },
                )
            }
        }

        // Photos intimes : montrer plus ou moins de photos, sans refaire l'analyse.
        if (!selecting && state.query == SENSITIVE_QUERY) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Les plus sûres", "Plus large", "Très large").forEachIndexed { level, label ->
                FilterChip(selected = state.wideness == level, onClick = { onWideness(level) }, label = { Text(label) })
            }
        }

        if (!selecting) state.message?.let { message ->
            Box(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 6.dp)) {
                NoticeCard(
                    message,
                    isError = false,
                    actionLabel = if (state.undoTrash > 0) "Annuler" else null,
                    onAction = if (state.undoTrash > 0) onUndoMove else null,
                )
            }
        }

        if (state.results.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                Text(if (animals) "Aucune photo trouvée pour l'instant." else if (state.query == SENSITIVE_QUERY) "Aucune photo trouvée à ce niveau. Touchez « Plus large » en haut." else if (state.hideRenamed && state.renamedCount > 0) "Bravo : toutes les photos sont renommées. Touchez la puce en haut pour les revoir." else if (state.query == VIDEOS_QUERY) "Aucune vidéo pour l'instant." else "Aucune photo pour l'instant : rangez d'abord vos photos.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            // Titres de jours (« Samedi 10 octobre 2026 ») quand le classement est par date : calculés en arrière-plan,
            // ils apparaissent dès qu'ils sont prêts.
            val byDate = state.order == AllOrder.NEWEST || state.order == AllOrder.OLDEST
            val labels by produceState<Map<String, String>>(emptyMap(), state.results, byDate) {
                value = if (!byDate) emptyMap() else withContext(Dispatchers.IO) {
                    val fmt = SimpleDateFormat("EEEE d MMMM yyyy", Locale.FRANCE)
                    state.results.associate { it.absolutePath to fmt.format(Date(Gallery.takenKey(it))).replaceFirstChar { c -> c.uppercase() } }
                }
            }
            val rows = remember(state.results, labels) {
                val out = ArrayList<TimelineRow>(state.results.size + 64)
                var last: String? = null
                var headerAt = -1
                var count = 0
                state.results.forEachIndexed { index, file ->
                    val day = labels[file.absolutePath]
                    if (day != null && day != last) {
                        if (headerAt >= 0) out[headerAt] = (out[headerAt] as TimelineRow.Day).copy(count = count)
                        headerAt = out.size
                        count = 0
                        out.add(TimelineRow.Day(day, 0, out.size))
                        last = day
                    }
                    count++
                    out.add(TimelineRow.Photo(file, index))
                }
                if (headerAt >= 0) out[headerAt] = (out[headerAt] as TimelineRow.Day).copy(count = count)
                out
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(96.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(
                    rows,
                    key = { row -> when (row) { is TimelineRow.Day -> "d:" + row.id; is TimelineRow.Photo -> "t:" + row.file.absolutePath } },
                    span = { row -> if (row is TimelineRow.Day) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                ) { row ->
                    when (row) {
                        is TimelineRow.Day -> Column(Modifier.fillMaxWidth().padding(start = 4.dp, top = 18.dp, bottom = 4.dp)) {
                            Text(row.label, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 30.sp)
                            Text("${spaced(row.count)} photo(s)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        is TimelineRow.Photo -> {
                            val path = row.file.absolutePath
                            PhotoTile(
                                row.file,
                                selecting = selecting,
                                selected = path in selected,
                                onClick = { if (selecting) toggle(path) else onOpen(state.results, row.index) },
                                onLongClick = { toggle(path) },
                            )
                        }
                    }
                }
            }
        }

        if (selecting) MoveBar(
            selected.size,
            onAside = { confirm = MoveKind.ASIDE },
            onTrash = { confirm = MoveKind.TRASH },
            onVault = { confirm = MoveKind.VAULT },
            onRename = { onRename(emptySet(), state.results.filter { it.absolutePath in selected }) },
            onDate = { onDate(emptySet(), state.results.filter { it.absolutePath in selected }) },
            onUsb = { usbCopy(state.results.filter { it.absolutePath in selected }) },
            onShare = { onShare(state.results.filter { it.absolutePath in selected }) },
            onNotThat = onNotThat?.let { remove -> { remove(state.results.filter { it.absolutePath in selected }) } },
            onOtherPerson = onOtherPerson?.let { ask -> { ask(state.results.filter { it.absolutePath in selected }) } },
        )
        else tabs()
    }

    confirm?.let { kind ->
        ConfirmMoveDialog(
            kind = kind,
            summary = describeSelection(selected.size, 0, selected.size),
            onConfirm = {
                confirm = null
                onMove(kind, emptySet(), state.results.filter { it.absolutePath in selected })
            },
            onDismiss = { confirm = null },
        )
    }
}

/** Une ligne du fil du temps : un titre de jour ou une photo. */
private sealed class TimelineRow {
    data class Day(val label: String, val count: Int, val id: Int) : TimelineRow()
    data class Photo(val file: File, val index: Int) : TimelineRow()
}
