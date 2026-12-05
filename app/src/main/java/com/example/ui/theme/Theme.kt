package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val GooxDarkColorScheme = darkColorScheme(
    primary = SignalTealBright,
    onPrimary = VaultNavy,
    primaryContainer = SignalTealContainerDark,
    onPrimaryContainer = Color(0xFF99F6E4),
    secondary = AmberWarningBright,
    onSecondary = VaultNavy,
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = Color(0xFFFDE68A),
    tertiary = EmeraldOnlineBright,
    onTertiary = VaultNavy,
    background = VaultNavy,
    onBackground = InkOnDark,
    surface = VaultSlateDark,
    onSurface = InkOnDark,
    surfaceVariant = VaultSurfaceDark,
    onSurfaceVariant = InkMutedOnDark,
    outline = VaultBorderDark,
    outlineVariant = Color(0xFF1B3A4C),
    error = CrimsonAlertBright,
    onError = VaultNavy,
    errorContainer = CrimsonContainerDark,
    onErrorContainer = Color(0xFFFECACA),
)

private val GooxLightColorScheme = lightColorScheme(
    primary = SignalTeal,
    onPrimary = Color.White,
    primaryContainer = SignalTealContainerLight,
    onPrimaryContainer = Color(0xFF064E4D),
    secondary = AmberWarning,
    onSecondary = Color.White,
    secondaryContainer = AmberContainerLight,
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = EmeraldOnline,
    onTertiary = Color.White,
    background = PaperCanvas,
    onBackground = InkPrimary,
    surface = PaperCard,
    onSurface = InkPrimary,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    outline = OutlineLight,
    outlineVariant = Color(0xFFDDE7EE),
    error = CrimsonAlert,
    onError = Color.White,
    errorContainer = CrimsonContainerLight,
    onErrorContainer = Color(0xFF7F1D1D),
)

private val GooxShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun GooxCompanionTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) GooxDarkColorScheme else GooxLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = GooxTypography,
        shapes = GooxShapes,
        content = content,
    )
}
