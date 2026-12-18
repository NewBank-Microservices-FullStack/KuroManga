package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.MangaEntity
import com.example.data.model.LeaderboardPeriod
import com.example.ui.theme.TextMutedDark
import java.util.Locale

@Composable
fun LeaderboardSection(
  period: LeaderboardPeriod,
  mangas: List<MangaEntity>,
  isLoading: Boolean,
  onSelectPeriod: (LeaderboardPeriod) -> Unit,
  onRefresh: () -> Unit,
  onOpenManga: (String) -> Unit,
  modifier: Modifier = Modifier,
  initiallyExpanded: Boolean = false
) {
  var expanded by remember { mutableStateOf(initiallyExpanded) }
  var showFullTopTen by remember { mutableStateOf(false) }
  val chevronRotation by animateFloatAsState(
    targetValue = if (expanded) 180f else 0f,
    animationSpec = tween(200),
    label = "leaderboard_chevron"
  )

  Column(
    modifier = modifier
      .fillMaxWidth()
      .testTag("leaderboard_section")
  ) {
    // Slim collapsible dropdown header row (no heavy card or gradient)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .clickable { expanded = !expanded }
        .padding(horizontal = 16.dp, vertical = 10.dp)
        .testTag("leaderboard_toggle_header"),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Icon(
        imageVector = Icons.Outlined.EmojiEvents,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp)
      )
      Spacer(modifier = Modifier.width(10.dp))
      Text(
        text = "Top Ranked",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onBackground
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = period.label,
        style = MaterialTheme.typography.labelSmall,
        color = TextMutedDark,
        modifier = Modifier.weight(1f)
      )
      if (isLoading && !expanded) {
        CircularProgressIndicator(
          modifier = Modifier.size(13.dp),
          strokeWidth = 1.5.dp,
          color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(8.dp))
      }
      Icon(
        imageVector = Icons.Rounded.KeyboardArrowDown,
        contentDescription = if (expanded) "Collapse leaderboard" else "Expand leaderboard",
        tint = TextMutedDark,
        modifier = Modifier
          .size(19.dp)
          .rotate(chevronRotation)
      )
    }

    AnimatedVisibility(
      visible = expanded,
      enter = expandVertically(tween(220)) + fadeIn(tween(180)),
      exit = shrinkVertically(tween(200)) + fadeOut(tween(140))
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        // Quiet period tabs without emojis
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, bottom = 6.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            LeaderboardPeriod.entries.forEach { tab ->
              GenreChip(
                label = tab.label,
                isSelected = tab == period,
                onClick = { onSelectPeriod(tab) },
                modifier = Modifier.testTag("leaderboard_tab_${tab.name.lowercase()}")
              )
            }
          }
          IconButton(
            onClick = onRefresh,
            modifier = Modifier.testTag("leaderboard_refresh_button")
          ) {
            Icon(
              imageVector = Icons.Outlined.Refresh,
              contentDescription = "Refresh rankings",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp)
            )
          }
        }

        when {
          isLoading && mangas.isEmpty() -> {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically
            ) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 1.75.dp,
                color = MaterialTheme.colorScheme.primary
              )
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = "Loading ${period.label.lowercase()} rankings…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }

          mangas.isEmpty() -> {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "Rankings unavailable right now.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMutedDark
              )
              TextButton(onClick = onRefresh) {
                Text(
                  text = "Retry",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary
                )
              }
            }
          }

          else -> {
            val visibleItems = if (showFullTopTen) mangas else mangas.take(5)
            visibleItems.forEachIndexed { idx, manga ->
              LeaderboardRowItem(
                rank = idx + 1,
                manga = manga,
                onClick = { onOpenManga(manga.id) }
              )
              if (idx < visibleItems.lastIndex) {
                HorizontalDivider(
                  color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                  thickness = 0.5.dp,
                  modifier = Modifier.padding(horizontal = 16.dp)
                )
              }
            }

            if (mangas.size > 5) {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
              ) {
                TextButton(
                  onClick = { showFullTopTen = !showFullTopTen },
                  contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                  modifier = Modifier.testTag("leaderboard_toggle_top10_button")
                ) {
                  Text(
                    text = if (showFullTopTen) "Show top 5" else "Show all ${mangas.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                  )
                }
              }
            }
          }
        }
      }
    }

    HorizontalDivider(
      color = MaterialTheme.colorScheme.outlineVariant,
      thickness = 0.5.dp,
      modifier = Modifier.padding(horizontal = 16.dp)
    )
  }
}

@Composable
private fun LeaderboardRowItem(
  rank: Int,
  manga: MangaEntity,
  onClick: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 9.dp)
      .testTag("leaderboard_row_$rank"),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = String.format(Locale.US, "%02d", rank),
      style = MaterialTheme.typography.labelMedium,
      fontWeight = if (rank <= 3) FontWeight.SemiBold else FontWeight.Normal,
      color = if (rank <= 3) MaterialTheme.colorScheme.primary else TextMutedDark,
      modifier = Modifier.width(24.dp)
    )

    Spacer(modifier = Modifier.width(8.dp))

    Box(
      modifier = Modifier
        .width(38.dp)
        .aspectRatio(MANGA_POSTER_ASPECT_RATIO)
        .clip(RoundedCornerShape(6.dp))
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

    Spacer(modifier = Modifier.width(12.dp))

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = manga.title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Spacer(modifier = Modifier.height(2.dp))
      val meta = buildString {
        if (manga.sourceName != "LOCAL") {
          append(KuroFilterCatalog.sourceCodeShort(manga.sourceName))
        }
        if (manga.rating > 0f) {
          if (isNotEmpty()) append(" · ")
          append(String.format(Locale.US, "%.1f", manga.rating))
        }
        val firstGenre = manga.genres.split(",").firstOrNull()?.trim().orEmpty()
        if (firstGenre.isNotBlank()) {
          if (isNotEmpty()) append(" · ")
          append(firstGenre)
        }
      }
      if (meta.isNotBlank()) {
        Text(
          text = meta,
          style = MaterialTheme.typography.labelSmall,
          color = TextMutedDark,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }

    Icon(
      imageVector = Icons.Rounded.ChevronRight,
      contentDescription = "Open series",
      tint = TextMutedDark,
      modifier = Modifier.size(18.dp)
    )
  }
}
