package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.model.OnlineSource
import com.example.data.model.ReaderMode
import com.example.data.remote.AppUpdateState
import com.example.data.repository.SyncStatus
import com.example.ui.AppScreen
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.TextMutedDark
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object KuroFilterCatalog {
  val comicFormats: List<Pair<String, String>> = listOf(
    "ALL" to "All",
    "MANGA" to "Manga",
    "MANHWA" to "Manhwa",
    "MANHUA" to "Manhua"
  )

  val genres: List<String> = listOf(
    "All", "Action", "Dungeon", "Cultivation", "Romance",
    "Fantasy", "Isekai", "Murim", "Shonen", "Sci-Fi"
  )

  fun sourceShortLabel(source: OnlineSource): String =
    if (source == OnlineSource.ALL) "All" else source.displayName

  fun sourceCodeShort(code: String): String = when (code.uppercase()) {
    "ASURA" -> "Asura"
    "MANGAMELON" -> "Melon"
    "ANIMEPLANET" -> "Planet"
    "WEEBCENTRAL" -> "Weeb"
    "MANGADEX" -> "Dex"
    else -> "Web"
  }

  fun formatLabel(code: String): String =
    comicFormats.firstOrNull { it.first.equals(code, ignoreCase = true) }?.second ?: "Manga"
}

@Composable
fun KuroScreenHeader(
  title: String,
  onOpenDrawer: () -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  countText: String? = null,
  trailing: @Composable RowScope.() -> Unit = {}
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = 56.dp)
      .padding(start = 6.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    IconButton(
      onClick = onOpenDrawer,
      modifier = Modifier.testTag("open_side_drawer_button")
    ) {
      Icon(
        imageVector = Icons.Rounded.Menu,
        contentDescription = "Open menu",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(22.dp)
      )
    }

    Column(
      modifier = Modifier
        .weight(1f)
        .padding(start = 4.dp)
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onBackground,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        if (!countText.isNullOrBlank()) {
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = countText,
            style = MaterialTheme.typography.labelMedium,
            color = TextMutedDark
          )
        }
      }
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }

    Row(
      verticalAlignment = Alignment.CenterVertically,
      content = trailing
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KuroSideDrawerSheet(
  currentScreen: AppScreen,
  selectedSource: OnlineSource,
  selectedComicType: String,
  selectedGenre: String,
  syncStatus: SyncStatus,
  lastSyncTimestamp: Long,
  isOfflineOnly: Boolean,
  amoledMode: Boolean,
  readerMode: ReaderMode,
  adsBlockedCount: Int,
  appUpdateState: AppUpdateState,
  onNavigate: (AppScreen) -> Unit,
  onSelectSource: (OnlineSource) -> Unit,
  onSelectComicType: (String) -> Unit,
  onSelectGenre: (String) -> Unit,
  onResetFilters: () -> Unit,
  onRefreshCatalog: () -> Unit,
  onSyncProgress: () -> Unit,
  onOpenDiagnostics: () -> Unit,
  onOpenAdFreeInfo: () -> Unit,
  onCheckUpdates: () -> Unit,
  onToggleOfflineMode: () -> Unit,
  onToggleAmoledMode: () -> Unit,
  onSelectReaderMode: (ReaderMode) -> Unit,
  lastBackupTimestamp: Long = 0L,
  onOpenBackupRestore: () -> Unit = {},
  modifier: Modifier = Modifier
) {
  var filtersExpanded by remember { mutableStateOf(false) }
  var actionsExpanded by remember { mutableStateOf(false) }
  var displayExpanded by remember { mutableStateOf(false) }

  val activeFilterCount = (if (selectedSource != OnlineSource.ALL) 1 else 0) +
    (if (selectedComicType != "ALL") 1 else 0) +
    (if (selectedGenre != "All") 1 else 0)

  val formattedSync = remember(lastSyncTimestamp) {
    if (lastSyncTimestamp > 0L) {
      SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(lastSyncTimestamp))
    } else "Never"
  }

  val formattedBackup = remember(lastBackupTimestamp) {
    if (lastBackupTimestamp > 0L) {
      SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(lastBackupTimestamp))
    } else "Export / Import"
  }

  val updateHint = when (appUpdateState) {
    is AppUpdateState.Checking -> "Checking…"
    is AppUpdateState.UpdateAvailable -> "New ${appUpdateState.release.tagName}"
    is AppUpdateState.UpToDate -> "Up to date"
    is AppUpdateState.NoReleasesYet -> "No releases"
    is AppUpdateState.Error -> "Retry"
    AppUpdateState.Idle -> "v${BuildConfig.VERSION_NAME}"
  }

  ModalDrawerSheet(
    modifier = modifier
      .widthIn(max = 304.dp)
      .fillMaxHeight()
      .testTag("kuro_side_drawer"),
    drawerContainerColor = MaterialTheme.colorScheme.surface,
    drawerContentColor = MaterialTheme.colorScheme.onSurface,
    drawerTonalElevation = 0.dp,
    drawerShape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)
  ) {
    Column(
      modifier = Modifier
        .fillMaxHeight()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 14.dp, vertical = 16.dp)
    ) {
      // KuroManga Brand Title Card (housed cleanly inside the side panel)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(14.dp))
          .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
          .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
          .padding(horizontal = 14.dp, vertical = 13.dp)
          .testTag("drawer_brand_card"),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
            contentDescription = "KuroManga",
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(19.dp)
          )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "KuroManga",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
          )
          Text(
            text = "v${BuildConfig.VERSION_NAME} · Ad-free reader",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      // Primary & Extra Destinations
      DrawerNavItem(
        label = "Discover",
        selected = currentScreen == AppScreen.BROWSE,
        icon = if (currentScreen == AppScreen.BROWSE) Icons.Filled.Explore else Icons.Outlined.Explore,
        onClick = { onNavigate(AppScreen.BROWSE) },
        tag = "drawer_nav_discover"
      )
      DrawerNavItem(
        label = "Library",
        selected = currentScreen == AppScreen.LIBRARY,
        icon = if (currentScreen == AppScreen.LIBRARY) Icons.Filled.CollectionsBookmark else Icons.Outlined.CollectionsBookmark,
        onClick = { onNavigate(AppScreen.LIBRARY) },
        tag = "drawer_nav_library"
      )
      DrawerNavItem(
        label = "Browser",
        selected = currentScreen == AppScreen.WEB_BROWSER,
        icon = if (currentScreen == AppScreen.WEB_BROWSER) Icons.Filled.Public else Icons.Outlined.Public,
        onClick = { onNavigate(AppScreen.WEB_BROWSER) },
        tag = "drawer_nav_browser"
      )
      DrawerNavItem(
        label = "For You",
        selected = currentScreen == AppScreen.RECOMMENDATIONS,
        icon = if (currentScreen == AppScreen.RECOMMENDATIONS) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome,
        onClick = { onNavigate(AppScreen.RECOMMENDATIONS) },
        tag = "drawer_nav_for_you"
      )
      DrawerNavItem(
        label = "Storage & History",
        selected = currentScreen == AppScreen.DOWNLOADS_HISTORY,
        icon = if (currentScreen == AppScreen.DOWNLOADS_HISTORY) Icons.Filled.History else Icons.Outlined.History,
        onClick = { onNavigate(AppScreen.DOWNLOADS_HISTORY) },
        tag = "drawer_nav_storage"
      )

      HorizontalDivider(
        modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
        thickness = 0.75.dp,
        color = MaterialTheme.colorScheme.outlineVariant
      )

      // Dropdown 1: Sources & Filters
      ExpandableDrawerSection(
        title = "Sources & Filters",
        icon = Icons.Outlined.Tune,
        expanded = filtersExpanded,
        onToggle = { filtersExpanded = !filtersExpanded },
        badge = if (activeFilterCount > 0) "$activeFilterCount" else null,
        tag = "drawer_dropdown_filters"
      ) {
        Text(
          text = "Source",
          style = MaterialTheme.typography.labelSmall,
          color = TextMutedDark,
          modifier = Modifier.padding(bottom = 6.dp)
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
          OnlineSource.entries.forEach { source ->
            GenreChip(
              label = KuroFilterCatalog.sourceShortLabel(source),
              isSelected = selectedSource == source,
              onClick = { onSelectSource(source) }
            )
          }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
          text = "Format",
          style = MaterialTheme.typography.labelSmall,
          color = TextMutedDark,
          modifier = Modifier.padding(bottom = 6.dp)
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
          KuroFilterCatalog.comicFormats.forEach { (code, label) ->
            GenreChip(
              label = label,
              isSelected = selectedComicType == code,
              onClick = { onSelectComicType(code) }
            )
          }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
          text = "Genre",
          style = MaterialTheme.typography.labelSmall,
          color = TextMutedDark,
          modifier = Modifier.padding(bottom = 6.dp)
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
          KuroFilterCatalog.genres.forEach { genre ->
            GenreChip(
              label = genre,
              isSelected = selectedGenre == genre,
              onClick = { onSelectGenre(genre) }
            )
          }
        }

        if (activeFilterCount > 0) {
          TextButton(
            onClick = onResetFilters,
            modifier = Modifier
              .padding(top = 4.dp)
              .testTag("drawer_reset_filters_button")
          ) {
            Text(
              text = "Reset filters",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary
            )
          }
        }
      }

      // Dropdown 2: Quick Actions & Extra Tools
      ExpandableDrawerSection(
        title = "Quick Tools",
        icon = Icons.Rounded.Bolt,
        expanded = actionsExpanded,
        onToggle = { actionsExpanded = !actionsExpanded },
        tag = "drawer_dropdown_tools"
      ) {
        DrawerActionRow(
          label = "Refresh catalog",
          icon = Icons.Outlined.Refresh,
          onClick = onRefreshCatalog,
          tag = "drawer_action_refresh"
        )
        DrawerActionRow(
          label = when (syncStatus) {
            SyncStatus.SYNCING -> "Syncing progress…"
            SyncStatus.SYNCED -> "Progress synced"
            else -> "Sync progress"
          },
          trailingText = if (syncStatus == SyncStatus.SYNCING) null else formattedSync,
          icon = Icons.Outlined.Sync,
          isLoading = syncStatus == SyncStatus.SYNCING,
          onClick = onSyncProgress,
          tag = "drawer_action_sync"
        )
        DrawerActionRow(
          label = stringResource(R.string.backup_restore_title),
          trailingText = formattedBackup,
          icon = Icons.Outlined.SettingsBackupRestore,
          onClick = onOpenBackupRestore,
          tag = "drawer_action_backup"
        )
        DrawerActionRow(
          label = "Source status",
          icon = Icons.Rounded.MonitorHeart,
          onClick = onOpenDiagnostics,
          tag = "drawer_action_diagnostics"
        )
        DrawerActionRow(
          label = "Ad-free shield",
          trailingText = if (adsBlockedCount > 0) "$adsBlockedCount blocked" else "On",
          trailingColor = EmeraldGreen,
          icon = Icons.Outlined.Shield,
          onClick = onOpenAdFreeInfo,
          tag = "drawer_action_shield"
        )
        DrawerActionRow(
          label = "App updates",
          trailingText = updateHint,
          trailingColor = if (appUpdateState is AppUpdateState.UpdateAvailable) {
            MaterialTheme.colorScheme.primary
          } else {
            TextMutedDark
          },
          icon = Icons.Outlined.SystemUpdate,
          onClick = onCheckUpdates,
          tag = "drawer_action_updates"
        )
      }

      // Dropdown 3: Reader & Display Preferences
      ExpandableDrawerSection(
        title = "Reader & Display",
        icon = Icons.Rounded.Visibility,
        expanded = displayExpanded,
        onToggle = { displayExpanded = !displayExpanded },
        tag = "drawer_dropdown_display"
      ) {
        DrawerToggleRow(
          label = "Offline mode",
          subtitle = "Downloaded titles only",
          checked = isOfflineOnly,
          onCheckedChange = { onToggleOfflineMode() },
          tag = "drawer_toggle_offline"
        )
        DrawerToggleRow(
          label = "Pure black (AMOLED)",
          subtitle = "Deep black background",
          checked = amoledMode,
          onCheckedChange = { onToggleAmoledMode() },
          tag = "drawer_toggle_amoled"
        )

        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = "Reading direction",
          style = MaterialTheme.typography.labelSmall,
          color = TextMutedDark,
          modifier = Modifier.padding(bottom = 6.dp)
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          val modes = listOf(
            ReaderMode.WEBTOON to "Webtoon",
            ReaderMode.MANGA_RTL to "RTL",
            ReaderMode.COMIC_LTR to "LTR"
          )
          modes.forEach { (mode, label) ->
            val selected = readerMode == mode
            Box(
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .background(
                  if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                  else Color.Transparent
                )
                .border(
                  0.75.dp,
                  if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                  else MaterialTheme.colorScheme.outlineVariant,
                  RoundedCornerShape(8.dp)
                )
                .clickable { onSelectReaderMode(mode) }
                .padding(vertical = 8.dp),
              contentAlignment = Alignment.Center
            ) {
              Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

@Composable
private fun DrawerNavItem(
  label: String,
  selected: Boolean,
  icon: ImageVector,
  onClick: () -> Unit,
  tag: String
) {
  val bg = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.13f) else Color.Transparent
  val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .clip(RoundedCornerShape(10.dp))
      .background(bg)
      .clickable(onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 10.dp)
      .testTag(tag),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = fg,
      modifier = Modifier.size(20.dp)
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = if (selected) MaterialTheme.colorScheme.onSurface else fg,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
    )
  }
}

@Composable
private fun ExpandableDrawerSection(
  title: String,
  icon: ImageVector,
  expanded: Boolean,
  onToggle: () -> Unit,
  tag: String,
  badge: String? = null,
  content: @Composable ColumnScope.() -> Unit
) {
  val chevronRotation by animateFloatAsState(
    targetValue = if (expanded) 180f else 0f,
    animationSpec = tween(200),
    label = "drawer_chevron_$title"
  )

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(10.dp))
        .clickable(onClick = onToggle)
        .padding(horizontal = 12.dp, vertical = 10.dp)
        .testTag(tag),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(19.dp)
      )
      Spacer(modifier = Modifier.width(12.dp))
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.weight(1f)
      )
      if (!badge.isNullOrBlank()) {
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
          Text(
            text = badge,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer
          )
        }
        Spacer(modifier = Modifier.width(6.dp))
      }
      Icon(
        imageVector = Icons.Rounded.KeyboardArrowDown,
        contentDescription = if (expanded) "Collapse $title" else "Expand $title",
        tint = TextMutedDark,
        modifier = Modifier
          .size(18.dp)
          .rotate(chevronRotation)
      )
    }

    AnimatedVisibility(
      visible = expanded,
      enter = expandVertically(tween(220)) + fadeIn(tween(180)),
      exit = shrinkVertically(tween(200)) + fadeOut(tween(140))
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 12.dp, end = 8.dp, top = 2.dp, bottom = 10.dp),
        content = content
      )
    }
  }
}

@Composable
private fun DrawerActionRow(
  label: String,
  icon: ImageVector,
  onClick: () -> Unit,
  tag: String,
  trailingText: String? = null,
  trailingColor: Color = TextMutedDark,
  isLoading: Boolean = false
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .clip(RoundedCornerShape(8.dp))
      .clickable(enabled = !isLoading, onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 8.dp)
      .testTag(tag),
    verticalAlignment = Alignment.CenterVertically
  ) {
    if (isLoading) {
      CircularProgressIndicator(
        modifier = Modifier.size(16.dp),
        strokeWidth = 1.75.dp,
        color = MaterialTheme.colorScheme.primary
      )
    } else {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp)
      )
    }
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(1f),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
    if (!trailingText.isNullOrBlank()) {
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = trailingText,
        style = MaterialTheme.typography.labelSmall,
        color = trailingColor
      )
    }
  }
}

@Composable
private fun DrawerToggleRow(
  label: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  tag: String
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 52.dp)
      .padding(horizontal = 8.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.labelSmall,
        color = TextMutedDark
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
        checkedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        uncheckedBorderColor = Color.Transparent
      ),
      modifier = Modifier.testTag(tag)
    )
  }
}
