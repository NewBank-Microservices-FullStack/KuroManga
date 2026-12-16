package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SignalWifiOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.MangaEntity
import com.example.data.repository.SyncStatus
import com.example.ui.MangaViewModel
import com.example.ui.components.GenreChip
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceHighlight
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.CoralRose
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NeonViolet
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen(
  viewModel: MangaViewModel,
  onOpenDetails: (String) -> Unit,
  onOpenReader: (String, String?) -> Unit,
  modifier: Modifier = Modifier
) {
  val libraryMangas by viewModel.libraryMangas.collectAsStateWithLifecycle()
  val filter by viewModel.libraryFilter.collectAsStateWithLifecycle()
  val syncStatus by viewModel.syncState.collectAsStateWithLifecycle()
  val lastSyncTime by viewModel.lastSyncTimestamp.collectAsStateWithLifecycle()
  val isOfflineOnly by viewModel.isOfflineOnlyMode.collectAsStateWithLifecycle()
  var mangaToRemove by remember { mutableStateOf<MangaEntity?>(null) }

  val tabs = listOf("All", "Reading", "Plan to Read", "Completed", "Downloaded Offline")

  val filteredList = libraryMangas.filter { manga ->
    when (filter) {
      "Reading" -> manga.readingStatus == "READING"
      "Plan to Read" -> manga.readingStatus == "PLAN_TO_READ"
      "Completed" -> manga.readingStatus == "COMPLETED"
      "Downloaded Offline" -> manga.downloadedChaptersCount > 0
      else -> true
    }
  }.let { list ->
    if (isOfflineOnly) list.filter { it.downloadedChaptersCount > 0 } else list
  }

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .testTag("library_screen"),
    contentPadding = PaddingValues(bottom = 90.dp)
  ) {
    // Header
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text(
            text = "My Manga Library",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
          )
          Text(
            text = "${libraryMangas.size} Saved Titles • Reading Progress Synced",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }

    // Progress Sync Card
    item {
      SyncStatusBar(
        syncStatus = syncStatus,
        lastSyncTimestamp = lastSyncTime,
        onSyncClick = { viewModel.syncProgress() }
      )
    }

    // Offline Mode Switch Bar
    item {
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = if (isOfflineOnly) Icons.Default.SignalWifiOff else Icons.Default.DownloadDone,
              contentDescription = null,
              tint = if (isOfflineOnly) EmeraldGreen else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
              Text(
                text = "Offline Reading Mode",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = if (isOfflineOnly) "Showing downloaded manga only" else "Normal mode with offline cache",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }

          Switch(
            checked = isOfflineOnly,
            onCheckedChange = { viewModel.toggleOfflineMode() },
            colors = SwitchDefaults.colors(
              checkedThumbColor = EmeraldGreen,
              checkedTrackColor = EmeraldGreen.copy(alpha = 0.3f)
            ),
            modifier = Modifier.testTag("offline_mode_switch")
          )
        }
      }
    }

    // Tabs / Filters
    item {
      LazyRow(
        modifier = Modifier
          .fillMaxWidth()
          .padding(vertical = 8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        items(tabs) { tab ->
          GenreChip(
            label = tab,
            isSelected = filter == tab,
            onClick = { viewModel.setLibraryFilter(tab) }
          )
        }
      }
    }

    // Empty state
    if (filteredList.isEmpty()) {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
          contentAlignment = Alignment.Center
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
              imageVector = Icons.Default.DownloadDone,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = if (isOfflineOnly) "No downloaded manga found" else "No manga in this filter",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = if (isOfflineOnly) "Download chapters from any manga's details page to read offline!" else "Add titles to your library or start reading from Discover.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }
    } else {
      items(filteredList) { manga ->
        LibraryItemCard(
          manga = manga,
          onClick = { onOpenDetails(manga.id) },
          onResume = {
            onOpenReader(manga.id, manga.lastReadChapterId)
          },
          onRemove = { mangaToRemove = manga }
        )
      }
    }
  }

  val pendingRemoval = mangaToRemove
  if (pendingRemoval != null) {
    AlertDialog(
      onDismissRequest = { mangaToRemove = null },
      title = { Text("Remove from Library?") },
      text = { Text("Remove \"${pendingRemoval.title}\" from your library and clear its reading history?") },
      confirmButton = {
        Button(
          onClick = {
            viewModel.removeFromLibrary(pendingRemoval.id)
            mangaToRemove = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = CoralRose)
        ) {
          Text("Remove", color = Color.White)
        }
      },
      dismissButton = {
        TextButton(onClick = { mangaToRemove = null }) {
          Text("Cancel")
        }
      }
    )
  }
}

@Composable
private fun SyncStatusBar(
  syncStatus: SyncStatus,
  lastSyncTimestamp: Long,
  onSyncClick: () -> Unit
) {
  val formattedTime = if (lastSyncTimestamp > 0) {
    val sdf = SimpleDateFormat("h:mm a", Locale.getDefault())
    sdf.format(Date(lastSyncTimestamp))
  } else "Never"

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 4.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(CookieSurfaceVariantDark)
      .border(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
        shape = RoundedCornerShape(12.dp)
      )
      .padding(horizontal = 12.dp, vertical = 8.dp)
      .testTag("sync_status_bar")
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        when (syncStatus) {
          SyncStatus.SYNCING -> {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = CookieGold
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Syncing reading progress...",
              style = MaterialTheme.typography.bodySmall,
              color = CookieGold
            )
          }
          SyncStatus.SYNCED -> {
            Icon(
              imageVector = Icons.Default.CloudDone,
              contentDescription = null,
              tint = EmeraldGreen,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Progress Synced Successfully!",
              style = MaterialTheme.typography.bodySmall,
              color = EmeraldGreen,
              fontWeight = FontWeight.Bold
            )
          }
          else -> {
            Icon(
              imageVector = Icons.Default.CloudDone,
              contentDescription = null,
              tint = CookieGold,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
              Text(
                text = "Progress Synced • Kuro Cloud",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
              )
              Text(
                text = "Last synced at $formattedTime",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }
      }

      Button(
        onClick = onSyncClick,
        enabled = syncStatus != SyncStatus.SYNCING,
        colors = ButtonDefaults.buttonColors(
          containerColor = CookieSurfaceHighlight,
          contentColor = CookieGold
        ),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.testTag("sync_now_button")
      ) {
        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text("Sync Now", fontSize = 11.sp, fontWeight = FontWeight.Bold)
      }
    }
  }
}

@Composable
private fun LibraryItemCard(
  manga: MangaEntity,
  onClick: () -> Unit,
  onResume: () -> Unit,
  onRemove: () -> Unit
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp)
      .clip(RoundedCornerShape(14.dp))
      .clickable { onClick() }
      .testTag("library_item_${manga.id}"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(70.dp)
          .aspectRatio(0.72f)
          .clip(RoundedCornerShape(8.dp))
          .background(CookieSurfaceHighlight)
      ) {
        MangaCoverImage(
          coverUrl = manga.coverUrl,
          coverDrawableName = manga.coverDrawableName,
          contentDescription = manga.title,
          modifier = Modifier.fillMaxSize()
        )
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = manga.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
          )

          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(4.dp))
              .background(
                when (manga.readingStatus) {
                  "READING" -> CookieGold.copy(alpha = 0.2f)
                  "COMPLETED" -> EmeraldGreen.copy(alpha = 0.2f)
                  else -> NeonViolet.copy(alpha = 0.2f)
                }
              )
              .padding(horizontal = 6.dp, vertical = 2.dp)
          ) {
            Text(
              text = manga.readingStatus.replace("_", " "),
              color = when (manga.readingStatus) {
                "READING" -> CookieGold
                "COMPLETED" -> EmeraldGreen
                else -> NeonViolet
              },
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }

        Spacer(modifier = Modifier.height(2.dp))

        // Progress & Source badge
        val currentCh = manga.lastReadChapterNum?.toInt() ?: 1
        val progressPercent = (currentCh.toFloat() / manga.totalChapters.coerceAtLeast(1) * 100).toInt()
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = "Progress: Ch. $currentCh of ${manga.totalChapters} ($progressPercent%)",
            style = MaterialTheme.typography.bodySmall,
            color = CookieGold,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          if (manga.sourceName != "LOCAL") {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = manga.sourceName,
              color = ElectricCyan,
              fontSize = 9.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }

        // Offline storage badge if downloaded
        if (manga.downloadedChaptersCount > 0) {
          val mb = manga.storageSizeBytes / (1024 * 1024)
          Row(
            modifier = Modifier.padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = Icons.Default.DownloadDone,
              contentDescription = null,
              tint = EmeraldGreen,
              modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
              text = "${manga.downloadedChaptersCount} Ch. Offline • ${mb} MB",
              style = MaterialTheme.typography.labelSmall,
              color = EmeraldGreen,
              fontWeight = FontWeight.Bold
            )
          }
        }

        Spacer(modifier = Modifier.height(6.dp))
        val progressVal = (currentCh.toFloat() / manga.totalChapters.coerceAtLeast(1)).coerceIn(0f, 1f)
        LinearProgressIndicator(
          progress = { progressVal },
          modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(1.5.dp)),
          color = CookieGold,
          trackColor = CookieSurfaceHighlight
        )
      }

      Spacer(modifier = Modifier.width(6.dp))

      IconButton(
        onClick = onRemove,
        modifier = Modifier.testTag("remove_library_${manga.id}")
      ) {
        Icon(
          imageVector = Icons.Default.DeleteOutline,
          contentDescription = "Remove from Library",
          tint = CoralRose,
          modifier = Modifier.size(20.dp)
        )
      }

      Box(
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .size(36.dp)
          .clip(CircleShape)
          .background(CookieGold)
          .clickable { onResume() },
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Default.PlayArrow,
          contentDescription = "Resume Reading",
          tint = Color.Black,
          modifier = Modifier.size(20.dp)
        )
      }
    }
  }
}
