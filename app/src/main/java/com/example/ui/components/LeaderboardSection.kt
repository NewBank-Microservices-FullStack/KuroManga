package com.example.ui.components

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MangaEntity
import com.example.data.model.LeaderboardPeriod
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceHighlight
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NeonViolet

@Composable
fun LeaderboardSection(
  period: LeaderboardPeriod,
  mangas: List<MangaEntity>,
  isLoading: Boolean,
  onSelectPeriod: (LeaderboardPeriod) -> Unit,
  onRefresh: () -> Unit,
  onOpenManga: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  var showFullTopTen by remember { mutableStateOf(false) }

  Card(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 8.dp)
      .border(
        width = 1.dp,
        color = CookieGold.copy(alpha = 0.28f),
        shape = RoundedCornerShape(16.dp)
      )
      .testTag("leaderboard_section"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = CookieSurfaceVariantDark)
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      // Header bar with subtle gold-violet gradient accent
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            Brush.horizontalGradient(
              listOf(
                NeonViolet.copy(alpha = 0.22f),
                CookieGold.copy(alpha = 0.14f),
                Color.Transparent
              )
            )
          )
          .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Default.EmojiEvents,
            contentDescription = "Popular Leaderboard",
            tint = CookieGold,
            modifier = Modifier.size(20.dp)
          )
          Spacer(modifier = Modifier.width(8.dp))
          Column {
            Text(
              text = "Popular Leaderboards",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = Color.White
            )
            Text(
              text = "Top Ranked on AsuraComic & MangaMelon",
              style = MaterialTheme.typography.labelSmall,
              color = CookieGold
            )
          }
        }

        IconButton(
          onClick = onRefresh,
          modifier = Modifier.testTag("leaderboard_refresh_button")
        ) {
          Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = "Refresh Leaderboard",
            tint = CookieGold,
            modifier = Modifier.size(18.dp)
          )
        }
      }

      // Period Switcher: Weekly | Monthly | All Time (like AsuraComic Popular Tabs)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        LeaderboardPeriod.entries.forEach { tab ->
          val selected = tab == period
          FilterChip(
            selected = selected,
            onClick = { onSelectPeriod(tab) },
            label = {
              Text(
                text = "${tab.badge} ${tab.label}",
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
              )
            },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = CookieGold,
              selectedLabelColor = Color.Black,
              containerColor = CookieSurfaceHighlight.copy(alpha = 0.7f),
              labelColor = Color.White.copy(alpha = 0.85f)
            ),
            border = FilterChipDefaults.filterChipBorder(
              enabled = true,
              selected = selected,
              borderColor = Color.White.copy(alpha = 0.14f),
              selectedBorderColor = CookieGold
            ),
            modifier = Modifier
              .weight(1f)
              .testTag("leaderboard_tab_${tab.name.lowercase()}")
          )
        }
      }

      HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

      when {
        isLoading && mangas.isEmpty() -> {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(20.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = CookieGold
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = "Fetching ${period.label} Top Comics...",
              color = Color.White.copy(alpha = 0.85f),
              fontSize = 12.sp
            )
          }
        }

        mangas.isEmpty() -> {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
            Text(
              text = "Leaderboard unavailable right now.",
              color = Color.White.copy(alpha = 0.75f),
              fontSize = 12.sp
            )
            TextButton(onClick = onRefresh) {
              Text("Retry Leaderboard", color = CookieGold, fontWeight = FontWeight.Bold)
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
                color = Color.White.copy(alpha = 0.06f),
                modifier = Modifier.padding(horizontal = 12.dp)
              )
            }
          }

          if (mangas.size > 5) {
            TextButton(
              onClick = { showFullTopTen = !showFullTopTen },
              contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("leaderboard_toggle_top10_button")
            ) {
              Text(
                text = if (showFullTopTen) "Show Top 5" else "View Full Top ${mangas.size} Leaderboard",
                color = CookieGold,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LeaderboardRowItem(
  rank: Int,
  manga: MangaEntity,
  onClick: () -> Unit
) {
  val rankBg = when (rank) {
    1 -> CookieGold
    2 -> Color(0xFFE2E8F0)
    3 -> Color(0xFFD97706)
    else -> CookieSurfaceHighlight
  }
  val rankTextColor = if (rank <= 3) Color.Black else Color.White.copy(alpha = 0.85f)

  val (srcLabel, srcColor) = when (manga.sourceName.uppercase()) {
    "ASURA" -> "ASURA" to NeonViolet
    "MANGAMELON" -> "MELON" to EmeraldGreen
    "MANGAPILL" -> "PILL" to EmeraldGreen
    "WEEBCENTRAL" -> "WEEB" to ElectricCyan
    else -> "DEX" to CookieGold
  }

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onClick() }
      .padding(horizontal = 12.dp, vertical = 10.dp)
      .testTag("leaderboard_row_$rank"),
    verticalAlignment = Alignment.CenterVertically
  ) {
    // Rank badge
    Box(
      modifier = Modifier
        .size(28.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(rankBg),
      contentAlignment = Alignment.Center
    ) {
      Text(
        text = "#$rank",
        color = rankTextColor,
        fontSize = 11.sp,
        fontWeight = FontWeight.Black
      )
    }

    Spacer(modifier = Modifier.width(10.dp))

    // Cover Thumbnail
    Box(
      modifier = Modifier
        .size(width = 44.dp, height = 60.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(CookieSurfaceHighlight)
    ) {
      MangaCoverImage(
        coverUrl = manga.coverUrl,
        coverDrawableName = manga.coverDrawableName,
        contentDescription = manga.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize()
      )
    }

    Spacer(modifier = Modifier.width(12.dp))

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = manga.title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = manga.genres,
        style = MaterialTheme.typography.bodySmall,
        color = Color.White.copy(alpha = 0.65f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        fontSize = 11.sp
      )
      Spacer(modifier = Modifier.height(4.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 5.dp, vertical = 1.dp)
        ) {
          Text(
            text = srcLabel,
            color = srcColor,
            fontSize = 9.sp,
            fontWeight = FontWeight.Black
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
          imageVector = Icons.Default.Star,
          contentDescription = null,
          tint = CookieGold,
          modifier = Modifier.size(12.dp)
        )
        Spacer(modifier = Modifier.width(2.dp))
        Text(
          text = String.format("%.1f", manga.rating),
          color = Color.White.copy(alpha = 0.9f),
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold
        )
      }
    }

    Icon(
      imageVector = Icons.Default.ChevronRight,
      contentDescription = "Open Series",
      tint = Color.White.copy(alpha = 0.45f),
      modifier = Modifier.size(20.dp)
    )
  }
}
