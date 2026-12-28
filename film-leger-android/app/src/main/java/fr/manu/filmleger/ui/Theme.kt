package fr.manu.filmleger.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Salle de cinéma : nuit bleue, et la lumière du projecteur pour ce qui compte. */
object Teintes {
    val Nuit = Color(0xFF14172A)
    val Fauteuil = Color(0xFF1F2440)
    val Rideau = Color(0xFF2C3257)
    val Lumiere = Color(0xFFFFC857)
    val Ecran = Color(0xFFF4F1EA)
    val Penombre = Color(0xFFB0B5D3)
    val Alerte = Color(0xFFFF9A8A)
}

private val Couleurs = darkColorScheme(
    primary = Teintes.Lumiere,
    onPrimary = Teintes.Nuit,
    primaryContainer = Teintes.Rideau,
    onPrimaryContainer = Teintes.Ecran,
    secondary = Teintes.Penombre,
    onSecondary = Teintes.Nuit,
    background = Teintes.Nuit,
    onBackground = Teintes.Ecran,
    surface = Teintes.Nuit,
    onSurface = Teintes.Ecran,
    surfaceVariant = Teintes.Fauteuil,
    onSurfaceVariant = Teintes.Penombre,
    surfaceContainerHigh = Teintes.Fauteuil,
    outline = Color(0xFF6A7099),
    outlineVariant = Teintes.Rideau,
    error = Teintes.Alerte,
    onError = Teintes.Nuit,
)

private val Ecriture = Typography().run {
    copy(
        displayLarge = TextStyle(fontSize = 76.sp, lineHeight = 80.sp, fontWeight = FontWeight.Black, letterSpacing = (-3).sp),
        headlineLarge = TextStyle(fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.8).sp),
        headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
        titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
        bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
        bodyMedium = TextStyle(fontSize = 14.5.sp, lineHeight = 20.sp),
        labelLarge = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
    )
}

@Composable
fun ThemeFilm(contenu: @Composable () -> Unit) = MaterialTheme(
    colorScheme = Couleurs,
    typography = Ecriture,
    shapes = Shapes(
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(14.dp),
        large = RoundedCornerShape(18.dp),
    ),
    content = contenu,
)
