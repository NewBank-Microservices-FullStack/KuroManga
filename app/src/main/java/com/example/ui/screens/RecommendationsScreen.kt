package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.MangaRecommendation
import com.example.data.model.ReadingStats
import com.example.ui.MangaViewModel
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceHighlight
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.NeonVioletGlow

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecommendationsScreen(
  viewModel: MangaViewModel,
  onOpenDetails: (String) -> Unit,
  onOpenReader: (String, String?) -> Unit,
  modifier: Modifier = Modifier
) {
  val recommendations by viewModel.recommendations.collectAsStateWithLifecycle()
  val tasteProfile by viewModel.tasteProfile.collectAsStateWithLifecycle()
  val history by viewModel.readingHistory.collectAsStateWithLifecycle()

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .testTag("recommendations_screen"),
    contentPadding = PaddingValues(bottom = 90.dp)
  ) {
    // Header
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.AutoAwesome,
              contentDescription = null,
              tint = CookieGold,
              modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Personalized For You",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onBackground
            )
          }
          Text(
            text = "Algorithmic recommendations calibrated to your history",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }

        IconButton(
          onClick = { viewModel.syncProgress() },
          modifier = Modifier.testTag("refresh_recs_button")
        ) {
          Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = "Recalibrate",
            tint = CookieGold
          )
        }
      }
    }

    // Taste DNA / Profile Card
    item {
      TasteProfileCard(tasteProfile = tasteProfile)
    }

    // Top Match Spotlight Card
    val topRec = recommendations.firstOrNull()
    if (topRec != null) {
      item {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = "Highest Compatibility Match",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onBackground,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        TopMatchCard(
          recommendation = topRec,
          onOpenDetails = { onOpenDetails(topRec.mangaId) },
          onOpenReader = { onOpenReader(topRec.mangaId, null) }
        )
      }
    }

    // "Why Recommended" List
    item {
      Spacer(modifier = Modifier.height(14.dp))
      Text(
        text = "Tailored Manga Discoveries (${recommendations.size})",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
      )
    }

    val restRecs = recommendations.drop(1)
    items(restRecs) { rec ->
      RecommendationItemCard(
        recommendation = rec,
        onClick = { onOpenDetails(rec.mangaId) },
        onRead = { onOpenReader(rec.mangaId, null) }
      )
    }
  }
}

@Composable
private fun TasteProfileCard(tasteProfile: ReadingStats) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp)
      .clip(RoundedCornerShape(16.dp))
      .border(
        width = 1.dp,
        brush = Brush.horizontalGradient(
          listOf(NeonViolet.copy(alpha = 0.5f), CookieGold.copy(alpha = 0.5f))
        ),
        shape = RoundedCornerShape(16.dp)
      )
      .testTag("taste_profile_card"),
    colors = CardDefaults.cardColors(
      containerColor = CookieSurfaceVariantDark
    )
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier = Modifier
              .size(32.dp)
              .clip(CircleShape)
              .background(NeonViolet.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.Psychology,
              contentDescription = null,
              tint = NeonVioletGlow,
              modifier = Modifier.size(18.dp)
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          Column {
            Text(
              text = "Your Reading Taste Profile",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface
            )
            Text(
              text = "Archetype: Shadow Dungeon Connoisseur",
              style = MaterialTheme.typography.bodySmall,
              color = CookieGold
            )
          }
        }

        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(CookieGold.copy(alpha = 0.2f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.LocalFireDepartment,
              contentDescription = null,
              tint = CookieGold,
              modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text(
              text = "${tasteProfile.streakDays} Day Streak",
              color = CookieGold,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Genre affinities breakdown
      Text(
        text = "Top Genre Affinities",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
      Spacer(modifier = Modifier.height(6.dp))

      val totalScore = tasteProfile.topGenres.sumOf { it.second }.coerceAtLeast(1)
      for ((genre, score) in tasteProfile.topGenres) {
        val pct = (score.toFloat() / totalScore.toFloat()).coerceIn(0.1f, 1f)
        Column(modifier = Modifier.padding(vertical = 3.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(
              text = genre,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
              fontWeight = FontWeight.Medium
            )
            Text(
              text = "${(pct * 100).toInt()}% affinity",
              style = MaterialTheme.typography.bodySmall,
              color = CookieGold
            )
          }
          Spacer(modifier = Modifier.height(2.dp))
          LinearProgressIndicator(
            progress = { pct },
            modifier = Modifier
              .fillMaxWidth()
              .height(4.dp)
              .clip(RoundedCornerShape(2.dp)),
            color = when (genre) {
              "Action", "Dungeon" -> CookieGold
              "Fantasy", "Romance" -> NeonViolet
              else -> ElectricCyan
            },
            trackColor = CookieSurfaceHighlight
          )
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      // Format Distribution
      Text(
        text = "Reading Format Distribution",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
      Spacer(modifier = Modifier.height(6.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        for ((format, share) in tasteProfile.formatBreakdown) {
          Box(
            modifier = Modifier
              .weight(1f)
              .clip(RoundedCornerShape(8.dp))
              .background(CookieSurfaceHighlight)
              .padding(horizontal = 6.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(text = format, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
              Text(text = "$share%", fontSize = 11.sp, fontWeight = FontWeight.Black, color = CookieGold)
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceAround
      ) {
        StatBadge(icon = Icons.Default.MenuBook, value = "${tasteProfile.totalChaptersRead}", label = "Chapters Read")
        StatBadge(icon = Icons.Default.CheckCircle, value = "${tasteProfile.readingMinutes}m", label = "Read Time")
        StatBadge(icon = Icons.Default.AutoAwesome, value = "0 Ads", label = "Interrupted")
      }
    }
  }
}

@Composable
private fun StatBadge(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  value: String,
  label: String
) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(icon, contentDescription = null, tint = CookieGold, modifier = Modifier.size(13.dp))
      Spacer(modifier = Modifier.width(3.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface
      )
    }
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopMatchCard(
  recommendation: MangaRecommendation,
  onOpenDetails: () -> Unit,
  onOpenReader: () -> Unit
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp)
      .clip(RoundedCornerShape(16.dp))
      .border(
        width = 1.5.dp,
        brush = Brush.horizontalGradient(
          listOf(CookieGold, NeonViolet)
        ),
        shape = RoundedCornerShape(16.dp)
      )
      .clickable { onOpenDetails() }
      .testTag("top_match_card"),
    colors = CardDefaults.cardColors(
      containerColor = CookieSurfaceVariantDark
    )
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .size(76.dp)
            .aspectRatio(0.75f)
            .clip(RoundedCornerShape(10.dp))
            .background(CookieSurfaceHighlight)
        ) {
          MangaCoverImage(
            coverUrl = recommendation.coverUrl,
            coverDrawableName = recommendation.coverDrawableName,
            contentDescription = recommendation.title,
            modifier = Modifier.fillMaxSize()
          )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(6.dp))
              .background(CookieGold)
              .padding(horizontal = 7.dp, vertical = 2.dp)
          ) {
            Text(
              text = "${recommendation.matchScorePercent}% TASTE MATCH",
              color = Color.Black,
              fontSize = 10.sp,
              fontWeight = FontWeight.Black
            )
          }

          Spacer(modifier = Modifier.height(4.dp))

          Text(
            text = recommendation.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )

          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Star, contentDescription = null, tint = CookieGold, modifier = Modifier.size(13.dp))
            Spacer(modifier = Modifier.width(3.dp))
            Text(
              text = "${recommendation.rating}★",
              color = CookieGold,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "• ${recommendation.genres.take(2).joinToString(", ")}",
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              fontSize = 11.sp,
              maxLines = 1
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      // Recommendation reasoning box
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(CookieSurfaceHighlight)
          .padding(10.dp)
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Default.AutoAwesome,
            contentDescription = null,
            tint = NeonVioletGlow,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = recommendation.matchReason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            lineHeight = 16.sp
          )
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
      ) {
        OutlinedButton(
          onClick = onOpenDetails,
          shape = RoundedCornerShape(18.dp),
          modifier = Modifier.padding(end = 8.dp)
        ) {
          Text("Details", fontSize = 12.sp)
        }
        Button(
          onClick = onOpenReader,
          colors = ButtonDefaults.buttonColors(
            containerColor = CookieGold,
            contentColor = Color.Black
          ),
          shape = RoundedCornerShape(18.dp)
        ) {
          Text("Start Chapter 1", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
      }
    }
  }
}

@Composable
private fun RecommendationItemCard(
  recommendation: MangaRecommendation,
  onClick: () -> Unit,
  onRead: () -> Unit
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 5.dp)
      .clip(RoundedCornerShape(12.dp))
      .clickable { onClick() }
      .testTag("rec_item_${recommendation.mangaId}"),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surface
    )
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(54.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(CookieSurfaceHighlight)
      ) {
        MangaCoverImage(
          coverUrl = recommendation.coverUrl,
          coverDrawableName = recommendation.coverDrawableName,
          contentDescription = recommendation.title,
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
            text = recommendation.title,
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
              .background(CookieGold.copy(alpha = 0.2f))
              .padding(horizontal = 5.dp, vertical = 2.dp)
          ) {
            Text(
              text = "${recommendation.matchScorePercent}% Match",
              color = CookieGold,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }

        Spacer(modifier = Modifier.height(2.dp))

        Text(
          text = recommendation.matchReason,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          fontSize = 11.sp,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
  }
}
