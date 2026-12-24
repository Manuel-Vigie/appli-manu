package fr.mesphotos.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.mesphotos.gallery.Thumbs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Les visages : une vignette ronde par personne ; un appui montre toutes ses photos. */
@Composable
fun FacesScreen(
    state: UiState.Faces,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onOpen: (Int) -> Unit,
    tabs: @Composable () -> Unit,
) {
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize()) {
        TopBar(
            "Visages",
            if (state.people.isEmpty()) "${spaced(state.analysed)} photos analysées" else "${spaced(state.people.size)} personnes · ${spaced(state.analysed)} photos analysées",
            onBack = onBack,
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.message?.let { m -> item(span = { GridItemSpan(maxLineSpan) }) { NoticeCard(m, isError = false) } }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.pending > 0) {
                        Button(onClick = onScan, modifier = Modifier.fillMaxWidth().height(60.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
                            Text(if (state.analysed == 0) "Chercher les visages (${spaced(state.pending)} photos)" else "Continuer : ${spaced(state.pending)} photos à regarder", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "Cela peut durer longtemps (laissez le téléphone branché). Tout se passe sur le téléphone : rien n'est envoyé. On peut arrêter et reprendre.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (state.people.isEmpty()) {
                        Text("Aucune personne trouvée pour l'instant.", style = MaterialTheme.typography.bodyLarge)
                    }
                    if (state.people.isNotEmpty()) Text(
                        "Touchez un visage pour voir toutes ses photos. L'appli peut se tromper un peu (deux personnes proches mélangées).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.people, key = { it.id }) { person ->
                Column(
                    Modifier.fillMaxWidth().clickable { onOpen(person.id) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FaceCircle(person, Modifier.fillMaxWidth().aspectRatio(1f))
                    Text("${spaced(person.photoCount)} photos", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp), textAlign = TextAlign.Center)
                }
            }
        }
        tabs()
    }
}

/** Le visage de la personne, recadré dans un rond. */
@Composable
internal fun FaceCircle(person: PersonCard, modifier: Modifier) {
    val bitmap by produceState<Bitmap?>(null, person.id) {
        value = withContext(Dispatchers.IO) {
            val full = Thumbs.load(person.cover, 900) ?: return@withContext null
            val w = full.width
            val h = full.height
            val cx = (person.left + person.right) / 2f * w
            val cy = (person.top + person.bottom) / 2f * h
            val half = (maxOf((person.right - person.left) * w, (person.bottom - person.top) * h) * 0.75f).coerceAtLeast(16f)
            val x0 = (cx - half).toInt().coerceIn(0, w - 2)
            val y0 = (cy - half).toInt().coerceIn(0, h - 2)
            val side = minOf((half * 2).toInt(), w - x0, h - y0).coerceAtLeast(1)
            runCatching { Bitmap.createBitmap(full, x0, y0, side, side) }.getOrNull()
        }
    }
    Box(modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
        bitmap?.let { Image(it.asImageBitmap(), contentDescription = "Visage", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}
