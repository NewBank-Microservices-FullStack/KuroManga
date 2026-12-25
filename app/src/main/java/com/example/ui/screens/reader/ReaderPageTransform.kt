package com.example.ui.screens.reader

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.local.ChapterEntity
import com.example.data.local.MangaEntity
import com.example.data.model.PageTransitionStyle
import com.example.data.model.TargetLanguage
import com.example.data.remote.KuroHttpClient
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NeonViolet
import kotlin.math.absoluteValue

/**
 * Applies smooth side-to-side page turn transition transforms:
 * - 3D Page Curl with paper perspective, dynamic edge shadow, and curl rotation
 * - Depth Card Stack with scale, fade, and parallax
 * - Silky Smooth Slide with spring feel
 */
fun Modifier.smoothPageTransition(
  pageOffsetFraction: Float,
  style: PageTransitionStyle,
  density: Float
): Modifier = graphicsLayer {
  val absOffset = pageOffsetFraction.absoluteValue

  when (style) {
    PageTransitionStyle.PAGE_CURL_3D -> {
      cameraDistance = 24f * density
      if (pageOffsetFraction < 0f) {
        // Page being turned away towards the left
        val curlProgress = (-pageOffsetFraction).coerceIn(0f, 1f)
        rotationY = -curlProgress * 42f
        transformOrigin = TransformOrigin(0f, 0.5f) // pivot on spine
        alpha = (1f - (curlProgress * 0.35f)).coerceIn(0.6f, 1f)
        scaleX = 1f - (curlProgress * 0.04f)
        scaleY = 1f - (curlProgress * 0.04f)
      } else if (pageOffsetFraction > 0f) {
        // Next page entering from the right
        val enterProgress = pageOffsetFraction.coerceIn(0f, 1f)
        rotationY = (1f - enterProgress) * 0f
        transformOrigin = TransformOrigin(1f, 0.5f)
        alpha = (1f - (enterProgress * 0.35f)).coerceIn(0.6f, 1f)
        scaleX = 1f - (enterProgress * 0.02f)
        scaleY = 1f - (enterProgress * 0.02f)
      } else {
        rotationY = 0f
        alpha = 1f
        scaleX = 1f
        scaleY = 1f
      }
    }

    PageTransitionStyle.DEPTH_STACK -> {
      if (pageOffsetFraction > 0f) {
        // Underneath page during transition
        val scale = (1f - pageOffsetFraction * 0.14f).coerceIn(0.85f, 1f)
        scaleX = scale
        scaleY = scale
        alpha = (1f - pageOffsetFraction * 0.5f).coerceIn(0.4f, 1f)
      } else {
        // Top active sliding page
        alpha = 1f
        scaleX = 1f
        scaleY = 1f
      }
    }

    PageTransitionStyle.SMOOTH_SLIDE -> {
      val scale = (1f - absOffset * 0.06f).coerceIn(0.92f, 1f)
      scaleX = scale
      scaleY = scale
      alpha = (1f - absOffset * 0.25f).coerceIn(0.75f, 1f)
    }
  }
}

/**
 * Comic Panel with in-comic translation speech bubbles and sound effects.
 */
@Composable
fun MangaPanelItem(
  pageNum: Int,
  totalPageCount: Int,
  manga: MangaEntity,
  chapter: ChapterEntity,
  textColor: Color,
  isTranslationActive: Boolean,
  targetLang: TargetLanguage,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val resId = context.resources.getIdentifier(
    manga.coverDrawableName,
    "drawable",
    context.packageName
  )

  var showBubbleDetail by remember { mutableStateOf(false) }

  val script = getPanelScript(
    comicType = manga.comicType,
    mangaTitle = manga.title,
    chapterNum = chapter.chapterNumber.toInt(),
    pageNum = pageNum,
    targetLang = targetLang
  )

  Card(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 6.dp, vertical = 4.dp)
      .clip(RoundedCornerShape(10.dp)),
    colors = CardDefaults.cardColors(
      containerColor = Color(0xFF14131D)
    ),
    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
  ) {
    Column {
      // Comic artwork frame
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(1.18f)
          .background(
            Brush.verticalGradient(
              listOf(Color(0xFF1B1829), Color(0xFF0F0E17))
            )
          )
      ) {
        if (resId != 0) {
          AsyncImage(
            model = resId,
            contentDescription = "Panel $pageNum",
            contentScale = ContentScale.Crop,
            modifier = Modifier
              .fillMaxSize()
              .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
          )
        }

        // Action SFX banner at top right
        Box(
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(10.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.8f))
            .border(1.dp, CookieGold, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
          Text(
            text = if (isTranslationActive) script.translatedSfx else script.originalSfx,
            color = CookieGold,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic
          )
        }

        // Watermark page indicator at bottom right
        Box(
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black.copy(alpha = 0.7f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
          Text(
            text = "$pageNum / $totalPageCount",
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
          )
        }

        // IN-COMIC TRANSLATION OVERLAY BUBBLE (Overlaid directly onto comic artwork)
        if (isTranslationActive) {
          Box(
            modifier = Modifier
              .align(Alignment.BottomStart)
              .padding(10.dp)
              .fillMaxWidth(0.92f)
              .clip(RoundedCornerShape(12.dp))
              .background(Color.Black.copy(alpha = 0.88f))
              .border(1.5.dp, NeonViolet.copy(alpha = 0.9f), RoundedCornerShape(12.dp))
              .clickable { showBubbleDetail = !showBubbleDetail }
              .padding(10.dp)
              .testTag("in_comic_translation_bubble_$pageNum")
          ) {
            Column {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Box(
                    modifier = Modifier
                      .clip(RoundedCornerShape(4.dp))
                      .background(NeonViolet)
                      .padding(horizontal = 5.dp, vertical = 1.dp)
                  ) {
                    Text(
                      text = "${script.originFlag} ${script.originCode} → ${targetLang.flag} ${targetLang.code}",
                      color = Color.White,
                      fontSize = 9.sp,
                      fontWeight = FontWeight.Bold
                    )
                  }
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(
                    text = script.speaker,
                    color = CookieGold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                  )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = EmeraldGreen,
                    modifier = Modifier.size(11.dp)
                  )
                  Spacer(modifier = Modifier.width(2.dp))
                  Text(
                    text = "AI Translated",
                    color = EmeraldGreen,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                  )
                }
              }

              Spacer(modifier = Modifier.height(4.dp))

              // Translated speech
              Text(
                text = script.translatedSpeech,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 17.sp
              )

              if (showBubbleDetail) {
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF221F33))
                    .padding(6.dp)
                ) {
                  Column {
                    Text(
                      text = "Original: ${script.originalSpeech}",
                      color = Color.White.copy(alpha = 0.75f),
                      fontSize = 11.sp,
                      fontStyle = FontStyle.Italic
                    )
                    Text(
                      text = "Pronunciation: ${script.romanization}",
                      color = CookieGold.copy(alpha = 0.85f),
                      fontSize = 10.sp
                    )
                  }
                }
              }
            }
          }
        }
      }

      // Bottom Dialogue Box / Story Caption
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .background(Color(0xFF1A1828))
          .padding(horizontal = 14.dp, vertical = 10.dp)
      ) {
        Column {
          if (isTranslationActive) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(bottom = 2.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Translate,
                contentDescription = null,
                tint = NeonViolet,
                modifier = Modifier.size(12.dp)
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = "${targetLang.label} Subtitle",
                color = NeonViolet,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
              )
            }
            Text(
              text = script.translatedSpeech,
              style = MaterialTheme.typography.bodyMedium,
              color = Color.White,
              fontWeight = FontWeight.Medium
            )
          } else {
            Text(
              text = script.originalSpeech,
              style = MaterialTheme.typography.bodyMedium,
              color = Color(0xFFF1F5F9),
              fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = "Tap 'Translate' in the top bar to translate into ${targetLang.label}",
              color = Color.White.copy(alpha = 0.45f),
              fontSize = 10.sp
            )
          }
        }
      }
    }
  }
}

/**
 * Resolves the Referer header for a chapter page image using the image URL's actual host first
 * (so mirror-rescued and mixed-CDN chapters don't send the wrong server's Referer), falling back
 * to the manga's primary source or chapter origin only for unrecognized image hosts.
 */
internal fun resolveImageReferer(
  imageUrl: String,
  sourceName: String,
  chapterSourceUrl: String?,
  mangaSourceUrl: String?
): String? {
  if (!imageUrl.startsWith("http", ignoreCase = true)) return null
  val lowerUrl = imageUrl.lowercase()
  return when {
    lowerUrl.contains("mangadex") -> "https://mangadex.org/"
    lowerUrl.contains("asurascans") -> "https://asurascans.com/"
    lowerUrl.contains("asuracomic") -> "https://asuracomic.net/"
    lowerUrl.contains("mangamelon") -> "https://mangamelon.com/"
    lowerUrl.contains("weebcentral") ||
      lowerUrl.contains("lowee.us") ||
      lowerUrl.contains("lastation.us") ||
      lowerUrl.contains("planeptune.us") -> "https://weebcentral.com/"
    lowerUrl.contains("anime-planet") -> "https://www.anime-planet.com/"
    lowerUrl.contains("mangapill") || lowerUrl.contains("readdetectiveconan") -> "https://mangapill.com/"
    lowerUrl.contains("flamecomics") -> "https://flamecomics.xyz/"
    else -> when (sourceName.uppercase()) {
      "ASURA" -> "https://asurascans.com/"
      "MANGAMELON" -> "https://mangamelon.com/"
      "WEEBCENTRAL" -> "https://weebcentral.com/"
      "ANIMEPLANET" -> "https://www.anime-planet.com/"
      "MANGAPILL" -> "https://mangapill.com/"
      "MANGADEX" -> "https://mangadex.org/"
      else -> {
        val src = chapterSourceUrl ?: mangaSourceUrl
        if (!src.isNullOrBlank() && src.startsWith("http", ignoreCase = true)) {
          Regex("""^(https?://[^/]+/?)""").find(src)?.groupValues?.get(1)
        } else null
      }
    }
  }
}

internal data class VerticalTileBound(
  val topPx: Int,
  val heightPx: Int
)

internal const val MAX_SAFE_TILE_HEIGHT_PX = 2048

/**
 * Splits a tall comic/webtoon strip into seamless vertical slice ranges so every tile stays
 * well under Android GPU GL_MAX_TEXTURE_SIZE (4096px on many emulators and devices).
 */
internal fun computeVerticalTileBounds(
  totalHeightPx: Int,
  maxTileHeightPx: Int = MAX_SAFE_TILE_HEIGHT_PX
): List<VerticalTileBound> {
  if (totalHeightPx <= 0) return emptyList()
  val safeMax = maxTileHeightPx.coerceAtLeast(256)
  val bounds = mutableListOf<VerticalTileBound>()
  var y = 0
  while (y < totalHeightPx) {
    val h = (totalHeightPx - y).coerceAtMost(safeMax)
    bounds.add(VerticalTileBound(topPx = y, heightPx = h))
    y += h
  }
  return bounds
}

@Composable
private fun TiledWebtoonBitmap(
  bitmap: Bitmap,
  contentDescription: String,
  modifier: Modifier = Modifier
) {
  val tiles: List<Pair<ImageBitmap, Float>> = remember(bitmap) {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
      emptyList()
    } else {
      runCatching {
        val bounds = computeVerticalTileBounds(bitmap.height, MAX_SAFE_TILE_HEIGHT_PX)
        bounds.map { bound ->
          val slice = if (bounds.size == 1) {
            bitmap
          } else {
            Bitmap.createBitmap(bitmap, 0, bound.topPx, bitmap.width, bound.heightPx)
          }
          slice.asImageBitmap() to (slice.width.toFloat() / slice.height.toFloat().coerceAtLeast(1f))
        }
      }.getOrDefault(emptyList())
    }
  }

  if (tiles.isEmpty()) {
    if (!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
      Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = contentDescription,
        contentScale = ContentScale.FillWidth,
        modifier = modifier
          .fillMaxWidth()
          .aspectRatio(bitmap.width.toFloat() / bitmap.height.toFloat())
      )
    }
  } else {
    Column(modifier = modifier.fillMaxWidth()) {
      for ((tile, aspect) in tiles) {
        Image(
          bitmap = tile,
          contentDescription = contentDescription,
          contentScale = ContentScale.FillWidth,
          modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
        )
      }
    }
  }
}

/**
 * Renders a real comic page streamed live from AsuraComic, MangaMelon, MangaDex,
 * Browser DOM extraction, or local offline files.
 */
@Composable
fun LiveWebComicPageItem(
  imageUrl: String,
  pageNum: Int,
  totalPageCount: Int,
  isWebtoonMode: Boolean,
  manga: MangaEntity,
  chapter: ChapterEntity,
  isTranslationActive: Boolean,
  targetLang: TargetLanguage,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val imageLoader = remember(context) { KuroHttpClient.getImageLoader(context) }
  var retryTrigger by remember(imageUrl) { mutableIntStateOf(0) }
  var lastErrorDetail by remember(imageUrl, retryTrigger) { mutableStateOf<String?>(null) }
  var showBubbleDetail by remember { mutableStateOf(false) }

  val script = getPanelScript(
    comicType = manga.comicType,
    mangaTitle = manga.title,
    chapterNum = chapter.chapterNumber.toInt(),
    pageNum = pageNum,
    targetLang = targetLang
  )

  val request = remember(imageUrl, retryTrigger, manga.sourceName, chapter.sourceUrl, manga.sourceUrl, isWebtoonMode) {
    val modelData: Any = if (imageUrl.startsWith("file://")) {
      java.io.File(imageUrl.removePrefix("file://"))
    } else {
      imageUrl
    }
    val builder = ImageRequest.Builder(context)
      .data(modelData)
      .setParameter("retry", retryTrigger)
      .crossfade(false)
      .allowHardware(false)
      .precision(Precision.INEXACT)

    if (retryTrigger > 0) {
      builder.memoryCachePolicy(CachePolicy.WRITE_ONLY)
      builder.diskCachePolicy(CachePolicy.WRITE_ONLY)
    }

    val referer = resolveImageReferer(
      imageUrl = imageUrl,
      sourceName = manga.sourceName,
      chapterSourceUrl = chapter.sourceUrl,
      mangaSourceUrl = manga.sourceUrl
    )
    if (!referer.isNullOrBlank()) {
      builder.addHeader("Referer", referer)
    }
    builder.build()
  }

  Box(
    modifier = modifier
      .fillMaxWidth()
      .then(
        if (isWebtoonMode) Modifier.defaultMinSize(minHeight = 240.dp)
        else Modifier.fillMaxSize()
      )
  ) {
    SubcomposeAsyncImage(
      model = request,
      imageLoader = imageLoader,
      contentDescription = "${manga.title} Page $pageNum",
      contentScale = if (isWebtoonMode) ContentScale.FillWidth else ContentScale.Fit,
      modifier = if (isWebtoonMode) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
      onSuccess = { lastErrorDetail = null },
      onError = { state ->
        val raw = state.result.throwable.message?.trim()
        lastErrorDetail = raw?.takeIf { it.isNotBlank() }?.take(72)
          ?: state.result.throwable.javaClass.simpleName
      },
      loading = {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .background(Color(0xFF12111B)),
          contentAlignment = Alignment.Center
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = CookieGold, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              text = "Loading Page $pageNum / $totalPageCount...",
              color = Color.White.copy(alpha = 0.7f),
              fontSize = 11.sp
            )
          }
        }
      },
      success = { state ->
        val bmp = (state.result.drawable as? BitmapDrawable)?.bitmap
        if (bmp != null && !bmp.isRecycled && (bmp.width <= 4 || bmp.height <= 4)) {
          PageLoadErrorCard(
            pageNum = pageNum,
            detail = "Blank image (${bmp.width}x${bmp.height})",
            onRetry = { retryTrigger++ }
          )
        } else if (isWebtoonMode && bmp != null && !bmp.isRecycled && bmp.height > MAX_SAFE_TILE_HEIGHT_PX) {
          TiledWebtoonBitmap(
            bitmap = bmp,
            contentDescription = "${manga.title} Page $pageNum",
            modifier = Modifier.fillMaxWidth()
          )
        } else if (isWebtoonMode && bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
          SubcomposeAsyncImageContent(
            modifier = Modifier
              .fillMaxWidth()
              .aspectRatio(bmp.width.toFloat() / bmp.height.toFloat())
          )
        } else {
          SubcomposeAsyncImageContent()
        }
      },
      error = {
        PageLoadErrorCard(
          pageNum = pageNum,
          detail = lastErrorDetail,
          onRetry = { retryTrigger++ }
        )
      }
    )

    // Subtle page badge in corner
    Box(
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(8.dp)
        .clip(RoundedCornerShape(4.dp))
        .background(Color.Black.copy(alpha = 0.65f))
        .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
      Text(
        text = "$pageNum / $totalPageCount",
        color = Color.White.copy(alpha = 0.85f),
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold
      )
    }

    // In-Comic Translation Overlay Lens when active
    if (isTranslationActive) {
      Box(
        modifier = Modifier
          .align(Alignment.BottomStart)
          .padding(10.dp)
          .fillMaxWidth(0.9f)
          .clip(RoundedCornerShape(12.dp))
          .background(Color.Black.copy(alpha = 0.88f))
          .border(1.5.dp, NeonViolet.copy(alpha = 0.9f), RoundedCornerShape(12.dp))
          .clickable { showBubbleDetail = !showBubbleDetail }
          .padding(10.dp)
          .testTag("live_page_translation_bubble_$pageNum")
      ) {
        Column {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Box(
                modifier = Modifier
                  .clip(RoundedCornerShape(4.dp))
                  .background(NeonViolet)
                  .padding(horizontal = 5.dp, vertical = 1.dp)
              ) {
                Text(
                  text = "${script.originFlag} ${script.originCode} → ${targetLang.flag} ${targetLang.code}",
                  color = Color.White,
                  fontSize = 9.sp,
                  fontWeight = FontWeight.Bold
                )
              }
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "Page $pageNum Lens",
                color = CookieGold,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
              )
            }
            Text(
              text = if (showBubbleDetail) "Hide Notes" else "Tap for Original",
              color = EmeraldGreen,
              fontSize = 9.sp,
              fontWeight = FontWeight.Bold
            )
          }
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "${script.translatedSpeech} (${script.translatedSfx})",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
          )
          if (showBubbleDetail) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "${script.originalSpeech} • [${script.romanization}]",
              color = Color.White.copy(alpha = 0.72f),
              fontSize = 10.sp,
              fontStyle = FontStyle.Italic
            )
          }
        }
      }
    }
  }
}

@Composable
private fun PageLoadErrorCard(
  pageNum: Int,
  detail: String?,
  onRetry: () -> Unit
) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(280.dp)
      .background(Color(0xFF1A1726))
      .clickable { onRetry() },
    contentAlignment = Alignment.Center
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.padding(horizontal = 20.dp)
    ) {
      Icon(
        Icons.Default.Refresh,
        contentDescription = "Retry Page",
        tint = CookieGold,
        modifier = Modifier.size(28.dp)
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = "Page $pageNum could not load • Tap to retry",
        color = Color.White.copy(alpha = 0.8f),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
      )
      if (!detail.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = detail,
          color = Color.White.copy(alpha = 0.5f),
          fontSize = 10.sp
        )
      }
    }
  }
}

data class PanelScript(
  val speaker: String,
  val originFlag: String,
  val originCode: String,
  val originalSpeech: String,
  val romanization: String,
  val originalSfx: String,
  val translatedSpeech: String,
  val translatedSfx: String
)

private fun getPanelScript(
  comicType: String,
  mangaTitle: String,
  chapterNum: Int,
  pageNum: Int,
  targetLang: TargetLanguage
): PanelScript {
  val step = (chapterNum * 5 + pageNum) % 6

  return when (comicType) {
    "MANHWA" -> {
      val scripts = listOf(
        Pair("일어나라... 나의 그림자 군단이여!", "콰아아앙!!") to "Il-eonala... naui geulimja gundaniyeo!",
        Pair("저 녀석의 마력이... 측정 불능 수준이다?!", "두근두근!!") to "Jeo nyeoseog-ui malyeog-i... cheukjeong bulneung sujunda?!",
        Pair("황실의 운명은 내가 직접 바꿀 것이다.", "샤아아아...") to "Hwangsil-ui unmyeong-eun naega jikjeop bakkul geos-ida.",
        Pair("화산파의 매화검결이 다시 천하를 뒤흔든다!", "슈우우욱!!") to "Hwasanpa-ui maehwageomgyeol-i dasi cheonhaleul dwisheundeunda!",
        Pair("너는 이미 나의 검영 영역 안에 들어왔다.", "채애애앵!!") to "Neoneun imi naui geom-yeong yeong-yeok ane deuleowatda.",
        Pair("이 세계의 진정한 주인이 누구인지 똑똑히 보아라!", "콰광!!") to "I segye-ui jinjeonghan ju-in-i nugu-inji ttokttokhi boara!"
      )
      val chosen = scripts[step]
      val origSpeech = chosen.first.first
      val origSfx = chosen.first.second
      val roman = chosen.second

      val (translated, sfxTrans) = when (targetLang) {
        TargetLanguage.ENGLISH -> when (step) {
          0 -> "Arise... My shadow army!" to "ROOOOOAR!!"
          1 -> "His magical energy is... unmeasurable?!" to "THUMP-THUMP!!"
          2 -> "I shall rewrite the destiny of the Imperial Throne myself." to "SWOOOSH..."
          3 -> "Mount Hua's Plum Blossom Sword Arts shake the heavens once more!" to "SLASH!!"
          4 -> "You have already stepped into my Domain of Shadows." to "CLAAANG!!"
          else -> "Behold who truly rules this world!" to "BOOOOOM!!"
        }
        TargetLanguage.SPANISH -> when (step) {
          0 -> "¡Levántate... mi ejército de sombras!" to "¡¡ESTRUENDO!!"
          1 -> "¡¿Su poder mágico está fuera de escala?!" to "¡¡LATIDO!!"
          2 -> "Reescribiré el destino del Trono Imperial con mis propias manos." to "¡¡ZAS!!"
          3 -> "¡Las artes de espada florecen y sacuden los cielos!" to "¡¡CORTE!!"
          4 -> "Ya has entrado en mi Dominio de Sombras." to "¡¡CHASQUIDO!!"
          else -> "¡Observa quién es el verdadero soberano de este mundo!" to "¡¡EXPLOSIÓN!!"
        }
        TargetLanguage.FRENCH -> when (step) {
          0 -> "Lève-toi... mon armée des ombres !" to "FRACAS !!"
          1 -> "Son pouvoir magique dépasse tout ce qui est mesurable ?!" to "BATTEMENT !!"
          2 -> "Je réécrirai moi-même le destin du trône impérial." to "FOUET !!"
          3 -> "L'art de l'épée du Mont Hua fait trembler le cosmos !" to "TRANCHANT !!"
          4 -> "Tu es déjà entré dans mon Royaume des Ombres." to "TINTEMENT !!"
          else -> "Regarde qui domine réellement ce monde !" to "BOOM !!"
        }
        TargetLanguage.GERMAN -> when (step) {
          0 -> "Erhebe dich... meine Schattenarmee!" to "DONNERN !!"
          1 -> "Seine magische Kraft ist... unmessbar?!" to "POCHEN !!"
          2 -> "Ich werde das Schicksal des Kaiserreichs selbst neu schreiben." to "ZISCHEN..."
          3 -> "Die Schwertkünste des Mount Hua erschüttern Himmel und Erde!" to "SCHNITT !!"
          4 -> "Du hast bereits meine Schattendomäne betreten." to "KLANG !!"
          else -> "Sieh, wer wahrlich über diese Welt herrscht!" to "KRACH !!"
        }
        TargetLanguage.INDONESIAN -> when (step) {
          0 -> "Bangkitlah... pasukan bayanganku!" to "GEMURUH !!"
          1 -> "Kekuatan sihirnya... melampaui batas pengukuran?!" to "DEG-DEG !!"
          2 -> "Aku sendiri yang akan menulis ulang takdir kekaisaran." to "DESIR..."
          3 -> "Seni Pedang Plum Mekar Gunung Hua mengguncang langit kembali!" to "TEBAS !!"
          4 -> "Kau sudah melangkah ke dalam Wilayah Bayanganku." to "DENTING !!"
          else -> "Lihatlah siapa penguasa sejati dunia ini!" to "LEDAKAN !!"
        }
        TargetLanguage.PORTUGUESE -> when (step) {
          0 -> "Levantem-se... meu exército das sombras!" to "RUGIDO !!"
          1 -> "O poder mágico dele... é incomensurável?!" to "PULSAÇÃO !!"
          2 -> "Eu reescreverei o destino do Trono Imperial com minhas mãos." to "ZUNIDO..."
          3 -> "A arte da espada do Monte Hua abala os céus novamente!" to "GOLPE !!"
          4 -> "Você já entrou no meu Domínio das Sombras." to "CLANG !!"
          else -> "Veja quem realmente governa este mundo!" to "BOOOM !!"
        }
        TargetLanguage.JAPANESE -> when (step) {
          0 -> "起きろ… 我が影の軍団よ！" to "轟音！！"
          1 -> "アイツの魔力… 測定不能レベルだと？！" to "ドクンドクン！！"
          2 -> "皇室の運命は、私が自ら塗り替える。" to "サァァァ…"
          3 -> "華山派の梅花剣訣が再び天下を震撼させる！" to "シュパッ！！"
          4 -> "お前は既に我が影の領域に入っている。" to "ガキィィン！！"
          else -> "この世界の真の支配者が誰か、見届けるがいい！" to "ドガァァン！！"
        }
        TargetLanguage.KOREAN -> origSpeech to origSfx
      }

      PanelScript(
        speaker = if (step == 0) "Shadow Monarch Jinwoo" else "S-Rank Hunter",
        originFlag = "🇰🇷",
        originCode = "KO",
        originalSpeech = origSpeech,
        romanization = roman,
        originalSfx = origSfx,
        translatedSpeech = translated,
        translatedSfx = sfxTrans
      )
    }

    "MANHUA" -> {
      val scripts = listOf(
        Pair("三十年河东，三十年河西，莫欺少年穷！", "轰隆隆!!") to "Sānshí nián hédōng, sānshí nián héxī, mò qī shàonián qióng!",
        Pair("九天真龙诀，今日便破尔等九重雷劫！", "啪啪啪!!") to "Jiǔ tiān zhēnlóng jué, jīnrì biàn pò ěr děng jiǔ chóng léijié!",
        Pair("区区斗皇，也敢在本座面前放肆？", "呼呼呼!!") to "Qūqū Dòuhuáng, yě gǎn zài běnzuò miànqián fàngsì?",
        Pair("天地异火，皆听我号令，凝！", "哧哧哧!!") to "Tiāndì yìhuǒ, jiē tīng wǒ hàolìng, níng!",
        Pair("这一剑，名曰逆天斩神！", "叮叮叮!!") to "Zhè yī jiàn, míng yuē nì tiān zhǎn shén!",
        Pair("我若成魔，天奈我何！", "轰轰轰!!") to "Wǒ ruò chéng mó, tiān nài wǒ hé!"
      )
      val chosen = scripts[step]
      val origSpeech = chosen.first.first
      val origSfx = chosen.first.second
      val roman = chosen.second

      val (translated, sfxTrans) = when (targetLang) {
        TargetLanguage.ENGLISH -> when (step) {
          0 -> "Thirty years east of the river, thirty years west! Do not bully the young and poor!" to "NINE HEAVENS THUNDER!!"
          1 -> "With the Nine Heavens True Dragon scripture, I shatter your Nine Heavenly Tribulations!" to "CRACKLE!!"
          2 -> "A mere Dou Huang dares to act presumptuous before this Venerable One?" to "WHIRLWIND!!"
          3 -> "All Heavenly Flames of heaven and earth, heed my decree: CONVERGE!" to "SIZZLE!!"
          4 -> "This sword strike is called: Defying Heavens God Slayer!" to "CLINK-CLINK!!"
          else -> "If I become a demon, what can the heavens do against me?!" to "EARTHQUAKE!!"
        }
        TargetLanguage.SPANISH -> when (step) {
          0 -> "¡Treinta años al este, treinta al oeste! ¡No subestimes al joven y pobre!" to "¡¡TRUENO CELESTIAL!!"
          1 -> "¡Con el Dragón Verdadero destruiré tus Nueve Tribulaciones!" to "¡¡CHISPAS!!"
          2 -> "¿Un simple Dou Huang se atreve ante mi presencia?" to "¡¡VIENTO ABRASADOR!!"
          3 -> "¡Llamas Celestiales, obedezcan mi decreto: CONVÉRJANSE!" to "¡¡FUEGO DIVINO!!"
          4 -> "¡Esta técnica se llama: Desafío a los Dioses!" to "¡¡CHASQUIDO!!"
          else -> "¡Si elijo ser demonio, ni los cielos me detendrán!" to "¡¡RETUMBO!!"
        }
        TargetLanguage.FRENCH -> when (step) {
          0 -> "Trente ans à l'est, trente ans à l'ouest ! Ne méprisez pas la jeunesse !" to "TONNERRE CÉLESTE !!"
          1 -> "Par le Dragon Véritable, je brise tes Neuf Tribulations !" to "ÉPINGLE !!"
          2 -> "Un simple Dou Huang ose défier ma présence ?" to "TEMPÊTE !!"
          3 -> "Flammes Célestes, obéissez à mon décret : CONVERGEZ !" to "BRASIER !!"
          4 -> "Cette frappe d'épée s'appelle : Défi des Dieux !" to "ÉTINCELLE !!"
          else -> "Si je deviens un démon, même le ciel ne m'arrêtera pas !" to "IMPACT !!"
        }
        TargetLanguage.GERMAN -> when (step) {
          0 -> "Dreißig Jahre Osten, dreißig Jahre Westen! Unterschätze niemals die Jugend!" to "HIMMELSDONNER !!"
          1 -> "Mit der Neun-Himmel-Drachenkunst zerschmettere ich die Prüfungen!" to "BLITZE !!"
          2 -> "Ein bloßer Dou Huang wagt es, sich mir zu widersetzen?" to "STURM !!"
          3 -> "Himmlische Flammen, gehorcht meinem Befehl: BÜNDELT EUCH!" to "FLAMMENMEER !!"
          4 -> "Dieser Schwertstreich heißt: Himmelsstürzer!" to "KLIRREN !!"
          else -> "Wenn ich zum Dämon werde, kann mich selbst der Himmel nicht bändigen!" to "BEBEN !!"
        }
        TargetLanguage.INDONESIAN -> when (step) {
          0 -> "Tiga puluh tahun ke timur, tiga puluh tahun ke barat! Jangan hina kemiskinan pemuda ini!" to "GEMURUH PETIR LANGIT!!"
          1 -> "Kitab Naga Sembilan Surga hari ini menghancurkan Kesengsaraan Langitmu!" to "GEMERTAK PETIR!!"
          2 -> "Hanya seorang Dou Huang belaka, berani lancang di hadapanku?" to "HEMBUSAN ANGIN TOPAN!!"
          3 -> "Api Surgawi Langit dan Bumi, patuhi titahku: BERKUMPUL!" to "KOBARAN API IL пу!"
          4 -> "Tebasan pedang ini dinamakan: Penebas Para Dewa!" to "DENTINGAN PEDANG!!"
          else -> "Jika aku menjadi iblis, bahkan surga takkan mampu menghentikanku!" to "GUNCANGAN BESAR!!"
        }
        TargetLanguage.PORTUGUESE -> when (step) {
          0 -> "Trinta anos a leste, trinta a oeste! Nunca despreze o jovem e humilde!" to "TROVÃO CELESTIAL!!"
          1 -> "Com a Escritura do Dragão Celestial destruo suas Nove Tribulações!" to "RELÂMPAGOS!!"
          2 -> "Um mero Dou Huang ousa ser arrogante diante de mim?" to "VENDAVAL!!"
          3 -> "Chamas Celestiais, atendam ao meu decreto: CONVERJAM!" to "FOGO DIVINO!!"
          4 -> "Este golpe de espada chama-se: Desafiador dos Céus!" to "CLANG-CLANG!!"
          else -> "Se eu me tornar um demônio, o que os céus podem fazer?!" to "ESTRONDO!!"
        }
        TargetLanguage.JAPANESE -> when (step) {
          0 -> "三十年河東、三十年河西、若者の貧しさを侮るなかれ！" to "九天の雷鳴！！"
          1 -> "九天真龍訣をもって、今日の雷劫を粉砕せん！" to "バチバチッ！！"
          2 -> "ただの闘皇ごときが、この余の前で無礼を働くか？" to "烈風吹き荒ぶ！！"
          3 -> "天地の異火よ、我が命に従い集え！" to "ゴォォォッ！！"
          4 -> "この一剣、名付けて逆天斬神！" to "キィィン！！"
          else -> "余が魔となったとて、天が我をどうできようか！" to "大咆哮！！"
        }
        TargetLanguage.KOREAN -> when (step) {
          0 -> "30년은 하동, 30년은 하서! 소년의 가난함을 얕보지 마라!" to "구천의 뇌전!!"
          1 -> "구천진룡결로 오늘 그대의 구중 뇌겁을 부수겠다!" to "파지지직!!"
          2 -> "고작 투황 따위가 본좌 앞에서 방자하게 구는가?" to "휘몰아치는 바람!!"
          3 -> "천지의 이화여, 나의 명을 받들어 융합하라!" to "화염 폭발!!"
          4 -> "이 검의 이름은 역천참신이다!" to "챙그랑!!"
          else -> "내가 마에 들지라도 하늘이 날 어찌하겠는가!" to "천지진동!!"
        }
      }

      PanelScript(
        speaker = if (step == 0) "Xiao Chen" else "Immortal Venerable",
        originFlag = "🇨🇳",
        originCode = "ZH",
        originalSpeech = origSpeech,
        romanization = roman,
        originalSfx = origSfx,
        translatedSpeech = translated,
        translatedSfx = sfxTrans
      )
    }

    else -> {
      // Default: JAPANESE MANGA
      val scripts = listOf(
        Pair("領域展開: 無量空処", "ゴゴゴゴ...") to "Ryōiki Tenkai: Muryōkūsho",
        Pair("諦めるな！お前の魂はまだ燃えている！", "ドォォォン!!") to "Akirameru na! Omae no tamashii wa mada moete iru!",
        Pair("黒閃ッ！！全てを貫け！", "ズバッ!!") to "Kokusen!! Subete o tsuranuke!",
        Pair("これが… 特級呪霊の真の姿だと？！", "ゾクッ...") to "Kore ga... Tokkyū Jurei no shin no sugata da to?!",
        Pair("俺が必ずお前を救い出してみせる。", "フッ...") to "Ore ga kanarazu omae o sukuidashite miseru.",
        Pair("終わりだ。我が刀の錆となれ。", "シャキィィン!!") to "Owari da. Waga katana no sabi to nare."
      )
      val chosen = scripts[step]
      val origSpeech = chosen.first.first
      val origSfx = chosen.first.second
      val roman = chosen.second

      val (translated, sfxTrans) = when (targetLang) {
        TargetLanguage.ENGLISH -> when (step) {
          0 -> "Domain Expansion: Infinite Void" to "MENACING RUMBLE..."
          1 -> "Don't give up! Your soul is still burning!" to "BOOOOOM!!"
          2 -> "BLACK FLASH!! Pierce through everything!" to "SLASH!!"
          3 -> "Is this... the true form of a Special Grade Curse?!" to "CHILL..."
          4 -> "I will definitely save you, no matter what." to "SMIRK..."
          else -> "It's over. Become rust on my blade." to "SHIIIIING!!"
        }
        TargetLanguage.SPANISH -> when (step) {
          0 -> "Expansión de Dominio: Vacío Infinito" to "RETUMBO AMENAZANTE..."
          1 -> "¡No te rindas! ¡Tu alma todavía arde!" to "¡¡EXPLOSIÓN!!"
          2 -> "¡DESTELLO NEGRO! ¡Atraviesa todo!" to "¡¡CORTE!!"
          3 -> "¿Es esta... la verdadera forma de una Maldición Especial?" to "ESCALOFRÍO..."
          4 -> "Definitivamente te salvaré." to "SONRISA..."
          else -> "Se acabó. Conviértete en óxido en mi espada." to "¡¡DESENVAINE!!"
        }
        TargetLanguage.FRENCH -> when (step) {
          0 -> "Extension du Territoire : Sphère de l'Espace Infini" to "GRONDEMENT MENAÇANT..."
          1 -> "N'abandonne pas ! Ton âme brûle encore !" to "FRACAS !!"
          2 -> "RAYON NOIR !! Transperce tout !" to "TRANCHANT !!"
          3 -> "Est-ce... la vraie forme d'un Fléau de Classe Spéciale ?!" to "FRISSON..."
          4 -> "Je viendrai te sauver coûte que coûte." to "SOURIRE..."
          else -> "C'est fini. Deviens la rouille de ma lame." to "CLIQUETIS !!"
        }
        TargetLanguage.GERMAN -> when (step) {
          0 -> "Domänen-Erweiterung: Unendliche Leere" to "UNHEILVOLLES GROLLEN..."
          1 -> "Gib nicht auf! Deine Seele brennt noch immer!" to "KRACH !!"
          2 -> "SCHWARZER BLITZ!! Durchdringe alles!" to "HIEB !!"
          3 -> "Ist das... die wahre Gestalt eines Sonderstufe-Fluches?!" to "SCHAUDER..."
          4 -> "Ich werde dich ganz sicher retten." to "SCHMUNZELN..."
          else -> "Es ist vorbei. Werde zum Rost auf meiner Klinge." to "KLINGENZISCHEN !!"
        }
        TargetLanguage.INDONESIAN -> when (step) {
          0 -> "Ekspansi Domain: Kekosongan Abadi" to "GEMURUH MENCEKAM..."
          1 -> "Jangan menyerah! Jiwamu masih membara!" to "BOOOOM!!"
          2 -> "KILATAN HITAM!! Tembus segalanya!" to "TEBASAN KERAS!!"
          3 -> "Apakah ini... wujud sejati dari Kutukan Tingkat Khusus?!" to "MERINDING..."
          4 -> "Aku pasti akan menyelamatkanmu." to "SENYUM..."
          else -> "Sudah berakhir. Jadilah karat pada pedangku." to "DENTINGAN TAJAM!!"
        }
        TargetLanguage.PORTUGUESE -> when (step) {
          0 -> "Expansão de Domínio: Vazio Imensurável" to "ESTRONDO AMEAÇADOR..."
          1 -> "Não desista! Sua alma ainda está queimando!" to "EXPLOSÃO!!"
          2 -> "FLASH NEGRO!! Perfure tudo!" to "GOLPE!!"
          3 -> "É essa... a verdadeira forma de uma Maldição de Grau Especial?!" to "ARREPIO..."
          4 -> "Eu com certeza irei salvar você." to "SORRISO..."
          else -> "Acabou. Torne-se ferrugem na minha lâmina." to "TINIR!!"
        }
        TargetLanguage.KOREAN -> when (step) {
          0 -> "영역 전개: 무량공처" to "쿠구구구..."
          1 -> "포기하지 마라! 네 영혼은 아직 불타고 있다!" to "쾅쾅쾅!!"
          2 -> "흑섬!! 모든 것을 꿰뚫어라!" to "촤아악!!"
          3 -> "이것이... 특급 주령의 진정한 모습인가?!" to "오싹..."
          4 -> "내가 반드시 널 구해내 보이겠어." to "훗..."
          else -> "끝이다. 내 검의 녹이 되어라." to "샤키이잉!!"
        }
        TargetLanguage.JAPANESE -> origSpeech to origSfx
      }

      PanelScript(
        speaker = if (step == 0) "Gojo Satoru" else "Sorcerer Samurai",
        originFlag = "🇯🇵",
        originCode = "JA",
        originalSpeech = origSpeech,
        romanization = roman,
        originalSfx = origSfx,
        translatedSpeech = translated,
        translatedSfx = sfxTrans
      )
    }
  }
}
