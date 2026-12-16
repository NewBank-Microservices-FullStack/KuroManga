package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NeonViolet

@Composable
fun MangaCard(
  manga: MangaEntity,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  badgeText: String? = null
) {
  Card(
    modifier = modifier
      .clip(RoundedCornerShape(12.dp))
      .clickable { onClick() }
      .testTag("manga_card_${manga.id}"),
    shape = RoundedCornerShape(12.dp),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surface
    ),
    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
  ) {
    Column {
      // Cover Image with badges
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(0.72f)
          .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
          .background(CookieSurfaceVariantDark)
      ) {
        MangaCoverImage(
          coverUrl = manga.coverUrl,
          coverDrawableName = manga.coverDrawableName,
          contentDescription = manga.title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize()
        )

        // Top badges: source/offline indicator or custom badge
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          if (manga.downloadedChaptersCount > 0) {
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(EmeraldGreen.copy(alpha = 0.9f))
                .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Default.DownloadDone,
                  contentDescription = "Offline Downloaded",
                  tint = Color.White,
                  modifier = Modifier.size(11.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                  text = "${manga.downloadedChaptersCount} Offline",
                  color = Color.White,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold
                )
              }
            }
          } else if (manga.sourceName != "LOCAL") {
            val (srcLabel, srcColor) = when (manga.sourceName.uppercase()) {
              "ASURA" -> "ASURA" to NeonViolet
              "WEEBCENTRAL" -> "WEEB" to ElectricCyan
              "MANGAPILL" -> "PILL" to EmeraldGreen
              "MANGAMELON" -> "MELON" to EmeraldGreen
              "MANGADEX" -> "DEX" to CookieGold
              else -> "WEB" to ElectricCyan
            }
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.78f))
                .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
              Text(
                text = srcLabel,
                color = srcColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black
              )
            }
          } else {
            Spacer(modifier = Modifier.width(1.dp))
          }

          if (badgeText != null) {
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(NeonViolet.copy(alpha = 0.95f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
              Text(
                text = badgeText,
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
              )
            }
          } else if (manga.isFavorite) {
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(CookieGold.copy(alpha = 0.95f))
                .padding(4.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Bookmark,
                contentDescription = "Bookmarked",
                tint = Color.Black,
                modifier = Modifier.size(12.dp)
              )
            }
          }
        }

        // Bottom gradient for cover rating
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.BottomCenter)
            .background(
              Brush.verticalGradient(
                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
              )
            )
            .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Default.Star,
                contentDescription = null,
                tint = CookieGold,
                modifier = Modifier.size(12.dp)
              )
              Spacer(modifier = Modifier.width(2.dp))
              Text(
                text = String.format("%.1f", manga.rating),
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
              )
            }
            Text(
              text = if (manga.totalChapters > 0) "${manga.totalChapters} Ch." else "Live",
              color = Color.White.copy(alpha = 0.8f),
              fontSize = 10.sp
            )
          }
        }
      }

      // Metadata section
      Column(
        modifier = Modifier.padding(8.dp)
      ) {
        val (typeFlag, typeName) = when (manga.comicType) {
          "MANHWA" -> "🇰🇷" to "MANHWA"
          "MANHUA" -> "🇨🇳" to "DONGHUA / MANHUA"
          else -> "🇯🇵" to "MANGA"
        }
        val typeColor = when (manga.comicType) {
          "MANHWA" -> NeonViolet
          "MANHUA" -> EmeraldGreen
          else -> CookieGold
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = "$typeFlag $typeName",
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = typeColor
          )
        }
        Spacer(modifier = Modifier.height(1.dp))

        Text(
          text = manga.title,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))

        val genreFirst = manga.genres.split(",").firstOrNull()?.trim() ?: "Manga"
        Text(
          text = "$genreFirst • ${manga.status}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )

        // Reading progress hint if in progress
        if (manga.lastReadChapterNum != null) {
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "Ch. ${manga.lastReadChapterNum.toInt()} • p.${manga.lastReadPage}",
            color = CookieGold,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
          )
        }
      }
    }
  }
}
