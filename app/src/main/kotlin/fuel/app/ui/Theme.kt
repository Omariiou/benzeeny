package fuel.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Calm, low-contrast dark palette with one warm accent.
private val Colors = darkColorScheme(
    primary = Color(0xFFC9A66B),
    onPrimary = Color(0xFF1E2124),
    secondary = Color(0xFF8FA89B),
    background = Color(0xFF1E2124),
    onBackground = Color(0xFFE8E2D6),
    surface = Color(0xFF1E2124),
    onSurface = Color(0xFFE8E2D6),
    surfaceVariant = Color(0xFF2A2E32),
    onSurfaceVariant = Color(0xFFB5AFA4),
    surfaceContainer = Color(0xFF25292D),
    error = Color(0xFFE08A7A),
)

val Warning = Color(0xFFE0B25A)

@Composable
fun FuelTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Colors, content = content)
