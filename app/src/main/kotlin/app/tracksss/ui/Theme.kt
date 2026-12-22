package app.tracksss.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// One green, taken from the app's icon, on neutral greys. Green means "tap here" or "money for you", nothing else.
private val lightColors = lightColorScheme(
    primary = Color(0xFF0B6E4F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5EDE2),
    onPrimaryContainer = Color(0xFF00301F),
    secondary = Color(0xFF4A6156),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5EDE2),
    onSecondaryContainer = Color(0xFF00301F),
    background = Color(0xFFF5F7F5),
    onBackground = Color(0xFF181C1A),
    surface = Color(0xFFF5F7F5),
    onSurface = Color(0xFF181C1A),
    surfaceVariant = Color(0xFFE6EAE7),
    onSurfaceVariant = Color(0xFF515A54),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE9EDEA),
    outline = Color(0xFF7A837D),
    outlineVariant = Color(0xFFDCE1DD)
)

private val darkColors = darkColorScheme(
    primary = Color(0xFF7FD8B0),
    onPrimary = Color(0xFF003825),
    primaryContainer = Color(0xFF1D4636),
    onPrimaryContainer = Color(0xFFC3F1DA),
    secondary = Color(0xFFB2CCBF),
    onSecondary = Color(0xFF1E352B),
    secondaryContainer = Color(0xFF1D4636),
    onSecondaryContainer = Color(0xFFC3F1DA),
    background = Color(0xFF101412),
    onBackground = Color(0xFFE2E6E2),
    surface = Color(0xFF101412),
    onSurface = Color(0xFFE2E6E2),
    surfaceVariant = Color(0xFF2B322E),
    onSurfaceVariant = Color(0xFFB3BCB6),
    surfaceContainerLowest = Color(0xFF0B0F0D),
    surfaceContainerLow = Color(0xFF1A1F1C),
    surfaceContainer = Color(0xFF1A1F1C),
    surfaceContainerHigh = Color(0xFF222825),
    surfaceContainerHighest = Color(0xFF2B322E),
    outline = Color(0xFF88918B),
    outlineVariant = Color(0xFF333A36)
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp)
)

private val typography = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold)
    )
}

@Composable
fun TracksssTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColors else lightColors,
        shapes = shapes,
        typography = typography,
        content = content
    )
}
