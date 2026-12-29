package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val WildguiseLightColorScheme = lightColorScheme(
  primary = MeadowGreen,
  onPrimary = Color.White,
  primaryContainer = MeadowGreenLight,
  onPrimaryContainer = DeepForest,
  secondary = SunGold,
  onSecondary = SoftBark,
  secondaryContainer = WarmCream,
  onSecondaryContainer = SoftBark,
  tertiary = WaterTeal,
  onTertiary = Color.White,
  error = DangerCoral,
  onError = Color.White,
  background = WarmCream,
  onBackground = DeepForest,
  surface = WarmCream,
  onSurface = DeepForest,
  surfaceVariant = Color(0xFFEDE4CE),
  onSurfaceVariant = SoftBark,
)

private val WildguiseDarkColorScheme = darkColorScheme(
  primary = MeadowGreenLight,
  onPrimary = DeepForest,
  primaryContainer = MeadowGreenDark,
  onPrimaryContainer = WarmCream,
  secondary = SunGold,
  onSecondary = SoftBark,
  tertiary = WaterTeal,
  onTertiary = DeepForest,
  error = DangerCoral,
  onError = Color.White,
  background = DeepForest,
  onBackground = WarmCream,
  surface = Color(0xFF233724),
  onSurface = WarmCream,
  surfaceVariant = Color(0xFF2F4730),
  onSurfaceVariant = Color(0xFFD8DFD2),
)

@Composable
fun WildguiseTheme(
  darkTheme: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) WildguiseDarkColorScheme else WildguiseLightColorScheme
  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    content = content,
  )
}
