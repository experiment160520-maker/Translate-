package app.kotobalens.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// One calm accent (deep teal) on warm paper or ink backgrounds.
private val Light = lightColorScheme(
    primary = Color(0xFF17584F), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD5EBE5), onPrimaryContainer = Color(0xFF0B332D),
    secondaryContainer = Color(0xFFD5EBE5), onSecondaryContainer = Color(0xFF0B332D),
    background = Color(0xFFF7F6F2), onBackground = Color(0xFF1A1C1B),
    surface = Color(0xFFF7F6F2), onSurface = Color(0xFF1A1C1B),
    onSurfaceVariant = Color(0xFF555C59),
    surfaceContainer = Color(0xFFEFEEE9), surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE6E5E0),
    outline = Color(0xFF747B78), outlineVariant = Color(0xFFDDDCD6),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8FD3C4), onPrimary = Color(0xFF003730),
    primaryContainer = Color(0xFF1C4A42), onPrimaryContainer = Color(0xFFC7EDE4),
    secondaryContainer = Color(0xFF1C4A42), onSecondaryContainer = Color(0xFFC7EDE4),
    background = Color(0xFF111315), onBackground = Color(0xFFE4E5E3),
    surface = Color(0xFF111315), onSurface = Color(0xFFE4E5E3),
    onSurfaceVariant = Color(0xFFA9B0AD),
    surfaceContainer = Color(0xFF1A1D1F), surfaceContainerLow = Color(0xFF191C1E),
    surfaceContainerHighest = Color(0xFF2A2E30),
    outline = Color(0xFF8B928F), outlineVariant = Color(0xFF2C3133),
)

private val AppType = Typography().let {
    it.copy(
        headlineMedium = it.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
        titleMedium = it.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = it.labelSmall.copy(letterSpacing = 1.2.sp),
    )
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
)

@Composable
fun KotobaTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = AppType,
        shapes = AppShapes,
        content = content,
    )
}
