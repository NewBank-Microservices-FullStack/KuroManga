package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.MangaEntity
import com.example.data.repository.SyncStatus
import com.example.ui.MangaViewModel
import com.example.ui.components.CoverFitMode
import com.example.ui.components.GenreChip
import com.example.ui.components.KuroFilterCatalog
import com.example.ui.components.KuroScreenHeader
import com.example.ui.components.MANGA_POSTER_ASPECT_RATIO
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.CoralRose
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.TextMutedDark
import java.util.Locale

@Composable
fun LibraryScreen(
  viewModel: MangaViewModel,
  onOpenDetails: (String) -> Unit,
  onOpenReader: (String, String?) -> Unit,
  onOpenDrawer: () -> Unit = {},
  modifier: Modifier = Modifier
) {
  val libraryMangas by viewModel.libraryMangas.collectAsStateWithLifecycle()
  val filter by viewModel.libraryFilter.collectAsStateWithLifecycle()
  val syncStatus by viewModel.syncState.collectAsStateWithLifecycle()
  val isOfflineOnly by viewModel.isOfflineOnlyMode.collectAsStateWithLifecycle()
  var mangaToRemove by remember { mutableStateOf<MangaEntity?>(null) }

  val tabs = listOf("All", "Reading", "Plan to Read", "Completed", "Downloaded")

  val filteredList = libraryMangas.filter { manga ->
    when (filter) {
      "Reading" -> manga.readingStatus == "READING"
      "Plan to Read" -> manga.readingStatus == "PLAN_TO_READ"
      "Completed" -> manga.readingStatus == "COMPLETED"
      "Downloaded", "Downloaded Offline" -> manga.downloadedChaptersCount > 0
      else -> true
    }
  }.let { list ->
    if (isOfflineOnly) list.filter { it.downloadedChaptersCount > 0 } else list
  }

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .testTag("library_screen"),
    contentAlignment = Alignment.TopCenter
  ) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 840.dp),
      contentPadding = PaddingValues(bottom = 28.dp)
    ) {
      item(key = "library_header") {
        KuroScreenHeader(
          title = "Library",
          countText = "${libraryMangas.size}",
          onOpenDrawer = onOpenDrawer,
          trailing = {
            IconButton(
              onClick = { viewModel.syncProgress() },
              enabled = syncStatus != SyncStatus.SYNCING,
              modifier = Modifier.testTag("sync_now_button")
            ) {
              if (syncStatus == SyncStatus.SYNCING) {
                CircularProgressIndicator(
                  modifier = Modifier.size(18.dp),
                  strokeWidth = 1.75.dp,
                  color = MaterialTheme.colorScheme.primary
                )
              } else {
                Icon(
                  imageVector = Icons.Outlined.Sync,
                  contentDescription = "Sync reading progress",
                  tint = if (syncStatus == SyncStatus.SYNCED) EmeraldGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(20.dp)
                )
              }
            }
          }
        )
      }

      // Single quiet filter row
      item(key = "library_tabs") {
        LazyRow(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 6.dp),
          contentPadding = PaddingValues(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          itemsIndexed(tabs) { _, tab ->
            val selected = filter == tab || (tab == "Downloaded" && filter == "Downloaded Offline")
            GenreChip(
              label = tab,
              isSelected = selected,
              onClick = { viewModel.setLibraryFilter(tab) }
            )
          }
        }
      }

      // Quiet indicator pill only when Offline Mode is turned on from the side panel
      if (isOfflineOnly) {
        item(key = "offline_pill") {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 4.dp)
          ) {
            Row(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .background(EmeraldGreen.copy(alpha = 0.14f))
                .clickable { viewModel.toggleOfflineMode() }
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("offline_mode_switch"),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "Offline only",
                style = MaterialTheme.typography.labelSmall,
                color = EmeraldGreen
              )
              Spacer(modifier = Modifier.width(4.dp))
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Turn off offline mode",
                tint = EmeraldGreen,
                modifier = Modifier.size(13.dp)
              )
            }
          }
        }
      }

      if (filteredList.isEmpty()) {
        item(key = "library_empty") {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 32.dp, vertical = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
            Icon(
              imageVector = Icons.Outlined.CollectionsBookmark,
              contentDescription = null,
              tint = TextMutedDark,
              modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = if (isOfflineOnly) "No downloaded titles" else "Nothing saved here yet",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
              textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = if (isOfflineOnly) {
                "Download chapters from a series page to read offline."
              } else {
                "Bookmark series from Discover or start reading to build your shelf."
              },
              style = MaterialTheme.typography.bodySmall,
              color = TextMutedDark,
              textAlign = TextAlign.Center
            )
          }
        }
      } else {
        itemsIndexed(
          items = filteredList,
          key = { _, manga -> manga.id }
        ) { index, manga ->
          LibraryItemRow(
            manga = manga,
            onClick = { onOpenDetails(manga.id) },
            onResume = { onOpenReader(manga.id, manga.lastReadChapterId) },
            onRemove = { mangaToRemove = manga }
          )
          if (index < filteredList.lastIndex) {
            HorizontalDivider(
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
              thickness = 0.5.dp,
              modifier = Modifier.padding(start = 78.dp, end = 16.dp)
            )
          }
        }
      }
    }
  }

  val pendingRemoval = mangaToRemove
  if (pendingRemoval != null) {
    AlertDialog(
      onDismissRequest = { mangaToRemove = null },
      containerColor = MaterialTheme.colorScheme.surface,
      title = {
        Text(
          text = "Remove from library?",
          style = MaterialTheme.typography.titleMedium
        )
      },
      text = {
        Text(
          text = "Remove \"${pendingRemoval.title}\" and clear its reading history?",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.removeFromLibrary(pendingRemoval.id)
            mangaToRemove = null
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = CoralRose.copy(alpha = 0.2f),
            contentColor = CoralRose
          )
        ) {
          Text("Remove", fontWeight = FontWeight.Medium)
        }
      },
      dismissButton = {
        TextButton(onClick = { mangaToRemove = null }) {
          Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    )
  }
}

@Composable
private fun LibraryItemRow(
  manga: MangaEntity,
  onClick: () -> Unit,
  onResume: () -> Unit,
  onRemove: () -> Unit
) {
  var menuExpanded by remember { mutableStateOf(false) }

  val currentCh = manga.lastReadChapterNum?.toInt() ?: 0
  val total = manga.totalChapters.coerceAtLeast(0)
  val progressVal = if (total > 0 && currentCh > 0) {
    (currentCh.toFloat() / total.toFloat()).coerceIn(0.02f, 1f)
  } else 0f

  val statusLabel = manga.readingStatus
    .lowercase(Locale.US)
    .replace("_", " ")
    .replaceFirstChar { it.uppercase() }

  val metaLine = buildString {
    if (manga.readingStatus != "NONE") append(statusLabel)
    if (manga.sourceName != "LOCAL") {
      if (isNotEmpty()) append(" · ")
      append(KuroFilterCatalog.sourceCodeShort(manga.sourceName))
    }
    if (manga.downloadedChaptersCount > 0) {
      val mb = manga.storageSizeBytes / (1024 * 1024)
      if (isNotEmpty()) append(" · ")
      append("${manga.downloadedChaptersCount} offline (${mb} MB)")
    }
  }

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(start = 16.dp, end = 6.dp, top = 11.dp, bottom = 11.dp)
      .testTag("library_item_${manga.id}"),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(
      modifier = Modifier
        .width(50.dp)
        .aspectRatio(MANGA_POSTER_ASPECT_RATIO)
        .clip(RoundedCornerShape(8.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      MangaCoverImage(
        coverUrl = manga.coverUrl,
        coverDrawableName = manga.coverDrawableName,
        contentDescription = manga.title,
        fitMode = CoverFitMode.ADAPTIVE,
        maxCropMismatch = 1.32f,
        modifier = Modifier.fillMaxSize()
      )
    }

    Spacer(modifier = Modifier.width(14.dp))

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = manga.title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = if (total > 0) "Ch. $currentCh / $total" else if (currentCh > 0) "Ch. $currentCh" else "Not started",
        style = MaterialTheme.typography.bodySmall,
        color = if (currentCh > 0) MaterialTheme.colorScheme.primary else TextMutedDark,
        maxLines = 1
      )
      if (metaLine.isNotBlank()) {
        Text(
          text = metaLine,
          style = MaterialTheme.typography.labelSmall,
          color = TextMutedDark,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
      if (progressVal > 0f) {
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
          progress = { progressVal },
          modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
            .clip(RoundedCornerShape(1.dp)),
          color = MaterialTheme.colorScheme.primary,
          trackColor = MaterialTheme.colorScheme.outlineVariant
        )
      }
    }

    Spacer(modifier = Modifier.width(6.dp))

    Box(
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .size(34.dp)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.primaryContainer)
        .clickable(onClick = onResume),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = Icons.Rounded.PlayArrow,
        contentDescription = "Resume reading",
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(18.dp)
      )
    }

    Box {
      IconButton(
        onClick = { menuExpanded = true },
        modifier = Modifier.testTag("library_item_menu_${manga.id}")
      ) {
        Icon(
          imageVector = Icons.Rounded.MoreVert,
          contentDescription = "More options",
          tint = TextMutedDark,
          modifier = Modifier.size(19.dp)
        )
      }
      DropdownMenu(
        expanded = menuExpanded,
        onDismissRequest = { menuExpanded = false },
        containerColor = MaterialTheme.colorScheme.surface
      ) {
        DropdownMenuItem(
          text = { Text("Details", style = MaterialTheme.typography.bodySmall) },
          leadingIcon = {
            Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(17.dp))
          },
          onClick = {
            menuExpanded = false
            onClick()
          }
        )
        DropdownMenuItem(
          text = {
            Text(
              text = "Remove",
              style = MaterialTheme.typography.bodySmall,
              color = CoralRose
            )
          },
          leadingIcon = {
            Icon(
              Icons.Outlined.DeleteOutline,
              contentDescription = null,
              tint = CoralRose,
              modifier = Modifier.size(17.dp)
            )
          },
          onClick = {
            menuExpanded = false
            onRemove()
          },
          modifier = Modifier.testTag("remove_library_${manga.id}")
        )
      }
    }
  }
}
