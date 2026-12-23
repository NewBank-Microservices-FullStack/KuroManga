package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.ui.components.KuroFilterCatalog
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.TextMutedDark
import java.util.Locale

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
  var showServerMenu by remember { mutableStateOf(false) }

  if (manga == null) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background),
      contentAlignment = Alignment.Center
    ) {
      CircularProgressIndicator(
        color = MaterialTheme.colorScheme.primary,
        strokeWidth = 2.dp,
        modifier = Modifier.size(26.dp)
      )
    }
    return
  }

  val currentManga = manga!!
  val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  val bg = MaterialTheme.colorScheme.background

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(bg)
      .testTag("manga_details_screen"),
    contentAlignment = Alignment.TopCenter
  ) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 840.dp),
      contentPadding = PaddingValues(bottom = navBarBottom + 32.dp)
    ) {
      // Soft atmospheric header & cover
      item(key = "details_hero") {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 276.dp)
        ) {
          MangaCoverImage(
            coverUrl = currentManga.coverUrl,
            coverDrawableName = currentManga.coverDrawableName,
            contentDescription = null,
            fitMode = com.example.ui.components.CoverFitMode.CROP,
            blurRadius = 18.dp,
            modifier = Modifier.matchParentSize()
          )
          Box(
            modifier = Modifier
              .matchParentSize()
              .background(
                Brush.verticalGradient(
                  listOf(
                    bg.copy(alpha = 0.58f),
                    bg.copy(alpha = 0.88f),
                    bg
                  )
                )
              )
          )

          Column(
            modifier = Modifier
              .fillMaxWidth()
              .statusBarsPadding()
          ) {
            // Top bar (Back + Bookmark only; respects status bar inset)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              IconButton(
                onClick = onBack,
                modifier = Modifier
                  .clip(CircleShape)
                  .background(bg.copy(alpha = 0.45f))
                  .testTag("details_back_button")
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                  contentDescription = "Back",
                  tint = MaterialTheme.colorScheme.onBackground,
                  modifier = Modifier.size(21.dp)
                )
              }

              IconButton(
                onClick = { viewModel.toggleFavorite(currentManga.id) },
                modifier = Modifier
                  .clip(CircleShape)
                  .background(bg.copy(alpha = 0.45f))
                  .testTag("details_favorite_button")
              ) {
                Icon(
                  imageVector = if (currentManga.isFavorite) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                  contentDescription = if (currentManga.isFavorite) "Remove bookmark" else "Bookmark",
                  tint = if (currentManga.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                  modifier = Modifier.size(21.dp)
                )
              }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Clean cover + title metadata
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
              verticalAlignment = Alignment.Bottom
            ) {
              Box(
                modifier = Modifier
                  .width(104.dp)
                  .aspectRatio(com.example.ui.components.MANGA_POSTER_ASPECT_RATIO)
                  .clip(RoundedCornerShape(10.dp))
                  .background(MaterialTheme.colorScheme.surfaceContainerLow)
              ) {
                MangaCoverImage(
                  coverUrl = currentManga.coverUrl,
                  coverDrawableName = currentManga.coverDrawableName,
                  contentDescription = currentManga.title,
                  fitMode = com.example.ui.components.CoverFitMode.ADAPTIVE,
                  modifier = Modifier.fillMaxSize()
                )
              }

              Spacer(modifier = Modifier.width(16.dp))

              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = currentManga.title,
                  style = MaterialTheme.typography.titleLarge,
                  color = MaterialTheme.colorScheme.onBackground,
                  maxLines = 3,
                  overflow = TextOverflow.Ellipsis
                )

              if (currentManga.altTitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                  text = currentManga.altTitle,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }

              Spacer(modifier = Modifier.height(8.dp))

              val meta = buildString {
                append(KuroFilterCatalog.formatLabel(currentManga.comicType))
                if (currentManga.status.isNotBlank()) {
                  append(" · ")
                  append(currentManga.status.lowercase(Locale.US).replaceFirstChar { it.uppercase() })
                }
                if (currentManga.rating > 0f) {
                  append(" · ★ ")
                  append(String.format(Locale.US, "%.1f", currentManga.rating))
                }
              }
              Text(
                text = meta,
                style = MaterialTheme.typography.labelMedium,
                color = TextMutedDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )

              val authorClean = currentManga.author.takeIf { it.isNotBlank() && !it.equals("Author", true) }
              if (authorClean != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                  text = authorClean,
                  style = MaterialTheme.typography.labelSmall,
                  color = TextMutedDark,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }
          }
          }
        }
      }

      // Primary action row
      item(key = "details_cta") {
        val nextChNum = currentManga.lastReadChapterNum?.toInt() ?: 1
        val isStarted = currentManga.lastReadChapterNum != null
        val statusLabel = ReadingStatus.fromString(currentManga.readingStatus).let {
          if (it == ReadingStatus.NONE) "Add status" else it.label
        }

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Button(
            onClick = { onOpenReader(currentManga.id, currentManga.lastReadChapterId) },
            colors = ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primaryContainer,
              contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("details_read_cta_button")
          ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = if (isStarted) "Resume Ch. $nextChNum" else "Start Ch. 1",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold
            )
          }

          Box {
            OutlinedButton(
              onClick = { showStatusMenu = true },
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
              colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
              ),
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("details_status_dropdown_button")
            ) {
              Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelLarge
              )
              Spacer(modifier = Modifier.width(2.dp))
              Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
              )
            }

            DropdownMenu(
              expanded = showStatusMenu,
              onDismissRequest = { showStatusMenu = false },
              containerColor = MaterialTheme.colorScheme.surface
            ) {
              for (status in ReadingStatus.entries) {
                DropdownMenuItem(
                  text = { Text(status.label, style = MaterialTheme.typography.bodySmall) },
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

      // Borderless Synopsis section directly on canvas
      item(key = "details_synopsis") {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .animateContentSize()
        ) {
          Text(
            text = currentManga.synopsis.ifBlank { "No synopsis available." },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 21.sp,
            maxLines = if (synopsisExpanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis
          )
          if (currentManga.synopsis.length > 130) {
            Text(
              text = if (synopsisExpanded) "Show less" else "Read more",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable { synopsisExpanded = !synopsisExpanded }
                .padding(vertical = 4.dp)
            )
          }
          if (currentManga.genres.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = currentManga.genres.replace(",", " ·").replace("  ", " "),
              style = MaterialTheme.typography.labelSmall,
              color = TextMutedDark,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
        HorizontalDivider(
          color = MaterialTheme.colorScheme.outlineVariant,
          thickness = 0.5.dp,
          modifier = Modifier.padding(horizontal = 18.dp)
        )
      }

      // Compact single-row Source Server dropdown (replaces chunky multi-chip card)
      if (currentManga.sourceName != "LOCAL") {
        item(key = "details_server_dropdown") {
          val availableServers = listOf(
            OnlineSource.ASURA,
            OnlineSource.MANGAMELON,
            OnlineSource.WEEBCENTRAL,
            OnlineSource.ANIMEPLANET,
            OnlineSource.MANGADEX
          )
          val activeSourceLabel = OnlineSource.fromCode(currentManga.sourceName).let {
            if (it == OnlineSource.ALL) currentManga.sourceName else it.displayName
          }

          Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 50.dp)
                  .clickable(enabled = !isSwitchingServer) { showServerMenu = true }
                  .padding(horizontal = 18.dp, vertical = 10.dp)
                  .testTag("details_server_switcher_card"),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(
                  imageVector = Icons.Outlined.Dns,
                  contentDescription = null,
                  tint = TextMutedDark,
                  modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                  text = "Source",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.weight(1f)
                )
                if (isSwitchingServer) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 1.75.dp,
                    color = MaterialTheme.colorScheme.primary
                  )
                } else {
                  Text(
                    text = activeSourceLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Medium
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Switch source server",
                    tint = TextMutedDark,
                    modifier = Modifier.size(18.dp)
                  )
                }
              }

              DropdownMenu(
                expanded = showServerMenu,
                onDismissRequest = { showServerMenu = false },
                containerColor = MaterialTheme.colorScheme.surface
              ) {
                availableServers.forEach { server ->
                  val isCurrent = currentManga.sourceName.equals(server.code, ignoreCase = true)
                  DropdownMenuItem(
                    text = {
                      Text(
                        text = server.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                      )
                    },
                    trailingIcon = if (isCurrent) {
                      {
                        Icon(
                          imageVector = Icons.Rounded.Check,
                          contentDescription = null,
                          tint = MaterialTheme.colorScheme.primary,
                          modifier = Modifier.size(16.dp)
                        )
                      }
                    } else null,
                    onClick = {
                      showServerMenu = false
                      if (!isCurrent && !isSwitchingServer) {
                        viewModel.switchMangaServer(currentManga.id, server)
                      }
                    },
                    modifier = Modifier.testTag("server_switch_${server.code.lowercase()}")
                  )
                }
              }
            }

            if (!detailsStatusMessage.isNullOrBlank()) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(start = 18.dp, end = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(
                  text = detailsStatusMessage ?: "",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { viewModel.clearDetailsStatusMessage() }) {
                  Text(
                    text = "Dismiss",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMutedDark
                  )
                }
              }
            }

            HorizontalDivider(
              color = MaterialTheme.colorScheme.outlineVariant,
              thickness = 0.5.dp,
              modifier = Modifier.padding(horizontal = 18.dp)
            )
          }
        }
      }

      // Chapters header
      item(key = "details_chapters_header") {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = "Chapters",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "${chapters.size}",
              style = MaterialTheme.typography.labelMedium,
              color = TextMutedDark
            )
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            if (currentManga.sourceName != "LOCAL") {
              IconButton(
                onClick = { viewModel.refreshChaptersForSelected() },
                enabled = !isLoadingChapters,
                modifier = Modifier.testTag("refresh_chapters_button")
              ) {
                if (isLoadingChapters) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 1.75.dp,
                    color = MaterialTheme.colorScheme.primary
                  )
                } else {
                  Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Refresh chapters",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                  )
                }
              }
            }
            if (chapters.isNotEmpty()) {
              TextButton(
                onClick = { viewModel.downloadAllChapters(currentManga.id) },
                modifier = Modifier.testTag("download_all_button")
              ) {
                Icon(
                  imageVector = Icons.Outlined.CloudDownload,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                  text = "Save all",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            }
          }
        }
      }

      if (isLoadingChapters && chapters.isEmpty()) {
        item(key = "chapters_loading") {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 36.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 1.75.dp,
              color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = "Loading chapters…",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      } else if (!isLoadingChapters && chapters.isEmpty() && currentManga.sourceName != "LOCAL") {
        item(key = "chapters_empty") {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
            Text(
              text = "No chapters loaded yet",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = "Try refreshing or pick another source above.",
              style = MaterialTheme.typography.bodySmall,
              color = TextMutedDark
            )
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedButton(
              onClick = { viewModel.refreshChaptersForSelected() },
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("details_retry_chapters_button")
            ) {
              Text(
                text = "Fetch chapters",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
              )
            }
          }
        }
      }

      // Flat hairline-divided chapter rows
      itemsIndexed(
        items = chapters,
        key = { _, ch -> ch.id }
      ) { index, chapter ->
        ChapterListRow(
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
        if (index < chapters.lastIndex) {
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

@Composable
private fun ChapterListRow(
  chapter: ChapterEntity,
  onReadClick: () -> Unit,
  onDownloadClick: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onReadClick)
      .padding(start = 18.dp, end = 8.dp, top = 11.dp, bottom = 11.dp)
      .testTag("chapter_item_${chapter.id}"),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        if (chapter.isRead) {
          Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = "Read",
            tint = TextMutedDark,
            modifier = Modifier.size(14.dp)
          )
          Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
          text = chapter.title,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = if (chapter.isRead) FontWeight.Normal else FontWeight.Medium,
          color = if (chapter.isRead) TextMutedDark else MaterialTheme.colorScheme.onBackground,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      val subtitle = buildString {
        if (chapter.releaseDate.isNotBlank()) append(chapter.releaseDate)
        if (!chapter.isRead && chapter.readProgressPage > 1) {
          if (isNotEmpty()) append(" · ")
          append("Page ${chapter.readProgressPage}")
        } else if (chapter.pageCount > 0) {
          if (isNotEmpty()) append(" · ")
          append("${chapter.pageCount} pages")
        }
      }
      if (subtitle.isNotBlank()) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = if (!chapter.isRead && chapter.readProgressPage > 1) {
            MaterialTheme.colorScheme.primary
          } else {
            TextMutedDark
          },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }

    IconButton(
      onClick = onDownloadClick,
      modifier = Modifier.testTag("download_chapter_${chapter.id}")
    ) {
      when {
        chapter.isDownloaded -> {
          Icon(
            imageVector = Icons.Rounded.DownloadDone,
            contentDescription = "Downloaded",
            tint = EmeraldGreen,
            modifier = Modifier.size(19.dp)
          )
        }
        chapter.downloadProgress > 0f && chapter.downloadProgress < 1f -> {
          CircularProgressIndicator(
            progress = { chapter.downloadProgress },
            modifier = Modifier.size(17.dp),
            strokeWidth = 1.75.dp,
            color = EmeraldGreen
          )
        }
        else -> {
          Icon(
            imageVector = Icons.Outlined.Download,
            contentDescription = "Download chapter",
            tint = TextMutedDark,
            modifier = Modifier.size(19.dp)
          )
        }
      }
    }
  }
}
