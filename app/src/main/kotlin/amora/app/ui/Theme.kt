package amora.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val Rose = Color(0xFFE8557A)
val RoseDeep = Color(0xFFC93C63)
val Peach = Color(0xFFF7A072)
val Blush = Color(0xFFFFE3E8)

private val Light = lightColorScheme(
    primary = Rose,
    onPrimary = Color.White,
    primaryContainer = Blush,
    onPrimaryContainer = Color(0xFF5A1028),
    secondary = Peach,
    onSecondary = Color(0xFF4A2410),
    secondaryContainer = Color(0xFFFFD6DF),
    onSecondaryContainer = Color(0xFF5A1028),
    background = Color(0xFFFFF7F8),
    onBackground = Color(0xFF2B1A1F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF2B1A1F),
    surfaceVariant = Color(0xFFFBE9EC),
    onSurfaceVariant = Color(0xFF6E5359),
    outline = Color(0xFFD9B8BF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF8FAB),
    onPrimary = Color(0xFF5A1028),
    primaryContainer = Color(0xFF6E2440),
    onPrimaryContainer = Color(0xFFFFD9E1),
    secondary = Color(0xFFFFB58F),
    onSecondary = Color(0xFF4A2410),
    secondaryContainer = Color(0xFF6E2440),
    onSecondaryContainer = Color(0xFFFFD9E1),
    background = Color(0xFF1C1316),
    onBackground = Color(0xFFF3DDE2),
    surface = Color(0xFF261A1E),
    onSurface = Color(0xFFF3DDE2),
    surfaceVariant = Color(0xFF3A2a2F),
    onSurfaceVariant = Color(0xFFD8BEC4),
    outline = Color(0xFF7A5F66),
)

@Composable
fun AmoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}

@Composable
fun backgroundBrush(): Brush =
    if (isSystemInDarkTheme()) {
        Brush.verticalGradient(listOf(Color(0xFF2A1820), Color(0xFF1C1316)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFFFE4EA), Color(0xFFFFF7F2)))
    }
