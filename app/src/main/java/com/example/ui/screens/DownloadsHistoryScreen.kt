package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness4
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.HistoryEntity
import com.example.data.local.MangaEntity
import com.example.data.model.ReaderBackground
import com.example.data.model.ReaderMode
import com.example.ui.MangaViewModel
import com.example.ui.components.AppUpdateCard
import com.example.ui.components.openExternalUrl
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceHighlight
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.CoralRose
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NeonViolet
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DownloadsHistoryScreen(
  viewModel: MangaViewModel,
  onOpenDetails: (String) -> Unit,
  onResumeHistory: ((String, String, Int) -> Unit)? = null,
  modifier: Modifier = Modifier
) {
  val downloadedMangas by viewModel.downloadedMangas.collectAsStateWithLifecycle()
  val history by viewModel.readingHistory.collectAsStateWithLifecycle()
  val amoledMode by viewModel.amoledModeEnabled.collectAsStateWithLifecycle()
  val readerMode by viewModel.readerMode.collectAsStateWithLifecycle()
  val readerBackground by viewModel.readerBackground.collectAsStateWithLifecycle()
  val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
  val context = LocalContext.current

  var showClearDownloadsDialog by remember { mutableStateOf(false) }
  var showClearHistoryDialog by remember { mutableStateOf(false) }

  val totalStorageBytes = downloadedMangas.sumOf { it.storageSizeBytes }
  val totalStorageMB = totalStorageBytes / (1024 * 1024)

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .testTag("downloads_history_screen"),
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
            text = "Storage & History",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
          )
          Text(
            text = "Manage offline files, reading history, and reader themes",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }

    // Offline Storage Card
    item {
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 6.dp)
          .clip(RoundedCornerShape(16.dp))
          .testTag("offline_storage_card"),
        colors = CardDefaults.cardColors(containerColor = CookieSurfaceVariantDark)
      ) {
        Column(modifier = Modifier.padding(14.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Box(
                modifier = Modifier
                  .size(34.dp)
                  .clip(CircleShape)
                  .background(EmeraldGreen.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
              ) {
                Icon(
                  imageVector = Icons.Default.Storage,
                  contentDescription = null,
                  tint = EmeraldGreen,
                  modifier = Modifier.size(18.dp)
                )
              }
              Spacer(modifier = Modifier.width(10.dp))
              Column {
                Text(
                  text = "Offline Storage Used",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                  text = "$totalStorageMB MB across ${downloadedMangas.size} series",
                  style = MaterialTheme.typography.bodySmall,
                  color = CookieGold
                )
              }
            }

            if (totalStorageMB > 0) {
              OutlinedButton(
                onClick = { showClearDownloadsDialog = true },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralRose),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.testTag("clear_all_downloads_button")
              ) {
                Text("Clean Cache", fontSize = 11.sp)
              }
            }
          }

          if (downloadedMangas.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = "Downloaded Series",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            for (manga in downloadedMangas) {
              val mb = manga.storageSizeBytes / (1024 * 1024)
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 4.dp)
                  .clip(RoundedCornerShape(8.dp))
                  .background(CookieSurfaceHighlight)
                  .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = manga.title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                  )
                  Text(
                    text = "${manga.downloadedChaptersCount} chapters • ${mb} MB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
                IconButton(
                  onClick = { viewModel.removeDownload("all", manga.id) }
                ) {
                  Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Remove download",
                    tint = CoralRose,
                    modifier = Modifier.size(18.dp)
                  )
                }
              }
            }
          }
        }
      }
    }

    // Reader & Dark Theme Preferences
    item {
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = "Reading & Appearance Preferences",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
      )

      Card(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
      ) {
        Column(modifier = Modifier.padding(14.dp)) {
          // AMOLED Mode
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column {
              Text(
                text = "Pure AMOLED Dark Mode",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = "Deep pitch-black (#000000) for OLED battery saving",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
            Switch(
              checked = amoledMode,
              onCheckedChange = { viewModel.toggleAmoledMode() },
              colors = SwitchDefaults.colors(checkedThumbColor = CookieGold),
              modifier = Modifier.testTag("amoled_toggle")
            )
          }

          Spacer(modifier = Modifier.height(12.dp))

          // Default Reader Mode
          Text(
            text = "Default Reader Direction",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
          )
          Spacer(modifier = Modifier.height(6.dp))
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
      }
    }

    // GitHub App Updates Card
    item {
      Spacer(modifier = Modifier.height(8.dp))
      AppUpdateCard(
        updateState = appUpdateState,
        onCheckUpdates = { viewModel.checkForAppUpdates(manual = true) },
        onDownloadApk = { url -> openExternalUrl(context, url) },
        onOpenReleases = { url -> openExternalUrl(context, url) }
      )
    }

    // Reading History Section
    item {
      Spacer(modifier = Modifier.height(14.dp))
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.History, contentDescription = null, tint = CookieGold, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "Reading History Log (${history.size})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
          )
        }

        if (history.isNotEmpty()) {
          TextButton(
            onClick = { showClearHistoryDialog = true },
            modifier = Modifier.testTag("clear_history_text_button")
          ) {
            Text(
              text = "Clear All",
              color = CoralRose,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }
      }
    }

    if (history.isEmpty()) {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = "No history recorded yet.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    } else {
      items(history) { entry ->
        HistoryEntryItem(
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
      }
    }
  }

  // Clear Downloads Confirmation
  if (showClearDownloadsDialog) {
    AlertDialog(
      onDismissRequest = { showClearDownloadsDialog = false },
      title = { Text("Clear All Offline Downloads?") },
      text = { Text("This will delete all cached offline chapters and free up $totalStorageMB MB of local storage.") },
      confirmButton = {
        Button(
          onClick = {
            viewModel.clearAllDownloads()
            showClearDownloadsDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = CoralRose)
        ) {
          Text("Delete All", color = Color.White)
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearDownloadsDialog = false }) {
          Text("Cancel")
        }
      }
    )
  }

  // Clear History Confirmation
  if (showClearHistoryDialog) {
    AlertDialog(
      onDismissRequest = { showClearHistoryDialog = false },
      title = { Text("Clear Reading History?") },
      text = { Text("Your reading history entries will be erased. Your saved library titles and chapters will remain intact.") },
      confirmButton = {
        Button(
          onClick = {
            viewModel.clearHistory()
            showClearHistoryDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = CoralRose)
        ) {
          Text("Clear", color = Color.White)
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearHistoryDialog = false }) {
          Text("Cancel")
        }
      }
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
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(10.dp))
      .background(if (isSelected) CookieGold else CookieSurfaceVariantDark)
      .clickable { onClick() }
      .padding(vertical = 8.dp),
    contentAlignment = Alignment.Center
  ) {
    Text(
      text = label,
      color = if (isSelected) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
      fontSize = 12.sp,
      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
    )
  }
}

@Composable
private fun HistoryEntryItem(
  entry: HistoryEntity,
  onClick: () -> Unit,
  onDelete: () -> Unit
) {
  val sdf = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
  val timeStr = sdf.format(Date(entry.readTimestamp))

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 4.dp)
      .clip(RoundedCornerShape(10.dp))
      .clickable { onClick() },
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = entry.mangaTitle,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = "Ch. ${entry.chapterNumber.toInt()} • Page ${entry.page} • $timeStr",
          style = MaterialTheme.typography.bodySmall,
          color = CookieGold
        )
      }

      IconButton(
        onClick = onDelete,
        modifier = Modifier.testTag("delete_history_${entry.id}")
      ) {
        Icon(
          imageVector = Icons.Default.DeleteOutline,
          contentDescription = "Delete history entry",
          tint = CoralRose,
          modifier = Modifier.size(18.dp)
        )
      }
    }
  }
}
