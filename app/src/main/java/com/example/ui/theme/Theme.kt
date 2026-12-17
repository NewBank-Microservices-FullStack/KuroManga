package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val CookieDarkColorScheme = darkColorScheme(
  primary = CookieGold,
  onPrimary = Color(0xFF1B150E),
  primaryContainer = Color(0xFF2E261C),
  onPrimaryContainer = CookieGoldLight,
  secondary = NeonViolet,
  onSecondary = Color(0xFF191720),
  secondaryContainer = Color(0xFF24222D),
  onSecondaryContainer = NeonVioletGlow,
  tertiary = ElectricCyan,
  onTertiary = Color(0xFF121B20),
  background = CookieBackgroundDark,
  onBackground = TextPrimaryDark,
  surface = CookieSurfaceDark,
  onSurface = TextPrimaryDark,
  surfaceVariant = CookieSurfaceVariantDark,
  onSurfaceVariant = TextSecondaryDark,
  surfaceContainerLowest = Color(0xFF0E0F12),
  surfaceContainerLow = Color(0xFF16181C),
  surfaceContainer = CookieSurfaceDark,
  surfaceContainerHigh = CookieSurfaceVariantDark,
  surfaceContainerHighest = CookieSurfaceHighlight,
  outline = CookieSurfaceHighlight,
  outlineVariant = CookieHairlineDark
)

// Warm paper light scheme (available if user explicitly toggles light theme)
private val CookieLightColorScheme = lightColorScheme(
  primary = CookieGoldDark,
  onPrimary = Color(0xFFFFFFFF),
  primaryContainer = Color(0xFFF6E8D2),
  onPrimaryContainer = Color(0xFF473114),
  secondary = Color(0xFF6B5F86),
  onSecondary = Color(0xFFFFFFFF),
  background = Color(0xFFF7F5F0),
  onBackground = Color(0xFF1C1D22),
  surface = Color(0xFFFFFFFF),
  onSurface = Color(0xFF1C1D22),
  surfaceVariant = Color(0xFFECE9E2),
  onSurfaceVariant = Color(0xFF5A5E6A),
  outline = Color(0xFFD5D1C8),
  outlineVariant = Color(0xFFE6E2DA)
)

val KuroShapes = Shapes(
  extraSmall = RoundedCornerShape(6.dp),
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(14.dp),
  large = RoundedCornerShape(18.dp),
  extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = true,
  dynamicColor: Boolean = false,
  amoledBlack: Boolean = false,
  content: @Composable () -> Unit,
) {
  val baseScheme = if (darkTheme) CookieDarkColorScheme else CookieLightColorScheme
  val colorScheme = if (darkTheme && amoledBlack) {
    baseScheme.copy(
      background = CookieAmoledBlack,
      surface = Color(0xFF0B0C0E),
      surfaceContainerLowest = CookieAmoledBlack,
      surfaceContainerLow = Color(0xFF08090B),
      surfaceContainer = Color(0xFF0D0E11),
      surfaceContainerHigh = Color(0xFF14161B),
      outlineVariant = Color(0xFF191B21)
    )
  } else {
    baseScheme
  }

  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window
      if (window != null) {
        @Suppress("DEPRECATION")
        window.statusBarColor = colorScheme.background.toArgb()
        @Suppress("DEPRECATION")
        window.navigationBarColor = colorScheme.background.toArgb()
        val windowInsetsController = WindowCompat.getInsetsController(window, view)
        windowInsetsController.isAppearanceLightStatusBars = !darkTheme
        windowInsetsController.isAppearanceLightNavigationBars = !darkTheme
      }
    }
  }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = KuroShapes,
    content = content
  )
}
