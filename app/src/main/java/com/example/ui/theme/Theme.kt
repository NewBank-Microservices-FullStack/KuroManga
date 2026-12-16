package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val CookieDarkColorScheme = darkColorScheme(
  primary = CookieGold,
  onPrimary = CookieAmoledBlack,
  primaryContainer = CookieSurfaceVariantDark,
  onPrimaryContainer = CookieGoldLight,
  secondary = NeonViolet,
  onSecondary = CookieAmoledBlack,
  secondaryContainer = CookieSurfaceHighlight,
  onSecondaryContainer = NeonVioletGlow,
  tertiary = ElectricCyan,
  onTertiary = CookieAmoledBlack,
  background = CookieBackgroundDark,
  onBackground = TextPrimaryDark,
  surface = CookieSurfaceDark,
  onSurface = TextPrimaryDark,
  surfaceVariant = CookieSurfaceVariantDark,
  onSurfaceVariant = TextSecondaryDark,
  outline = CookieSurfaceHighlight,
  outlineVariant = CookieSurfaceVariantDark
)

// Clean light scheme (if user explicitly switches from settings)
private val CookieLightColorScheme = lightColorScheme(
  primary = CookieGoldDark,
  onPrimary = TextPrimaryDark,
  primaryContainer = Color(0xFFFEF3C7),
  onPrimaryContainer = CookieGoldDark,
  secondary = NeonViolet,
  onSecondary = TextPrimaryDark,
  background = Color(0xFFF8FAFC),
  onBackground = Color(0xFF0F172A),
  surface = Color(0xFFFFFFFF),
  onSurface = Color(0xFF0F172A),
  surfaceVariant = Color(0xFFF1F5F9),
  onSurfaceVariant = Color(0xFF475569)
)

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = true, // Default to sleek Dark Mode for manga browser
  dynamicColor: Boolean = false, // Keep intentional Cookie Manga aesthetic
  amoledBlack: Boolean = false,
  content: @Composable () -> Unit,
) {
  val baseScheme = if (darkTheme) CookieDarkColorScheme else CookieLightColorScheme
  val colorScheme = if (darkTheme && amoledBlack) {
    baseScheme.copy(
      background = CookieAmoledBlack,
      surface = CookieAmoledBlack
    )
  } else {
    baseScheme
  }

  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window
      if (window != null) {
        window.statusBarColor = colorScheme.background.toArgb()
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
    content = content
  )
}
