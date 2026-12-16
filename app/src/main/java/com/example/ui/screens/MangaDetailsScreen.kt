package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ChapterEntity
import com.example.data.model.OnlineSource
import com.example.data.model.ReadingStatus
import com.example.ui.MangaViewModel
import com.example.ui.components.GenreChip
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NeonViolet

@Composable
fun MangaDetailsScreen(
  viewModel: MangaViewModel,
  onBack: () -> Unit,
  onOpenReader: (String, String?) -> Unit,
  modifier: Modifier = Modifier
) {
  BackHandler { onBack() }

  val manga by viewModel.selectedManga.collectAsStateWithLifecycle()
  val chapters by viewModel.chaptersForSelected.collectAsStateWithLifecycle()
  val isLoadingChapters by viewModel.isLoadingChapters.collectAsStateWithLifecycle()
  val isSwitchingServer by viewModel.isSwitchingServer.collectAsStateWithLifecycle()
  val detailsStatusMessage by viewModel.detailsStatusMessage.collectAsStateWithLifecycle()
  var synopsisExpanded by remember { mutableStateOf(false) }
  var showStatusMenu by remember { mutableStateOf(false) }

  if (manga == null) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background),
      contentAlignment = Alignment.Center
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = CookieGold, strokeWidth = 3.dp)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = "Loading KuroManga details...",
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          fontSize = 13.sp
        )
      }
    }
    return
  }

  val currentManga = manga!!

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .testTag("manga_details_screen"),
    contentPadding = PaddingValues(bottom = 90.dp)
  ) {
    // Header & Backdrop
    item {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(260.dp)
      ) {
        MangaCoverImage(
          coverUrl = currentManga.coverUrl,
          coverDrawableName = currentManga.coverDrawableName,
          contentDescription = currentManga.title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize()
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                listOf(
                  Color.Black.copy(alpha = 0.5f),
                  MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                  MaterialTheme.colorScheme.background
                )
              )
            )
        )

        // Top App Bar Controls
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          IconButton(
            onClick = onBack,
            modifier = Modifier
              .clip(CircleShape)
              .background(Color.Black.copy(alpha = 0.5f))
              .testTag("details_back_button")
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back",
              tint = Color.White
            )
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (currentManga.sourceName != "LOCAL") {
              IconButton(
                onClick = { viewModel.refreshChaptersForSelected() },
                enabled = !isLoadingChapters,
                modifier = Modifier
                  .clip(CircleShape)
                  .background(Color.Black.copy(alpha = 0.5f))
                  .testTag("details_top_refresh_button")
              ) {
                Icon(
                  imageVector = Icons.Default.Refresh,
                  contentDescription = "Refresh Chapters",
                  tint = CookieGold
                )
              }
            }
            IconButton(
              onClick = { viewModel.toggleFavorite(currentManga.id) },
              modifier = Modifier
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.5f))
                .testTag("details_favorite_button")
            ) {
              Icon(
                imageVector = if (currentManga.isFavorite) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                contentDescription = "Favorite",
                tint = if (currentManga.isFavorite) CookieGold else Color.White
              )
            }
          }
        }

        // Hero Info Layer
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.BottomStart)
            .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalAlignment = Alignment.Bottom
        ) {
          Card(
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .width(96.dp)
              .aspectRatio(0.72f),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
          ) {
            MangaCoverImage(
              coverUrl = currentManga.coverUrl,
              coverDrawableName = currentManga.coverDrawableName,
              contentDescription = currentManga.title,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize()
            )
          }

          Spacer(modifier = Modifier.width(14.dp))

          Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              val (typeFlag, typeName, typeColor) = when (currentManga.comicType) {
                "MANHWA" -> Triple("🇰🇷", "MANHWA", NeonViolet)
                "MANHUA" -> Triple("🇨🇳", "DONGHUA / MANHUA", EmeraldGreen)
                else -> Triple("🇯🇵", "MANGA", CookieGold)
              }
              Box(
                modifier = Modifier
                  .clip(RoundedCornerShape(4.dp))
                  .background(typeColor)
                  .padding(horizontal = 6.dp, vertical = 2.dp)
              ) {
                Text(
                  text = "$typeFlag $typeName",
                  color = Color.Black,
                  fontSize = 9.sp,
                  fontWeight = FontWeight.Bold
                )
              }
              Spacer(modifier = Modifier.width(6.dp))
              if (currentManga.sourceName != "LOCAL") {
                Box(
                  modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(ElectricCyan.copy(alpha = 0.25f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                  Text(
                    text = currentManga.sourceName,
                    color = ElectricCyan,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black
                  )
                }
                Spacer(modifier = Modifier.width(6.dp))
              }
              Box(
                modifier = Modifier
                  .clip(RoundedCornerShape(4.dp))
                  .background(Color.White.copy(alpha = 0.2f))
                  .padding(horizontal = 6.dp, vertical = 2.dp)
              ) {
                Text(
                  text = currentManga.status.uppercase(),
                  color = Color.White,
                  fontSize = 9.sp,
                  fontWeight = FontWeight.Bold
                )
              }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
              text = currentManga.title,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onBackground,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis
            )

            Text(
              text = currentManga.altTitle,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Default.Star, contentDescription = null, tint = CookieGold, modifier = Modifier.size(14.dp))
              Spacer(modifier = Modifier.width(3.dp))
              Text(
                text = "${currentManga.rating}★",
                color = CookieGold,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "• ${currentManga.views} views",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp
              )
            }
          }
        }
      }
    }

    // Action CTA Bar: Primary Read Button & Status Selector
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        val nextChNum = currentManga.lastReadChapterNum?.toInt() ?: 1
        val isStarted = currentManga.lastReadChapterNum != null

        Button(
          onClick = {
            onOpenReader(currentManga.id, currentManga.lastReadChapterId)
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = CookieGold,
            contentColor = Color.Black
          ),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .weight(1f)
            .height(46.dp)
            .testTag("details_read_cta_button")
        ) {
          Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = if (isStarted) "Resume Ch. $nextChNum" else "Start Ch. 1",
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
          )
        }

        // Reading status button
        Box {
          OutlinedButton(
            onClick = { showStatusMenu = true },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .height(46.dp)
              .testTag("details_status_dropdown_button")
          ) {
            Text(
              text = currentManga.readingStatus.replace("_", " "),
              fontSize = 12.sp,
              fontWeight = FontWeight.SemiBold
            )
          }

          DropdownMenu(
            expanded = showStatusMenu,
            onDismissRequest = { showStatusMenu = false }
          ) {
            for (status in ReadingStatus.entries) {
              DropdownMenuItem(
                text = { Text(status.label) },
                onClick = {
                  viewModel.updateReadingStatus(currentManga.id, status.name)
                  showStatusMenu = false
                }
              )
            }
          }
        }
      }
    }

    // Per-Comic Server / Source Switcher
    if (currentManga.sourceName != "LOCAL") {
      item {
        val availableServers = listOf(
          OnlineSource.ASURA,
          OnlineSource.MANGAMELON,
          OnlineSource.WEEBCENTRAL,
          OnlineSource.MANGAPILL,
          OnlineSource.MANGADEX
        )
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .testTag("details_server_switcher_card"),
          colors = CardDefaults.cardColors(containerColor = CookieSurfaceVariantDark)
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Source Server: ${OnlineSource.fromCode(currentManga.sourceName).let { if (it == OnlineSource.ALL) currentManga.sourceName else "${it.badge} ${it.displayName}" }}",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = Color.White
                )
                Text(
                  text = "Switch server anytime if chapters or pages fail to load",
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White.copy(alpha = 0.7f)
                )
              }
              if (isSwitchingServer) {
                CircularProgressIndicator(
                  modifier = Modifier.size(18.dp),
                  strokeWidth = 2.dp,
                  color = CookieGold
                )
              }
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              items(availableServers) { server ->
                GenreChip(
                  label = "${server.badge} ${server.displayName}",
                  isSelected = currentManga.sourceName.equals(server.code, ignoreCase = true),
                  onClick = {
                    if (!isSwitchingServer && !currentManga.sourceName.equals(server.code, ignoreCase = true)) {
                      viewModel.switchMangaServer(currentManga.id, server)
                    }
                  },
                  modifier = Modifier.testTag("server_switch_${server.code.lowercase()}")
                )
              }
            }

            if (!detailsStatusMessage.isNullOrBlank()) {
              Spacer(modifier = Modifier.height(8.dp))
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(8.dp))
                  .background(Color.Black.copy(alpha = 0.35f))
                  .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(
                  text = detailsStatusMessage ?: "",
                  style = MaterialTheme.typography.labelSmall,
                  color = CookieGold,
                  modifier = Modifier.weight(1f)
                )
                Text(
                  text = "Dismiss",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = Color.White.copy(alpha = 0.8f),
                  modifier = Modifier
                    .clickable { viewModel.clearDetailsStatusMessage() }
                    .padding(start = 8.dp)
                )
              }
            }
          }
        }
      }
    }

    // Synopsis Card
    item {
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 6.dp)
          .clip(RoundedCornerShape(14.dp))
          .animateContentSize(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
      ) {
        Column(modifier = Modifier.padding(14.dp)) {
          Text(
            text = "Story Synopsis",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = currentManga.synopsis,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (synopsisExpanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 18.sp
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = if (synopsisExpanded) "Show Less" else "Read More",
            color = CookieGold,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable { synopsisExpanded = !synopsisExpanded }
          )

          Spacer(modifier = Modifier.height(10.dp))

          // Author / Artist info
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(
              text = "Author: ${currentManga.author}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
              text = "Art: ${currentManga.artist}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }
    }

    // Chapters Header & Batch Download + Refresh
    item {
      Spacer(modifier = Modifier.height(10.dp))
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Chapters (${chapters.size})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
          )
          Text(
            text = "Tap to read in immersive Webtoon/Manga mode",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          if (currentManga.sourceName != "LOCAL") {
            IconButton(
              onClick = { viewModel.refreshChaptersForSelected() },
              enabled = !isLoadingChapters,
              modifier = Modifier.testTag("refresh_chapters_button")
            ) {
              Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Refresh Chapters",
                tint = CookieGold
              )
            }
          }

          Button(
            onClick = { viewModel.downloadAllChapters(currentManga.id) },
            colors = ButtonDefaults.buttonColors(
              containerColor = CookieSurfaceVariantDark,
              contentColor = EmeraldGreen
            ),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.testTag("download_all_button")
          ) {
            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Download All", fontSize = 11.sp, fontWeight = FontWeight.Bold)
          }
        }
      }
    }

    // Loading or Empty chapters state for online websites
    if (isLoadingChapters && chapters.isEmpty()) {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
          contentAlignment = Alignment.Center
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              strokeWidth = 2.dp,
              color = CookieGold
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = "Fetching chapters from ${currentManga.sourceName}...",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }
    } else if (!isLoadingChapters && chapters.isEmpty() && currentManga.sourceName != "LOCAL") {
      item {
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
          colors = CardDefaults.cardColors(containerColor = CookieSurfaceVariantDark),
          shape = RoundedCornerShape(14.dp)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
            Text(
              text = "No chapters loaded yet from ${currentManga.sourceName}",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = Color.White
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "Tap below to fetch the full chapter list dynamically inside KuroManga.",
              style = MaterialTheme.typography.bodySmall,
              color = Color.White.copy(alpha = 0.75f)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
              onClick = { viewModel.refreshChaptersForSelected() },
              colors = ButtonDefaults.buttonColors(containerColor = CookieGold, contentColor = Color.Black),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.testTag("details_retry_chapters_button")
            ) {
              Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Fetch All Chapters", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
          }
        }
      }
    }

    // Chapter List Items
    items(chapters) { chapter ->
      ChapterListItem(
        chapter = chapter,
        onReadClick = { onOpenReader(currentManga.id, chapter.id) },
        onDownloadClick = {
          if (chapter.isDownloaded) {
            viewModel.removeDownload(chapter.id, currentManga.id)
          } else {
            viewModel.downloadChapter(chapter.id, currentManga.id)
          }
        }
      )
    }
  }
}

@Composable
private fun ChapterListItem(
  chapter: ChapterEntity,
  onReadClick: () -> Unit,
  onDownloadClick: () -> Unit
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 3.dp)
      .clip(RoundedCornerShape(10.dp))
      .clickable { onReadClick() }
      .testTag("chapter_item_${chapter.id}"),
    colors = CardDefaults.cardColors(
      containerColor = if (chapter.isRead) MaterialTheme.colorScheme.surface.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface
    )
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically
      ) {
        if (chapter.isRead) {
          Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = "Read",
            tint = CookieGold,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(8.dp))
        }

        Column {
          Text(
            text = chapter.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (chapter.isRead) FontWeight.Normal else FontWeight.SemiBold,
            color = if (chapter.isRead) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Text(
            text = if (chapter.pageCount > 0) "${chapter.pageCount} pages • ${chapter.releaseDate}" else chapter.releaseDate,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }

      // Download Action / Status
      IconButton(
        onClick = onDownloadClick,
        modifier = Modifier.testTag("download_chapter_${chapter.id}")
      ) {
        when {
          chapter.isDownloaded -> {
            Icon(
              imageVector = Icons.Default.DownloadDone,
              contentDescription = "Downloaded",
              tint = EmeraldGreen,
              modifier = Modifier.size(20.dp)
            )
          }
          chapter.downloadProgress > 0f && chapter.downloadProgress < 1f -> {
            CircularProgressIndicator(
              progress = { chapter.downloadProgress },
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = EmeraldGreen
            )
          }
          else -> {
            Icon(
              imageVector = Icons.Default.Download,
              contentDescription = "Download",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp)
            )
          }
        }
      }
    }
  }
}
