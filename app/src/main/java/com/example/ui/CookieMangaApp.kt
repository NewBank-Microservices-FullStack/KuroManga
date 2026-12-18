package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.OnlineSource
import com.example.data.remote.AppUpdateState
import com.example.ui.components.AdFreeInfoDialog
import com.example.ui.components.AppUpdateAvailableDialog
import com.example.ui.components.BackupRestoreSheet
import com.example.ui.components.KuroSideDrawerSheet
import com.example.ui.components.SourceDiagnosticsSheet
import com.example.ui.components.SourceVerifyDialog
import com.example.ui.components.openExternalUrl
import com.example.ui.screens.BrowseScreen
import com.example.ui.screens.DownloadsHistoryScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MangaDetailsScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.RecommendationsScreen
import com.example.ui.screens.WebBrowserScreen
import kotlinx.coroutines.launch

sealed class BottomNavItem(
  val screen: AppScreen,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector
) {
  data object Browse : BottomNavItem(
    AppScreen.BROWSE,
    "Discover",
    Icons.Filled.Explore,
    Icons.Outlined.Explore
  )

  data object Library : BottomNavItem(
    AppScreen.LIBRARY,
    "Library",
    Icons.Filled.CollectionsBookmark,
    Icons.Outlined.CollectionsBookmark
  )

  data object Browser : BottomNavItem(
    AppScreen.WEB_BROWSER,
    "Browser",
    Icons.Filled.Public,
    Icons.Outlined.Public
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
  val selectedSource by viewModel.selectedOnlineSource.collectAsStateWithLifecycle()
  val selectedComicType by viewModel.selectedComicType.collectAsStateWithLifecycle()
  val selectedGenre by viewModel.selectedGenre.collectAsStateWithLifecycle()
  val syncStatus by viewModel.syncState.collectAsStateWithLifecycle()
  val lastSyncTimestamp by viewModel.lastSyncTimestamp.collectAsStateWithLifecycle()
  val isOfflineOnly by viewModel.isOfflineOnlyMode.collectAsStateWithLifecycle()
  val amoledMode by viewModel.amoledModeEnabled.collectAsStateWithLifecycle()
  val readerMode by viewModel.readerMode.collectAsStateWithLifecycle()
  val adsBlockedCount by viewModel.adsBlockedCount.collectAsStateWithLifecycle()
  val backupUiState by viewModel.backupUiState.collectAsStateWithLifecycle()

  val context = LocalContext.current
  val clipboardManager = LocalClipboardManager.current
  val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
  val scope = rememberCoroutineScope()
  var showAdFreeDialog by remember { mutableStateOf(false) }

  val exportBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/json")
  ) { uri ->
    if (uri != null) {
      viewModel.exportBackupToUri(uri)
    }
  }

  val importBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      viewModel.inspectBackupUri(uri)
    }
  }

  val showChrome = currentScreen !in listOf(AppScreen.READER, AppScreen.MANGA_DETAILS)
  val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }
  val closeDrawer: () -> Unit = { scope.launch { drawerState.close() } }

  BackHandler(enabled = currentScreen != AppScreen.BROWSE) {
    viewModel.navigateBack()
  }
  BackHandler(enabled = drawerState.isOpen) {
    closeDrawer()
  }

  val navItems = remember {
    listOf(
      BottomNavItem.Browse,
      BottomNavItem.Library,
      BottomNavItem.Browser
    )
  }

  ModalNavigationDrawer(
    drawerState = drawerState,
    gesturesEnabled = showChrome,
    scrimColor = Color.Black.copy(alpha = 0.55f),
    drawerContent = {
      KuroSideDrawerSheet(
        currentScreen = currentScreen,
        selectedSource = selectedSource,
        selectedComicType = selectedComicType,
        selectedGenre = selectedGenre,
        syncStatus = syncStatus,
        lastSyncTimestamp = lastSyncTimestamp,
        isOfflineOnly = isOfflineOnly,
        amoledMode = amoledMode,
        readerMode = readerMode,
        adsBlockedCount = adsBlockedCount,
        appUpdateState = appUpdateState,
        onNavigate = { target ->
          closeDrawer()
          viewModel.navigateTo(target)
        },
        onSelectSource = { source ->
          viewModel.selectOnlineSource(source)
          if (currentScreen != AppScreen.BROWSE) {
            viewModel.navigateTo(AppScreen.BROWSE)
          }
          closeDrawer()
        },
        onSelectComicType = { code ->
          viewModel.setSelectedComicType(code)
          if (currentScreen != AppScreen.BROWSE) {
            viewModel.navigateTo(AppScreen.BROWSE)
          }
        },
        onSelectGenre = { genre ->
          viewModel.setSelectedGenre(genre)
          if (currentScreen != AppScreen.BROWSE) {
            viewModel.navigateTo(AppScreen.BROWSE)
          }
        },
        onResetFilters = {
          viewModel.selectOnlineSource(OnlineSource.ALL)
          viewModel.setSelectedComicType("ALL")
          viewModel.setSelectedGenre("All")
        },
        onRefreshCatalog = {
          viewModel.loadLiveCatalog(resetPage = true, forceRetry = true)
          if (currentScreen != AppScreen.BROWSE) {
            viewModel.navigateTo(AppScreen.BROWSE)
          }
          closeDrawer()
        },
        onSyncProgress = { viewModel.syncProgress() },
        onOpenDiagnostics = {
          closeDrawer()
          viewModel.openDiagnosticsSheet()
        },
        onOpenAdFreeInfo = {
          closeDrawer()
          showAdFreeDialog = true
        },
        onCheckUpdates = { viewModel.checkForAppUpdates(manual = true) },
        onToggleOfflineMode = { viewModel.toggleOfflineMode() },
        onToggleAmoledMode = { viewModel.toggleAmoledMode() },
        onSelectReaderMode = { mode -> viewModel.setReaderMode(mode) },
        lastBackupTimestamp = backupUiState.lastBackupTimestamp,
        onOpenBackupRestore = {
          closeDrawer()
          viewModel.openBackupSheet()
        }
      )
    }
  ) {
    Scaffold(
      modifier = modifier.fillMaxSize(),
      containerColor = MaterialTheme.colorScheme.background,
      bottomBar = {
        AnimatedVisibility(
          visible = showChrome,
          enter = slideInVertically { it } + fadeIn(),
          exit = slideOutVertically { it } + fadeOut()
        ) {
          Column {
            HorizontalDivider(
              thickness = 0.5.dp,
              color = MaterialTheme.colorScheme.outlineVariant
            )
            NavigationBar(
              containerColor = MaterialTheme.colorScheme.background,
              tonalElevation = 0.dp,
              modifier = Modifier.testTag("main_navigation_bar")
            ) {
              navItems.forEach { item ->
                val isSelected = currentScreen == item.screen
                NavigationBarItem(
                  icon = {
                    Icon(
                      imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                      contentDescription = item.label,
                      modifier = Modifier.size(22.dp)
                    )
                  },
                  label = {
                    Text(
                      text = item.label,
                      style = MaterialTheme.typography.labelSmall
                    )
                  },
                  selected = isSelected,
                  onClick = { viewModel.navigateTo(item.screen) },
                  colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                  ),
                  modifier = Modifier.testTag("nav_${item.label.lowercase()}")
                )
              }
            }
          }
        }
      }
    ) { innerPadding ->
      val screenModifier = if (showChrome) Modifier.padding(innerPadding) else Modifier

      when (currentScreen) {
        AppScreen.BROWSE -> {
          BrowseScreen(
            viewModel = viewModel,
            onOpenDetails = { mangaId -> viewModel.openMangaDetails(mangaId) },
            onOpenReader = { mangaId, chId -> viewModel.openReader(mangaId, chId) },
            onOpenDrawer = openDrawer,
            modifier = screenModifier
          )
        }
        AppScreen.WEB_BROWSER -> {
          WebBrowserScreen(
            viewModel = viewModel,
            onOpenDrawer = openDrawer,
            modifier = screenModifier
          )
        }
        AppScreen.RECOMMENDATIONS -> {
          RecommendationsScreen(
            viewModel = viewModel,
            onOpenDetails = { mangaId -> viewModel.openMangaDetails(mangaId) },
            onOpenReader = { mangaId, chId -> viewModel.openReader(mangaId, chId) },
            onOpenDrawer = openDrawer,
            modifier = screenModifier
          )
        }
        AppScreen.LIBRARY -> {
          LibraryScreen(
            viewModel = viewModel,
            onOpenDetails = { mangaId -> viewModel.openMangaDetails(mangaId) },
            onOpenReader = { mangaId, chId -> viewModel.openReader(mangaId, chId) },
            onOpenDrawer = openDrawer,
            modifier = screenModifier
          )
        }
        AppScreen.DOWNLOADS_HISTORY -> {
          DownloadsHistoryScreen(
            viewModel = viewModel,
            onOpenDetails = { mangaId -> viewModel.openMangaDetails(mangaId) },
            onResumeHistory = { mangaId, chId, page -> viewModel.openReader(mangaId, chId, page) },
            onOpenDrawer = openDrawer,
            onOpenBackupRestore = { viewModel.openBackupSheet() },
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
  }

  if (showAdFreeDialog) {
    AdFreeInfoDialog(
      adsBlockedCount = adsBlockedCount,
      onDismiss = { showAdFreeDialog = false }
    )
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

  if (backupUiState.isSheetOpen) {
    BackupRestoreSheet(
      state = backupUiState,
      onUpdateOptions = { viewModel.updateBackupOptions(it) },
      onRequestExport = {
        try {
          exportBackupLauncher.launch(viewModel.suggestedBackupFileName())
        } catch (_: Exception) {
          viewModel.reportBackupError("No file picker is available on this device.")
        }
      },
      onRequestImport = {
        try {
          importBackupLauncher.launch(
            arrayOf("application/json", "text/plain", "application/octet-stream")
          )
        } catch (_: Exception) {
          viewModel.reportBackupError("No file picker is available on this device.")
        }
      },
      onInspectSafetySnapshot = { viewModel.inspectSafetySnapshot() },
      onSelectRestoreMode = { viewModel.setRestoreMode(it) },
      onCancelImport = { viewModel.cancelPendingImport() },
      onConfirmImport = { viewModel.confirmPendingImport() },
      onDismiss = { viewModel.dismissBackupSheet() }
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
