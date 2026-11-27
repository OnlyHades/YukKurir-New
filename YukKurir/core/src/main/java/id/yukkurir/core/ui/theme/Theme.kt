package id.yukkurir.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val BrandTeal = Color(0xFF0B7A75)
val BrandTealDark = Color(0xFF075A56)
val BrandOrange = Color(0xFFFF7A00)
val SuccessGreen = Color(0xFF2E9E5B)
val DangerRed = Color(0xFFD64545)
val WarnAmber = Color(0xFFE59A00)
val InfoBlue = Color(0xFF1E6FD9)
val Ink = Color(0xFF14201F)
val InkMuted = Color(0xFF5E6E6C)
val SurfaceMuted = Color(0xFFF1F5F4)

private val YukLightColors = lightColorScheme(
    primary = BrandTeal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3F0ED),
    onPrimaryContainer = Color(0xFF00201E),
    secondary = BrandOrange,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE6CF),
    onSecondaryContainer = Color(0xFF3A1D00),
    background = Color(0xFFF6F9F8),
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFE6EEEC),
    onSurfaceVariant = InkMuted,
    outline = Color(0xFFB9C7C4),
    outlineVariant = Color(0xFFDCE5E3),
    error = DangerRed,
)

private val YukShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
)

@Composable
fun YukTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = YukLightColors,
        shapes = YukShapes,
        content = content,
    )
}
