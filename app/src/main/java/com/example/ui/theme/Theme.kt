package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.domain.model.ThemeMode

private val ClaudeLightColorScheme =
  lightColorScheme(
    primary = TerracottaLight,
    onPrimary = ParchmentSurface,
    primaryContainer = TerracottaLightContainer,
    onPrimaryContainer = TerracottaLightOnContainer,
    secondary = SageLight,
    onSecondary = ParchmentSurface,
    secondaryContainer = SageLightContainer,
    onSecondaryContainer = SageLightOnContainer,
    tertiary = OchreLight,
    onTertiary = ParchmentSurface,
    tertiaryContainer = OchreLightContainer,
    onTertiaryContainer = OchreLightOnContainer,
    error = EditorialRedLight,
    onError = ParchmentSurface,
    errorContainer = EditorialRedLightContainer,
    onErrorContainer = EditorialRedLightOnContainer,
    background = AlabasterBg,
    onBackground = InkPrimary,
    surface = ParchmentSurface,
    onSurface = InkPrimary,
    surfaceVariant = WarmStone,
    onSurfaceVariant = InkSecondary,
    outline = WarmBorder,
    outlineVariant = WarmStonePressed,
  )

private val ClaudeDarkColorScheme =
  darkColorScheme(
    primary = TerracottaDark,
    onPrimary = CharcoalBg,
    primaryContainer = TerracottaDarkContainer,
    onPrimaryContainer = TerracottaDarkOnContainer,
    secondary = SageDark,
    onSecondary = CharcoalBg,
    secondaryContainer = SageDarkContainer,
    onSecondaryContainer = SageDarkOnContainer,
    tertiary = OchreDark,
    onTertiary = CharcoalBg,
    tertiaryContainer = OchreDarkContainer,
    onTertiaryContainer = OchreDarkOnContainer,
    error = EditorialRedDark,
    onError = CharcoalBg,
    errorContainer = EditorialRedDarkContainer,
    onErrorContainer = EditorialRedDarkOnContainer,
    background = CharcoalBg,
    onBackground = AlabasterInk,
    surface = GraphiteSurface,
    onSurface = AlabasterInk,
    surfaceVariant = WarmSlateDark,
    onSurfaceVariant = TaupeSecondary,
    outline = WarmBorderDark,
    outlineVariant = WarmSlateVariantDark,
  )

private val EditorialShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
  )

@Composable
fun EdgeLlmTheme(
  themeMode: ThemeMode = ThemeMode.LIGHT,
  content: @Composable () -> Unit,
) {
  val useDark =
    when (themeMode) {
      ThemeMode.DARK -> true
      ThemeMode.LIGHT -> false
      ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
  MaterialTheme(
    colorScheme = if (useDark) ClaudeDarkColorScheme else ClaudeLightColorScheme,
    typography = EdgeLlmTypography,
    shapes = EditorialShapes,
    content = content,
  )
}
