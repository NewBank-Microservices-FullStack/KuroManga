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
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MangaEntity
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.TextMutedDark
import java.util.Locale

@Composable
fun MangaCard(
  manga: MangaEntity,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  badgeText: String? = null,
  showSourceBadge: Boolean = true
) {
  val coverShape = RoundedCornerShape(10.dp)
  val pillScrim = Color(0xB8111317)

  Column(
    modifier = modifier
      .clip(coverShape)
      .clickable(onClick = onClick)
      .padding(bottom = 2.dp)
      .testTag("manga_card_${manga.id}")
  ) {
    // Borderless cover poster
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .aspectRatio(MANGA_POSTER_ASPECT_RATIO)
        .clip(coverShape)
        .background(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
      MangaCoverImage(
        coverUrl = manga.coverUrl,
        coverDrawableName = manga.coverDrawableName,
        contentDescription = manga.title,
        fitMode = CoverFitMode.ADAPTIVE,
        modifier = Modifier.fillMaxSize()
      )

      // Minimal corner indicators (only shown when informative)
      val hasLeftBadge = manga.downloadedChaptersCount > 0 || (showSourceBadge && manga.sourceName != "LOCAL")
      val hasRightBadge = badgeText != null || manga.isFavorite
      if (hasLeftBadge || hasRightBadge) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(5.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          when {
            manga.downloadedChaptersCount > 0 -> {
              Row(
                modifier = Modifier
                  .clip(RoundedCornerShape(5.dp))
                  .background(pillScrim)
                  .padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(
                  imageVector = Icons.Rounded.DownloadDone,
                  contentDescription = "Downloaded offline",
                  tint = EmeraldGreen,
                  modifier = Modifier.size(10.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                  text = "${manga.downloadedChaptersCount}",
                  color = EmeraldGreen,
                  fontSize = 9.5.sp,
                  fontWeight = FontWeight.Medium,
                  lineHeight = 11.sp
                )
              }
            }
            showSourceBadge && manga.sourceName != "LOCAL" -> {
              Box(
                modifier = Modifier
                  .clip(RoundedCornerShape(5.dp))
                  .background(pillScrim)
                  .padding(horizontal = 5.dp, vertical = 2.dp)
              ) {
                Text(
                  text = KuroFilterCatalog.sourceCodeShort(manga.sourceName),
                  color = Color(0xFFE2E4EA),
                  fontSize = 9.sp,
                  fontWeight = FontWeight.Medium,
                  lineHeight = 11.sp,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }
            else -> Spacer(modifier = Modifier.width(1.dp))
          }

          if (badgeText != null) {
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(pillScrim)
                .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
              Text(
                text = badgeText,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 11.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
              )
            }
          } else if (manga.isFavorite) {
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(pillScrim)
                .padding(3.dp)
            ) {
              Icon(
                imageVector = Icons.Filled.Bookmark,
                contentDescription = "In library",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(11.dp)
              )
            }
          }
        }
      }

      // Subtle bottom reading progress hairline
      if (manga.lastReadChapterNum != null) {
        val progress = (manga.lastReadChapterNum / manga.totalChapters.coerceAtLeast(1)).coerceIn(0.04f, 1f)
        LinearProgressIndicator(
          progress = { progress },
          modifier = Modifier
            .fillMaxWidth()
            .height(2.5.dp)
            .align(Alignment.BottomCenter),
          color = MaterialTheme.colorScheme.primary,
          trackColor = Color.Black.copy(alpha = 0.45f)
        )
      }
    }

    Spacer(modifier = Modifier.height(6.dp))

    Text(
      text = manga.title,
      style = MaterialTheme.typography.bodySmall,
      fontSize = 12.sp,
      lineHeight = 16.sp,
      fontWeight = FontWeight.Medium,
      color = MaterialTheme.colorScheme.onBackground,
      minLines = 2,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 1.dp)
    )

    Spacer(modifier = Modifier.height(2.dp))

    val caption = when {
      manga.lastReadChapterNum != null ->
        "Ch. ${manga.lastReadChapterNum.toInt()} · p.${manga.lastReadPage}"
      manga.rating > 0f && manga.totalChapters > 0 ->
        String.format(Locale.US, "%.1f · %d ch", manga.rating, manga.totalChapters)
      manga.rating > 0f ->
        String.format(Locale.US, "%.1f · %s", manga.rating, KuroFilterCatalog.formatLabel(manga.comicType))
      manga.totalChapters > 0 ->
        "${manga.totalChapters} ch"
      else -> KuroFilterCatalog.formatLabel(manga.comicType)
    }

    Text(
      text = caption,
      style = MaterialTheme.typography.labelSmall,
      fontSize = 10.5.sp,
      color = if (manga.lastReadChapterNum != null) MaterialTheme.colorScheme.primary else TextMutedDark,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 1.dp)
    )
  }
}
