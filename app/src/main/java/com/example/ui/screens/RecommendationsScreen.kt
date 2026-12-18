package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.MangaRecommendation
import com.example.data.model.ReadingStats
import com.example.ui.MangaViewModel
import com.example.ui.components.CoverFitMode
import com.example.ui.components.KuroScreenHeader
import com.example.ui.components.MANGA_POSTER_ASPECT_RATIO
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.TextMutedDark
import java.util.Locale

@Composable
fun RecommendationsScreen(
  viewModel: MangaViewModel,
  onOpenDetails: (String) -> Unit,
  onOpenReader: (String, String?) -> Unit,
  onOpenDrawer: () -> Unit = {},
  modifier: Modifier = Modifier
) {
  val recommendations by viewModel.recommendations.collectAsStateWithLifecycle()
  val tasteProfile by viewModel.tasteProfile.collectAsStateWithLifecycle()

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .testTag("recommendations_screen"),
    contentAlignment = Alignment.TopCenter
  ) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 840.dp),
      contentPadding = PaddingValues(bottom = 28.dp)
    ) {
      item(key = "recs_header") {
        KuroScreenHeader(
          title = "For You",
          onOpenDrawer = onOpenDrawer,
          trailing = {
            IconButton(
              onClick = { viewModel.syncProgress() },
              modifier = Modifier.testTag("refresh_recs_button")
            ) {
              Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = "Refresh recommendations",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
              )
            }
          }
        )
      }

      // Collapsible Taste Profile dropdown
      item(key = "taste_profile_dropdown") {
        TasteProfileDropdown(tasteProfile = tasteProfile)
      }

      val topRec = recommendations.firstOrNull()
      if (topRec != null) {
        item(key = "top_match") {
          Text(
            text = "Top pick",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp)
          )
          TopMatchBlock(
            recommendation = topRec,
            onOpenDetails = { onOpenDetails(topRec.mangaId) },
            onOpenReader = { onOpenReader(topRec.mangaId, null) }
          )
        }
      }

      val restRecs = recommendations.drop(1)
      if (restRecs.isNotEmpty()) {
        item(key = "more_picks_header") {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "More for you",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "${restRecs.size}",
              style = MaterialTheme.typography.labelMedium,
              color = TextMutedDark
            )
          }
        }

        itemsIndexed(
          items = restRecs,
          key = { _, rec -> rec.mangaId }
        ) { index, rec ->
          RecommendationRow(
            recommendation = rec,
            onClick = { onOpenDetails(rec.mangaId) }
          )
          if (index < restRecs.lastIndex) {
            HorizontalDivider(
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
              thickness = 0.5.dp,
              modifier = Modifier.padding(start = 76.dp, end = 16.dp)
            )
          }
        }
      } else if (topRec == null) {
        item(key = "recs_empty") {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 32.dp, vertical = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
            Icon(
              imageVector = Icons.Outlined.AutoAwesome,
              contentDescription = null,
              tint = TextMutedDark,
              modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = "No picks yet",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = "Browse or read a few titles so KuroManga can tailor suggestions.",
              style = MaterialTheme.typography.bodySmall,
              color = TextMutedDark,
              textAlign = TextAlign.Center
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TasteProfileDropdown(tasteProfile: ReadingStats) {
  var expanded by remember { mutableStateOf(false) }
  val chevronRotation by animateFloatAsState(
    targetValue = if (expanded) 180f else 0f,
    animationSpec = tween(200),
    label = "taste_chevron"
  )

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 4.dp)
      .clip(RoundedCornerShape(14.dp))
      .background(MaterialTheme.colorScheme.surface)
      .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
      .testTag("taste_profile_card")
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .clickable { expanded = !expanded }
        .padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Icon(
        imageVector = Icons.Outlined.Insights,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp)
      )
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Reading taste profile",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = "${tasteProfile.totalChaptersRead} ch read · ${tasteProfile.streakDays}d streak",
          style = MaterialTheme.typography.labelSmall,
          color = TextMutedDark
        )
      }
      Icon(
        imageVector = Icons.Rounded.KeyboardArrowDown,
        contentDescription = if (expanded) "Collapse profile" else "Expand profile",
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
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
      ) {
        HorizontalDivider(
          color = MaterialTheme.colorScheme.outlineVariant,
          thickness = 0.5.dp,
          modifier = Modifier.padding(bottom = 12.dp)
        )

        val totalScore = tasteProfile.topGenres.sumOf { it.second }.coerceAtLeast(1)
        tasteProfile.topGenres.forEach { (genre, score) ->
          val pct = (score.toFloat() / totalScore.toFloat()).coerceIn(0.08f, 1f)
          Column(modifier = Modifier.padding(vertical = 4.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text(
                text = genre,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = "${(pct * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = TextMutedDark
              )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
              progress = { pct },
              modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp)),
              color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
              trackColor = MaterialTheme.colorScheme.outlineVariant
            )
          }
        }

        if (tasteProfile.formatBreakdown.isNotEmpty()) {
          Spacer(modifier = Modifier.height(10.dp))
          val formatSummary = tasteProfile.formatBreakdown.joinToString("  ·  ") { (fmt, share) ->
            "$fmt $share%"
          }
          Text(
            text = formatSummary,
            style = MaterialTheme.typography.labelSmall,
            color = TextMutedDark
          )
        }
      }
    }
  }
}

@Composable
private fun TopMatchBlock(
  recommendation: MangaRecommendation,
  onOpenDetails: () -> Unit,
  onOpenReader: () -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp)
      .clip(RoundedCornerShape(14.dp))
      .background(MaterialTheme.colorScheme.surface)
      .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
      .clickable(onClick = onOpenDetails)
      .padding(14.dp)
      .testTag("top_match_card")
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier = Modifier
          .width(68.dp)
          .aspectRatio(MANGA_POSTER_ASPECT_RATIO)
          .clip(RoundedCornerShape(9.dp))
          .background(MaterialTheme.colorScheme.surfaceContainerLow)
      ) {
        MangaCoverImage(
          coverUrl = recommendation.coverUrl,
          coverDrawableName = recommendation.coverDrawableName,
          contentDescription = recommendation.title,
          fitMode = CoverFitMode.ADAPTIVE,
          modifier = Modifier.fillMaxSize()
        )
      }

      Spacer(modifier = Modifier.width(14.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "${recommendation.matchScorePercent}% match",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = recommendation.title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = buildString {
            append(String.format(Locale.US, "★ %.1f", recommendation.rating))
            if (recommendation.genres.isNotEmpty()) {
              append(" · ")
              append(recommendation.genres.take(2).joinToString(", "))
            }
          },
          style = MaterialTheme.typography.labelSmall,
          color = TextMutedDark,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }

    if (recommendation.matchReason.isNotBlank()) {
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = recommendation.matchReason,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
      )
    }

    Spacer(modifier = Modifier.height(12.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
    ) {
      OutlinedButton(
        onClick = onOpenDetails,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.heightIn(min = 48.dp)
      ) {
        Text(
          text = "Details",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
      Button(
        onClick = onOpenReader,
        colors = ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.primaryContainer,
          contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.heightIn(min = 48.dp)
      ) {
        Text(
          text = "Start Ch. 1",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold
        )
      }
    }
  }
}

@Composable
private fun RecommendationRow(
  recommendation: MangaRecommendation,
  onClick: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 11.dp)
      .testTag("rec_item_${recommendation.mangaId}"),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(
      modifier = Modifier
        .width(48.dp)
        .aspectRatio(MANGA_POSTER_ASPECT_RATIO)
        .clip(RoundedCornerShape(8.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      MangaCoverImage(
        coverUrl = recommendation.coverUrl,
        coverDrawableName = recommendation.coverDrawableName,
        contentDescription = recommendation.title,
        fitMode = CoverFitMode.ADAPTIVE,
        maxCropMismatch = 1.32f,
        modifier = Modifier.fillMaxSize()
      )
    }

    Spacer(modifier = Modifier.width(14.dp))

    Column(modifier = Modifier.weight(1f)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = recommendation.title,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onBackground,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "${recommendation.matchScorePercent}%",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary
        )
      }
      Spacer(modifier = Modifier.height(3.dp))
      Text(
        text = recommendation.matchReason,
        style = MaterialTheme.typography.bodySmall,
        color = TextMutedDark,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}
