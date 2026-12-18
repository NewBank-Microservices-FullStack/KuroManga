package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.local.HistoryEntity
import com.example.data.model.ReaderMode
import com.example.data.remote.AppUpdateState
import com.example.ui.MangaViewModel
import com.example.ui.components.KuroScreenHeader
import com.example.ui.components.formatBackupTimestamp
import com.example.ui.components.openExternalUrl
import com.example.ui.theme.CoralRose
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.TextMutedDark
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DownloadsHistoryScreen(
  viewModel: MangaViewModel,
  onOpenDetails: (String) -> Unit,
  onResumeHistory: ((String, String, Int) -> Unit)? = null,
  onOpenDrawer: () -> Unit = {},
  onOpenBackupRestore: () -> Unit = {},
  modifier: Modifier = Modifier
) {
  val downloadedMangas by viewModel.downloadedMangas.collectAsStateWithLifecycle()
  val history by viewModel.readingHistory.collectAsStateWithLifecycle()
  val amoledMode by viewModel.amoledModeEnabled.collectAsStateWithLifecycle()
  val isOfflineOnly by viewModel.isOfflineOnlyMode.collectAsStateWithLifecycle()
  val readerMode by viewModel.readerMode.collectAsStateWithLifecycle()
  val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
  val backupUiState by viewModel.backupUiState.collectAsStateWithLifecycle()
  val context = LocalContext.current

  var showClearDownloadsDialog by remember { mutableStateOf(false) }
  var showClearHistoryDialog by remember { mutableStateOf(false) }

  val totalStorageMB = downloadedMangas.sumOf { it.storageSizeBytes } / (1024 * 1024)

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .testTag("downloads_history_screen"),
    contentAlignment = Alignment.TopCenter
  ) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 840.dp),
      contentPadding = PaddingValues(bottom = 28.dp)
    ) {
      item(key = "storage_header") {
        KuroScreenHeader(
          title = "Storage & History",
          onOpenDrawer = onOpenDrawer
        )
      }

      // Offline storage section (borderless, hairline-divided)
      item(key = "offline_storage_section") {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .testTag("offline_storage_card")
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Offline storage",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
              )
              Text(
                text = "$totalStorageMB MB across ${downloadedMangas.size} series",
                style = MaterialTheme.typography.bodySmall,
                color = TextMutedDark
              )
            }
            if (downloadedMangas.isNotEmpty() || totalStorageMB > 0) {
              TextButton(
                onClick = { showClearDownloadsDialog = true },
                modifier = Modifier.testTag("clear_all_downloads_button")
              ) {
                Text(
                  text = "Clear all",
                  style = MaterialTheme.typography.labelMedium,
                  color = CoralRose
                )
              }
            }
          }

          downloadedMangas.forEachIndexed { idx, manga ->
            val mb = manga.storageSizeBytes / (1024 * 1024)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenDetails(manga.id) }
                .padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = manga.title,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onBackground,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
                Text(
                  text = "${manga.downloadedChaptersCount} ch · $mb MB",
                  style = MaterialTheme.typography.labelSmall,
                  color = TextMutedDark
                )
              }
              IconButton(onClick = { viewModel.removeDownload("all", manga.id) }) {
                Icon(
                  imageVector = Icons.Outlined.DeleteOutline,
                  contentDescription = "Remove download",
                  tint = TextMutedDark,
                  modifier = Modifier.size(18.dp)
                )
              }
            }
            if (idx < downloadedMangas.lastIndex) {
              HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                thickness = 0.5.dp,
                modifier = Modifier.padding(horizontal = 18.dp)
              )
            }
          }

          Spacer(modifier = Modifier.height(10.dp))
          HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            thickness = 0.5.dp,
            modifier = Modifier.padding(horizontal = 18.dp)
          )
        }
      }

      // Backup & restore section (flat inline row)
      item(key = "backup_restore_section") {
        val lastBackupLabel = formatBackupTimestamp(backupUiState.lastBackupTimestamp)
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .testTag("storage_backup_section")
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 58.dp)
              .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.backup_restore_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
              )
              Text(
                text = if (lastBackupLabel != null) "Last backup · $lastBackupLabel"
                else "Export or import your library as JSON",
                style = MaterialTheme.typography.bodySmall,
                color = TextMutedDark
              )
            }
            TextButton(
              onClick = onOpenBackupRestore,
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("storage_backup_manage_button")
            ) {
              Text(
                text = stringResource(R.string.backup_restore_manage),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
              )
            }
          }
          Spacer(modifier = Modifier.height(8.dp))
          HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            thickness = 0.5.dp,
            modifier = Modifier.padding(horizontal = 18.dp)
          )
        }
      }

      // Reader & Display preferences (flat inline rows)
      item(key = "preferences_section") {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
        ) {
          Text(
            text = "Reading & display",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
          )

          PreferenceSwitchRow(
            title = "Offline reading mode",
            subtitle = "Show downloaded titles only in Library",
            checked = isOfflineOnly,
            onCheckedChange = { viewModel.toggleOfflineMode() },
            tag = "storage_offline_toggle"
          )

          PreferenceSwitchRow(
            title = "Pure black (AMOLED)",
            subtitle = "Deep black background instead of warm charcoal",
            checked = amoledMode,
            onCheckedChange = { viewModel.toggleAmoledMode() },
            tag = "amoled_toggle"
          )

          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 18.dp, vertical = 10.dp)
          ) {
            Text(
              text = "Default direction",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              ReaderModeOption(
                label = "Webtoon",
                isSelected = readerMode == ReaderMode.WEBTOON,
                onClick = { viewModel.setReaderMode(ReaderMode.WEBTOON) },
                modifier = Modifier.weight(1f)
              )
              ReaderModeOption(
                label = "Manga (RTL)",
                isSelected = readerMode == ReaderMode.MANGA_RTL,
                onClick = { viewModel.setReaderMode(ReaderMode.MANGA_RTL) },
                modifier = Modifier.weight(1f)
              )
              ReaderModeOption(
                label = "Comic (LTR)",
                isSelected = readerMode == ReaderMode.COMIC_LTR,
                onClick = { viewModel.setReaderMode(ReaderMode.COMIC_LTR) },
                modifier = Modifier.weight(1f)
              )
            }
          }

          // Compact inline App Update row
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 56.dp)
              .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
              .testTag("app_updates_card"),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "App updates",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground
              )
              Text(
                text = when (val st = appUpdateState) {
                  is AppUpdateState.Checking -> "Checking releases…"
                  is AppUpdateState.UpdateAvailable -> "Update ${st.release.tagName} available"
                  is AppUpdateState.UpToDate -> "v${BuildConfig.VERSION_NAME} · Up to date"
                  is AppUpdateState.NoReleasesYet -> "v${BuildConfig.VERSION_NAME} · No releases yet"
                  is AppUpdateState.Error -> "Could not check right now"
                  AppUpdateState.Idle -> "Installed v${BuildConfig.VERSION_NAME}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = when (appUpdateState) {
                  is AppUpdateState.UpdateAvailable -> MaterialTheme.colorScheme.primary
                  is AppUpdateState.UpToDate -> EmeraldGreen
                  else -> TextMutedDark
                }
              )
            }
            when (val st = appUpdateState) {
              is AppUpdateState.Checking -> {
                CircularProgressIndicator(
                  modifier = Modifier
                    .padding(end = 12.dp)
                    .size(16.dp),
                  strokeWidth = 1.75.dp,
                  color = MaterialTheme.colorScheme.primary
                )
              }
              is AppUpdateState.UpdateAvailable -> {
                TextButton(
                  onClick = {
                    val url = st.release.apkDownloadUrl ?: st.release.htmlUrl
                    openExternalUrl(context, url)
                  }
                ) {
                  Text(
                    text = "Download",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                  )
                }
              }
              else -> {
                TextButton(
                  onClick = { viewModel.checkForAppUpdates(manual = true) },
                  modifier = Modifier.testTag("check_updates_button")
                ) {
                  Text(
                    text = "Check",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                  )
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(8.dp))
          HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            thickness = 0.5.dp,
            modifier = Modifier.padding(horizontal = 18.dp)
          )
        }
      }

      // Reading History section
      item(key = "history_header") {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 8.dp, top = 18.dp, bottom = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = "History",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "${history.size}",
              style = MaterialTheme.typography.labelMedium,
              color = TextMutedDark
            )
          }
          if (history.isNotEmpty()) {
            TextButton(
              onClick = { showClearHistoryDialog = true },
              modifier = Modifier.testTag("clear_history_text_button")
            ) {
              Text(
                text = "Clear all",
                style = MaterialTheme.typography.labelMedium,
                color = CoralRose
              )
            }
          }
        }
      }

      if (history.isEmpty()) {
        item(key = "history_empty") {
          Text(
            text = "No reading history yet.",
            style = MaterialTheme.typography.bodySmall,
            color = TextMutedDark,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
          )
        }
      } else {
        itemsIndexed(
          items = history,
          key = { _, entry -> entry.id }
        ) { index, entry ->
          HistoryEntryRow(
            entry = entry,
            onClick = {
              if (onResumeHistory != null) {
                onResumeHistory(entry.mangaId, entry.chapterId, entry.page)
              } else {
                onOpenDetails(entry.mangaId)
              }
            },
            onDelete = { viewModel.deleteHistoryEntry(entry.id) }
          )
          if (index < history.lastIndex) {
            HorizontalDivider(
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
              thickness = 0.5.dp,
              modifier = Modifier.padding(horizontal = 18.dp)
            )
          }
        }
      }
    }
  }

  if (showClearDownloadsDialog) {
    AlertDialog(
      onDismissRequest = { showClearDownloadsDialog = false },
      containerColor = MaterialTheme.colorScheme.surface,
      title = { Text("Clear offline downloads?", style = MaterialTheme.typography.titleMedium) },
      text = {
        Text(
          text = "This removes all saved offline chapters ($totalStorageMB MB).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.clearAllDownloads()
            showClearDownloadsDialog = false
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = CoralRose.copy(alpha = 0.2f),
            contentColor = CoralRose
          )
        ) {
          Text("Delete all")
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearDownloadsDialog = false }) {
          Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    )
  }

  if (showClearHistoryDialog) {
    AlertDialog(
      onDismissRequest = { showClearHistoryDialog = false },
      containerColor = MaterialTheme.colorScheme.surface,
      title = { Text("Clear reading history?", style = MaterialTheme.typography.titleMedium) },
      text = {
        Text(
          text = "Your history entries will be cleared. Saved library titles stay intact.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.clearHistory()
            showClearHistoryDialog = false
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = CoralRose.copy(alpha = 0.2f),
            contentColor = CoralRose
          )
        ) {
          Text("Clear")
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearHistoryDialog = false }) {
          Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    )
  }
}

@Composable
private fun PreferenceSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  tag: String
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 58.dp)
      .padding(horizontal = 18.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onBackground
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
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

@Composable
private fun ReaderModeOption(
  label: String,
  isSelected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val shape = RoundedCornerShape(10.dp)
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(shape)
      .background(
        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        else Color.Transparent
      )
      .border(
        0.75.dp,
        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
        else MaterialTheme.colorScheme.outlineVariant,
        shape
      )
      .clickable(onClick = onClick)
      .padding(vertical = 10.dp),
    contentAlignment = Alignment.Center
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
      fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
      maxLines = 1
    )
  }
}

@Composable
private fun HistoryEntryRow(
  entry: HistoryEntity,
  onClick: () -> Unit,
  onDelete: () -> Unit
) {
  val timeStr = remember(entry.readTimestamp) {
    SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(entry.readTimestamp))
  }

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = entry.mangaTitle,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = "Ch. ${entry.chapterNumber.toInt()} · p.${entry.page} · $timeStr",
        style = MaterialTheme.typography.labelSmall,
        color = TextMutedDark,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }

    IconButton(
      onClick = onDelete,
      modifier = Modifier.testTag("delete_history_${entry.id}")
    ) {
      Icon(
        imageVector = Icons.Outlined.DeleteOutline,
        contentDescription = "Delete history entry",
        tint = TextMutedDark,
        modifier = Modifier.size(18.dp)
      )
    }
  }
}
