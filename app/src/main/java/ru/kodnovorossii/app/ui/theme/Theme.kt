package ru.kodnovorossii.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Цвета бренда и смысловые акценты. */
object Brand {
    val Red = Color(0xFFE3263A)
    val Blue = Color(0xFF1B4FA3)
    val Ink = Color(0xFF17191F)
    val Ok = Color(0xFF10805A)
    val Warn = Color(0xFFB26A00)
    val Star = Color(0xFFF2A900)
}

val LocalDark = staticCompositionLocalOf { false }

// Единая палитра: фон, поверхности, акценты и цвет фотографий связаны.
private val Ice = Color(0xFFC0E6FD)
private val Midnight = Color(0xFF000F22)
private val Navy = Color(0xFF1B3554)
private val Blue = Color(0xFF3F6593)
private val Light = lightColorScheme(
    primary = Navy, onPrimary = Ice, secondary = Blue, onSecondary = Color.White,
    primaryContainer = Ice, onPrimaryContainer = Midnight,
    background = Color(0xFFE6F4FC), onBackground = Midnight,
    surface = Color(0xFFF4FAFF), onSurface = Midnight,
    surfaceVariant = Color(0xFFD8EBF8), onSurfaceVariant = Color(0xFF365773),
    outline = Color(0xFF7396B3), outlineVariant = Color(0xFFB8D7E9),
    surfaceContainerLowest = Color(0xFFFAFDFF), surfaceContainerLow = Color(0xFFEAF5FC),
    surfaceContainer = Color(0xFFF1F8FD), surfaceContainerHigh = Color(0xFFDFEDF7),
    surfaceContainerHighest = Ice, secondaryContainer = Ice, onSecondaryContainer = Midnight,
    tertiary = Color(0xFF35636E),
)
private val Dark = darkColorScheme(
    primary = Ice, onPrimary = Midnight, secondary = Color(0xFF80AAD3), onSecondary = Midnight,
    primaryContainer = Blue, onPrimaryContainer = Ice,
    background = Midnight, onBackground = Ice,
    surface = Navy, onSurface = Ice,
    surfaceVariant = Color(0xFF254361), onSurfaceVariant = Color(0xFFC5D9EA),
    outline = Color(0xFF80AAD3), outlineVariant = Color(0xFF355477),
    surfaceContainerLowest = Midnight, surfaceContainerLow = Color(0xFF10243A),
    surfaceContainer = Navy, surfaceContainerHigh = Color(0xFF254361),
    surfaceContainerHighest = Color(0xFF2A4C70), secondaryContainer = Blue,
    onSecondaryContainer = Color.White, tertiary = Color(0xFF80C4CE),
)
private val Sea = Light.copy(
    primary = Color(0xFF245F68), onPrimary = Color.White, primaryContainer = Color(0xFFBDE0E2),
    onPrimaryContainer = Color(0xFF10393F), background = Color(0xFFEAF7F6),
    surface = Color(0xFFF7FDFD), surfaceContainer = Color(0xFFF5FCFA),
    surfaceVariant = Color(0xFFD9EBE8), onSurfaceVariant = Color(0xFF365B5B),
    secondaryContainer = Color(0xFFC0DFDE), onSecondaryContainer = Color(0xFF10393F),
    outline = Color(0xFF709B98), outlineVariant = Color(0xFFBCD9D4),
)
private val Sand = Light.copy(
    primary = Color(0xFF714B37), onPrimary = Color.White, primaryContainer = Color(0xFFEBD4B9),
    onPrimaryContainer = Color(0xFF3F291C), background = Color(0xFFF7EFE3),
    surface = Color(0xFFFFFBF5), surfaceContainer = Color(0xFFFFF8EE),
    surfaceVariant = Color(0xFFECE1D0), onSurfaceVariant = Color(0xFF604B3B),
    secondaryContainer = Color(0xFFEBD4B9), onSecondaryContainer = Color(0xFF3F291C),
    outline = Color(0xFF9A8068), outlineVariant = Color(0xFFDCC9B5),
)
private val Pine = Light.copy(
    primary = Color(0xFF294B3C), onPrimary = Color.White, primaryContainer = Color(0xFFCADBC7),
    onPrimaryContainer = Color(0xFF183327), background = Color(0xFFE9EFE4),
    surface = Color(0xFFF5F7EE), surfaceContainer = Color(0xFFF6F8F1),
    surfaceVariant = Color(0xFFDCE6D8), onSurfaceVariant = Color(0xFF3A5143),
    secondaryContainer = Color(0xFFCADBC7), onSecondaryContainer = Color(0xFF183327),
    outline = Color(0xFF7E9987), outlineVariant = Color(0xFFC7D8C7),
)
data class ThemeVisual(val sky: Color, val ink: Color, val photoTint: Color, val card: Color, val cardInk: Color, val mixed: Boolean = false)
val LocalVisual = staticCompositionLocalOf { ThemeVisual(Ice, Midnight, Blue, Ice, Midnight, true) }
data class ThemeOption(val id: String, val title: String, val subtitle: String, val swatch: Color)
val themeOptions = listOf(
    ThemeOption("blue", "Ледяной Донбасс", "Ледяные карточки и глубокий синий фон", Color(0xFF5B86B6)),
    ThemeOption("light", "Светлая", "Мягкий небесно-голубой", Ice),
    ThemeOption("dark", "Полночь", "Тёмно-синие поверхности и светлый текст", Navy),
    ThemeOption("sea", "Азовское море", "Спокойная морская бирюза", Color(0xFF619D9B)),
    ThemeOption("sand", "Тёплый берег", "Песок и медные оттенки", Color(0xFFB99A78)),
    ThemeOption("pine", "Лесная дымка", "Приглушённая хвоя и шалфей", Color(0xFF789783)),
    ThemeOption("system", "Как на устройстве", "Следует системной теме Android", Color(0xFF66758C)),
)
private val Type = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.Black, fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 25.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
)

private val Shapes = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
)

@Composable
fun KodTheme(mode: String, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val scheme = when (mode) {
        "light" -> Light
        "blue", "dark" -> Dark
        "sea" -> Sea
        "sand" -> Sand
        "pine" -> Pine
        else -> if (systemDark) Dark else Light
    }
    val dark = scheme === Dark
    val visual = when (mode) {
        "blue" -> ThemeVisual(Ice, Midnight, Blue, Ice, Midnight, true)
        "sea" -> ThemeVisual(Sea.background, Sea.onBackground, Color(0xFF619D9B), Sea.surface, Sea.onSurface)
        "sand" -> ThemeVisual(Sand.background, Sand.onBackground, Color(0xFFB99A78), Sand.surface, Sand.onSurface)
        "pine" -> ThemeVisual(Pine.background, Pine.onBackground, Color(0xFF789783), Pine.surface, Pine.onSurface)
        else -> ThemeVisual(scheme.background, scheme.onBackground, Blue, scheme.surface, scheme.onSurface)
    }
    CompositionLocalProvider(LocalDark provides dark, LocalVisual provides visual) {
        MaterialTheme(colorScheme = scheme, typography = Type, shapes = Shapes, content = content)
    }
}
