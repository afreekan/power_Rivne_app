package ua.rivne.svitlo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import ua.rivne.svitlo.data.ThemeMode

val PowerOnGreen = Color(0xFF16A34A)
val PowerOnGreenDark = Color(0xFF22C55E)
val PowerOffRed = Color(0xFFDC2626)
val PowerOffRedDark = Color(0xFFEF4444)
val NowMarkerYellow = Color(0xFFFACC15)

// Темна палітра навмисно затемнена до чистого чорного фону для OLED-екранів.
private val DarkColors = darkColorScheme(
    primary = Color(0xFFFACC15),
    onPrimary = Color(0xFF111827),
    primaryContainer = Color(0xFF3F3200),
    onPrimaryContainer = Color(0xFFFDE68A),
    secondary = Color(0xFF93C5FD),
    onSecondary = Color(0xFF0B1F3A),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF0B0F14),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF161B22),
    onSurfaceVariant = Color(0xFFA7B0BD),
    outline = Color(0xFF3A4350),
    error = Color(0xFFF87171),
    onError = Color(0xFF2A0606)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF0F766E),
    onSecondary = Color.White,
    background = Color(0xFFF3F4F6),
    onBackground = Color(0xFF111827),
    surface = Color.White,
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFE5E7EB),
    onSurfaceVariant = Color(0xFF4B5563),
    outline = Color(0xFF9CA3AF),
    error = Color(0xFFB91C1C),
    onError = Color.White
)

@Composable
fun SvitloRivneTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}

@Composable
fun SvitloRivneTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    SvitloRivneTheme(darkTheme = darkTheme, content = content)
}
