package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val DarkColorScheme = darkColorScheme(
  primary = VermilionNeedle,
  onPrimary = Color(0xFF1A0703),
  primaryContainer = VermilionDeep,
  onPrimaryContainer = VermilionSoft,
  secondary = AmberGroove,
  onSecondary = Color(0xFF211400),
  secondaryContainer = AmberDeep,
  onSecondaryContainer = AmberSoft,
  tertiary = MintSignal,
  onTertiary = Color(0xFF002116),
  tertiaryContainer = MintDeep,
  onTertiaryContainer = Color(0xFF9DF5CF),
  background = VinylObsidian,
  onBackground = SleeveCream,
  surface = VinylSurface,
  onSurface = SleeveCream,
  surfaceVariant = VinylCard,
  onSurfaceVariant = SleeveMuted,
  surfaceContainerLowest = VinylObsidian,
  surfaceContainerLow = VinylSurface,
  surfaceContainer = VinylCard,
  surfaceContainerHigh = VinylCardHigh,
  surfaceContainerHighest = Color(0xFF352C3D),
  outline = VinylOutline,
  outlineVariant = VinylOutlineSubtle,
  error = Color(0xFFFF7A70),
  onError = Color(0xFF3B0907),
)

private val LightColorScheme = lightColorScheme(
  primary = VermilionLightPrimary,
  onPrimary = Color.White,
  primaryContainer = VermilionLightContainer,
  onPrimaryContainer = VermilionOnLightContainer,
  secondary = AmberLightSecondary,
  onSecondary = Color.White,
  secondaryContainer = AmberLightContainer,
  onSecondaryContainer = AmberOnLightContainer,
  tertiary = MintLightTertiary,
  onTertiary = Color.White,
  tertiaryContainer = MintLightContainer,
  onTertiaryContainer = MintOnLightContainer,
  background = ParchmentBg,
  onBackground = VinylInk,
  surface = ParchmentSurface,
  onSurface = VinylInk,
  surfaceVariant = ParchmentCard,
  onSurfaceVariant = VinylInkMuted,
  surfaceContainerLowest = Color.White,
  surfaceContainerLow = ParchmentSurface,
  surfaceContainer = ParchmentCard,
  surfaceContainerHigh = ParchmentCardHigh,
  surfaceContainerHighest = Color(0xFFD9CBB3),
  outline = ParchmentOutline,
  outlineVariant = Color(0xFFE0D5C5),
)

val BandOrbitShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(24.dp),
  extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun BandOrbitTheme(
  darkTheme: Boolean = true,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = BandOrbitShapes,
    content = content,
  )
}
