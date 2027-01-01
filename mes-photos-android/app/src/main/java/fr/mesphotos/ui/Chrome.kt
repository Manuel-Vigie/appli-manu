package fr.mesphotos.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Quelques icônes de plus (tracés « Material », dessinés ici pour ne pas alourdir l'appli). */
object AppIcons {
    private fun icon(name: String, path: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
            .build()

    val Photos: ImageVector by lazy {
        icon("Photos", "M21 19V5c0-1.1-.9-2-2-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2zM8.5 13.5l2.5 3.01L14.5 12l4.5 6H5l3.5-4.5z")
    }

    val Video: ImageVector by lazy {
        icon("Video", "M17 10.5V7c0-.55-.45-1-1-1H4c-.55 0-1 .45-1 1v10c0 .55.45 1 1 1h12c.55 0 1-.45 1-1v-3.5l4 4v-11l-4 4z")
    }

    val Rotate: ImageVector by lazy {
        icon("Rotate", "M15.55 5.55L11 1v3.07C7.06 4.56 4 7.92 4 12s3.05 7.44 7 7.93v-2.02c-2.84-.48-5-2.94-5-5.91s2.16-5.43 5-5.91V10l4.55-4.45zM19.93 11c-.17-1.39-.72-2.73-1.62-3.89l-1.42 1.42c.54.75.88 1.6 1.02 2.47h2.02zM13 17.9v2.02c1.39-.17 2.74-.71 3.9-1.61l-1.44-1.44c-.75.54-1.59.89-2.46 1.03zm3.89-2.42l1.42 1.41c.9-1.16 1.45-2.5 1.62-3.89h-2.02c-.14.87-.48 1.72-1.02 2.48z")
    }

    val Camera: ImageVector by lazy {
        icon("Camera", "M9 2L7.17 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2h-3.17L15 2H9zm3 15c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5z")
    }

    val Shield: ImageVector by lazy {
        icon("Shield", "M12 1L3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4z")
    }

    /** Une patte : quatre doigts et un coussinet. */
    val Paw: ImageVector by lazy {
        icon("Paw", "M4.5 7a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5zM9 3a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5zM15 3a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5zM19.5 7a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5zM12 11c-3 0-6.5 4-6.5 7c0 2 1.500 3 3 3c1.300 0 2.300-.7 3.500-.7s2.200.7 3.500.7c1.500 0 3-1 3-3c0-3-3.500-7-6.500-7z")
    }

    val Usb: ImageVector by lazy {
        icon("Usb", "M15 7v4h1v2h-3V5h2l-3-4-3 4h2v8H8v-2.07c.7-.37 1.2-1.08 1.2-1.93 0-1.21-.99-2.2-2.2-2.2-1.21 0-2.2.99-2.2 2.2 0 .85.5 1.56 1.2 1.93V13c0 1.11.89 2 2 2h3v3.05c-.71.37-1.2 1.1-1.2 1.95 0 1.22.99 2.2 2.2 2.2 1.21 0 2.2-.98 2.2-2.2 0-.85-.49-1.58-1.2-1.95V15h3c1.11 0 2-.89 2-2v-2h1V7h-4z")
    }

    val Copy: ImageVector by lazy {
        icon("Copy", "M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z")
    }
}

/** Barre du haut des écrans principaux : un grand titre, une ligne de détail, des actions à droite. */
@Composable
fun TopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = if (onBack != null) 4.dp else 20.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour") }
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 28.sp, lineHeight = 34.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        actions()
    }
}

/** Action en texte, à droite de la barre du haut. */
@Composable
fun TopAction(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
}

/** Copier des fichiers sur une clé USB (fourni par MainScreen, utilisé par les barres d'actions). */
val LocalUsbCopy = androidx.compose.runtime.staticCompositionLocalOf<(List<java.io.File>) -> Unit> { {} }

/**
 * Un seul bouton rond « + » en bas. Il ouvre une fenêtre avec de grosses phrases simples :
 * Mes photos, Mes albums, Ranger les nouvelles, Nettoyer, Autres outils. [selected] n'est plus utilisé (gardé pour ne rien casser).
 */
@Composable
fun AppNavBar(
    selected: Int,
    onHome: () -> Unit,
    onAll: () -> Unit,
    onTools: () -> Unit,
    onSort: () -> Unit = {},
    onClean: () -> Unit = {},
    onFaces: () -> Unit = {},
    onAnimals: () -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding().padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(68.dp)
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .clickable { open = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Add, contentDescription = "Menu : photos, albums, ranger, nettoyer", modifier = Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
    if (open) {
        val go: (() -> Unit) -> () -> Unit = { action -> { open = false; action() } }
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { open = false }) { Text("Fermer", fontSize = 17.sp) } },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Que voulez-vous faire ?", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 30.sp) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = go(onAll), modifier = Modifier.fillMaxWidth().height(60.dp), shape = RoundedCornerShape(20.dp)) { Text("Mes photos", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
                    FilledTonalButton(onClick = go(onHome), modifier = Modifier.fillMaxWidth().height(60.dp), shape = RoundedCornerShape(20.dp)) { Text("Mes albums", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
                    FilledTonalButton(onClick = go(onSort), modifier = Modifier.fillMaxWidth().height(60.dp), shape = RoundedCornerShape(20.dp)) { Text("Ranger les nouvelles", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
                    FilledTonalButton(onClick = go(onFaces), modifier = Modifier.fillMaxWidth().height(60.dp), shape = RoundedCornerShape(20.dp)) { Text("Visages", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
                    FilledTonalButton(onClick = go(onAnimals), modifier = Modifier.fillMaxWidth().height(60.dp), shape = RoundedCornerShape(20.dp)) { Text("Animaux", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
                    FilledTonalButton(onClick = go(onClean), modifier = Modifier.fillMaxWidth().height(60.dp), shape = RoundedCornerShape(20.dp)) { Text("Nettoyer", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = go(onTools), modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Autres outils et réglages", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                }
            },
        )
    }
}
