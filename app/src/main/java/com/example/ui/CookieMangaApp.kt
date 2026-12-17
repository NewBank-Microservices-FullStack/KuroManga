package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.remote.AppUpdateState
import com.example.ui.components.AppUpdateAvailableDialog
import com.example.ui.components.SourceDiagnosticsSheet
import com.example.ui.components.SourceVerifyDialog
import com.example.ui.components.openExternalUrl
import com.example.ui.screens.BrowseScreen
import com.example.ui.screens.DownloadsHistoryScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MangaDetailsScreen
import com.example.ui.screens.RecommendationsScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.WebBrowserScreen
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceDark
import com.example.ui.theme.CookieSurfaceVariantDark

sealed class BottomNavItem(
  val screen: AppScreen,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector
) {
  object Browse : BottomNavItem(
    AppScreen.BROWSE,
    "Discover",
    Icons.Filled.Explore,
    Icons.Outlined.Explore
  )

  object Browser : BottomNavItem(
    AppScreen.WEB_BROWSER,
    "Browser",
    Icons.Filled.Public,
    Icons.Outlined.Public
  )

  object Recommendations : BottomNavItem(
    AppScreen.RECOMMENDATIONS,
    "For You",
    Icons.Filled.AutoAwesome,
    Icons.Outlined.AutoAwesome
  )

  object Library : BottomNavItem(
    AppScreen.LIBRARY,
    "Library",
    Icons.Filled.CollectionsBookmark,
    Icons.Outlined.CollectionsBookmark
  )

  object DownloadsHistory : BottomNavItem(
    AppScreen.DOWNLOADS_HISTORY,
    "Storage",
    Icons.Filled.Storage,
    Icons.Outlined.Storage
  )
}

@Composable
fun KuroMangaApp(
  viewModel: MangaViewModel,
  modifier: Modifier = Modifier
) {
  val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
  val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
  val dismissedUpdateTag by viewModel.dismissedUpdateTag.collectAsStateWithLifecycle()
  val activeVerifyRequest by viewModel.activeVerifyRequest.collectAsStateWithLifecycle()
  val showDiagnosticsSheet by viewModel.showDiagnosticsSheet.collectAsStateWithLifecycle()
  val sourceDiagnostics by viewModel.sourceDiagnostics.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val clipboardManager = LocalClipboardManager.current

  BackHandler(enabled = currentScreen != AppScreen.BROWSE) {
    viewModel.navigateBack()
  }

  val navItems = listOf(
    BottomNavItem.Browse,
    BottomNavItem.Browser,
    BottomNavItem.Recommendations,
    BottomNavItem.Library,
    BottomNavItem.DownloadsHistory
  )

  val showBottomBar = currentScreen !in listOf(AppScreen.READER, AppScreen.MANGA_DETAILS)

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    bottomBar = {
      AnimatedVisibility(
        visible = showBottomBar,
        enter = slideInVertically { it },
        exit = slideOutVertically { it }
      ) {
        NavigationBar(
          containerColor = MaterialTheme.colorScheme.surface,
          tonalElevation = 6.dp,
          modifier = Modifier.testTag("main_navigation_bar")
        ) {
          navItems.forEach { item ->
            val isSelected = currentScreen == item.screen
            NavigationBarItem(
              icon = {
                Icon(
                  imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                  contentDescription = item.label
                )
              },
              label = {
                Text(text = item.label, fontSize = 11.sp)
              },
              selected = isSelected,
              onClick = { viewModel.navigateTo(item.screen) },
              colors = NavigationBarItemDefaults.colors(
                selectedIconColor = CookieGold,
                selectedTextColor = CookieGold,
                indicatorColor = CookieSurfaceVariantDark,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
              ),
              modifier = Modifier.testTag("nav_${item.label.lowercase()}")
            )
          }
        }
      }
    }
  ) { innerPadding ->
    val screenModifier = if (showBottomBar) Modifier.padding(innerPadding) else Modifier

    when (currentScreen) {
      AppScreen.BROWSE -> {
        BrowseScreen(
          viewModel = viewModel,
          onOpenDetails = { mangaId -> viewModel.openMangaDetails(mangaId) },
          onOpenReader = { mangaId, chId -> viewModel.openReader(mangaId, chId) },
          modifier = screenModifier
        )
      }
      AppScreen.WEB_BROWSER -> {
        WebBrowserScreen(
          viewModel = viewModel,
          modifier = screenModifier
        )
      }
      AppScreen.RECOMMENDATIONS -> {
        RecommendationsScreen(
          viewModel = viewModel,
          onOpenDetails = { mangaId -> viewModel.openMangaDetails(mangaId) },
          onOpenReader = { mangaId, chId -> viewModel.openReader(mangaId, chId) },
          modifier = screenModifier
        )
      }
      AppScreen.LIBRARY -> {
        LibraryScreen(
          viewModel = viewModel,
          onOpenDetails = { mangaId -> viewModel.openMangaDetails(mangaId) },
          onOpenReader = { mangaId, chId -> viewModel.openReader(mangaId, chId) },
          modifier = screenModifier
        )
      }
      AppScreen.DOWNLOADS_HISTORY -> {
        DownloadsHistoryScreen(
          viewModel = viewModel,
          onOpenDetails = { mangaId -> viewModel.openMangaDetails(mangaId) },
          onResumeHistory = { mangaId, chId, page -> viewModel.openReader(mangaId, chId, page) },
          modifier = screenModifier
        )
      }
      AppScreen.MANGA_DETAILS -> {
        MangaDetailsScreen(
          viewModel = viewModel,
          onBack = { viewModel.navigateBack() },
          onOpenReader = { mangaId, chId -> viewModel.openReader(mangaId, chId) },
          modifier = Modifier
        )
      }
      AppScreen.READER -> {
        ReaderScreen(
          viewModel = viewModel,
          onBack = {
            viewModel.onReaderExit()
            viewModel.navigateBack()
          },
          modifier = Modifier
        )
      }
    }
  }

  val availableUpdate = appUpdateState as? AppUpdateState.UpdateAvailable
  if (availableUpdate != null && dismissedUpdateTag != availableUpdate.release.tagName) {
    AppUpdateAvailableDialog(
      state = availableUpdate,
      onDownloadApk = { url -> openExternalUrl(context, url) },
      onOpenRelease = { url -> openExternalUrl(context, url) },
      onDismiss = { viewModel.dismissUpdateDialog(availableUpdate.release.tagName) }
    )
  }

  val verifyRequest = activeVerifyRequest
  if (verifyRequest != null) {
    SourceVerifyDialog(
      request = verifyRequest,
      onCaptured = { mangas, finalUrl ->
        viewModel.onVerifyPopupCaptured(verifyRequest.source, mangas, finalUrl)
      },
      onRetry = { viewModel.onVerifyPopupRetry(verifyRequest.source) },
      onDismiss = { viewModel.dismissVerifyPopup() }
    )
  }

  if (showDiagnosticsSheet) {
    SourceDiagnosticsSheet(
      diagnostics = sourceDiagnostics,
      onRetrySource = { source -> viewModel.retrySingleSource(source) },
      onVerifySource = { source -> viewModel.openVerifyPopup(source) },
      onCopyLog = {
        clipboardManager.setText(AnnotatedString(viewModel.getDiagnosticsLog()))
      },
      onDismiss = { viewModel.dismissDiagnosticsSheet() }
    )
  }
}

@Composable
fun CookieMangaApp(
  viewModel: MangaViewModel,
  modifier: Modifier = Modifier
) {
  KuroMangaApp(viewModel = viewModel, modifier = modifier)
}
